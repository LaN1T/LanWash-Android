package ru.lanwash.demo.domain

import kotlinx.coroutines.flow.Flow

interface LanWashRepository {
    val snapshot: Flow<AppSnapshot>
    /** Заново загрузить данные (client и business — с сервера). В demo данные всегда на устройстве. */
    suspend fun refresh() {}
    suspend fun signInDemo(role: Role)
    /** Отзывы мойки, новые сверху. */
    suspend fun reviews(washId: String): List<Review>
    /** Отзыв клиента после визита; повторный отзыв заменяет прежний. */
    suspend fun submitReview(washId: String, rating: Int, text: String): Review
    /** Returns the signed-in account, or all matching candidates without signing in when several share the phone. */
    suspend fun signIn(phone: String, password: String): List<User>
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
    /** Подгрузить клиента по личному QR (имя, бонусы и абонементы в сети) для визита без записи. */
    suspend fun loadClient(userId: String): User
    /** Визит без записи: сотрудник выбирает услуги и принимает оплату, клиенту начисляется кешбэк. */
    suspend fun completeWalkIn(clientId: String, serviceIds: List<String>, bonusSpend: Int, paymentChannel: PaymentChannel,
        subscriptionId: String? = null): Appointment
    suspend fun addCar(brand: String, model: String, plate: String, region: String): Car
    suspend fun setDefaultCar(id: String)
    suspend fun deleteCar(id: String)
    val submittedApplicationIds: Flow<Set<String>>
    suspend fun submitWashApplication(contactName: String, phone: String, washName: String, address: String, posts: Int,
        services: List<WashApplicationService>, logoPath: String?, photoPaths: List<String>,
        description: String = "", coverPath: String? = null): WashApplication
    suspend fun decideWashApplication(id: String, approve: Boolean, reason: String = "", latitude: Double? = null, longitude: Double? = null)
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
    /** Demo-покупка без сервера. В production абонемент выдаёт кассир после оплаты на месте. */
    suspend fun purchaseSubscription(planId: String): Subscription = error("Покупка абонемента доступна на мойке")
    suspend fun activateSubscription(clientId: String, planId: String, requestId: String, paymentChannel: PaymentChannel): Subscription
    /** An empty subscriptionId switches the appointment back to payment at the wash. */
    suspend fun useSubscription(appointmentId: String, subscriptionId: String): Appointment
    suspend fun activateNetwork(name: String): WashNetwork
    suspend fun exportOperationsCsv(): String
}
