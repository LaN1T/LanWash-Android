package ru.lanwash.domain

import kotlinx.coroutines.flow.Flow

interface LanWashRepository {
    val snapshot: Flow<AppSnapshot>
    /** Заново загрузить снимок с сервера. */
    suspend fun refresh()
    /** Страницы оплаты, которые нужно открыть пользователю. */
    val checkoutUrls: Flow<String>
    /** Отзывы мойки, новые сверху. */
    suspend fun reviews(washId: String): List<Review>
    /** Отзыв клиента после визита; повторный отзыв заменяет прежний. */
    suspend fun submitReview(washId: String, rating: Int, text: String): Review
    /**
     * Возвращает аккаунт, под которым выполнен вход. Если пароль подошёл к нескольким аккаунтам номера
     * (клиент и владелец), возвращает только их и не входит: выбор завершает [signInAs].
     */
    suspend fun signIn(phone: String, password: String): List<User>
    /** Вход в один из аккаунтов, предложенных последним [signIn]; другой аккаунт или повторный вызов отклоняются. */
    suspend fun signInAs(userId: String)
    suspend fun register(name: String, phone: String, password: String)
    suspend fun signOut()
    suspend fun setTheme(mode: ThemeMode)
    suspend fun updateProfile(name: String, phone: String)
    suspend fun changePassword(currentPassword: String, newPassword: String)
    suspend fun createAppointment(washId: String, carId: String, serviceIds: List<String>, startAt: Long, bonusSpend: Int = 0): Appointment
    suspend fun cancelAppointment(id: String)
    suspend fun completeAppointment(id: String, expectedMoneyPaid: Int? = null,
        paymentChannel: PaymentChannel = PaymentChannel.CASHIER, expectedQuote: AppointmentPaymentQuote? = null): Appointment
    /** «Заехал в бокс»; false снимает ошибочную отметку. Без отметки запись отменяется через 20 минут после начала. */
    suspend fun setArrived(appointmentId: String, arrived: Boolean): Appointment
    /** Клиент: суточный код личного QR. */
    suspend fun clientPass(): ClientPass
    /** Кассир: клиент по суточному коду личного QR (имя, бонусы и абонементы в сети) для визита без записи. */
    suspend fun resolveClientPass(code: String): User
    /** Кассир: клиент по постоянному QR `lanwash:client:<id>` из приложений по 1.4 включительно, пока сервер его принимает. */
    suspend fun loadClient(userId: String): User
    /**
     * Визит без записи: сотрудник выбирает услуги и принимает оплату, клиенту начисляется кешбэк.
     * [pass] — отсканированный суточный код: тогда сервер проверяет его ещё раз, а не доверяет [clientId].
     */
    suspend fun completeWalkIn(clientId: String, serviceIds: List<String>, bonusSpend: Int, paymentChannel: PaymentChannel,
        subscriptionId: String? = null, pass: String? = null): Appointment
    suspend fun addCar(brand: String, model: String, plate: String, region: String): Car
    suspend fun setDefaultCar(id: String)
    suspend fun deleteCar(id: String)
    val submittedApplicationIds: Flow<Set<String>>
    suspend fun submitWashApplication(contactName: String, phone: String, washName: String, address: String, posts: Int,
        services: List<WashApplicationService>, logoPath: String?, photoPaths: List<String>,
        description: String = "", coverPath: String? = null): WashApplication
    suspend fun decideWashApplication(id: String, approve: Boolean, reason: String = "", latitude: Double? = null, longitude: Double? = null)
    /**
     * Логин и временный пароль нового владельца по одобренной заявке с этого телефона ([WashApplication.credentialsReady]).
     * Сервер выдаёт пароль один раз; ключ получения удаляется.
     */
    suspend fun claimOwnerCredentials(applicationId: String): OwnerCredentials
    /** Администратор: новый временный пароль владельцу из заявки. Старый перестаёт работать, сессии владельца закрываются. */
    suspend fun resetOwnerPassword(applicationId: String): OwnerCredentials
    /** Администратор исправляет заявку до решения. */
    suspend fun updateWashApplication(id: String, contactName: String, washName: String, address: String, posts: Int, description: String)
    /** Администратор исправляет данные мойки, в том числе опубликованной. */
    suspend fun adminUpdateWash(id: String, name: String, address: String, latitude: Double, longitude: Double, posts: Int, hours: String, description: String)
    suspend fun updateWashProfile(washId: String, description: String, hours: String, coverPath: String?, logoPath: String?)
    suspend fun removeWashCover(washId: String)
    suspend fun updateServiceInfo(id: String, name: String, description: String, price: Int, durationMinutes: Int, extra: Boolean, enabled: Boolean)
    val favoriteWashIds: Flow<Set<String>>
    suspend fun toggleFavorite(washId: String)
    suspend fun addService(washId: String, name: String, description: String, price: Int, durationMinutes: Int, extra: Boolean): Service
    suspend fun updateLoyaltyRules(cashbackPercent: Int, maxSpendPercent: Int, validityDays: Int)
    /** Новый абонемент сети (id = null) или изменение существующего; active = false снимает с продажи. */
    suspend fun saveSubscriptionPlan(id: String?, title: String, visits: Int, price: Int, validityDays: Int, maxVisitTotal: Int,
        active: Boolean = true): SubscriptionPlan
    /** Временный пароль придумывает сервер: он приходит в [Employee.temporaryPassword]. */
    suspend fun addEmployee(washId: String, name: String, position: String, phone: String = ""): Employee
    suspend fun setEmployeeActive(id: String, active: Boolean)
    suspend fun setWashPublished(id: String, published: Boolean)
    suspend fun resolveComplaint(id: String)
    suspend fun decideReceipt(id: String, approve: Boolean)
    suspend fun submitReceipt(washId: String, amount: Int, photoPath: String? = null): ReceiptClaim
    suspend fun purchaseSubscription(planId: String): Subscription
    /** Пустой subscriptionId возвращает запись к оплате на мойке. */
    suspend fun useSubscription(appointmentId: String, subscriptionId: String): Appointment
    suspend fun activateNetwork(name: String): WashNetwork
    suspend fun createNetworkInvoice(period: NetworkPeriod): NetworkInvoice
    suspend fun schedule(washId: String, from: String, to: String): ScheduleResponse
    suspend fun scheduleClient(washId: String, phone: String): ScheduleClientResponse
    suspend fun createManagedAppointment(washId: String, clientId: String, carId: String, serviceIds: List<String>, startAt: Long, post: Int): Appointment
    suspend fun rescheduleAppointment(appointmentId: String, startAt: Long, post: Int): Appointment
    suspend fun setAvailability(employeeId: String, day: String, status: AvailabilityStatus, startMinute: Int?, endMinute: Int?, note: String): EmployeeAvailability
    suspend fun deleteAvailability(employeeId: String, day: String)
    suspend fun ownerReviews(): List<Review>
    suspend fun replyReview(reviewId: String, text: String): Review
    suspend fun networkInvoices(): List<NetworkInvoice>
    suspend fun markNetworkInvoicePaid(invoiceId: String): NetworkInvoice
    suspend fun exportOperationsCsv(): String
    /**
     * История старше снимка: сервер отдаёт в снимке последний год (не больше 1000 записей), более старое — страницами.
     * Операции кошелька старше [before] (мс), новые сверху. Права — как у снимка.
     */
    suspend fun olderOperations(before: Long, limit: Int = HISTORY_PAGE): HistoryPage<WalletOperation>
    /** Записи с началом раньше [before] (мс), новые сверху. */
    suspend fun olderAppointments(before: Long, limit: Int = HISTORY_PAGE): HistoryPage<Appointment>

    companion object {
        const val HISTORY_PAGE = 50
    }
}
