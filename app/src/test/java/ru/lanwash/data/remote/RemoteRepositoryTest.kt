package ru.lanwash.data.remote

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import org.robolectric.annotation.GraphicsMode
import ru.lanwash.data.LanWashDatabase
import ru.lanwash.data.SnapshotCache
import ru.lanwash.data.SettingsStore
import ru.lanwash.data.TestSessionCipher
import ru.lanwash.domain.*

/**
 * RemoteLanWashRepository против подменённого сервера (OkHttp Interceptor, без сети):
 * ETag/304, одноразовая выдача пароля по claimToken, кэш без временных паролей, подготовка фото, история.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RemoteRepositoryTest {
    private class Call(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray, val contentType: String?) {
        val text: String get() = String(body, Charsets.UTF_8)
    }

    private class FakeServer : Interceptor {
        val calls = CopyOnWriteArrayList<Call>()
        @Volatile var handler: (Call) -> Triple<Int, String, Map<String, String>> = { Triple(404, """{"error":"нет"}""", emptyMap()) }

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val body = request.body?.let { Buffer().also(it::writeTo).readByteArray() } ?: ByteArray(0)
            val url = request.url
            val call = Call(request.method, url.encodedPath + (url.encodedQuery?.let { "?$it" } ?: ""),
                request.headers.associate { it.first to it.second }, body, request.body?.contentType()?.toString())
            calls += call
            val (code, text, headers) = handler(call)
            return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("")
                .apply { headers.forEach { (name, value) -> header(name, value) } }
                .body(text.toResponseBody("application/json".toMediaType())).build()
        }

        fun count(path: String) = calls.count { it.path.startsWith(path) }
    }

    private val json = Json { encodeDefaults = true }
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var database: LanWashDatabase
    private lateinit var storage: SnapshotCache
    private lateinit var settings: SettingsStore
    private val server = FakeServer()
    private val api = ApiClient("http://lanwash.test", server)

    private val owner = User("owner-1", "Ольга", "+79000000002", Role.OWNER, ownerId = "owner-1")
    private val wash = Wash("wash-1", "owner-1", "Мойка", "Москва, Тверская, 1", 55.7, 37.6, 2, 2, 0.0, 0, 0.0)
    private val employee = Employee("employee-1", "owner-1", "wash-1", "Иван", "Кассир", phone = "+79000000003", temporaryPassword = "fresh-secret")
    private val serverSnapshot = AppSnapshot(users = listOf(owner), washes = listOf(wash), employees = listOf(employee), currentUserId = owner.id)

    @Before fun setUp() = runBlocking {
        database = Room.inMemoryDatabaseBuilder(context, LanWashDatabase::class.java).build()
        storage = SnapshotCache(database)
        settings = SettingsStore(context, TestSessionCipher)
        settings.setSession(null, null)
    }

    @After fun tearDown() { stopCollecting(); database.close() }

    private fun ok(body: String, vararg headers: Pair<String, String>) = Triple(200, body, mapOf(*headers))

    private fun loginAndSnapshot(snapshot: AppSnapshot, etag: String?): (Call) -> Triple<Int, String, Map<String, String>> = { call ->
        when {
            call.path == "/v1/auth/login" -> ok("""{"token":"token-1","user":${json.encodeToString(owner)}}""")
            call.path == "/v1/snapshot" && etag != null && call.headers["If-None-Match"] == etag -> Triple(304, "", emptyMap())
            call.path == "/v1/snapshot" -> ok(json.encodeToString(snapshot), *listOfNotNull(etag?.let { "ETag" to it }).toTypedArray())
            else -> Triple(404, """{"error":"нет"}""", emptyMap())
        }
    }

    private var collector: Job? = null

    /** Подписка на снимок, как у экрана; возвращается, когда пришло первое значение. */
    private suspend fun collect(repo: RemoteLanWashRepository): MutableList<AppSnapshot> {
        val seen = CopyOnWriteArrayList<AppSnapshot>()
        collector = CoroutineScope(Dispatchers.Default).launch { repo.snapshot.collect { seen += it } }
        withTimeout(10_000) { while (seen.isEmpty()) delay(10) }
        return seen
    }

    private fun stopCollecting() { collector?.cancel() }

    private suspend fun repository(): RemoteLanWashRepository = RemoteLanWashRepository(context, api, settings, storage).also { repo ->
        withTimeout(10_000) { repo.snapshot.first { it.ready } }
    }

    private suspend fun signedIn(): RemoteLanWashRepository = repository().also { repo ->
        repo.signIn(owner.phone, "Owner2026!")
        withTimeout(10_000) { repo.snapshot.first { it.currentUserId == owner.id && it.washes.isNotEmpty() } }
    }

    @Test fun notModifiedSnapshotIsNotRedrawnAndEtagIsSentOnlyForTheShownSnapshot() = runBlocking {
        server.handler = loginAndSnapshot(serverSnapshot, "\"v1\"")
        val repo = signedIn()
        assertNull(server.calls.last { it.path == "/v1/snapshot" }.headers["If-None-Match"])
        val seen = collect(repo)
        val before = seen.single()
        repo.refresh()
        repo.refresh()
        delay(300)
        val conditional = server.calls.filter { it.path == "/v1/snapshot" }.drop(1)
        assertEquals(2, conditional.size)
        assertTrue(conditional.all { it.headers["If-None-Match"] == "\"v1\"" })
        // После 304 экран не перерисовывался: в подписке только начальное значение.
        assertEquals(listOf(before), seen.toList())
        stopCollecting()
        // Новая сессия начинается с полного снимка: чужой ETag не отправляется.
        repo.signOut()
        repo.signIn(owner.phone, "Owner2026!")
        assertNull(server.calls.last { it.path == "/v1/snapshot" }.headers["If-None-Match"])
    }

    @Test fun oldServerWithoutEtagStillWorksAndSameDataIsNotRepublished() = runBlocking {
        server.handler = loginAndSnapshot(serverSnapshot, null)
        val repo = signedIn()
        val seen = collect(repo)
        repo.refresh()
        repo.refresh()
        delay(300)
        stopCollecting()
        assertTrue(server.calls.filter { it.path == "/v1/snapshot" }.none { it.headers.containsKey("If-None-Match") })
        assertEquals(1, seen.size)
    }

    @Test fun temporaryPasswordsNeverReachTheRoomCache() = runBlocking {
        // Кэш версии до 1.3: пароли лежали в Room открытым текстом.
        val legacyApplication = WashApplication("application-old", "Пётр", "+79990000000", "Мойка", "Москва, Арбат, 1", 2, emptyList(),
            status = ApplicationStatus.APPROVED, temporaryPassword = "legacy-owner-secret")
        storage.save(serverSnapshot.copy(employees = listOf(employee.copy(temporaryPassword = "legacy-employee-secret")),
            washApplications = listOf(legacyApplication)))
        server.handler = loginAndSnapshot(serverSnapshot.copy(washApplications = listOf(legacyApplication.copy(temporaryPassword = "server-owner-secret"))), "\"v1\"")
        val repo = repository()
        suspend fun rawCache() = (database.dao().employees().map { it.payload } + database.dao().washApplications().map { it.payload }).joinToString()
        assertFalse(rawCache().contains("legacy-employee-secret"))
        assertFalse(rawCache().contains("legacy-owner-secret"))
        assertTrue(rawCache().contains("Иван"))
        repo.signIn(owner.phone, "Owner2026!")
        val shown = withTimeout(10_000) { repo.snapshot.first { it.employees.isNotEmpty() } }
        // Владелец видит выданный сотруднику пароль, пока тот его не сменит, — но только из памяти.
        assertEquals("fresh-secret", shown.employees.single().temporaryPassword)
        assertTrue(rawCache().contains("Иван"))
        assertFalse(rawCache().contains("fresh-secret"))
        assertFalse(rawCache().contains("server-owner-secret"))
    }

    @Test fun ownerPasswordIsClaimedOnceWithTheEncryptedToken() = runBlocking {
        val id = "application-${UUID.randomUUID()}"
        val application = WashApplication(id, "Пётр", "+79991112233", "Мойка у дома", "Москва, Ленинский проспект, 10", 2,
            listOf(WashApplicationService("Комплекс", 900)))
        var credentialsIssued = false
        server.handler = { call ->
            when {
                call.method == "POST" && call.path == "/v1/wash-applications" ->
                    ok(json.encodeToString(application).dropLast(1) + ""","claimToken":"claim-secret-token"}""")
                call.path.startsWith("/v1/wash-applications?ids=") -> ok(json.encodeToString(listOf(
                    application.copy(status = ApplicationStatus.APPROVED, washId = "wash-9", credentialsReady = !credentialsIssued))))
                call.path == "/v1/wash-applications/$id/credentials" && call.text.contains("claim-secret-token") && !credentialsIssued -> {
                    credentialsIssued = true
                    ok("""{"phone":"+79991112233","temporaryPassword":"abcd2345"}""")
                }
                call.path == "/v1/wash-applications/$id/credentials" -> Triple(410, """{"error":"Пароль уже выдан"}""", emptyMap())
                else -> Triple(404, """{"error":"нет"}""", emptyMap())
            }
        }
        val repo = repository()
        repo.submitWashApplication("Пётр", "+79991112233", "Мойка у дома", "Москва, Ленинский проспект, 10", 2, application.services, null, emptyList())
        // Ключ хранится зашифрованным и не попадает в модель заявки.
        assertEquals("claim-secret-token", settings.applicationClaim(id))
        val stored = settings.readRawForTest("wash_application_claim_$id")
        assertNotNull(stored)
        assertFalse(stored!!.contains("claim-secret-token"))
        repo.refresh()
        assertTrue(repo.snapshot.first().washApplications.single { it.id == id }.credentialsReady)
        assertEquals(OwnerCredentials("+79991112233", "abcd2345"), repo.claimOwnerCredentials(id))
        assertNull(settings.applicationClaim(id))
        assertFalse(repo.snapshot.first().washApplications.single { it.id == id }.credentialsReady)
        // Повтор без ключа даже не доходит до сервера.
        val error = runCatching { repo.claimOwnerCredentials(id) }.exceptionOrNull()
        assertTrue(error is ApiException && error.status == 410)
        assertEquals(1, server.count("/v1/wash-applications/$id/credentials"))
        repo.refresh()
        assertFalse(repo.snapshot.first().washApplications.single { it.id == id }.credentialsReady)
    }

    @Test fun goneClaimShowsServerTextAndForgetsTheToken() = runBlocking {
        val id = "application-${UUID.randomUUID()}"
        settings.addSubmittedApplication(id, "expired-token")
        server.handler = { call ->
            when {
                call.path.startsWith("/v1/wash-applications?ids=") -> ok(json.encodeToString(listOf(WashApplication(id, "Анна", "+79993332211",
                    "Мойка", "Москва, Тверская, 2", 1, emptyList(), status = ApplicationStatus.APPROVED, credentialsReady = true))))
                call.path == "/v1/wash-applications/$id/credentials" -> Triple(410, """{"error":"Срок получения пароля истёк"}""", emptyMap())
                else -> Triple(404, """{"error":"нет"}""", emptyMap())
            }
        }
        val repo = repository()
        repo.refresh()
        assertTrue(repo.snapshot.first().washApplications.single { it.id == id }.credentialsReady)
        val error = runCatching { repo.claimOwnerCredentials(id) }.exceptionOrNull()
        assertEquals("Срок получения пароля истёк", error?.message)
        assertNull(settings.applicationClaim(id))
        assertFalse(repo.snapshot.first().washApplications.single { it.id == id }.credentialsReady)
    }

    @Test fun readyApplicationWithoutTokenOnThisPhoneOffersNoClaimAndSpentTokensAreRemoved() = runBlocking {
        val withoutToken = "application-${UUID.randomUUID()}"
        val rejected = "application-${UUID.randomUUID()}"
        settings.addSubmittedApplication(withoutToken)
        settings.addSubmittedApplication(rejected, "rejected-token")
        server.handler = { call ->
            if (call.path.startsWith("/v1/wash-applications?ids=")) ok(json.encodeToString(listOf(
                WashApplication(withoutToken, "Анна", "+79993332211", "Мойка", "Москва, Тверская, 2", 1, emptyList(),
                    status = ApplicationStatus.APPROVED, credentialsReady = true),
                WashApplication(rejected, "Анна", "+79993332211", "Мойка", "Москва, Тверская, 3", 1, emptyList(),
                    status = ApplicationStatus.REJECTED, rejectionReason = "Дубль"))))
            else Triple(404, """{"error":"нет"}""", emptyMap())
        }
        val repo = repository()
        repo.refresh()
        assertFalse(repo.snapshot.first().washApplications.single { it.id == withoutToken }.credentialsReady)
        assertNull(settings.applicationClaim(rejected))
    }

    @Test fun localPhotoIsUploadedAsSmallJpegWithoutExifAndTheCopyIsRemoved() = runBlocking {
        server.handler = { call ->
            when (call.path) {
                "/v1/auth/login" -> ok("""{"token":"token-1","user":${json.encodeToString(owner)}}""")
                "/v1/snapshot" -> ok(json.encodeToString(serverSnapshot))
                "/v1/media" -> ok("""{"id":"media-00000000-0000-0000-0000-000000000001"}""")
                "/v1/receipts" -> ok(json.encodeToString(ReceiptClaim("receipt-1", owner.id, "wash-1", 500, 1L,
                    photoPath = "media:media-00000000-0000-0000-0000-000000000001")))
                else -> Triple(404, """{"error":"нет"}""", emptyMap())
            }
        }
        val repo = signedIn()
        val photo = File(context.filesDir, "receipts/${UUID.randomUUID()}.image").apply { parentFile?.mkdirs() }
        val bitmap = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        photo.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(photo.path).apply { setLatLong(55.75, 37.61); saveAttributes() }
        repo.submitReceipt("wash-1", 500, photo.path)
        val upload = server.calls.single { it.path == "/v1/media" }
        assertTrue(upload.contentType.orEmpty().startsWith("multipart/form-data"))
        assertTrue(upload.text.contains("Content-Type: image/jpeg"))
        val bytes = upload.body
        val start = (0 until bytes.size - 2).first { bytes[it] == 0xFF.toByte() && bytes[it + 1] == 0xD8.toByte() && bytes[it + 2] == 0xFF.toByte() }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, start, bytes.size - start, bounds)
        assertEquals(1600, maxOf(bounds.outWidth, bounds.outHeight))
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("Exif"))
        assertTrue(server.calls.single { it.path == "/v1/receipts" }.text.contains("media-00000000-0000-0000-0000-000000000001"))
        // Копия с телефона после отправки не нужна, временный JPEG тоже удалён.
        assertFalse(photo.exists())
        assertTrue(File(context.cacheDir, "uploads").listFiles().orEmpty().isEmpty())
    }

    @Test fun dailyClientPassComesFromTheServerAndOldServerKeepsThePermanentQr() = runBlocking {
        var daily = true
        server.handler = { call ->
            when {
                call.path == "/v1/me/client-pass" && daily -> ok("""{"code":"lanwash:pass:owner-1.20261114.sig","validUntil":1763154000000}""")
                call.path == "/v1/me/client-pass" -> Triple(404, """{"error":"нет"}""", emptyMap())
                else -> loginAndSnapshot(serverSnapshot, null)(call)
            }
        }
        val repo = signedIn()
        assertEquals(ClientPass("lanwash:pass:owner-1.20261114.sig", 1763154000000L), repo.clientPass())
        daily = false
        val legacy = repo.clientPass()
        assertEquals("lanwash:client:owner-1", legacy.code)
        assertEquals(WashTime.nextMidnight(System.currentTimeMillis()), legacy.validUntil)
    }

    @Test fun cashierResolvesTheDailyPassAndTheWalkInIsProvenByThePass() = runBlocking {
        val client = User("client-7", "Евгений", "+79851955116", Role.CLIENT)
        val code = "lanwash:pass:client-7.20261114.sig"
        val visit = Appointment("walk-in-1", client.id, "wash-1", "", listOf("service-1"), 1L, 30, 900, walkIn = true)
        server.handler = { call ->
            when {
                call.path == "/v1/client-passes/resolve" && call.text.contains(code) -> ok(json.encodeToString(ClientCard(users = listOf(client))))
                call.path == "/v1/client-passes/resolve" && call.text.contains("expired") -> Triple(410, """{"error":"Код устарел, обновите QR"}""", emptyMap())
                call.path == "/v1/client-passes/resolve" -> Triple(410, "", emptyMap())
                call.path == "/v1/walk-ins" -> ok(json.encodeToString(visit))
                else -> loginAndSnapshot(serverSnapshot, null)(call)
            }
        }
        val repo = signedIn()
        assertEquals(client, repo.resolveClientPass(code))
        assertTrue(repo.snapshot.first().users.any { it.id == client.id })
        repo.completeWalkIn(client.id, listOf("service-1"), 0, PaymentChannel.CASH, pass = code)
        val walkIn = server.calls.last { it.path == "/v1/walk-ins" }.text
        assertTrue(walkIn.contains(""""pass":"$code""""))
        assertFalse(walkIn.contains("clientId"))
        assertEquals("Код устарел, обновите QR", runCatching { repo.resolveClientPass("lanwash:pass:client-7.20261113.expired") }.exceptionOrNull()?.message)
        val withoutText = runCatching { repo.resolveClientPass("lanwash:pass:client-7.20261112.old") }.exceptionOrNull()
        assertTrue(withoutText is ApiException && withoutText.status == 410 && withoutText.message!!.contains("QR устарел"))
    }

    @Test fun historyPagesComeFromTheServerAndOldServerMeansNothingOlder() = runBlocking {
        val operation = WalletOperation("operation-old", "client-1", "owner-1", OperationType.PAYMENT, 900, 1_000L, "Мойка", "booking-old")
        server.handler = { call ->
            when {
                call.path.startsWith("/v1/history/operations?before=5000&limit=50") ->
                    ok("""{"items":[${json.encodeToString(operation)}],"next":1000}""")
                else -> Triple(404, """{"error":"нет"}""", emptyMap())
            }
        }
        val repo = repository()
        assertEquals(HistoryPage(listOf(operation), 1000L), repo.olderOperations(5_000L))
        assertEquals(HistoryPage<Appointment>(), repo.olderAppointments(5_000L))
    }
}
