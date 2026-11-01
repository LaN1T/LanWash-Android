package ru.lanwash.demo.data

import java.time.Instant
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.lanwash.demo.domain.*

@Singleton
class LocalLanWashRepository @Inject constructor(
    private val storage: DemoStorage,
    private val settings: SettingsStore,
    private val seed: SeedData,
    private val clock: AppClock = AppClock(),
) : LanWashRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val initialized = CompletableDeferred<Unit>()
    private val state = MutableStateFlow(AppSnapshot())
    private var credentials: List<CredentialRow> = emptyList()

    override val snapshot: Flow<AppSnapshot> = combine(state, settings.settings) { data, preferences ->
        data.copy(currentUserId = preferences.userId, themeMode = preferences.theme)
    }

    init {
        scope.launch {
            try {
                mutex.withLock {
                    val stored = storage.load()
                    val password = seed.builtInPassword
                    // Пустая база — первый запуск. В prod без моек в каталоге она остаётся пустой, и пересоздать её безопасно.
                    if (stored.snapshot.users.isEmpty() && stored.snapshot.washes.isEmpty() && stored.snapshot.washApplications.isEmpty()) {
                        val seeded = SnapshotMaintenance.refresh(withLegacyPlans(seed.create(clock.now()), clock.now()), clock.now())
                        val passwords = password?.let { value -> seeded.users.map { PasswordHasher.create(it.id, value) } }.orEmpty()
                        storage.save(PersistentState(seeded, passwords))
                        credentials = passwords
                        state.value = seeded
                    } else {
                        val fresh = SnapshotMaintenance.refresh(withLegacyPlans(seed.complete(stored.snapshot, clock.now()), clock.now()), clock.now())
                        val repairedCredentials = stored.credentials + if (password == null) emptyList() else fresh.users.filter { user ->
                            user.id in seed.repairedIdentityIds && stored.credentials.none { it.userId == user.id }
                        }.map { PasswordHasher.create(it.id, password) }
                        // В базе хранятся только отзывы клиентов, отзывы-примеры при сравнении не учитываем.
                        if (fresh.copy(reviews = fresh.reviews.filter { it.userId != null }) != stored.snapshot || repairedCredentials != stored.credentials)
                            storage.save(PersistentState(fresh, repairedCredentials))
                        credentials = repairedCredentials
                        state.value = fresh
                    }
                }
                initialized.complete(Unit)
            } catch (error: Exception) {
                state.value = AppSnapshot(ready = true, loadError = "Не удалось открыть локальные данные. Перезапустите приложение.")
                initialized.completeExceptionally(error)
            }
        }
        scope.launch {
            try { initialized.await() } catch (_: Exception) { return@launch }
            while (isActive) {
                delay(15_000)
                try {
                    refreshTime()
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { /* Keep the last committed state and retry maintenance later. */ }
            }
        }
    }

    internal suspend fun refreshTime() = withContext(Dispatchers.Default) {
        initialized.await()
        mutex.withLock {
            val fresh = SnapshotMaintenance.refresh(state.value, clock.now())
            if (fresh != state.value) withContext(NonCancellable) {
                storage.save(PersistentState(fresh, credentials))
                state.value = fresh
            }
        }
    }

    internal suspend fun close() { scope.coroutineContext[Job]?.cancelAndJoin() }

    override suspend fun reviews(washId: String): List<Review> {
        initialized.await()
        return state.value.reviews.filter { it.washId == washId }.sortedByDescending { it.createdAt }
    }

    override suspend fun submitReview(washId: String, rating: Int, text: String): Review = mutate { data, user ->
        requireRole(user, Role.CLIENT)
        val wash = requireWash(data, washId)
        require(rating in 1..5) { "Поставьте оценку от 1 до 5" }
        require(text.trim().length <= 1000) { "Отзыв — до 1000 символов" }
        require(data.visited(user.id, washId)) { "Отзыв можно оставить после визита в эту мойку" }
        val previous = data.reviews.find { it.washId == washId && it.userId == user.id }
        val review = Review(previous?.id ?: newId("review"), washId, user.name, rating, clock.now(), text.trim(), user.id)
        // Рейтинг мойки — среднее по всем отзывам, свой отзыв клиент может только заменить.
        val count = wash.reviewCount + if (previous == null) 1 else 0
        val sum = wash.rating * wash.reviewCount - (previous?.rating ?: 0) + rating
        val rated = wash.copy(reviewCount = count, rating = Math.round(sum / count * 10) / 10.0)
        data.copy(reviews = data.reviews.filterNot { it.id == review.id } + review,
            washes = data.washes.map { if (it.id == washId) rated else it }) to review
    }

    override suspend fun signInDemo(role: Role) {
        initialized.await()
        val id = mutex.withLock {
            val user = state.value.users.first { it.role == role }
            checkEmployeeActive(state.value, user)
            user.id
        }
        settings.setUser(id)
    }

    override suspend fun signIn(phone: String, password: String): List<User> {
        initialized.await()
        val (byPhone, matches) = withContext(Dispatchers.Default) {
            mutex.withLock {
                val normalized = normalizePhone(phone)
                val byPhone = state.value.users.filter { it.phone == normalized }
                val matches = byPhone.filter { user ->
                    credentials.find { it.userId == user.id }?.let { PasswordHasher.matches(password, it) } == true
                }
                byPhone to matches
            }
        }
        require(matches.isNotEmpty()) { "Неверный телефон или пароль" }
        if (byPhone.size > 1) return byPhone
        val single = matches.single()
        mutex.withLock { checkEmployeeActive(state.value, single) }
        settings.setUser(single.id)
        return matches
    }

    override suspend fun signInAs(userId: String) {
        initialized.await()
        mutex.withLock {
            val user = state.value.users.find { it.id == userId } ?: error("Неверный телефон или пароль")
            checkEmployeeActive(state.value, user)
        }
        settings.setUser(userId)
    }

    override suspend fun register(name: String, phone: String, password: String) {
        require(name.trim().length in 2..60) { "Введите имя от 2 до 60 символов" }
        require(isValidPhone(phone)) { "Введите российский номер телефона" }
        require(isValidPassword(password)) { "Используйте от 8 символов, буквы разного регистра и цифры" }
        val user = transaction { data, _, secrets ->
            val normalizedPhone = normalizePhone(phone)
            require(data.users.none { it.phone == normalizedPhone && it.role == Role.CLIENT }) { "Этот телефон уже зарегистрирован" }
            val created = User(newId("user"), name.trim(), normalizedPhone, Role.CLIENT)
            Triple(data.copy(users = data.users + created), secrets + PasswordHasher.create(created.id, password), created)
        }
        settings.setUser(user.id)
    }

    override suspend fun signOut() = settings.setUser(null)
    override suspend fun setTheme(mode: ThemeMode) = settings.setTheme(mode)

    override suspend fun updateProfile(name: String, phone: String) = mutate { data, user ->
        require(name.trim().length in 2..60) { "Введите имя от 2 до 60 символов" }
        require(isValidPhone(phone)) { "Введите российский номер телефона" }
        val normalized = normalizePhone(phone)
        // Смена имени повторно присылает тот же номер: у клиента и владельца на одном телефоне это не конфликт.
        require(normalized == user.phone || data.users.none { it.id != user.id && it.phone == normalized }) { "Этот телефон уже зарегистрирован" }
        data.copy(users = data.users.map { if (it.id == user.id) it.copy(name = name.trim(), phone = normalized) else it },
            employees = data.employees.map { if (it.userId == user.id) it.copy(name = name.trim(), phone = normalized) else it }) to Unit
    }

    override suspend fun changePassword(currentPassword: String, newPassword: String) {
        transaction { data, user, secrets ->
            val actor = requireUser(data, user)
            val secret = secrets.find { it.userId == actor.id }
            require(secret != null && PasswordHasher.matches(currentPassword, secret)) { "Текущий пароль неверен" }
            require(isValidPassword(newPassword)) { "Используйте от 8 символов, буквы разного регистра и цифры" }
            // Выданный пароль больше не нужен: владелец его не видит, как и временный пароль из заявки.
            val updated = data.copy(employees = data.employees.map { if (it.userId == actor.id) it.copy(temporaryPassword = "") else it },
                washApplications = if (actor.role != Role.OWNER) data.washApplications else data.washApplications.map { application ->
                    val ownerId = actor.ownerId ?: actor.id
                    if (application.existingOwnerId == ownerId || data.washes.any { it.id == application.washId && it.ownerId == ownerId })
                        application.copy(temporaryPassword = "") else application })
            Triple(updated, secrets.filterNot { it.userId == actor.id } + PasswordHasher.create(actor.id, newPassword), Unit)
        }
    }

    override suspend fun createAppointment(washId: String, carId: String, serviceIds: List<String>, startAt: Long, bonusSpend: Int): Appointment = mutate { data, user ->
        requireRole(user, Role.CLIENT)
        val wash = requireWash(data, washId)
        require(wash.published && wash.open) { "Мойка сейчас недоступна для записи" }
        val car = data.cars.find { it.id == carId && it.userId == user.id }
        require(car != null) { "Выберите свой автомобиль" }
        val selected = data.services.filter { it.id in serviceIds && it.washId == washId && it.enabled }
        require(selected.size == serviceIds.distinct().size && selected.count { !it.extra } == 1) { "Выберите одну основную услугу" }
        val duration = selected.sumOf { it.durationMinutes }
        val zone = WashTime.zone
        val day = Instant.ofEpochMilli(startAt).atZone(zone).toLocalDate()
        val now = clock.now()
        require(startAt in BookingAvailability.availableSlots(data, washId, day, serviceIds, now, zone)) { "Это время уже занято или недоступно" }
        require(data.appointments.none { appointment ->
            appointment.userId == user.id && appointment.status == AppointmentStatus.EXPECTED &&
                startAt < appointment.startAt + appointment.durationMinutes * 60_000L && appointment.startAt < startAt + duration * 60_000L
        }) { "У вас уже есть запись на это время" }
        val total = selected.sumOf { it.price }
        val balance = spendableBalance(data, user.id, wash.ownerId, now)
        require(bonusSpend in 0..BonusEngine.maxSpend(total, balance, data.rulesFor(wash.ownerId))) { "Превышен лимит списания или бонусы уже зарезервированы" }
        val booking = Appointment(newId("booking"), user.id, washId, carId, selected.map { it.id }, startAt,
            duration, total, bonusSpend = bonusSpend, post = BookingAvailability.availablePost(data, wash, startAt, duration)!!,
            serviceQuotes = selected.map { BookedService(it.id, it.name, it.price) },
            carTitle = car.title, carPlate = car.plate, carRegion = car.region,
            loyaltyRulesQuote = data.rulesFor(wash.ownerId))
        data.copy(appointments = data.appointments + booking) to booking
    }

    override suspend fun cancelAppointment(id: String) = mutate { data, user ->
        val booking = data.appointments.find { it.id == id } ?: error("Запись не найдена")
        require(booking.userId == user.id || mayManageWash(data, user, booking.washId)) { "Нет доступа к этой записи" }
        require(booking.status != AppointmentStatus.COMPLETED) { "Завершённую мойку нельзя отменить" }
        if (booking.status == AppointmentStatus.CANCELLED) return@mutate data to Unit
        val reason = if (booking.userId == user.id) CancelReason.CLIENT else CancelReason.WASH
        data.copy(appointments = data.appointments.map { if (it.id == id) it.copy(status = AppointmentStatus.CANCELLED, cancelReason = reason) else it }) to Unit
    }

    override suspend fun completeAppointment(id: String, expectedMoneyPaid: Int?, paymentChannel: PaymentChannel,
        expectedQuote: AppointmentPaymentQuote?): Appointment = mutate { data, user ->
        val booking = data.appointments.find { it.id == id } ?: error("Запись не найдена")
        requireCashier(data, user, booking.washId)
        if (booking.status == AppointmentStatus.COMPLETED) return@mutate data to booking
        require(booking.status == AppointmentStatus.EXPECTED) { "Отменённую запись нельзя завершить" }
        val wash = requireWash(data, booking.washId)
        val now = clock.now()
        // Клиент мог перепутать день и приехать раньше: запись на сегодня или на будущий день проводится как визит сейчас.
        require(AppointmentSelection.isPayableNow(booking, now)) { "Подтвердить можно запись на сегодня или на будущие дни" }
        val quote = data.paymentQuote(booking, now)
        require(expectedMoneyPaid == null || expectedMoneyPaid == quote.moneyPaid) { "Сумма оплаты изменилась. Откройте подтверждение заново" }
        require(expectedQuote == null || expectedQuote == quote) { "Условия оплаты изменились. Откройте подтверждение заново" }
        require(expectedMoneyPaid != null || expectedQuote != null || quote.bonusSpend == booking.bonusSpend) {
            "Бонусы истекли. Проверьте актуальную сумму оплаты перед подтверждением"
        }
        if (booking.subscriptionId != null) {
            val subscription = data.subscriptions.find { it.id == booking.subscriptionId }
            require(subscription != null && subscription.userId == booking.userId && subscription.ownerId == wash.ownerId &&
                subscription.remainingVisits > 0 && subscription.expiresAt > now) { "Абонемент недоступен. Клиент может выбрать оплату на мойке" }
            val complete = booking.copy(status = AppointmentStatus.COMPLETED, completedAt = now, bonusSpend = 0, cashback = 0,
                arrivedAt = booking.arrivedAt ?: now)
            val operation = WalletOperation("payment:${booking.id}", booking.userId, wash.ownerId, OperationType.PAYMENT,
                0, now, "Мойка по абонементу · ${wash.name}", booking.id, wash.id, user.id, PaymentChannel.SUBSCRIPTION)
            return@mutate data.copy(
                appointments = data.appointments.map { if (it.id == id) complete else it },
                subscriptions = data.subscriptions.map { if (it.id == subscription.id) it.copy(remainingVisits = it.remainingVisits - 1) else it },
                operations = data.operations + operation,
            ) to complete
        }
        require(paymentChannel in setOf(PaymentChannel.CASHIER, PaymentChannel.CASH, PaymentChannel.CASHIER_CARD)) { "Выберите канал оплаты на кассе" }
        val quotedRules = booking.loyaltyRulesQuote ?: data.rulesFor(wash.ownerId)
        val settled = BonusEngine.settle(data, booking.userId, wash.ownerId, wash.id, booking.id,
            booking.total, quote.bonusSpend, now, "Мойка · ${wash.name}", rulesOverride = quotedRules,
            actorUserId = user.id, paymentChannel = paymentChannel)
        val complete = booking.copy(status = AppointmentStatus.COMPLETED, completedAt = now,
            bonusSpend = quote.bonusSpend, cashback = quote.cashback, arrivedAt = booking.arrivedAt ?: now)
        settled.copy(appointments = settled.appointments.map { if (it.id == id) complete else it }) to complete
    }

    override suspend fun setArrived(appointmentId: String, arrived: Boolean): Appointment = mutate { data, user ->
        val booking = data.appointments.find { it.id == appointmentId } ?: error("Запись не найдена")
        requireCashier(data, user, booking.washId)
        require(booking.status == AppointmentStatus.EXPECTED) { "Отметить заезд можно только у ожидающей записи" }
        require(AppointmentSelection.isPayableNow(booking, clock.now())) { "Отметить заезд можно у записи на сегодня или на будущие дни" }
        if (arrived && booking.arrivedAt != null) return@mutate data to booking
        val updated = booking.copy(arrivedAt = if (arrived) clock.now() else null)
        data.copy(appointments = data.appointments.map { if (it.id == appointmentId) updated else it }) to updated
    }

    override suspend fun loadClient(userId: String): User = mutate { data, user ->
        requireRole(user, Role.EMPLOYEE)
        require(mayManageWash(data, user, user.washId.orEmpty())) { "Подтверждать оплату и чеки может только сотрудник этой мойки" }
        val client = data.users.find { it.id == userId && it.role == Role.CLIENT }
            ?: error("Клиент не найден. Попросите показать личный QR из приложения LanWash")
        data to client
    }

    override suspend fun completeWalkIn(clientId: String, serviceIds: List<String>, bonusSpend: Int, paymentChannel: PaymentChannel,
        subscriptionId: String?): Appointment = mutate { data, user ->
        val washId = user.washId.orEmpty()
        requireCashier(data, user, washId)
        val wash = requireWash(data, washId)
        val client = data.users.find { it.id == clientId && it.role == Role.CLIENT }
            ?: error("Клиент не найден. Попросите показать личный QR из приложения LanWash")
        val selected = data.services.filter { it.id in serviceIds && it.washId == washId && it.enabled }
        require(selected.size == serviceIds.distinct().size && selected.count { !it.extra } == 1) { "Выберите одну основную услугу" }
        val now = clock.now()
        val total = selected.sumOf { it.price }
        val rules = data.rulesFor(wash.ownerId)
        val visit = Appointment(newId("visit"), client.id, washId, "", selected.map { it.id }, now, selected.sumOf { it.durationMinutes }, total,
            status = AppointmentStatus.COMPLETED, post = 0, completedAt = now, serviceQuotes = selected.map { BookedService(it.id, it.name, it.price) },
            loyaltyRulesQuote = rules, arrivedAt = now, walkIn = true)
        if (subscriptionId != null) {
            val subscription = data.subscriptions.find { it.id == subscriptionId && it.userId == client.id && it.ownerId == wash.ownerId }
            require(subscription != null && subscription.expiresAt > now) { "Абонемент не подходит для этой мойки или истёк" }
            val reservations = data.appointments.count { it.subscriptionId == subscriptionId && it.isReservationActive(now) }
            require(subscription.remainingVisits > reservations) { "Все оставшиеся мойки абонемента уже зарезервированы" }
            require(selected.size == 1 && total <= subscription.maxVisitTotal) {
                "Абонемент покрывает одну основную услугу до ${subscription.maxVisitTotal} ₽ без дополнительных"
            }
            val paid = visit.copy(subscriptionId = subscription.id)
            val operation = WalletOperation("payment:${visit.id}", client.id, wash.ownerId, OperationType.PAYMENT, 0, now,
                "Мойка по абонементу · ${wash.name}", visit.id, washId, user.id, PaymentChannel.SUBSCRIPTION)
            return@mutate data.copy(appointments = data.appointments + paid, operations = data.operations + operation,
                subscriptions = data.subscriptions.map { if (it.id == subscription.id) it.copy(remainingVisits = it.remainingVisits - 1) else it }) to paid
        }
        require(paymentChannel in setOf(PaymentChannel.CASHIER, PaymentChannel.CASH, PaymentChannel.CASHIER_CARD)) { "Выберите канал оплаты на кассе" }
        val balance = spendableBalance(data, client.id, wash.ownerId, now)
        require(bonusSpend in 0..BonusEngine.maxSpend(total, balance, rules)) { "Превышен лимит списания или бонусы уже зарезервированы" }
        val settled = BonusEngine.settle(data, client.id, wash.ownerId, washId, visit.id, total, bonusSpend, now,
            "Визит без записи · ${wash.name}", actorUserId = user.id, paymentChannel = paymentChannel)
        val paid = visit.copy(bonusSpend = bonusSpend, cashback = BonusEngine.cashback(total, bonusSpend, rules))
        settled.copy(appointments = settled.appointments + paid) to paid
    }

    override suspend fun addCar(brand: String, model: String, plate: String, region: String): Car = mutate { data, user ->
        requireRole(user, Role.CLIENT)
        require(brand.trim().length in 2..50 && model.trim().length in 2..50 &&
            brand.none { it.isISOControl() } && model.none { it.isISOControl() }) { "Введите марку и модель от 2 до 50 символов" }
        val normalizedPlate = normalizePlate(plate)
        require(isValidPlate(normalizedPlate) && isValidRegion(region)) { "Введите номер в формате А000АА и действующий код региона РФ" }
        require(data.cars.none { it.userId == user.id && it.plate == normalizedPlate && it.region == region }) { "Этот автомобиль уже добавлен" }
        val car = Car(newId("car"), user.id, brand.trim(), model.trim(), normalizedPlate, region, data.cars.none { it.userId == user.id })
        data.copy(cars = data.cars + car) to car
    }

    override suspend fun setDefaultCar(id: String) = mutate { data, user ->
        requireRole(user, Role.CLIENT)
        require(data.cars.any { it.id == id && it.userId == user.id }) { "Автомобиль не найден" }
        data.copy(cars = data.cars.map { if (it.userId == user.id) it.copy(isDefault = it.id == id) else it }) to Unit
    }

    override suspend fun deleteCar(id: String) = mutate { data, user ->
        requireRole(user, Role.CLIENT)
        require(data.cars.any { it.id == id && it.userId == user.id }) { "Автомобиль не найден" }
        require(data.appointments.none { it.carId == id && it.status == AppointmentStatus.EXPECTED }) { "Сначала отмените активные записи этого автомобиля" }
        val remaining = data.cars.filterNot { it.id == id }
        val defaultId = remaining.find { it.userId == user.id && it.isDefault }?.id ?: remaining.find { it.userId == user.id }?.id
        data.copy(cars = remaining.map { if (it.userId == user.id) it.copy(isDefault = it.id == defaultId) else it }) to Unit
    }

    override val submittedApplicationIds: Flow<Set<String>> = settings.submittedApplicationIds

    override val favoriteWashIds: Flow<Set<String>> = settings.favoriteWashIds

    override suspend fun toggleFavorite(washId: String) = settings.toggleFavorite(washId)

    override suspend fun submitWashApplication(contactName: String, phone: String, washName: String, address: String, posts: Int,
        services: List<WashApplicationService>, logoPath: String?, photoPaths: List<String>, description: String, coverPath: String?): WashApplication {
        require(washName.trim().length in 2..80) { "Название должно содержать от 2 до 80 символов" }
        require(address.trim().length in 5..160) { "Адрес должен содержать от 5 до 160 символов" }
        require(posts in 1..20) { "Укажите от 1 до 20 постов" }
        require(services.isNotEmpty()) { "Добавьте хотя бы одну услугу" }
        require(description.trim().length <= 500) { "Описание должно содержать до 500 символов" }
        services.forEach { service ->
            require(service.name.trim().length in 2..60) { "Название услуги должно содержать от 2 до 60 символов" }
            require(service.price in 1..100_000) { "Стоимость должна быть от 1 до 100 000 ₽" }
            require(service.durationMinutes == 0 || service.durationMinutes in 5..480) { "Длительность должна быть от 5 до 480 минут" }
        }
        val application = transaction { data, actor, secrets ->
            val owner = data.users.find { user -> user.id == actor && user.role == Role.OWNER }
            if (owner == null) {
                require(contactName.trim().length in 2..60) { "Введите имя от 2 до 60 символов" }
                require(isValidPhone(phone)) { "Введите российский номер телефона" }
            }
            val created = WashApplication(newId("wash-application"),
                contactName = owner?.name ?: contactName.trim(), phone = owner?.phone ?: normalizePhone(phone),
                washName = washName.trim(), address = address.trim(), posts = posts,
                services = services.map { WashApplicationService(it.name.trim(), it.price, it.description.trim(), it.extra, it.durationMinutes) },
                logoPath = logoPath, photoPaths = photoPaths, createdAt = clock.now(), description = description.trim(), coverPath = coverPath,
                existingOwnerId = owner?.let { it.ownerId ?: it.id })
            Triple(data.copy(washApplications = data.washApplications + created), secrets, created)
        }
        settings.addSubmittedApplication(application.id)
        return application
    }

    override suspend fun decideWashApplication(id: String, approve: Boolean, reason: String, latitude: Double?, longitude: Double?) {
        transaction { data, actor, secrets ->
            val admin = requireUser(data, actor)
            requireRole(admin, Role.ADMIN)
            val application = data.washApplications.find { it.id == id } ?: error("Заявка не найдена")
            require(application.status == ApplicationStatus.PENDING) { "Заявка уже рассмотрена" }
            if (!approve) {
                require(reason.trim().isNotEmpty()) { "Укажите причину отклонения" }
                return@transaction Triple(data.copy(washApplications = data.washApplications.map {
                    if (it.id == id) it.copy(status = ApplicationStatus.REJECTED, rejectionReason = reason.trim()) else it }), secrets, Unit)
            }
            require(latitude != null && longitude != null) { "Поставьте точку мойки на карте" }
            val existingOwnerId = application.existingOwnerId
            if (existingOwnerId == null) {
                require(data.users.none { it.phone == application.phone && it.role == Role.OWNER }) { "Владелец с этим телефоном уже зарегистрирован" }
            }
            val newOwnerId = newId("owner")
            val ownerAccount = if (existingOwnerId == null)
                User(newOwnerId, application.contactName, application.phone, Role.OWNER, ownerId = newOwnerId) else null
            val washId = newId("wash")
            val wash = Wash(washId, existingOwnerId ?: newOwnerId, application.washName, application.address, latitude, longitude,
                application.posts, application.posts, 0.0, 0, 0.0, published = true, logoPath = application.logoPath,
                description = application.description, coverPath = application.coverPath)
            val services = application.services.mapIndexed { index, service ->
                Service("$washId-s$index", washId, service.name, service.description, service.price,
                    if (service.durationMinutes > 0) service.durationMinutes else if (service.extra) 15 else 40, extra = service.extra)
            }
            val temporaryPassword = if (existingOwnerId == null) generateTemporaryPassword() else ""
            val decided = application.copy(status = ApplicationStatus.APPROVED, latitude = latitude, longitude = longitude, washId = washId,
                temporaryPassword = temporaryPassword)
            Triple(data.copy(
                users = data.users + listOfNotNull(ownerAccount),
                washes = data.washes + wash,
                services = data.services + services,
                washApplications = data.washApplications.map { if (it.id == id) decided else it },
            ), secrets + listOfNotNull(ownerAccount?.let { PasswordHasher.create(it.id, temporaryPassword) }), Unit)
        }
    }

    override suspend fun updateWashApplication(id: String, contactName: String, washName: String, address: String, posts: Int, description: String) = mutate { data, user ->
        requireRole(user, Role.ADMIN)
        val application = data.washApplications.find { it.id == id }
        require(application != null && application.status == ApplicationStatus.PENDING) { "Заявка не найдена или уже рассмотрена" }
        require(contactName.trim().length in 2..60) { "Введите имя от 2 до 60 символов" }
        require(washName.trim().length in 2..80) { "Название должно содержать от 2 до 80 символов" }
        require(address.trim().length in 5..160) { "Адрес должен содержать от 5 до 160 символов" }
        require(posts in 1..20) { "Укажите от 1 до 20 постов" }
        require(description.trim().length <= 500) { "Описание должно содержать до 500 символов" }
        data.copy(washApplications = data.washApplications.map { if (it.id == id) it.copy(contactName = contactName.trim(),
            washName = washName.trim(), address = address.trim(), posts = posts, description = description.trim()) else it }) to Unit
    }

    override suspend fun adminUpdateWash(id: String, name: String, address: String, latitude: Double, longitude: Double, posts: Int,
        hours: String, description: String) = mutate { data, user ->
        requireRole(user, Role.ADMIN)
        val wash = requireWash(data, id)
        require(name.trim().length in 2..80) { "Название должно содержать от 2 до 80 символов" }
        require(address.trim().length in 5..160) { "Адрес должен содержать от 5 до 160 символов" }
        require(posts in 1..20) { "Укажите от 1 до 20 постов" }
        require(isValidWashHours(hours.trim())) { "Введите время работы в формате ЧЧ:ММ–ЧЧ:ММ или «Круглосуточно»" }
        require(description.trim().length <= 500) { "Описание должно содержать до 500 символов" }
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Поставьте точку мойки на карте" }
        require(posts >= wash.posts || data.appointments.none { it.washId == id && it.status == AppointmentStatus.EXPECTED && it.post > posts }) {
            "На убираемые посты есть записи. Сначала перенесите или отмените их"
        }
        data.copy(washes = data.washes.map { if (it.id == id) it.copy(name = name.trim(), address = address.trim(), latitude = latitude,
            longitude = longitude, posts = posts, hours = hours.trim(), description = description.trim()) else it }) to Unit
    }

    override suspend fun addService(washId: String, name: String, description: String, price: Int, durationMinutes: Int, extra: Boolean): Service = mutate { data, user ->
        requireRole(user, Role.OWNER)
        requireWash(data, washId)
        require(mayManageWash(data, user, washId)) { "Нет доступа к этой мойке" }
        require(name.trim().length in 2..60) { "Название услуги должно содержать от 2 до 60 символов" }
        require(description.trim().length <= 200) { "Описание должно содержать до 200 символов" }
        require(price in 1..100_000) { "Стоимость должна быть от 1 до 100 000 ₽" }
        require(durationMinutes in 5..480) { "Длительность должна быть от 5 до 480 минут" }
        val service = Service("$washId-s${UUID.randomUUID()}", washId, name.trim(), description.trim(), price, durationMinutes, extra = extra)
        data.copy(services = data.services + service) to service
    }

    override suspend fun activateNetwork(name: String): WashNetwork = mutate { data, user ->
        requireRole(user, Role.OWNER)
        val ownerId = user.ownerId ?: user.id
        require(name.trim().length in 2..60) { "Введите название сети от 2 до 60 символов" }
        require(data.networks.none { it.ownerId == ownerId && it.active }) { "Сеть уже активна" }
        val washCount = data.washes.count { it.ownerId == ownerId && it.published }
        require(washCount >= 2) { "Для сети нужны хотя бы две мойки" }
        val network = WashNetwork(newId("network"), ownerId, name.trim(), 0, washCount, clock.now())
        data.copy(networks = data.networks + network) to network
    }

    override suspend fun updateWashProfile(washId: String, description: String, hours: String, coverPath: String?, logoPath: String?) = mutate { data, user ->
        requireRole(user, Role.OWNER)
        val wash = requireWash(data, washId)
        require(mayManageWash(data, user, washId)) { "Нет доступа к этой мойке" }
        require(description.trim().length <= 500) { "Описание должно содержать до 500 символов" }
        require(isValidWashHours(hours.trim())) { "Введите время работы в формате ЧЧ:ММ–ЧЧ:ММ или «Круглосуточно»" }
        data.copy(washes = data.washes.map { if (it.id == washId)
            it.copy(description = description.trim(), hours = hours.trim(),
                coverPath = coverPath ?: it.coverPath, logoPath = logoPath ?: it.logoPath) else it }) to Unit
    }

    override suspend fun removeWashCover(washId: String) = mutate { data, user ->
        requireRole(user, Role.OWNER)
        requireWash(data, washId)
        require(mayManageWash(data, user, washId)) { "Нет доступа к этой мойке" }
        data.copy(washes = data.washes.map { if (it.id == washId) it.copy(coverPath = null) else it }) to Unit
    }

    override suspend fun updateServiceInfo(id: String, name: String, description: String, price: Int, durationMinutes: Int, extra: Boolean, enabled: Boolean) = mutate { data, user ->
        requireRole(user, Role.OWNER)
        val service = data.services.find { it.id == id } ?: error("Услуга не найдена")
        require(mayManageWash(data, user, service.washId)) { "Нет доступа к этой мойке" }
        require(name.trim().length in 2..60) { "Название услуги должно содержать от 2 до 60 символов" }
        require(description.trim().length <= 200) { "Описание должно содержать до 200 символов" }
        require(price in 1..100_000) { "Стоимость должна быть от 1 до 100 000 ₽" }
        require(durationMinutes in 5..480) { "Длительность должна быть от 5 до 480 минут" }
        data.copy(services = data.services.map { if (it.id == id)
            it.copy(name = name.trim(), description = description.trim(), price = price, durationMinutes = durationMinutes,
                extra = extra, enabled = enabled) else it }) to Unit
    }

    override suspend fun updateLoyaltyRules(cashbackPercent: Int, maxSpendPercent: Int, validityDays: Int) = mutate { data, user ->
        requireRole(user, Role.OWNER)
        val ownerId = user.ownerId ?: user.id
        val rules = LoyaltyRules(ownerId, cashbackPercent, maxSpendPercent, validityDays)
        BonusEngine.validateRules(rules)
        data.copy(rules = data.rules.filterNot { it.ownerId == ownerId } + rules) to Unit
    }

    override suspend fun saveSubscriptionPlan(id: String?, title: String, visits: Int, price: Int, validityDays: Int, maxVisitTotal: Int,
        active: Boolean): SubscriptionPlan = mutate { data, user ->
        requireRole(user, Role.OWNER)
        val ownerId = user.ownerId ?: user.id
        SubscriptionPlan.validate(title, visits, price, validityDays, maxVisitTotal)
        val existing = id?.let { planId -> data.subscriptionPlans.find { it.id == planId && it.ownerId == ownerId } ?: error("Абонемент не найден") }
        if (existing == null) require(data.subscriptionPlans.count { it.ownerId == ownerId && it.active } < SubscriptionPlan.MAX_ACTIVE) {
            "В сети может быть до 10 действующих абонементов"
        }
        val plan = SubscriptionPlan(existing?.id ?: newId("plan"), ownerId, title.trim(), visits, price, validityDays, maxVisitTotal, active,
            existing?.createdAt ?: clock.now())
        data.copy(subscriptionPlans = data.subscriptionPlans.filterNot { it.id == plan.id } + plan) to plan
    }

    override suspend fun addEmployee(washId: String, name: String, position: String, phone: String): Employee = transaction { data, actor, secrets ->
        val owner = requireUser(data, actor)
        requireRole(owner, Role.OWNER)
        require(mayManageWash(data, owner, washId)) { "Нет доступа к этой мойке" }
        require(name.trim().length in 2..60 && position.trim().isNotEmpty()) { "Введите имя и должность" }
        val employeePhone = if (phone.isNotBlank()) normalizePhone(phone) else {
            var generated = ""
            repeat(10) {
                val candidate = "+7900${(1000000..9999999).random()}"
                if (data.users.none { it.phone == candidate }) { generated = candidate; return@repeat }
            }
            generated
        }
        require(isValidPhone(employeePhone) && data.users.none { it.phone == employeePhone }) { "Телефон неверен или уже используется" }
        // Пароль придумывает приложение, как владельцу при одобрении заявки; владелец видит его, пока сотрудник не сменит пароль.
        val temporaryPassword = generateTemporaryPassword()
        val id = newId("employee")
        val employee = Employee(id, owner.ownerId ?: owner.id, washId, name.trim(), position.trim(), phone = employeePhone,
            temporaryPassword = temporaryPassword)
        val employeeUser = User(id, name.trim(), employeePhone, Role.EMPLOYEE, employee.ownerId, washId)
        Triple(data.copy(employees = data.employees + employee, users = data.users + employeeUser),
            secrets + PasswordHasher.create(id, temporaryPassword), employee)
    }

    override suspend fun setEmployeeActive(id: String, active: Boolean) = mutate { data, user ->
        requireRole(user, Role.OWNER)
        val employee = data.employees.find { it.id == id } ?: error("Сотрудник не найден")
        require(employee.ownerId == (user.ownerId ?: user.id)) { "Нет доступа к этому сотруднику" }
        data.copy(employees = data.employees.map { if (it.id == id) it.copy(active = active) else it }) to Unit
    }

    override suspend fun setWashPublished(id: String, published: Boolean) = mutate { data, user ->
        requireRole(user, Role.ADMIN)
        requireWash(data, id)
        data.copy(washes = data.washes.map { if (it.id == id) it.copy(published = published) else it }) to Unit
    }

    override suspend fun resolveComplaint(id: String) = mutate { data, user ->
        requireRole(user, Role.ADMIN)
        require(data.complaints.any { it.id == id }) { "Жалоба не найдена" }
        data.copy(complaints = data.complaints.map { if (it.id == id) it.copy(resolved = true) else it }) to Unit
    }

    override suspend fun decideReceipt(id: String, approve: Boolean) = mutate { data, user ->
        val claim = data.receiptClaims.find { it.id == id } ?: error("Заявка по чеку не найдена")
        requireCashier(data, user, claim.washId)
        if (claim.approved != null) return@mutate data to Unit
        val wash = requireWash(data, claim.washId)
        val now = clock.now()
        val settled = if (approve) BonusEngine.settle(data, claim.userId, wash.ownerId, wash.id,
            "receipt:${claim.id}", claim.amount, 0, now, "Оплата по чеку · ${wash.name}",
            actorUserId = user.id, paymentChannel = PaymentChannel.RECEIPT) else data
        val earned = settled.operations.find { it.id == "cashback:receipt:${claim.id}" }?.amount ?: 0
        settled.copy(receiptClaims = settled.receiptClaims.map { if (it.id == id)
            it.copy(approved = approve, approvedAt = if (approve) now else null, cashback = earned) else it }) to Unit
    }

    override suspend fun submitReceipt(washId: String, amount: Int, photoPath: String?): ReceiptClaim = mutate { data, user ->
        requireRole(user, Role.CLIENT)
        val wash = requireWash(data, washId)
        require(wash.published && amount in 1..100_000) { "Выберите мойку и укажите сумму до 100 000 ₽" }
        require(photoPath == null || File(photoPath).isFile) { "Фотография недоступна. Выберите её ещё раз" }
        val claim = ReceiptClaim(newId("receipt"), user.id, washId, amount, clock.now(), photoPath = photoPath)
        data.copy(receiptClaims = data.receiptClaims + claim) to claim
    }

    override suspend fun activateSubscription(clientId: String, planId: String, requestId: String, paymentChannel: PaymentChannel): Subscription = mutate { data, user ->
        requireRole(user, Role.EMPLOYEE)
        val wash = requireWash(data, user.washId.orEmpty())
        requireCashier(data, user, wash.id)
        val plan = data.subscriptionPlans.find { it.id == planId && it.ownerId == wash.ownerId && it.active } ?: error("Абонемент в этой сети пока не продаётся")
        require(data.users.any { it.id == clientId && it.role == Role.CLIENT }) { "Клиент не найден" }
        data.subscriptions.find { it.id == requestId }?.let { existing ->
            require(existing.userId == clientId && existing.planId == planId) { "Идентификатор продажи уже использован" }
            return@mutate data to existing
        }
        val now = clock.now()
        val subscription = Subscription(requestId, clientId, plan.ownerId, plan.title, plan.visits,
            now + plan.validityDays * BonusEngine.DAY_MILLIS, plan.id, plan.visits, plan.maxVisitTotal)
        val operation = WalletOperation("payment:$requestId", clientId, plan.ownerId, OperationType.PAYMENT, plan.price,
            now, "Покупка абонемента · ${plan.title}", requestId, wash.id, user.id, paymentChannel)
        data.copy(subscriptions = data.subscriptions + subscription, operations = data.operations + operation) to subscription
    }

    override suspend fun purchaseSubscription(planId: String): Subscription = mutate { data, user ->
        requireRole(user, Role.CLIENT)
        val plan = data.subscriptionPlans.find { it.id == planId && it.active } ?: error("Абонемент в этой сети пока не продаётся")
        require(data.washes.any { it.ownerId == plan.ownerId && it.published }) { "Сеть моек не найдена" }
        val subscription = Subscription(newId("subscription"), user.id, plan.ownerId, plan.title, plan.visits,
            clock.now() + plan.validityDays * BonusEngine.DAY_MILLIS, plan.id, plan.visits, plan.maxVisitTotal)
        data.copy(subscriptions = data.subscriptions + subscription) to subscription
    }

    override suspend fun useSubscription(appointmentId: String, subscriptionId: String): Appointment = mutate { data, user ->
        requireRole(user, Role.CLIENT)
        val booking = data.appointments.find { it.id == appointmentId && it.userId == user.id } ?: error("Запись не найдена")
        require(booking.status == AppointmentStatus.EXPECTED) { "Изменить оплату можно только у ожидающей записи" }
        if (subscriptionId.isBlank()) {
            val updated = booking.copy(subscriptionId = null, bonusSpend = 0)
            return@mutate data.copy(appointments = data.appointments.map { if (it.id == appointmentId) updated else it }) to updated
        }
        val wash = requireWash(data, booking.washId)
        val subscription = data.subscriptions.find { it.id == subscriptionId && it.userId == user.id && it.ownerId == wash.ownerId }
        require(subscription != null && subscription.expiresAt > clock.now() && booking.startAt < subscription.expiresAt) { "Абонемент не подходит для этой мойки или истёк" }
        require(booking.serviceIds.size == 1 && booking.total <= subscription.maxVisitTotal && data.services.any { it.id == booking.serviceIds.single() && !it.extra }) {
            "Абонемент покрывает одну основную услугу до ${subscription.maxVisitTotal} ₽ без дополнительных"
        }
        val reservations = data.appointments.count { it.subscriptionId == subscriptionId && it.isReservationActive(clock.now()) && it.id != appointmentId }
        require(subscription.remainingVisits > reservations) { "Все оставшиеся мойки уже зарезервированы" }
        val updated = booking.copy(subscriptionId = subscriptionId, bonusSpend = 0)
        data.copy(appointments = data.appointments.map { if (it.id == appointmentId) updated else it }) to updated
    }

    override suspend fun exportOperationsCsv(): String = withContext(Dispatchers.Default) {
        initialized.await()
        val userId = settings.settings.first().userId
        mutex.withLock {
            val data = state.value
            val user = requireUser(data, userId)
            requireRole(user, Role.OWNER)
            val rows = data.operations.filter { it.ownerId == (user.ownerId ?: user.id) }.sortedByDescending { it.createdAt }
            buildString {
                append("id;дата;тип;сумма_руб;клиент;мойка;описание;исполнитель_id;канал\n")
                rows.forEach { entry ->
                    val customer = data.users.find { it.id == entry.userId }?.name.orEmpty()
                    val wash = data.washes.find { it.id == entry.washId }?.name.orEmpty()
                    append(listOf(entry.id, Instant.ofEpochMilli(entry.createdAt).toString(), entry.type.title,
                        entry.amount.toString(), customer, wash, entry.description, entry.actorUserId.orEmpty(), entry.paymentChannel.name).joinToString(";") { csv(it) })
                    append('\n')
                }
            }
        }
    }

    private suspend fun <T> mutate(action: (AppSnapshot, User) -> Pair<AppSnapshot, T>): T = transaction { data, actor, secrets ->
        val (updated, result) = action(data, requireUser(data, actor))
        Triple(updated, secrets, result)
    }

    private suspend fun <T> transaction(action: (AppSnapshot, String?, List<CredentialRow>) -> Triple<AppSnapshot, List<CredentialRow>, T>): T = withContext(Dispatchers.IO) {
        initialized.await()
        mutex.withLock {
            val fresh = SnapshotMaintenance.refresh(state.value, clock.now())
            val actor = settings.settings.first().userId
            val (changed, updatedCredentials, result) = action(fresh, actor, credentials)
            val updated = SnapshotMaintenance.refresh(changed, clock.now())
            currentCoroutineContext().ensureActive()
            // Room may commit before returning to a cancelled caller. Publish that exact
            // committed aggregate even if the screen's ViewModel was destroyed meanwhile.
            withContext(NonCancellable) {
                storage.save(PersistentState(updated, updatedCredentials))
                credentials = updatedCredentials
                state.value = updated
            }
            result
        }
    }

    private fun requireUser(data: AppSnapshot, id: String?): User {
        val user = data.users.find { it.id == id } ?: error("Войдите в аккаунт")
        checkEmployeeActive(data, user)
        return user
    }

    private fun checkEmployeeActive(data: AppSnapshot, user: User) {
        require(user.role != Role.EMPLOYEE || data.employees.any { it.userId == user.id && it.active }) { "Доступ сотрудника отключён" }
    }

    private fun requireRole(user: User, role: Role) = require(user.role == role) { "Действие недоступно для вашей роли" }
    private fun requireCashier(data: AppSnapshot, user: User, washId: String) {
        requireRole(user, Role.EMPLOYEE)
        require(mayManageWash(data, user, washId)) { "Подтверждать оплату и чеки может только сотрудник этой мойки" }
    }
    private fun requireWash(data: AppSnapshot, id: String): Wash = data.washes.find { it.id == id } ?: error("Мойка не найдена")
    private fun mayManageWash(data: AppSnapshot, user: User, washId: String): Boolean = when (user.role) {
        Role.OWNER -> data.washes.any { it.id == washId && it.ownerId == (user.ownerId ?: user.id) }
        Role.EMPLOYEE -> user.washId == washId && data.employees.any { it.userId == user.id && it.active }
        else -> false
    }

    private fun spendableBalance(data: AppSnapshot, userId: String, ownerId: String, now: Long): Int {
        return data.availableBonusBalance(userId, ownerId, now)
    }

    private fun newId(prefix: String) = "$prefix-${UUID.randomUUID()}"

    /** Прежняя цена «10 базовых моек» из правил становится первым абонементом сети (как миграция на сервере). */
    private fun withLegacyPlans(data: AppSnapshot, now: Long): AppSnapshot {
        val legacy = data.rules.filter { rules -> rules.subscriptionPrice in 100..100_000 && data.subscriptionPlans.none { it.ownerId == rules.ownerId } }
        if (legacy.isEmpty() && data.rules.all { it.subscriptionPrice == 0 }) return data
        return data.copy(subscriptionPlans = data.subscriptionPlans + legacy.map { rules ->
            SubscriptionPlan("plan-${rules.ownerId}", rules.ownerId, "10 базовых моек", 10, rules.subscriptionPrice, 30, 800, createdAt = now)
        }, rules = data.rules.map { it.copy(subscriptionPrice = 0) })
    }
    private fun generateTemporaryPassword(): String {
        val letters = "abcdefghjkmnpqrstuvwxyz"
        val word = (1..4).map { letters.random() }.joinToString("")
        val digits = (1..4).map { ('2'..'9').random() }.joinToString("")
        return word + digits
    }
    private fun csv(text: String): String {
        val safe = if (text.startsWith("=") || text.startsWith("+") || text.startsWith("-") || text.startsWith("@")) "'$text" else text
        return "\"${safe.replace("\"", "\"\"")}\""
    }
}
