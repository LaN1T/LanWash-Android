package ru.lanwash.demo.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.ZoneId
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.notifications.ReminderPolicy
import kotlinx.serialization.json.Json

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class LocalRepositoryTest {
    private lateinit var database: DemoDatabase
    private lateinit var storage: DemoStorage
    private lateinit var settings: SettingsStore
    private lateinit var repo: LocalLanWashRepository
    private lateinit var clock: TestClock
    private val repositories = mutableListOf<LocalLanWashRepository>()

    private class TestClock(var millis: Long) : AppClock() {
        override fun now(): Long = millis
    }

    @Before fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DemoDatabase::class.java).build()
        storage = DemoStorage(database)
        settings = SettingsStore(context, TestSessionCipher)
        clock = TestClock(System.currentTimeMillis())
        repo = createRepository()
        withTimeout(30_000) { repo.snapshot.first { it.ready } }
        repo.signOut()
    }

    @After fun tearDown() = runBlocking { repositories.forEach { it.close() }; database.close() }
    private suspend fun data(): AppSnapshot = repo.snapshot.first { it.ready }
    private suspend fun createRepository(testStorage: DemoStorage = storage): LocalLanWashRepository {
        repositories.forEach { it.close() }
        return LocalLanWashRepository(testStorage, settings, DemoSeedData(), clock).also { repositories += it }
    }

    @Test fun reviewsAreNewestFirstAndSurviveRestart() = runBlocking {
        val reviews = repo.reviews("arbat")
        assertTrue(reviews.isNotEmpty())
        assertEquals(reviews.sortedByDescending { it.createdAt }, reviews)
        assertTrue(repo.reviews("aqua").isEmpty())
        assertEquals(reviews, createRepository().reviews("arbat"))
    }

    @Test fun seedIncludesClassicWashesAndFourRoles() = runBlocking {
        val snapshot = data()
        assertTrue(snapshot.washes.isNotEmpty())
        assertEquals(Role.entries.toSet(), snapshot.users.map { it.role }.toSet())
    }

    @Test fun simultaneousPaymentConfirmationIsIdempotent() = runBlocking {
        clock.millis = data().appointments.single { it.id == "appointment-demo" }.startAt
        repo.signInDemo(Role.EMPLOYEE)
        coroutineScope { (1..5).map { async { repo.completeAppointment("appointment-demo") } }.awaitAll() }
        val snapshot = data()
        val completed = snapshot.appointments.single { it.id == "appointment-demo" }
        assertEquals(AppointmentStatus.COMPLETED, completed.status)
        assertEquals(156, completed.cashback)
        assertEquals(1, snapshot.operations.count { it.id == "payment:appointment-demo" })
        assertEquals(1, snapshot.bonusLots.count { it.id == "cashback:appointment-demo" })
        assertEquals(1156, snapshot.walletBalance("client", "owner", clock.now()))
    }

    @Test fun cashierConfirmsTodayOrEarlyArrivalButNotPastDayAndRetriesStayIdempotent() = runBlocking {
        val visit = data().appointments.single { it.id == "appointment-demo" }
        val before = clock.millis
        repo.signInDemo(Role.EMPLOYEE)
        clock.millis = visit.startAt + BonusEngine.DAY_MILLIS
        assertTrue(runCatching { repo.completeAppointment(visit.id) }.isFailure)
        assertEquals(AppointmentStatus.EXPECTED, data().appointments.single { it.id == visit.id }.status)
        assertTrue(data().operations.none { it.id == "payment:${visit.id}" })
        // Клиент приехал раньше записи — визит проводится сейчас.
        clock.millis = before
        val completed = repo.completeAppointment(visit.id)
        assertEquals(AppointmentStatus.COMPLETED, completed.status)
        clock.millis += BonusEngine.DAY_MILLIS
        assertEquals(completed, repo.completeAppointment(visit.id))
        assertEquals(1, data().operations.count { it.id == "payment:${visit.id}" })
    }





    @Test fun clientCannotConfirmPaymentsOrChangeOwnerRules() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        assertTrue(runCatching { repo.completeAppointment("appointment-demo") }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { repo.updateLoyaltyRules(20, 40, 30) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(AppointmentStatus.EXPECTED, data().appointments.single { it.id == "appointment-demo" }.status)
    }

    @Test fun newEmployeeCanSignInAndDisabledEmployeeCannotWrite() = runBlocking {
        repo.signInDemo(Role.OWNER)
        // Пароль придумывает приложение; владелец видит его, пока сотрудник не сменит пароль.
        val employee = repo.addEmployee("arbat", "Сергей", "Кассир", "+79991234567")
        val temporary = employee.temporaryPassword
        assertTrue(temporary.isNotBlank())
        repo.signOut()
        repo.signIn("8 999 123-45-67", temporary)
        assertEquals(employee.id, data().currentUser?.id)
        repo.changePassword(temporary, "WashPass2026!")
        assertEquals("", data().employees.single { it.id == employee.id }.temporaryPassword)
        repo.signInDemo(Role.OWNER)
        repo.setEmployeeActive(employee.id, false)
        repo.signOut()
        assertTrue(runCatching { repo.signIn("+79991234567", "WashPass2026!") }.isFailure)
    }

    @Test fun registrationHashesPasswordAndRejectsDuplicatePhone() = runBlocking {
        repo.register("Николай", "+79991112233", "NewPass2026!")
        val user = data().currentUser!!
        val secret = database.dao().credentials().single { it.userId == user.id }
        assertNotEquals("NewPass2026!", secret.hash)
        assertTrue(secret.salt.isNotEmpty())
        assertTrue(runCatching { repo.register("Другой", "8 (999) 111-22-33", "NewPass2026!") }.isFailure)
        repo.changePassword("NewPass2026!", "Updated2026!")
        repo.signOut()
        assertTrue(runCatching { repo.signIn("+79991112233", "NewPass2026!") }.isFailure)
        repo.signIn("+79991112233", "Updated2026!")
        assertEquals(user.id, data().currentUser?.id)
    }

    @Test fun bookingsKeepQuotedPriceWhenOwnerChangesServicePrice() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        val zone = ZoneId.of("Europe/Moscow")
        val start = LocalDate.now(zone).plusDays(2).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val booking = repo.createAppointment("arbat", "camry", listOf("arbat-basic"), start)
        repo.signInDemo(Role.OWNER)
        repo.updateServiceInfo("arbat-basic", "Базовая мойка", "Кузов и коврики", 1000, 40, extra = false, enabled = true)
        assertEquals(800, data().appointments.single { it.id == booking.id }.total)
        assertEquals(800, data().appointments.single { it.id == booking.id }.serviceQuotes.single().price)
        assertEquals(1000, data().services.single { it.id == "arbat-basic" }.price)
    }

    @Test fun duplicateReceiptReviewCannotAwardTwice() = runBlocking {
        repo.signInDemo(Role.EMPLOYEE)
        repo.decideReceipt("receipt-demo-1", true)
        repo.decideReceipt("receipt-demo-1", true)
        assertEquals(1, data().operations.count { it.id == "cashback:receipt:receipt-demo-1" })
        assertEquals(true, data().receiptClaims.single { it.id == "receipt-demo-1" }.approved)
    }



    @Test fun subscriptionOnlyConsumesVisitAtCompletionAndCannotAwardCashback() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        val zone = ZoneId.of("Europe/Moscow")
        val start = LocalDate.now(zone).plusDays(2).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val booking = repo.createAppointment("arbat", "camry", listOf("arbat-basic"), start, 120)
        val selected = repo.useSubscription(booking.id, "subscription-demo")
        assertEquals(0, selected.moneyPaid)
        assertEquals(0, selected.bonusSpend)
        assertEquals(7, data().subscriptions.single { it.id == "subscription-demo" }.remainingVisits)
        clock.millis = booking.startAt
        repo.signInDemo(Role.EMPLOYEE)
        val completed = repo.completeAppointment(booking.id)
        repo.completeAppointment(booking.id)
        val snapshot = data()
        assertEquals(0, completed.moneyPaid)
        assertEquals(0, completed.cashback)
        assertEquals(6, snapshot.subscriptions.single { it.id == "subscription-demo" }.remainingVisits)
        assertEquals(1240, snapshot.walletBalance("client", "owner", clock.now()))
        assertEquals(1, snapshot.operations.count { it.sourceId == booking.id })
    }

    @Test fun subscriptionRejectsIneligibleServicesAndCanSwitchBackToCash() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        assertTrue(runCatching { repo.useSubscription("appointment-demo", "subscription-demo") }.isFailure)
        assertTrue(runCatching { repo.useSubscription("appointment-today-2", "subscription-demo") }.isFailure)
        val zone = ZoneId.of("Europe/Moscow")
        val start = LocalDate.now(zone).plusDays(2).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val booking = repo.createAppointment("arbat", "camry", listOf("arbat-basic"), start)
        val otherNetwork = repo.purchaseSubscription("plan-owner-shine")
        assertTrue(runCatching { repo.useSubscription(booking.id, otherNetwork.id) }.isFailure)
        repo.useSubscription(booking.id, "subscription-demo")
        val cash = repo.useSubscription(booking.id, "")
        assertNull(cash.subscriptionId)
        assertEquals(800, cash.moneyPaid)
        clock.millis = booking.startAt
        repo.signInDemo(Role.EMPLOYEE)
        assertEquals(80, repo.completeAppointment(booking.id).cashback)
        assertEquals(7, data().subscriptions.single { it.id == "subscription-demo" }.remainingVisits)
    }

    @Test fun cancellingSubscriptionBookingDoesNotConsumeVisit() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        val zone = ZoneId.of("Europe/Moscow")
        val start = LocalDate.now(zone).plusDays(2).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val booking = repo.createAppointment("arbat", "camry", listOf("arbat-basic"), start)
        repo.useSubscription(booking.id, "subscription-demo")
        repo.cancelAppointment(booking.id)
        assertEquals(7, data().subscriptions.single { it.id == "subscription-demo" }.remainingVisits)
        repo.signInDemo(Role.EMPLOYEE)
        assertTrue(runCatching { repo.completeAppointment(booking.id) }.isFailure)
        assertEquals(7, data().subscriptions.single { it.id == "subscription-demo" }.remainingVisits)
    }

    @Test fun receiptPhotoPathSurvivesStorageRoundTrip() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val photo = File.createTempFile("receipt", ".jpg", context.filesDir)
        try {
            photo.writeBytes(byteArrayOf(1, 2, 3))
            val claim = repo.submitReceipt("arbat", 800, photo.absolutePath)
            assertEquals(photo.absolutePath, storage.load().snapshot.receiptClaims.single { it.id == claim.id }.photoPath)
            assertTrue(runCatching { repo.submitReceipt("arbat", 800, "${context.filesDir}/missing.jpg") }.isFailure)
        } finally { photo.delete() }
    }

    @Test fun unreadableDataShowsLoadErrorAndPreservesDatabase() = runBlocking {
        database.dao().insertUsers(listOf(UserRow("client", "invalid-json")))
        val restored = createRepository(DemoStorage(database))
        val snapshot = withTimeout(30_000) { restored.snapshot.first { it.ready } }
        assertNotNull(snapshot.loadError)
        assertEquals("invalid-json", database.dao().users().single { it.id == "client" }.payload)
        assertTrue(runCatching { restored.signInDemo(Role.CLIENT) }.isFailure)
    }

    @Test fun bookedLoyaltyPromiseSurvivesOwnerRuleChanges() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        val zone = ZoneId.of("Europe/Moscow")
        val day = LocalDate.now(zone).plusDays(2)
        val first = repo.createAppointment("arbat", "camry", listOf("arbat-basic"), day.atTime(10, 0).atZone(zone).toInstant().toEpochMilli(), 240)
        repo.signInDemo(Role.OWNER)
        repo.updateLoyaltyRules(2, 10, 1)
        repo.signInDemo(Role.CLIENT)
        val second = repo.createAppointment("arbat", "camry", listOf("arbat-basic"), day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), 80)
        assertEquals(30, first.loyaltyRulesQuote?.maxSpendPercent)
        assertEquals(10, second.loyaltyRulesQuote?.maxSpendPercent)
        clock.millis = first.startAt
        repo.signInDemo(Role.EMPLOYEE)
        val firstComplete = repo.completeAppointment(first.id)
        val secondComplete = repo.completeAppointment(second.id)
        assertEquals(56, firstComplete.cashback)
        assertEquals(14, secondComplete.cashback)
        val firstLot = data().bonusLots.single { it.id == "cashback:${first.id}" }
        val secondLot = data().bonusLots.single { it.id == "cashback:${second.id}" }
        assertEquals(firstComplete.completedAt!! + 90L * BonusEngine.DAY_MILLIS, firstLot.expiresAt)
        assertEquals(secondComplete.completedAt!! + BonusEngine.DAY_MILLIS, secondLot.expiresAt)
    }

    @Test fun manualCarBrandAndModelAreAcceptedAlongsideCatalog() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        val car = repo.addCar(" Lucid ", " Air ", "A123AA", "77")
        assertEquals("Lucid", car.brand)
        assertEquals("Air", car.model)
        assertEquals("А123АА", car.plate)
        assertTrue(runCatching { repo.addCar("L", "Air", "A124AA", "77") }.isFailure)
        assertTrue(runCatching { repo.addCar("Lucid\n", "Air", "A124AA", "77") }.isFailure)
    }


    @Test fun reminderClaimIsExclusiveAndRoomReflectsPaymentBeforeWorkerCheck() = runBlocking {
        val key = "claim-test:${java.util.UUID.randomUUID()}"
        val claims = coroutineScope { (1..5).map { async { settings.claimReminder(key) } }.awaitAll() }
        assertEquals(1, claims.count { it })
        clock.millis = data().appointments.single { it.id == "appointment-demo" }.startAt
        repo.signInDemo(Role.EMPLOYEE)
        repo.completeAppointment("appointment-demo")
        val restoredSettings = SettingsStore(ApplicationProvider.getApplicationContext(), TestSessionCipher)
        assertFalse(restoredSettings.claimReminder(key))
        val row = database.dao().appointment("appointment-demo")!!
        val persisted = Json.decodeFromString<Appointment>(row.payload)
        assertFalse(ReminderPolicy.shouldNotify(persisted, persisted.startAt, System.currentTimeMillis()))
    }

    @Test fun cancellationAfterRoomCommitCannotMakeNextMutationOverwriteCommittedData() = runBlocking {
        val committed = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val pausingStorage = object : DemoStorage(database) {
            var pauseNextSave = true
            override suspend fun save(state: PersistentState) {
                super.save(state)
                if (pauseNextSave) {
                    pauseNextSave = false
                    committed.complete(Unit)
                    release.await()
                }
            }
        }
        val isolated = createRepository(pausingStorage)
        withTimeout(30_000) { isolated.snapshot.first { it.ready } }
        isolated.signInDemo(Role.CLIENT)
        val first = async { isolated.addCar("Lucid", "Air", "А125АА", "77") }
        withTimeout(30_000) { committed.await() }
        first.cancel()
        release.complete(Unit)
        withTimeout(30_000) { first.join() }
        isolated.addCar("Tesla", "Model S", "А126АА", "77")
        val persisted = storage.load().snapshot.cars
        assertTrue(persisted.any { it.plate == "А125АА" })
        assertTrue(persisted.any { it.plate == "А126АА" })
    }

    @Test fun classicWashHasAWorkingCashierAndIndependentOwnerAccount() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        val zone = ZoneId.of("Europe/Moscow")
        val start = LocalDate.now(zone).plusDays(1).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val booking = repo.createAppointment("petrovka", "camry", listOf("petrovka-basic"), start, 160)
        clock.millis = start
        repo.signIn("+79000000009", DemoData.DEMO_PASSWORD)
        val quote = data().paymentQuote(booking, clock.now())
        val completed = repo.completeAppointment(booking.id, expectedQuote = quote, paymentChannel = PaymentChannel.CASHIER_CARD)
        assertEquals(44, completed.cashback)
        assertEquals(304, data().walletBalance("client", "owner-shine", clock.now()))
        val payment = data().operations.single { it.id == "payment:${booking.id}" }
        assertEquals("employee-shine", payment.actorUserId)
        assertEquals(PaymentChannel.CASHIER_CARD, payment.paymentChannel)
        repo.signIn("+79000000007", DemoData.DEMO_PASSWORD)
        assertEquals("owner-shine", data().currentUser?.ownerId)
        assertTrue(repo.exportOperationsCsv().contains(booking.id))
    }

    @Test fun approvedDemoWashHasOwnerAndCashierWithoutRecreatingItsApplication() = runBlocking {
        assertTrue(data().washes.single { it.id == "aqua" }.published)
        repo.signIn("+79000000008", DemoData.DEMO_PASSWORD)
        assertEquals("owner-aqua", data().currentUser?.ownerId)
        repo.signInDemo(Role.CLIENT)
        val zone = ZoneId.of("Europe/Moscow")
        val start = LocalDate.now(zone).plusDays(1).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val booking = repo.createAppointment("aqua", "camry", listOf("aqua-basic"), start)
        clock.millis = start
        repo.signIn("+79000000010", DemoData.DEMO_PASSWORD)
        assertEquals(AppointmentStatus.COMPLETED, repo.completeAppointment(booking.id).status)
    }

    @Test fun missingBuiltInAccountsAreRepairedWithoutResettingUserDataPasswordsOrAccess() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        repo.changePassword(DemoData.DEMO_PASSWORD, "PreservedPass2026!")
        repo.register("Другой клиент", "+79990007788", "Independent2026!")
        val customId = data().currentUserId
        repo.close()
        val stored = storage.load()
        val legacy = stored.snapshot.copy(
            users = stored.snapshot.users.filterNot { it.id in DemoAccounts.repairedIdentityIds }
                .map { if (it.id == customId) it.copy(phone = "+79000000009") else it },
            employees = stored.snapshot.employees.filterNot { it.id in setOf("employee-shine", "employee-aqua") }
                .map { if (it.id == "employee-manager") it.copy(active = false) else it },
        )
        storage.save(stored.copy(snapshot = legacy, credentials = stored.credentials.filterNot { it.userId in DemoAccounts.repairedIdentityIds }))
        repo = createRepository()
        withTimeout(30_000) { repo.snapshot.first { it.ready } }
        val repaired = data()
        assertEquals(legacy.appointments, repaired.appointments)
        assertEquals(legacy.bonusLots, repaired.bonusLots)
        assertEquals(legacy.operations, repaired.operations)
        assertEquals(customId, repaired.currentUserId)
        assertEquals("+79000000009", repaired.users.single { it.id == customId }.phone)
        assertFalse(repaired.employees.single { it.id == "employee-manager" }.active)
        assertEquals(repaired.users.size, repaired.users.map { it.phone }.distinct().size)
        val cashier = repaired.users.single { it.id == "employee-shine" }
        assertNotEquals("+79000000009", cashier.phone)
        repo.signIn("+79000000009", "Independent2026!")
        assertEquals(customId, data().currentUserId)
        repo.signIn("+79851955116", "PreservedPass2026!")
        repo.signIn(cashier.phone, DemoData.DEMO_PASSWORD)
        repo.close()
        val firstCredentials = storage.load().credentials
        repo = createRepository()
        withTimeout(30_000) { repo.snapshot.first { it.ready } }
        assertEquals(firstCredentials, storage.load().credentials)
        assertEquals(1, data().users.count { it.id == "employee-shine" })
    }

    @Test fun missingBuiltInWashOwnerServicesAndRulesAreRestoredWithoutReseed() = runBlocking {
        assertEquals("АкваСим · Газопровод", data().washes.single { it.id == "akvasim" }.name)
        repo.close()
        val stored = storage.load()
        val legacy = stored.snapshot.copy(
            users = stored.snapshot.users.filterNot { it.id == "owner-akvasim" },
            washes = stored.snapshot.washes.filterNot { it.id == "akvasim" },
            services = stored.snapshot.services.filterNot { it.washId == "akvasim" },
            rules = stored.snapshot.rules.filterNot { it.ownerId == "owner-akvasim" },
        )
        storage.save(stored.copy(snapshot = legacy, credentials = stored.credentials.filterNot { it.userId == "owner-akvasim" }))
        repo = createRepository()
        withTimeout(30_000) { repo.snapshot.first { it.ready } }
        val repaired = data()
        val wash = repaired.washes.single { it.id == "akvasim" }
        assertEquals("owner-akvasim", wash.ownerId)
        assertTrue(wash.published)
        assertEquals(55.59105, wash.latitude, 0.00001)
        assertEquals(37.60225, wash.longitude, 0.00001)
        assertEquals(setOf("akvasim-complex", "akvasim-standard"),
            repaired.services.filter { it.washId == "akvasim" }.map { it.id }.toSet())
        assertEquals(1800, repaired.services.single { it.id == "akvasim-complex" }.price)
        assertEquals(60, repaired.services.single { it.id == "akvasim-complex" }.durationMinutes)
        assertEquals(1200, repaired.services.single { it.id == "akvasim-standard" }.price)
        assertEquals(25, repaired.services.single { it.id == "akvasim-standard" }.durationMinutes)
        assertEquals(LoyaltyRules("owner-akvasim"), repaired.rules.single { it.ownerId == "owner-akvasim" })
        // Прежняя цена из правил стала абонементом сети «10 базовых моек».
        assertEquals(DemoData.SUBSCRIPTION_PRICE, repaired.subscriptionPlans.single { it.ownerId == "owner-akvasim" }.price)
        repo.signIn("+79000000011", DemoData.DEMO_PASSWORD)
        assertEquals("owner-akvasim", data().currentUser?.ownerId)
    }

    @Test fun ownerAndOtherBranchCashierCannotConfirmMoneyOrReceipt() = runBlocking {
        clock.millis = data().appointments.single { it.id == "appointment-demo" }.startAt
        repo.signInDemo(Role.OWNER)
        assertTrue(runCatching { repo.completeAppointment("appointment-demo") }.isFailure)
        assertTrue(runCatching { repo.decideReceipt("receipt-demo-1", true) }.isFailure)
        repo.signIn("+79000000009", DemoData.DEMO_PASSWORD)
        assertTrue(runCatching { repo.completeAppointment("appointment-demo") }.isFailure)
        assertTrue(runCatching { repo.decideReceipt("receipt-demo-1", true) }.isFailure)
        assertTrue(data().operations.none { it.id == "payment:appointment-demo" })
        assertNull(data().receiptClaims.single { it.id == "receipt-demo-1" }.approved)
    }

    @Test fun expiredReservedBonusesRequireTheCashierToApproveTheNewQuote() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        val zone = ZoneId.of("Europe/Moscow")
        val start = LocalDate.now(zone).plusDays(1).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val booking = repo.createAppointment("arbat", "camry", listOf("arbat-basic"), start, 240)
        repo.close()
        val stored = storage.load()
        val lots = stored.snapshot.bonusLots.map { if (it.userId == "client" && it.ownerId == "owner")
            it.copy(expiresAt = start - 1) else it }
        storage.save(stored.copy(snapshot = stored.snapshot.copy(bonusLots = lots)))
        repo = createRepository()
        withTimeout(30_000) { repo.snapshot.first { it.ready } }
        val oldQuote = data().paymentQuote(booking, clock.now())
        assertEquals(560, oldQuote.moneyPaid)
        clock.millis = start
        repo.signInDemo(Role.EMPLOYEE)
        assertTrue(runCatching { repo.completeAppointment(booking.id, expectedQuote = oldQuote) }.isFailure)
        assertTrue(runCatching { repo.completeAppointment(booking.id) }.isFailure)
        assertTrue(data().operations.none { it.id == "payment:${booking.id}" })
        val newQuote = data().paymentQuote(booking, clock.now())
        assertEquals(800, newQuote.moneyPaid)
        val completed = repo.completeAppointment(booking.id, expectedQuote = newQuote)
        assertEquals(0, completed.bonusSpend)
        assertEquals(80, completed.cashback)
        assertEquals(800, data().operations.single { it.id == "payment:${booking.id}" }.amount)
    }

    @Test fun aZeroMoneyQuoteCannotSilentlyChangeFromBonusesToSubscription() = runBlocking {
        repo.signInDemo(Role.OWNER)
        repo.updateLoyaltyRules(10, 100, 90)
        repo.signInDemo(Role.CLIENT)
        val zone = ZoneId.of("Europe/Moscow")
        val start = LocalDate.now(zone).plusDays(1).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val booking = repo.createAppointment("arbat", "camry", listOf("arbat-basic"), start, 800)
        val quoted = data().paymentQuote(booking, clock.now())
        assertEquals(0, quoted.moneyPaid)
        repo.useSubscription(booking.id, "subscription-demo")
        clock.millis = start
        repo.signInDemo(Role.EMPLOYEE)
        assertTrue(runCatching { repo.completeAppointment(booking.id, expectedQuote = quoted) }.isFailure)
        assertEquals(7, data().subscriptions.single { it.id == "subscription-demo" }.remainingVisits)
    }

    @Test fun timeMaintenanceCancelsMissedBookingsAndReleasesBonusAndSubscriptionReservations() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        val zone = ZoneId.of("Europe/Moscow")
        val day = LocalDate.now(zone).plusDays(1)
        val bonusBooking = repo.createAppointment("arbat", "camry", listOf("arbat-basic"), day.atTime(10, 0).atZone(zone).toInstant().toEpochMilli(), 240)
        val passBooking = repo.createAppointment("arbat", "camry", listOf("arbat-basic"), day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli())
        repo.useSubscription(passBooking.id, "subscription-demo")
        clock.millis = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        repo.refreshTime()
        val refreshed = data()
        assertEquals(AppointmentStatus.CANCELLED, refreshed.appointments.single { it.id == bonusBooking.id }.status)
        assertEquals(AppointmentStatus.CANCELLED, refreshed.appointments.single { it.id == passBooking.id }.status)
        assertEquals(refreshed.walletBalance("client", "owner", clock.now()), refreshed.availableBonusBalance("client", "owner", clock.now()))
        assertEquals(7, refreshed.subscriptions.single { it.id == "subscription-demo" }.remainingVisits)
        assertEquals(refreshed.appointments, storage.load().snapshot.appointments)
    }



    @Test fun approvedReceiptIsOneVisitWithActorChannelAndApprovalDateEvenAfterRestart() = runBlocking {
        repo.register("Новый клиент", "+79995556677", "NewClient2026!")
        val clientId = data().currentUserId!!
        val claim = repo.submitReceipt("arbat", 100)
        clock.millis += 60_000
        repo.signInDemo(Role.EMPLOYEE)
        repo.decideReceipt(claim.id, true)
        repo.decideReceipt(claim.id, true)
        val visit = data().completedVisits().single { it.userId == clientId }
        assertEquals(VisitKind.RECEIPT, visit.kind)
        assertEquals(100, visit.moneyPaid)
        assertEquals(10, visit.cashback)
        assertEquals(clock.now(), visit.completedAt)
        assertEquals("employee", data().operations.single { it.id == "payment:receipt:${claim.id}" }.actorUserId)
        assertEquals(PaymentChannel.RECEIPT, data().operations.single { it.id == "payment:receipt:${claim.id}" }.paymentChannel)
        repo = createRepository()
        withTimeout(30_000) { repo.snapshot.first { it.ready } }
        assertEquals(visit, data().completedVisits().single { it.userId == clientId })
    }

    @Test fun employeeProfileUpdatesOwnerContactAndNewPhoneLoginTogether() = runBlocking {
        repo.signInDemo(Role.EMPLOYEE)
        repo.updateProfile("Анна Новая", "+79997778899")
        val updated = data().employees.single { it.userId == "employee" }
        assertEquals("Анна Новая", updated.name)
        assertEquals("+79997778899", updated.phone)
        repo.signOut()
        repo.signIn(updated.phone, DemoData.DEMO_PASSWORD)
        assertEquals("employee", data().currentUserId)
    }

    @Test fun legacyWalletAndReceiptJsonKeepUnknownAuditAndApprovalDefaults() {
        val operation = Json.decodeFromString<WalletOperation>("""{"id":"legacy","userId":"client","ownerId":"owner","type":"PAYMENT","amount":100,"createdAt":1,"description":"Old","sourceId":"old"}""")
        assertNull(operation.actorUserId)
        assertEquals(PaymentChannel.UNKNOWN, operation.paymentChannel)
        val claim = Json.decodeFromString<ReceiptClaim>("""{"id":"old-receipt","userId":"client","washId":"arbat","amount":100,"createdAt":1,"approved":true}""")
        assertNull(claim.approvedAt)
        assertEquals(0, claim.cashback)
    }

    @Test fun approvedWashApplicationCreatesOwnerAccountAndPublishedWash() = runBlocking {
        val services = listOf(WashApplicationService("Комплекс", 900, "Мойка кузова и салона"), WashApplicationService("Базовая", 500, extra = true))
        val application = repo.submitWashApplication("Пётр Сидоров", "+79998887766", "Мойка у дома", "Москва, Ленинский проспект, 10", 3, services, null, emptyList())
        assertEquals(ApplicationStatus.PENDING, application.status)
        assertTrue(application.id in repo.submittedApplicationIds.first())
        assertTrue(runCatching { repo.decideWashApplication(application.id, true, latitude = 55.7, longitude = 37.6) }.isFailure)
        repo.signInDemo(Role.ADMIN)
        assertTrue(runCatching { repo.decideWashApplication(application.id, true) }.isFailure)
        repo.decideWashApplication(application.id, true, latitude = 55.7, longitude = 37.6)
        val snapshot = data()
        val decided = snapshot.washApplications.single { it.id == application.id }
        assertEquals(ApplicationStatus.APPROVED, decided.status)
        val wash = snapshot.washes.single { it.id == decided.washId }
        assertTrue(wash.published)
        assertEquals("Мойка у дома", wash.name)
        assertEquals(55.7, wash.latitude, 0.00001)
        val owner = snapshot.users.single { it.id == wash.ownerId }
        assertEquals(Role.OWNER, owner.role)
        assertEquals(owner.id, owner.ownerId)
        assertEquals("+79998887766", owner.phone)
        val washServices = snapshot.services.filter { it.washId == wash.id }
        assertEquals(setOf("${wash.id}-s0", "${wash.id}-s1"), washServices.map { it.id }.toSet())
        assertEquals("Мойка кузова и салона", washServices.single { it.id == "${wash.id}-s0" }.description)
        assertEquals(40, washServices.single { it.id == "${wash.id}-s0" }.durationMinutes)
        assertFalse(washServices.single { it.id == "${wash.id}-s0" }.extra)
        assertTrue(washServices.single { it.id == "${wash.id}-s1" }.extra)
        assertEquals(15, washServices.single { it.id == "${wash.id}-s1" }.durationMinutes)
        assertTrue(runCatching { repo.decideWashApplication(application.id, true, latitude = 55.7, longitude = 37.6) }.isFailure)
        assertTrue(runCatching {
            repo.submitWashApplication("Повтор", "+79998887766", "Другая мойка", "Москва, улица Новая, 5", 2, services, null, emptyList())
        }.isSuccess)
        val temporary = data().washApplications.single { it.id == application.id }.temporaryPassword
        assertTrue(temporary.isNotBlank())
        assertNotEquals(DemoData.DEMO_PASSWORD, temporary)
        repo.signOut()
        assertTrue(runCatching { repo.signIn("89998887766", DemoData.DEMO_PASSWORD) }.isFailure)
        assertEquals(listOf(owner.id), repo.signIn("89998887766", temporary).map { it.id })
        assertEquals(owner.id, data().currentUserId)
    }

    @Test fun approveWithExistingClientOnSamePhoneCreatesSecondAccountAndRolePicker() = runBlocking {
        repo.register("Клиент Пётр", "+79996665544", "ClientPass2026!")
        val clientId = data().currentUserId!!
        val application = repo.submitWashApplication("Пётр", "+79996665544", "Мойка Петра", "Москва, Мира проспект, 3", 2,
            listOf(WashApplicationService("Базовая", 500)), null, emptyList())
        repo.signInDemo(Role.ADMIN)
        repo.decideWashApplication(application.id, true, latitude = 55.71, longitude = 37.61)
        val snapshot = data()
        val owner = snapshot.users.single { it.role == Role.OWNER && it.phone == "+79996665544" }
        val temporary = snapshot.washApplications.single { it.id == application.id }.temporaryPassword
        repo.signOut()
        val byClientPassword = repo.signIn("+79996665544", "ClientPass2026!")
        assertEquals(setOf(clientId, owner.id), byClientPassword.map { it.id }.toSet())
        assertNull(data().currentUserId)
        val byOwnerPassword = repo.signIn("+79996665544", temporary)
        assertEquals(setOf(clientId, owner.id), byOwnerPassword.map { it.id }.toSet())
        assertNull(data().currentUserId)
        repo.signInAs(owner.id)
        assertEquals(owner.id, data().currentUserId)
        repo.signOut()
        repo.signInAs(clientId)
        assertEquals(clientId, data().currentUserId)
    }

    @Test fun secondOwnerApplicationOnSamePhoneIsRejected() = runBlocking {
        val services = listOf(WashApplicationService("Базовая", 500))
        val first = repo.submitWashApplication("Пётр", "+79995554433", "Первая мойка", "Москва, Садовая, 2", 2, services, null, emptyList())
        repo.signInDemo(Role.ADMIN)
        repo.decideWashApplication(first.id, true, latitude = 55.7, longitude = 37.6)
        val second = repo.submitWashApplication("Пётр", "+79995554433", "Вторая мойка", "Москва, Садовая, 4", 2, services, null, emptyList())
        assertTrue(runCatching { repo.decideWashApplication(second.id, true, latitude = 55.7, longitude = 37.6) }.isFailure)
    }

    @Test fun washProfileAndServiceInfoUpdateWithOwnerChecks() = runBlocking {
        repo.signInDemo(Role.OWNER)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val photo = File.createTempFile("wash", ".png", context.filesDir)
        try {
            photo.writeBytes(byteArrayOf(1, 2, 3))
            repo.updateWashProfile("arbat", "Мойка у Никитского бульвара", "09:00–21:00", photo.absolutePath, photo.absolutePath)
            val updated = data().washes.single { it.id == "arbat" }
            assertEquals("Мойка у Никитского бульвара", updated.description)
            assertEquals(photo.absolutePath, updated.coverPath)
            assertEquals(photo.absolutePath, updated.logoPath)
            assertEquals("09:00–21:00", updated.hours)
            repo.updateWashProfile("arbat", "Новое описание", "Круглосуточно", null, null)
            val reupdated = data().washes.single { it.id == "arbat" }
            assertEquals("Новое описание", reupdated.description)
            assertEquals(photo.absolutePath, reupdated.coverPath)
            repo.removeWashCover("arbat")
            assertNull(data().washes.single { it.id == "arbat" }.coverPath)
            assertEquals("Круглосуточно", reupdated.hours)
            repo.updateServiceInfo("arbat-basic", "Базовая мойка+", "Кузов, коврики и стёкла", 900, 45, extra = true, enabled = false)
            val service = data().services.single { it.id == "arbat-basic" }
            assertEquals("Базовая мойка+", service.name)
            assertEquals("Кузов, коврики и стёкла", service.description)
            assertEquals(900, service.price)
            assertEquals(45, service.durationMinutes)
            assertTrue(service.extra)
            assertFalse(service.enabled)
            assertTrue(runCatching { repo.updateServiceInfo("arbat-basic", "Б", "", 800, 40, false, true) }.isFailure)
            assertTrue(runCatching { repo.updateServiceInfo("arbat-basic", "Базовая", "", 0, 40, false, true) }.isFailure)
            assertTrue(runCatching { repo.updateServiceInfo("arbat-basic", "Базовая", "", 800, 4, false, true) }.isFailure)
            assertTrue(runCatching { repo.updateServiceInfo("arbat-basic", "Базовая", "", 800, 481, false, true) }.isFailure)
            assertTrue(runCatching { repo.updateWashProfile("arbat", "я".repeat(501), "08:00–22:00", null, null) }.isFailure)
            assertTrue(runCatching { repo.updateWashProfile("arbat", "Описание", "25:00–26:00", null, null) }.isFailure)
            assertTrue(runCatching { repo.updateWashProfile("arbat", "Описание", "22:00–08:00", null, null) }.isFailure)
            assertTrue(runCatching { repo.updateWashProfile("arbat", "Описание", "с 8 до 10", null, null) }.isFailure)
            assertTrue(runCatching { repo.updateWashProfile("petrovka", "Чужая мойка", "08:00–22:00", null, null) }.isFailure)
            repo.signInDemo(Role.CLIENT)
            assertTrue(runCatching { repo.updateWashProfile("arbat", "X", "08:00–22:00", null, null) }.isFailure)
            assertTrue(runCatching { repo.updateServiceInfo("arbat-basic", "Базовая", "", 800, 40, false, true) }.isFailure)
        } finally { photo.delete() }
    }

    @Test fun rejectedWashApplicationKeepsReasonAndCreatesNothing() = runBlocking {
        val application = repo.submitWashApplication("Пётр", "+79991110022", "Мойка", "Москва, Садовая, 1", 2,
            listOf(WashApplicationService("Базовая", 500)), null, emptyList())
        repo.signInDemo(Role.ADMIN)
        assertTrue(runCatching { repo.decideWashApplication(application.id, false, "  ") }.isFailure)
        repo.decideWashApplication(application.id, false, "Недостаточно документов")
        val decided = data().washApplications.single { it.id == application.id }
        assertEquals(ApplicationStatus.REJECTED, decided.status)
        assertEquals("Недостаточно документов", decided.rejectionReason)
        assertNull(decided.washId)
        assertTrue(data().users.none { it.phone == "+79991110022" })
    }

    @Test fun washApplicationValidationRejectsBadInputWithoutAccount() = runBlocking {
        val services = listOf(WashApplicationService("Базовая", 500))
        assertTrue(runCatching { repo.submitWashApplication("Я", "+79991110022", "Мойка", "Москва, Садовая, 1", 2, services, null, emptyList()) }.isFailure)
        assertTrue(runCatching { repo.submitWashApplication("Пётр", "123", "Мойка", "Москва, Садовая, 1", 2, services, null, emptyList()) }.isFailure)
        assertTrue(runCatching { repo.submitWashApplication("Пётр", "+79991110022", "М", "Москва, Садовая, 1", 2, services, null, emptyList()) }.isFailure)
        assertTrue(runCatching { repo.submitWashApplication("Пётр", "+79991110022", "Мойка", "Мск", 2, services, null, emptyList()) }.isFailure)
        assertTrue(runCatching { repo.submitWashApplication("Пётр", "+79991110022", "Мойка", "Москва, Садовая, 1", 0, services, null, emptyList()) }.isFailure)
        assertTrue(runCatching { repo.submitWashApplication("Пётр", "+79991110022", "Мойка", "Москва, Садовая, 1", 2, emptyList(), null, emptyList()) }.isFailure)
        assertTrue(runCatching { repo.submitWashApplication("Пётр", "+79991110022", "Мойка", "Москва, Садовая, 1", 2, listOf(WashApplicationService("Базовая", 0)), null, emptyList()) }.isFailure)
        assertTrue(data().washApplications.isEmpty())
        repo.signInDemo(Role.CLIENT)
        assertTrue(runCatching {
            repo.decideWashApplication(repo.submitWashApplication("Пётр", "+79991110022", "Мойка", "Москва, Садовая, 1", 2, services, null, emptyList()).id,
                true, latitude = 55.7, longitude = 37.6)
        }.isFailure)
    }

    @Test fun favoritesAreIsolatedPerAccountAndPersistAcrossRestart() = runBlocking {
        repo.toggleFavorite("arbat")
        assertTrue(repo.favoriteWashIds.first().isEmpty())
        repo.signInDemo(Role.CLIENT)
        repo.toggleFavorite("arbat")
        repo.toggleFavorite("petrovka")
        assertEquals(setOf("arbat", "petrovka"), repo.favoriteWashIds.first())
        repo.signInDemo(Role.CLIENT)
        repo.signOut()
        repo.signIn("+79000000005", DemoData.DEMO_PASSWORD)
        assertTrue(repo.favoriteWashIds.first().isEmpty())
        repo.toggleFavorite("petrovka")
        assertEquals(setOf("petrovka"), repo.favoriteWashIds.first())
        repo.signInDemo(Role.CLIENT)
        assertEquals(setOf("arbat", "petrovka"), repo.favoriteWashIds.first())
        repo.toggleFavorite("arbat")
        assertEquals(setOf("petrovka"), repo.favoriteWashIds.first())
        val restored = createRepository(DemoStorage(database))
        withTimeout(30_000) { restored.snapshot.first { it.ready } }
        assertEquals(setOf("petrovka"), restored.favoriteWashIds.first())
    }

    @Test fun legacyWashApplicationServiceJsonKeepsDefaults() {
        val decoded = Json.decodeFromString<WashApplicationService>("""{"name":"Базовая","price":500}""")
        assertEquals("", decoded.description)
        assertFalse(decoded.extra)
    }

    @Test fun ownerApplicationUsesProfileContactsAndApprovesWithoutNewAccount() = runBlocking {
        repo.signInDemo(Role.OWNER)
        val services = listOf(WashApplicationService("Комплекс", 900, durationMinutes = 60))
        val application = repo.submitWashApplication("", "", "Мойка владельца", "Москва, Профсоюзная, 5", 2, services, null, emptyList())
        assertEquals("owner", application.existingOwnerId)
        assertEquals("Алексей Морозов", application.contactName)
        assertEquals("+79000000002", application.phone)
        val usersBefore = data().users.size
        repo.signInDemo(Role.ADMIN)
        repo.decideWashApplication(application.id, true, latitude = 55.68, longitude = 37.55)
        val snapshot = data()
        assertEquals(usersBefore, snapshot.users.size)
        val decided = snapshot.washApplications.single { it.id == application.id }
        assertEquals(ApplicationStatus.APPROVED, decided.status)
        assertEquals("", decided.temporaryPassword)
        val wash = snapshot.washes.single { it.id == decided.washId }
        assertEquals("owner", wash.ownerId)
        assertTrue(wash.published)
        assertEquals(60, snapshot.services.single { it.id == "${wash.id}-s0" }.durationMinutes)
        repo.signOut()
        repo.signInDemo(Role.OWNER)
        assertTrue(data().washApplications.any { it.id == application.id && it.existingOwnerId == "owner" })
    }

    @Test fun anonymousApplicationStillRequiresContactValidation() = runBlocking {
        assertTrue(runCatching {
            repo.submitWashApplication("", "", "Мойка", "Москва, Садовая, 1", 2, listOf(WashApplicationService("Базовая", 500)), null, emptyList())
        }.isFailure)
        val application = repo.submitWashApplication("Игнат", "+79991113355", "Мойка", "Москва, Садовая, 1", 2,
            listOf(WashApplicationService("Базовая", 500)), null, emptyList())
        assertNull(application.existingOwnerId)
    }

    @Test fun addServiceCreatesEnabledServiceWithOwnerChecks() = runBlocking {
        repo.signInDemo(Role.OWNER)
        val created = repo.addService("arbat", "Полировка фар", "Полировка и защита", 600, 25, extra = true)
        assertTrue(created.id.startsWith("arbat-s"))
        assertTrue(created.enabled)
        assertEquals(created, data().services.single { it.id == created.id })
        assertTrue(runCatching { repo.addService("arbat", "П", "", 600, 25, false) }.isFailure)
        assertTrue(runCatching { repo.addService("arbat", "Полировка", "", 0, 25, false) }.isFailure)
        assertTrue(runCatching { repo.addService("arbat", "Полировка", "", 600, 3, false) }.isFailure)
        assertTrue(runCatching { repo.addService("petrovka", "Полировка", "", 600, 25, false) }.isFailure)
        repo.signInDemo(Role.CLIENT)
        assertTrue(runCatching { repo.addService("arbat", "Полировка", "", 600, 25, false) }.isFailure)
    }

    @Test fun activateNetworkIsFreeAndRejectsInvalidCalls() = runBlocking {
        repo.signInDemo(Role.CLIENT)
        assertTrue(runCatching { repo.activateNetwork("Чистый город") }.isFailure)
        repo.signInDemo(Role.OWNER)
        val network = repo.activateNetwork(" Чистый город ")
        assertEquals("owner", network.ownerId)
        assertEquals("Чистый город", network.name)
        assertEquals(2, network.washCount)
        assertEquals(0, network.price)
        assertTrue(network.active)
        assertEquals(network, data().networks.single())
        assertTrue(runCatching { repo.activateNetwork("Другая сеть") }.isFailure)
        assertTrue(runCatching { repo.activateNetwork(" ") }.isFailure)
        repo.signIn("+79000000008", DemoData.DEMO_PASSWORD)
        assertTrue(runCatching { repo.activateNetwork("Одна мойка") }.isFailure)
    }

    @Test fun noShowArrivalWalkInReviewAndOwnPlan() = runBlocking {
        val zone = ZoneId.of("Europe/Moscow")
        val day = LocalDate.now(zone).plusDays(1)
        repo.signInDemo(Role.CLIENT)
        val late = repo.createAppointment("arbat", "camry", listOf("arbat-basic"), day.atTime(10, 0).atZone(zone).toInstant().toEpochMilli())
        val inBox = repo.createAppointment("arbat", "camry", listOf("arbat-basic"), day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli())
        // Без отметки заезда запись отменяется через 20 минут после начала, с отметкой — ждёт оплаты.
        clock.millis = inBox.startAt + 5 * 60_000L
        repo.signInDemo(Role.EMPLOYEE)
        repo.setArrived(inBox.id, true)
        clock.millis = inBox.startAt + 40 * 60_000L
        repo.refreshTime()
        assertEquals(CancelReason.NO_SHOW, data().appointments.single { it.id == late.id }.cancelReason)
        assertEquals(AppointmentStatus.EXPECTED, data().appointments.single { it.id == inBox.id }.status)
        // Визит без записи по личному QR: кешбэк как за обычный визит.
        val visit = repo.completeWalkIn("client", listOf("arbat-basic"), 0, PaymentChannel.CASH)
        assertTrue(visit.walkIn)
        assertEquals(80, visit.cashback)
        // Отзыв — только после визита; повторный отзыв заменяет прежний.
        repo.signInDemo(Role.CLIENT)
        repo.submitReview("arbat", 4, "Хорошо")
        repo.submitReview("arbat", 5, "Отлично")
        assertEquals(listOf(5), data().reviews.filter { it.userId == "client" }.map { it.rating })
        assertTrue(runCatching { repo.submitReview("akvasim", 5, "") }.isFailure)
        // Свой абонемент владельца продаётся с его условиями.
        repo.signInDemo(Role.OWNER)
        val plan = repo.saveSubscriptionPlan(null, "5 комплексных", 5, 4_000, 60, 1_600)
        repo.signInDemo(Role.CLIENT)
        val bought = repo.purchaseSubscription(plan.id)
        assertEquals(5, bought.totalVisits)
        assertEquals(1_600, bought.maxVisitTotal)
    }

    @Test fun cashierSellsSubscriptionAtWashOnce() = runBlocking {
        val plan = data().subscriptionPlans.single { it.ownerId == "owner" && it.active }
        repo.signInDemo(Role.EMPLOYEE)
        val requestId = "subscription-manual-sale"
        val sold = repo.activateSubscription("client", plan.id, requestId, PaymentChannel.CASH)
        val repeated = repo.activateSubscription("client", plan.id, requestId, PaymentChannel.CASH)
        assertEquals(sold, repeated)
        assertEquals(1, data().subscriptions.count { it.id == requestId })
        val operation = data().operations.single { it.id == "payment:$requestId" }
        assertEquals(plan.price, operation.amount)
        assertEquals("employee", operation.actorUserId)
        assertEquals(PaymentChannel.CASH, operation.paymentChannel)
        repo.signInDemo(Role.CLIENT)
        assertTrue(runCatching { repo.activateSubscription("client", plan.id, "subscription-not-allowed", PaymentChannel.CASH) }.isFailure)
    }
}
