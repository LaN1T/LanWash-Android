package ru.lanwash.demo.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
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

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class CsvExportTest {
    private lateinit var database: DemoDatabase
    private lateinit var settings: SettingsStore
    private lateinit var repository: LocalLanWashRepository

    @Before fun setUp(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DemoDatabase::class.java).build()
        val storage = DemoStorage(database)
        settings = SettingsStore(context, TestSessionCipher)
        settings.setUser(null)
        // Two independent owners; the first account's ID deliberately differs from its network ID.
        val fixture = AppSnapshot(
            users = listOf(
                User("client", "Иван; \"Иваныч\"\nПетров", "+79991112233", Role.CLIENT),
                User("owner-account-a", "Владелец А", "+79991112234", Role.OWNER, ownerId = "network-a"),
                User("owner-account-b", "Владелец Б", "+79991112235", Role.OWNER),
                User("employee", "Сотрудник", "+79991112236", Role.EMPLOYEE, ownerId = "network-a", washId = "wash-a"),
            ),
            washes = listOf(
                wash("wash-a", "network-a", "Мойка; \"Арбат\"\nпост 1"),
                wash("wash-b", "owner-account-b", "Блеск · Петровка"),
            ),
            employees = listOf(Employee("employee", "network-a", "wash-a", "Сотрудник", "Кассир")),
            operations = listOf(
                operation("paid-a", "network-a", "wash-a", OperationType.PAYMENT, 560,
                    "2026-10-12T12:00:00Z", "Оплата; \"карта\"\nчек №1"),
                operation("bonus-a", "network-a", "wash-a", OperationType.CASHBACK, 56,
                    "2026-10-12T12:01:00Z", "Кешбэк"),
                operation("spent-a", "network-a", "wash-a", OperationType.SPEND, 240,
                    "2026-10-12T11:59:00Z", "Бонусы"),
                operation("paid-b", "owner-account-b", "wash-b", OperationType.PAYMENT, 1200,
                    "2026-10-12T12:02:00Z", "Другая сеть"),
            ),
            ready = true,
        )
        storage.save(PersistentState(fixture, emptyList()))
        repository = LocalLanWashRepository(storage, settings, DemoSeedData())
        withTimeout(30_000) { repository.snapshot.first { it.ready } }
    }

    @After fun tearDown() = runBlocking {
        repository.close()
        database.close()
    }

    @Test fun ownerExportPreservesFinancialRowsAndQuotesNineAuditColumns() = runBlocking {
        settings.setUser("owner-account-a")
        val csv = repository.exportOperationsCsv()
        // Explicit CSV records check the wire format, including embedded delimiters, quotes and newlines.
        val expected = "id;дата;тип;сумма_руб;клиент;мойка;описание;исполнитель_id;канал\n" +
            "\"bonus-a\";\"2026-10-12T12:01:00Z\";\"Кешбэк\";\"56\";\"Иван; \"\"Иваныч\"\"\nПетров\";\"Мойка; \"\"Арбат\"\"\nпост 1\";\"Кешбэк\";\"employee\";\"CASHIER\"\n" +
            "\"paid-a\";\"2026-10-12T12:00:00Z\";\"Оплата\";\"560\";\"Иван; \"\"Иваныч\"\"\nПетров\";\"Мойка; \"\"Арбат\"\"\nпост 1\";\"Оплата; \"\"карта\"\"\nчек №1\";\"employee\";\"CASHIER\"\n" +
            "\"spent-a\";\"2026-10-12T11:59:00Z\";\"Списание бонусов\";\"240\";\"Иван; \"\"Иваныч\"\"\nПетров\";\"Мойка; \"\"Арбат\"\"\nпост 1\";\"Бонусы\";\"employee\";\"CASHIER\"\n"
        assertEquals(expected, csv)
        assertFalse(csv.contains("paid-b"))
        assertFalse(csv.contains("Другая сеть"))
    }

    @Test fun secondOwnerWithoutExplicitNetworkIdExportsOnlyItsOwnOperations() = runBlocking {
        settings.setUser("owner-account-b")
        assertEquals(
            "id;дата;тип;сумма_руб;клиент;мойка;описание;исполнитель_id;канал\n" +
                "\"paid-b\";\"2026-10-12T12:02:00Z\";\"Оплата\";\"1200\";\"Иван; \"\"Иваныч\"\"\nПетров\";\"Блеск · Петровка\";\"Другая сеть\";\"\";\"UNKNOWN\"\n",
            repository.exportOperationsCsv(),
        )
    }

    @Test fun clientEmployeeAndSignedOutUsersCannotExportOwnerFinances() = runBlocking {
        for (userId in listOf("client", "employee", null)) {
            settings.setUser(userId)
            val failure = runCatching { repository.exportOperationsCsv() }.exceptionOrNull()
            assertNotNull("Export must reject user $userId", failure)
            assertTrue("Unexpected failure for $userId: $failure", failure is IllegalArgumentException || failure is IllegalStateException)
        }
    }

    private fun wash(id: String, ownerId: String, name: String) = Wash(
        id, ownerId, name, "Москва", 55.75, 37.6, 1, 1, 4.5, 10, 1.0,
    )

    private fun operation(id: String, ownerId: String, washId: String, type: OperationType, amount: Int, date: String, description: String) =
        WalletOperation(id, "client", ownerId, type, amount, Instant.parse(date).toEpochMilli(), description, id, washId,
            actorUserId = "employee".takeIf { ownerId == "network-a" },
            paymentChannel = if (ownerId == "network-a") PaymentChannel.CASHIER else PaymentChannel.UNKNOWN)
}
