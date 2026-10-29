package ru.lanwash.demo.data.remote

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import ru.lanwash.demo.Edition
import ru.lanwash.demo.data.DemoStorage
import ru.lanwash.demo.data.PersistentState
import ru.lanwash.demo.data.SettingsStore
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.MediaFiles

@Serializable
private data class LoginResponse(val token: String? = null, val user: User? = null, val accounts: List<User> = emptyList())

@Serializable
private data class PaymentResponse(val id: String, val status: String, val confirmationUrl: String = "", val resultId: String? = null)

/**
 * Данные client и business живут на сервере LanWash. Экраны работают с тем же [AppSnapshot], что и в demo:
 * снимок приходит из `GET /v1/snapshot` (только данные этой роли), каждая мутация — запрос к API и новый снимок.
 * Последний снимок хранится на устройстве: приложение открывается без ожидания сети, а напоминания о визите
 * (VisitReminder) проверяют запись по нему.
 */
@Singleton
class RemoteLanWashRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: ApiClient,
    private val settings: SettingsStore,
    private val storage: DemoStorage,
) : LanWashRepository {
    private val app = if (Role.CLIENT in Edition.roles) "client" else "business"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val state = MutableStateFlow(AppSnapshot())
    /** Заявки на подключение мойки, поданные с этого устройства без входа (их статус и временный пароль). */
    private val ownApplications = MutableStateFlow<List<WashApplication>>(emptyList())
    /** Клиенты, которых кассир открыл по личному QR для визита без записи: их нет в снимке сотрудника. */
    private val clientCards = MutableStateFlow<Map<String, ClientCard>>(emptyMap())
    private val refreshLock = Mutex()
    private val checkout = MutableSharedFlow<String>(extraBufferCapacity = 1)
    @Volatile private var token: String? = null
    @Volatile private var cached: AppSnapshot? = null
    /** Телефон и пароль, пока пользователь выбирает один из нескольких аккаунтов. */
    @Volatile private var pendingLogin: Pair<String, String>? = null

    override val snapshot: Flow<AppSnapshot> = combine(state, ownApplications, clientCards, settings.settings) { data, applications, cards, preferences ->
        val extra = applications.filter { own -> data.washApplications.none { it.id == own.id } }
        val card = cards.values
        data.copy(washApplications = data.washApplications + extra, themeMode = preferences.theme,
            users = data.users + card.flatMap { it.users }.filter { user -> data.users.none { it.id == user.id } }.distinctBy { it.id },
            bonusLots = data.bonusLots + card.flatMap { it.bonusLots }.filter { lot -> data.bonusLots.none { it.id == lot.id } }.distinctBy { it.id },
            subscriptions = data.subscriptions + card.flatMap { it.subscriptions }.filter { sub -> data.subscriptions.none { it.id == sub.id } }.distinctBy { it.id },
            appointments = data.appointments + card.flatMap { it.appointments }.filter { booking -> data.appointments.none { it.id == booking.id } }.distinctBy { it.id })
    }

    override val checkoutUrls: Flow<String> = checkout
    override val submittedApplicationIds: Flow<Set<String>> = settings.submittedApplicationIds
    override val favoriteWashIds: Flow<Set<String>> = settings.favoriteWashIds

    init {
        api.tokenProvider = { token }
        api.onUnauthorized = { endSession() }
        MediaFiles.resolver = ::cachedMedia
        scope.launch {
            token = settings.apiToken.first()
            if (token == null) {
                state.value = AppSnapshot(ready = true)
                refreshQuietly()
                return@launch
            }
            val userId = settings.settings.first().userId
            runCatching { storage.load().snapshot }.getOrNull()?.takeIf { saved -> saved.users.any { it.id == userId } }?.let { saved ->
                cached = saved.copy(currentUserId = userId)
                state.value = cached!!
            }
            try {
                refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (!state.value.ready) state.value = AppSnapshot(ready = true, loadError = error.message)
            }
        }
    }

    /** Новый снимок с сервера. Без входа обновляются только заявки на подключение мойки. */
    override suspend fun refresh() = refreshLock.withLock {
        refreshApplications()
        val current = token
        if (current == null) {
            if (!state.value.ready || state.value.loadError != null) state.value = AppSnapshot(ready = true)
            return@withLock
        }
        val fresh = api.json.decodeFromString<AppSnapshot>(api.get("/v1/snapshot")).copy(ready = true)
        if (token != current) return@withLock
        state.value = fresh
        if (fresh.copy(themeMode = ThemeMode.SYSTEM) != cached?.copy(themeMode = ThemeMode.SYSTEM)) {
            cached = fresh
            runCatching { storage.save(PersistentState(fresh, emptyList())) }
        }
    }

    private suspend fun refreshQuietly() {
        try { refresh() } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { /* Покажем последний снимок; следующее обновление повторит запрос. */ }
    }

    private suspend fun refreshApplications() {
        val ids = settings.submittedApplicationIds.first()
        if (ids.isEmpty()) return
        val query = URLEncoder.encode(ids.joinToString(","), "UTF-8")
        try {
            ownApplications.value = api.json.decodeFromString(api.get("/v1/wash-applications?ids=$query"))
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { /* Статус заявки обновится позже. */ }
    }

    private suspend fun startSession(response: LoginResponse) {
        val newToken = response.token ?: throw ApiException(500, "Сервер не ответил. Попробуйте позже")
        val user = response.user ?: throw ApiException(500, "Сервер не ответил. Попробуйте позже")
        pendingLogin = null
        token = newToken
        settings.setSession(user.id, newToken)
        state.value = AppSnapshot(users = listOf(user), currentUserId = user.id, ready = true)
        refreshQuietly()
    }

    /** Сессия больше не действует: выходим и забываем сохранённый снимок. */
    private suspend fun endSession() {
        token = null
        cached = null
        clientCards.value = emptyMap()
        settings.setSession(null, null)
        state.value = AppSnapshot(ready = true)
        withContext(Dispatchers.IO) {
            runCatching { storage.save(PersistentState(AppSnapshot(), emptyList())) }
            File(context.cacheDir, "media").deleteRecursively()
        }
    }

    override suspend fun signInDemo(role: Role) = error("Демо-вход есть только в LanWash Demo")

    override suspend fun signIn(phone: String, password: String): List<User> {
        val response = login(phone, password, null)
        if (response.accounts.isNotEmpty()) {
            pendingLogin = phone to password
            return response.accounts
        }
        startSession(response)
        return listOfNotNull(response.user)
    }

    override suspend fun signInAs(userId: String) {
        val (phone, password) = pendingLogin ?: error("Введите телефон и пароль ещё раз")
        startSession(login(phone, password, userId))
    }

    private suspend fun login(phone: String, password: String, userId: String?): LoginResponse =
        api.json.decodeFromString(api.post("/v1/auth/login", buildJsonObject {
            put("app", app); put("phone", phone); put("password", password); userId?.let { put("userId", it) }
        }))

    override suspend fun register(name: String, phone: String, password: String) {
        startSession(api.json.decodeFromString(api.post("/v1/auth/register", buildJsonObject {
            put("app", app); put("name", name); put("phone", phone); put("password", password)
        })))
    }

    override suspend fun signOut() {
        try { api.post("/v1/auth/logout") } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { /* Выходим и без сети. */ }
        endSession()
    }

    override suspend fun setTheme(mode: ThemeMode) = settings.setTheme(mode)

    override suspend fun reviews(washId: String): List<Review> = api.json.decodeFromString(api.get("/v1/washes/$washId/reviews"))

    override suspend fun submitReview(washId: String, rating: Int, text: String): Review =
        call { api.post("/v1/washes/$washId/reviews", body { put("rating", rating); put("text", text) }) }

    private fun body(block: JsonObjectBuilder.() -> Unit) = buildJsonObject(block)

    /** Мутация: запрос, затем свежий снимок. Если снимок не загрузился, данные обновятся при следующем запросе. */
    private suspend fun act(request: suspend () -> String): String = request().also { refreshQuietly() }

    private suspend inline fun <reified T> call(noinline request: suspend () -> String): T = api.json.decodeFromString(act(request))

    override suspend fun updateProfile(name: String, phone: String) {
        act { api.patch("/v1/me", body { put("name", name); put("phone", phone) }) }
    }

    override suspend fun changePassword(currentPassword: String, newPassword: String) {
        act { api.post("/v1/me/password", body { put("currentPassword", currentPassword); put("newPassword", newPassword) }) }
    }

    override suspend fun createAppointment(washId: String, carId: String, serviceIds: List<String>, startAt: Long, bonusSpend: Int): Appointment =
        call { api.post("/v1/appointments", body {
            put("washId", washId); put("carId", carId); putJsonArray("serviceIds") { serviceIds.forEach { add(it) } }
            put("startAt", startAt); put("bonusSpend", bonusSpend)
        }) }

    override suspend fun cancelAppointment(id: String) {
        act { api.post("/v1/appointments/$id/cancel") }
    }

    override suspend fun completeAppointment(id: String, expectedMoneyPaid: Int?, paymentChannel: PaymentChannel,
        expectedQuote: AppointmentPaymentQuote?): Appointment = call { api.post("/v1/appointments/$id/complete", body {
            put("paymentChannel", paymentChannel.name)
            expectedMoneyPaid?.let { put("expectedMoneyPaid", it) }
            expectedQuote?.let { quote -> putJsonObject("expectedQuote") {
                put("moneyPaid", quote.moneyPaid); put("bonusSpend", quote.bonusSpend); put("cashback", quote.cashback)
                put("subscription", quote.subscription); quote.subscriptionId?.let { put("subscriptionId", it) }
            } }
        }) }

    override suspend fun setArrived(appointmentId: String, arrived: Boolean): Appointment =
        call { api.post("/v1/appointments/$appointmentId/arrival", body { put("arrived", arrived) }) }

    override suspend fun loadClient(userId: String): User {
        val card = api.json.decodeFromString<ClientCard>(api.get("/v1/clients/$userId"))
        clientCards.value = clientCards.value + (userId to card)
        return card.users.firstOrNull() ?: error("Клиент не найден. Попросите показать личный QR из приложения LanWash")
    }

    override suspend fun completeWalkIn(clientId: String, serviceIds: List<String>, bonusSpend: Int, paymentChannel: PaymentChannel,
        subscriptionId: String?): Appointment {
        val visit = call<Appointment> { api.post("/v1/walk-ins", body {
            put("clientId", clientId); putJsonArray("serviceIds") { serviceIds.forEach { add(it) } }
            put("bonusSpend", bonusSpend); put("paymentChannel", paymentChannel.name); subscriptionId?.let { put("subscriptionId", it) }
        }) }
        // После визита клиент есть в снимке сотрудника; карточка больше не нужна.
        clientCards.value = clientCards.value - clientId
        return visit
    }

    override suspend fun addCar(brand: String, model: String, plate: String, region: String): Car =
        call { api.post("/v1/cars", body { put("brand", brand); put("model", model); put("plate", plate); put("region", region) }) }

    override suspend fun setDefaultCar(id: String) {
        act { api.post("/v1/cars/$id/default") }
    }

    override suspend fun deleteCar(id: String) {
        act { api.delete("/v1/cars/$id") }
    }

    /** Фото с устройства загружается на сервер; уже загруженное (`media:<id>`) передаётся как есть. */
    private suspend fun mediaId(path: String?, kind: String): String? {
        if (path == null) return null
        if (path.startsWith(MediaFiles.PREFIX)) return path.removePrefix(MediaFiles.PREFIX)
        val file = File(path)
        if (!file.isFile) throw ApiException(400, "Фотография недоступна. Выберите её ещё раз")
        return api.upload(kind, file)
    }

    override suspend fun submitWashApplication(contactName: String, phone: String, washName: String, address: String, posts: Int,
        services: List<WashApplicationService>, logoPath: String?, photoPaths: List<String>, description: String, coverPath: String?): WashApplication {
        val logo = mediaId(logoPath, "logo")
        val cover = mediaId(coverPath, "cover")
        val photos = photoPaths.mapNotNull { mediaId(it, "application") }
        val raw = api.post("/v1/wash-applications", body {
            put("contactName", contactName); put("phone", phone); put("washName", washName); put("address", address); put("posts", posts)
            put("description", description); logo?.let { put("logoMediaId", it) }; cover?.let { put("coverMediaId", it) }
            putJsonArray("photoMediaIds") { photos.forEach { add(it) } }
            putJsonArray("services") { services.forEach { service -> add(buildJsonObject {
                put("name", service.name); put("price", service.price); put("description", service.description)
                put("extra", service.extra); put("durationMinutes", service.durationMinutes)
            }) } }
        })
        val application = api.json.decodeFromString<WashApplication>(raw)
        settings.addSubmittedApplication(application.id)
        refreshQuietly()
        return application
    }

    override suspend fun decideWashApplication(id: String, approve: Boolean, reason: String, latitude: Double?, longitude: Double?) {
        act { api.post("/v1/wash-applications/$id/decision", body {
            put("approve", approve); put("reason", reason); latitude?.let { put("latitude", it) }; longitude?.let { put("longitude", it) }
        }) }
    }

    override suspend fun updateWashApplication(id: String, contactName: String, washName: String, address: String, posts: Int, description: String) {
        act { api.patch("/v1/wash-applications/$id", body {
            put("contactName", contactName); put("washName", washName); put("address", address); put("posts", posts); put("description", description)
        }) }
    }

    override suspend fun adminUpdateWash(id: String, name: String, address: String, latitude: Double, longitude: Double, posts: Int,
        hours: String, description: String) {
        act { api.patch("/v1/admin/washes/$id", body {
            put("name", name); put("address", address); put("latitude", latitude); put("longitude", longitude)
            put("posts", posts); put("hours", hours); put("description", description)
        }) }
    }

    override suspend fun updateWashProfile(washId: String, description: String, hours: String, coverPath: String?, logoPath: String?) {
        val cover = mediaId(coverPath, "cover")
        val logo = mediaId(logoPath, "logo")
        act { api.patch("/v1/washes/$washId", body {
            put("description", description); put("hours", hours)
            cover?.let { put("coverMediaId", it) }; logo?.let { put("logoMediaId", it) }
        }) }
    }

    override suspend fun removeWashCover(washId: String) {
        act { api.delete("/v1/washes/$washId/cover") }
    }

    private fun JsonObjectBuilder.service(name: String, description: String, price: Int, durationMinutes: Int, extra: Boolean) {
        put("name", name); put("description", description); put("price", price); put("durationMinutes", durationMinutes); put("extra", extra)
    }

    override suspend fun updateServiceInfo(id: String, name: String, description: String, price: Int, durationMinutes: Int, extra: Boolean, enabled: Boolean) {
        act { api.patch("/v1/services/$id", body { service(name, description, price, durationMinutes, extra); put("enabled", enabled) }) }
    }

    override suspend fun toggleFavorite(washId: String) = settings.toggleFavorite(washId)

    override suspend fun addService(washId: String, name: String, description: String, price: Int, durationMinutes: Int, extra: Boolean): Service =
        call { api.post("/v1/washes/$washId/services", body { service(name, description, price, durationMinutes, extra) }) }

    override suspend fun updateLoyaltyRules(cashbackPercent: Int, maxSpendPercent: Int, validityDays: Int) {
        act { api.put("/v1/loyalty-rules", body {
            put("cashbackPercent", cashbackPercent); put("maxSpendPercent", maxSpendPercent); put("validityDays", validityDays)
        }) }
    }

    override suspend fun saveSubscriptionPlan(id: String?, title: String, visits: Int, price: Int, validityDays: Int, maxVisitTotal: Int,
        active: Boolean): SubscriptionPlan {
        val plan = body {
            put("title", title); put("visits", visits); put("price", price); put("validityDays", validityDays)
            put("maxVisitTotal", maxVisitTotal); put("active", active)
        }
        return call { if (id == null) api.post("/v1/subscription-plans", plan) else api.patch("/v1/subscription-plans/$id", plan) }
    }

    override suspend fun addEmployee(washId: String, name: String, position: String, phone: String): Employee =
        call { api.post("/v1/washes/$washId/employees", body { put("name", name); put("position", position); put("phone", phone) }) }

    override suspend fun setEmployeeActive(id: String, active: Boolean) {
        act { api.post("/v1/employees/$id/active", body { put("active", active) }) }
    }

    override suspend fun setWashPublished(id: String, published: Boolean) {
        act { api.post("/v1/washes/$id/published", body { put("published", published) }) }
    }

    override suspend fun resolveComplaint(id: String) {
        act { api.post("/v1/complaints/$id/resolve") }
    }

    override suspend fun decideReceipt(id: String, approve: Boolean) {
        act { api.post("/v1/receipts/$id/decision", body { put("approve", approve) }) }
    }

    override suspend fun submitReceipt(washId: String, amount: Int, photoPath: String?): ReceiptClaim {
        val photo = mediaId(photoPath, "receipt")
        return call { api.post("/v1/receipts", body { put("washId", washId); put("amount", amount); photo?.let { put("photoMediaId", it) } }) }
    }

    override suspend fun purchaseSubscription(planId: String): Subscription {
        val id = pay(body { put("kind", "subscription"); put("planId", planId) })
        return state.value.subscriptions.find { it.id == id } ?: error("Абонемент оплачен и появится в кошельке через минуту")
    }

    override suspend fun activateNetwork(name: String): WashNetwork {
        val id = pay(body { put("kind", "network"); put("networkName", name) })
        return state.value.networks.find { it.id == id } ?: error("Оплата прошла, сеть подключится через минуту")
    }

    /**
     * Оплата: сервер создаёт платёж, приложение открывает страницу оплаты (ЮKassa или тестовый шлюз),
     * а после возвращения пользователя спрашивает статус. Возвращает id выданного абонемента или сети.
     */
    private suspend fun pay(request: JsonObject): String {
        val payment = api.json.decodeFromString<PaymentResponse>(api.post("/v1/payments", request))
        checkout.emit(payment.confirmationUrl)
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        // Страница оплаты закрывает приложение; ждём, пока пользователь вернётся.
        withTimeoutOrNull(30_000) { lifecycle.currentStateFlow.first { !it.isAtLeast(Lifecycle.State.STARTED) } }
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
        repeat(6) { attempt ->
            val status = api.json.decodeFromString<PaymentResponse>(api.get("/v1/payments/${payment.id}"))
            when (status.status) {
                "succeeded" -> {
                    refreshQuietly()
                    return status.resultId ?: error("Оплата прошла. Данные обновятся через минуту")
                }
                "canceled" -> throw ApiException(402, "Оплата отменена")
            }
            if (attempt < 5) delay(1_500)
        }
        throw ApiException(408, "Оплата ещё не подтверждена. Если деньги списались, покупка появится в течение пары минут")
    }

    override suspend fun useSubscription(appointmentId: String, subscriptionId: String): Appointment =
        call { api.post("/v1/appointments/$appointmentId/subscription", body { put("subscriptionId", subscriptionId) }) }

    override suspend fun exportOperationsCsv(): String = api.get("/v1/operations.csv")

    /** `media:<id>` → файл в кэше приложения; скачивается один раз. */
    private suspend fun cachedMedia(path: String): String? = withContext(Dispatchers.IO) {
        val id = path.removePrefix(MediaFiles.PREFIX)
        if (!id.matches(Regex("media-[0-9a-f-]{36}"))) return@withContext null
        val file = File(context.cacheDir, "media/$id").also { it.parentFile?.mkdirs() }
        if (file.isFile || api.download("/v1/media/$id", file)) file.path else null
    }
}
