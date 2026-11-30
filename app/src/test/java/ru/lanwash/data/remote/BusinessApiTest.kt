package ru.lanwash.data.remote

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.lanwash.data.LanWashDatabase
import ru.lanwash.data.SnapshotCache
import ru.lanwash.data.SettingsStore
import ru.lanwash.data.TestSessionCipher
import ru.lanwash.domain.*

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class BusinessApiTest {
    private class Call(val method: String, val path: String, val text: String)

    private class FakeServer : Interceptor {
        val calls = CopyOnWriteArrayList<Call>()
        var handler: (Call) -> Triple<Int, String, Map<String, String>> = { Triple(404, """{"error":"нет"}""", emptyMap<String, String>()) }

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val body = request.body?.let { Buffer().also(it::writeTo).readByteArray() } ?: ByteArray(0)
            val call = Call(request.method, request.url.encodedPath + (request.url.encodedQuery?.let { "?$it" } ?: ""), String(body, Charsets.UTF_8))
            calls += call
            val (code, text, headers) = handler(call)
            return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("")
                .apply { headers.forEach { (name, value) -> header(name, value) } }
                .body(text.toResponseBody("application/json".toMediaType())).build()
        }
    }

    private val json = Json { encodeDefaults = true }
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var database: LanWashDatabase
    private lateinit var storage: SnapshotCache
    private lateinit var settings: SettingsStore
    private val server = FakeServer()
    private val api = ApiClient("http://lanwash.test", server)

    @Before fun setUp() = runBlocking {
        database = Room.inMemoryDatabaseBuilder(context, LanWashDatabase::class.java).build()
        storage = SnapshotCache(database)
        settings = SettingsStore(context, TestSessionCipher)
        settings.setSession(null, null)
        server.handler = { Triple(200, json.encodeToString(AppSnapshot()), emptyMap<String, String>()) }
    }

    @After fun tearDown() { database.close() }

    private fun ok(body: String) = Triple(200, body, emptyMap<String, String>())

    private suspend fun repository() = RemoteLanWashRepository(context, api, settings, storage).also { repo ->
        withTimeout(10_000) { repo.snapshot.first { it.ready } }
    }

    @Test fun scheduleAndAvailabilityContract() = runBlocking {
        val wash = Wash("wash-1", "owner-1", "Мойка", "Москва, Тверская, 1", 55.7, 37.6, 2, 2, 0.0, 0, 0.0)
        val employee = Employee("employee-1", "owner-1", "wash-1", "Иван", "Кассир")
        val availability = EmployeeAvailability("employee-1", 1_796_025_600_000, AvailabilityStatus.AVAILABLE, 540, 1080, "Короткая смена")
        server.handler = { call ->
            when {
                call.path.startsWith("/v1/washes/wash-1/schedule") -> ok(json.encodeToString(ScheduleResponse(wash, employees = listOf(employee), availability = listOf(availability))))
                call.path == "/v1/employees/employee-1/availability" -> ok(json.encodeToString(availability))
                call.path == "/v1/snapshot" -> ok(json.encodeToString(AppSnapshot()))
                else -> Triple(404, """{"error":"нет"}""", emptyMap<String, String>())
            }
        }
        val repo = repository()
        val result = repo.schedule("wash-1", "2026-11-30", "2026-12-06")
        assertEquals(540, result.availability.single().startMinute)
        assertEquals(1080, result.availability.single().endMinute)
        repo.setAvailability("employee-1", "2026-12-01", AvailabilityStatus.AVAILABLE, 540, 1080, "Короткая смена")
        val put = server.calls.last { it.method == "PUT" }
        assertTrue(put.text.contains("\"startMinute\":540"))
        assertTrue(put.text.contains("\"endMinute\":1080"))
        assertTrue(put.text.contains("\"status\":\"AVAILABLE\""))
    }

    @Test fun replyAndInvoiceContract() = runBlocking {
        val review = Review("review-1", "wash-1", "Анна", 5, 1_796_025_600_000, "Хорошо", replyText = "Спасибо", replyAt = 1_796_025_600_001, replyBy = "owner-1")
        val invoice = NetworkInvoice("invoice-1", "network-1", "owner-1", NetworkPeriod.MONTH, 1490, 1, "PAID", 1_796_025_600_000, 1_796_025_600_001)
        server.handler = { call ->
            when {
                call.path == "/v1/reviews/review-1/reply" -> ok(json.encodeToString(review))
                call.path == "/v1/network-invoices/invoice-1/paid" -> ok(json.encodeToString(invoice))
                call.path == "/v1/reviews" -> ok(json.encodeToString(listOf(review)))
                call.path == "/v1/network-invoices" -> ok(json.encodeToString(listOf(invoice)))
                call.path == "/v1/snapshot" -> ok(json.encodeToString(AppSnapshot()))
                else -> Triple(404, """{"error":"нет"}""", emptyMap<String, String>())
            }
        }
        val repo = repository()
        assertEquals("Спасибо", repo.replyReview("review-1", "Спасибо").replyText)
        assertEquals("PAID", repo.markNetworkInvoicePaid("invoice-1").status)
        assertEquals("Спасибо", repo.ownerReviews().single().replyText)
        assertEquals(1490, repo.networkInvoices().single().amount)
    }
}
