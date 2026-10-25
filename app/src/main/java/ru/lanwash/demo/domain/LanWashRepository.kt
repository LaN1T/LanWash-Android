package ru.lanwash.demo.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

interface LanWashRepository {
    val snapshot: Flow<AppSnapshot>
    /** Заново загрузить данные (client и business — с сервера). В demo данные всегда на устройстве. */
    suspend fun refresh() {}
    /** Страницы оплаты, которые нужно открыть пользователю (client и business). */
    val checkoutUrls: Flow<String> get() = emptyFlow()
    suspend fun signInDemo(role: Role)
    /** Отзывы мойки, новые сверху. */
    suspend fun reviews(washId: String): List<Review>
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
    suspend fun addCar(brand: String, model: String, plate: String, region: String): Car
    suspend fun setDefaultCar(id: String)
    suspend fun deleteCar(id: String)
    val submittedApplicationIds: Flow<Set<String>>
    suspend fun submitWashApplication(contactName: String, phone: String, washName: String, address: String, posts: Int,
        services: List<WashApplicationService>, logoPath: String?, photoPaths: List<String>,
        description: String = "", coverPath: String? = null): WashApplication
    suspend fun decideWashApplication(id: String, approve: Boolean, reason: String = "", latitude: Double? = null, longitude: Double? = null)
    suspend fun updateWashProfile(washId: String, description: String, hours: String, coverPath: String?, logoPath: String?)
    suspend fun removeWashCover(washId: String)
    suspend fun updateServiceInfo(id: String, name: String, description: String, price: Int, durationMinutes: Int, extra: Boolean, enabled: Boolean)
    val favoriteWashIds: Flow<Set<String>>
    suspend fun toggleFavorite(washId: String)
    suspend fun addService(washId: String, name: String, description: String, price: Int, durationMinutes: Int, extra: Boolean): Service
    /** subscriptionPrice — цена абонемента на 10 моек, ₽; 0 снимает абонемент с продажи. */
    suspend fun updateLoyaltyRules(cashbackPercent: Int, maxSpendPercent: Int, validityDays: Int, subscriptionPrice: Int)
    suspend fun addEmployee(washId: String, name: String, position: String, phone: String = "", temporaryPassword: String = "LanWash2026!"): Employee
    suspend fun setEmployeeActive(id: String, active: Boolean)
    suspend fun setWashPublished(id: String, published: Boolean)
    suspend fun resolveComplaint(id: String)
    suspend fun decideReceipt(id: String, approve: Boolean)
    suspend fun submitReceipt(washId: String, amount: Int, photoPath: String? = null): ReceiptClaim
    suspend fun purchaseSubscription(ownerId: String): Subscription
    /** An empty subscriptionId switches the appointment back to payment at the wash. */
    suspend fun useSubscription(appointmentId: String, subscriptionId: String): Appointment
    suspend fun activateNetwork(name: String): WashNetwork
    suspend fun exportOperationsCsv(): String
}
