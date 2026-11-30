package ru.lanwash.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import ru.lanwash.Edition
import ru.lanwash.domain.*
import ru.lanwash.notifications.ReminderCoordinator
import javax.inject.Inject

@HiltViewModel
class AppViewModel @Inject constructor(private val repository: LanWashRepository, private val reminders: ReminderCoordinator) : ViewModel() {
    val backend: LanWashRepository get() = repository
    val state = repository.snapshot.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSnapshot())
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()
    private val _bookingId = MutableStateFlow<String?>(null)
    val bookingId = _bookingId.asStateFlow()
    val submittedApplicationIds = repository.submittedApplicationIds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    val favoriteWashIds = repository.favoriteWashIds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    private val _pendingAccounts = MutableStateFlow<List<User>>(emptyList())
    val pendingAccounts = _pendingAccounts.asStateFlow()
    fun signIn(phone: String, password: String) = action {
        val accounts = repository.signIn(phone, password)
        // Один аккаунт: вход уже выполнен, аккаунт чужой роли выведет проверка в init.
        if (accounts.size < 2) return@action
        // На одном номере могут быть клиент и владелец: выбирать можно только роли этого приложения.
        val allowed = Edition.allowed(accounts)
        when (allowed.size) {
            0 -> error(Edition.wrongRoleMessage)
            1 -> repository.signInAs(allowed.single().id)
            else -> _pendingAccounts.value = allowed
        }
    }
    fun signInAs(userId: String) = action {
        repository.signInAs(userId)
        _pendingAccounts.value = emptyList()
    }
    fun dismissAccountPicker() { _pendingAccounts.value = emptyList() }

    private val _ownerCredentials = MutableStateFlow<Map<String, OwnerCredentials>>(emptyMap())
    /**
     * Выданные пароли владельцев по id заявки. Только в памяти ViewModel: переживают поворот экрана,
     * но не попадают ни на диск, ни в сохранённое состояние экрана.
     */
    val ownerCredentials = _ownerCredentials.asStateFlow()
    /** Заявитель получает логин и пароль по заявке — сервер выдаёт их один раз. */
    fun claimOwnerCredentials(applicationId: String) = action {
        // this — репозиторий (получатель блока action).
        val credentials = this.claimOwnerCredentials(applicationId)
        _ownerCredentials.update { it + (applicationId to credentials) }
    }
    /** Администратор выдаёт владельцу новый временный пароль. */
    fun resetOwnerPassword(applicationId: String, onSuccess: () -> Unit = {}) = action(onSuccess) {
        val credentials = this.resetOwnerPassword(applicationId)
        _ownerCredentials.update { it + (applicationId to credentials) }
    }

    private val _clientPass = MutableStateFlow<ClientPass?>(null)
    /** Суточный код личного QR. Только в памяти: на диск не попадает, после перезапуска загружается заново. */
    val clientPass = _clientPass.asStateFlow()
    suspend fun loadClientPass(): ClientPass = repository.clientPass().also { _clientPass.value = it }

    /** История старше снимка (`/v1/history`). */
    suspend fun olderOperations(before: Long): HistoryPage<WalletOperation> = repository.olderOperations(before)
    suspend fun olderAppointments(before: Long): HistoryPage<Appointment> = repository.olderAppointments(before)
    suspend fun reviews(washId: String): List<Review> = repository.reviews(washId)
    init {
        viewModelScope.launch {
            // Роль, которой нет в этом приложении (вход по номеру, сохранённая сессия), сразу выходит с объяснением.
            repository.snapshot.map { it.currentUser }.distinctUntilChangedBy { it?.id }.collect { user ->
                // Выданные пароли не переживают вход или выход: после входа владельцу они больше не нужны.
                if (user != null) _ownerCredentials.value = emptyMap()
                // QR кассы принадлежит аккаунту: при смене аккаунта или выходе он забывается.
                _clientPass.value = null
                if (user == null || Edition.allows(user.role)) return@collect
                _error.value = Edition.wrongRoleMessage
                try { repository.signOut() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { /* Экран входа уже показан: LanWashApp не открывает чужую роль. */ }
            }
        }
        viewModelScope.launch {
            repository.snapshot.filter { it.ready && it.loadError == null }
                .distinctUntilChangedBy { snapshot ->
                    Triple(snapshot.currentUserId, snapshot.currentUser?.role,
                        snapshot.appointments.map { Triple(it.id, it.status, it.startAt) })
                }.collect { snapshot ->
                    try { withContext(Dispatchers.IO) { reminders.reconcile(snapshot) } }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { /* Если система не дала запланировать напоминание, данные записи всё равно доступны. */ }
                }
        }
    }
    fun reconcileReminders() {
        viewModelScope.launch {
            try {
                val snapshot = repository.snapshot.first { it.ready }
                withContext(Dispatchers.IO) { reminders.reconcile(snapshot) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* Повторим при следующем возврате в приложение. */ }
        }
    }
    /** Страницы оплаты для Custom Tab (client и business). */
    val checkoutUrls = repository.checkoutUrls
    /**
     * Опрос, пока приложение на экране: LanWashApp вызывает его внутри repeatOnLifecycle(STARTED), в фоне цикл отменяется.
     * Снимок запрашивается с ETag: если данные не изменились, сервер отвечает 304 и экран не перерисовывается.
     * После ошибок пауза растёт до 5 минут, первый успешный ответ возвращает 30 секунд.
     */
    suspend fun pollWhileVisible() {
        var failures = 0
        while (true) {
            failures = try {
                repository.refresh()
                0
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { failures + 1 }
            delay(RefreshPolicy.delayAfter(failures))
        }
    }

    private var refreshing = false
    /** Тихое обновление с сервера по «Повторить». */
    fun refresh() {
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            try { repository.refresh() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { /* Остаются последние данные; следующее обновление повторит запрос. */ }
            finally { refreshing = false }
        }
    }
    private val _pulling = MutableStateFlow(false)
    /** Обновление свайпом вниз: индикатор держится, пока не придёт свежий снимок. */
    val pulling: kotlinx.coroutines.flow.StateFlow<Boolean> = _pulling

    fun pullRefresh() {
        if (_pulling.value) return
        _pulling.value = true
        viewModelScope.launch {
            try {
                repository.refresh()
                delay(350)
            }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) { _error.value = e.message ?: "Не удалось обновить данные" }
            finally { _pulling.value = false }
        }
    }

    fun clearError() { _error.value = null }
    fun resetBooking() { _bookingId.value = null; clearError() }
    fun fail(message: String) { _error.value = message }
    fun action(onSuccess: () -> Unit = {}, block: suspend LanWashRepository.() -> Unit): Boolean {
        if (_loading.value) {
            _error.value = "Дождитесь завершения текущего действия и попробуйте снова"
            return false
        }
        // Действие занимается сразу, синхронно: второе нажатие не поставит в очередь ещё одно изменение.
        _loading.value = true
        _error.value = null
        viewModelScope.launch {
            try { repository.block(); onSuccess() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (e: Exception) { _error.value = e.message ?: "Не удалось выполнить действие" }
            finally { _loading.value = false }
        }
        return true
    }
    fun book(washId: String, carId: String, services: List<String>, startAt: Long, bonus: Int, onCreated: (Appointment) -> Unit) = action {
        val booking = createAppointment(washId, carId, services, startAt, bonus)
        _bookingId.value = booking.id; onCreated(booking)
    }
}
