package ru.lanwash.demo.domain

import kotlinx.serialization.Serializable

@Serializable
enum class Role(val title: String) {
    CLIENT("Клиент"), OWNER("Владелец"), EMPLOYEE("Сотрудник"), ADMIN("Администратор")
}

@Serializable
enum class ThemeMode(val title: String) {
    SYSTEM("Как на устройстве"), LIGHT("Светлая"), DARK("Тёмная")
}

@Serializable
data class User(
    val id: String,
    val name: String,
    val phone: String,
    val role: Role,
    val ownerId: String? = null,
    val washId: String? = null,
    val taxId: String = "",
)

@Serializable
data class Wash(
    val id: String,
    val ownerId: String,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val posts: Int,
    val freePosts: Int,
    val rating: Double,
    val reviewCount: Int,
    val distanceKm: Double,
    val hours: String = "08:00–22:00",
    val published: Boolean = true,
    val open: Boolean = true,
    val logoPath: String? = null,
    val description: String = "",
    val coverPath: String? = null,
)

/** Отзыв гостя о мойке. Общий рейтинг и число оценок мойки — в [Wash.rating] и [Wash.reviewCount]. */
@Serializable
data class Review(
    val id: String,
    val washId: String,
    val author: String,
    val rating: Int,
    val createdAt: Long,
    val text: String,
)

@Serializable
data class Service(
    val id: String,
    val washId: String,
    val name: String,
    val description: String,
    val price: Int,
    val durationMinutes: Int,
    val extra: Boolean = false,
    val enabled: Boolean = true,
)

@Serializable
data class Car(
    val id: String,
    val userId: String,
    val brand: String,
    val model: String,
    val plate: String,
    val region: String,
    val isDefault: Boolean = false,
) {
    val title: String get() = "$brand $model"
    val fullPlate: String get() = "$plate $region"
}

@Serializable
enum class AppointmentStatus(val title: String) {
    EXPECTED("Ожидается"), COMPLETED("Завершено"), CANCELLED("Отменено")
}

@Serializable
data class BookedService(val id: String, val name: String, val price: Int)

@Serializable
data class Appointment(
    val id: String,
    val userId: String,
    val washId: String,
    val carId: String,
    val serviceIds: List<String>,
    val startAt: Long,
    val durationMinutes: Int,
    val total: Int,
    val bonusSpend: Int = 0,
    val cashback: Int = 0,
    val status: AppointmentStatus = AppointmentStatus.EXPECTED,
    val post: Int = 1,
    val completedAt: Long? = null,
    val serviceQuotes: List<BookedService> = emptyList(),
    val carTitle: String = "",
    val carPlate: String = "",
    val carRegion: String = "",
    val subscriptionId: String? = null,
    val loyaltyRulesQuote: LoyaltyRules? = null,
) {
    val moneyPaid: Int get() = if (subscriptionId != null) 0 else total - bonusSpend
}

@Serializable
data class BonusLot(
    val id: String,
    val userId: String,
    val ownerId: String,
    val amount: Int,
    val remaining: Int,
    val expiresAt: Long,
    val createdAt: Long,
)

@Serializable
enum class OperationType(val title: String) {
    CASHBACK("Кешбэк"), SPEND("Списание бонусов"), EXPIRED("Срок истёк"), PAYMENT("Оплата"), TOP_UP("Пополнение сессии")
}

@Serializable
enum class PaymentChannel(val title: String) {
    UNKNOWN("Не указан"), APPLICATION("Приложение"), TERMINAL("Терминал"), CASHIER("Касса"),
    CASH("Наличные"), CASHIER_CARD("Карта на кассе"), SUBSCRIPTION("Абонемент"), RECEIPT("Чек"), SYSTEM("Система")
}

@Serializable
data class WalletOperation(
    val id: String,
    val userId: String,
    val ownerId: String,
    val type: OperationType,
    val amount: Int,
    val createdAt: Long,
    val description: String,
    val sourceId: String,
    val washId: String? = null,
    val actorUserId: String? = null,
    val paymentChannel: PaymentChannel = PaymentChannel.UNKNOWN,
)

@Serializable
data class LoyaltyRules(
    val ownerId: String,
    val cashbackPercent: Int = 10,
    val maxSpendPercent: Int = 30,
    val validityDays: Int = 90,
    /** Цена абонемента на 10 базовых моек, ₽. Её задаёт владелец; 0 — абонемент не продаётся. */
    val subscriptionPrice: Int = 0,
)

@Serializable
enum class ApplicationStatus(val title: String) {
    PENDING("На рассмотрении"), APPROVED("Одобрена"), REJECTED("Отклонена")
}

@Serializable
data class WashApplicationService(val name: String, val price: Int, val description: String = "", val extra: Boolean = false, val durationMinutes: Int = 0)

@Serializable
data class WashApplication(
    val id: String,
    val contactName: String,
    val phone: String,
    val washName: String,
    val address: String,
    val posts: Int,
    val services: List<WashApplicationService>,
    val logoPath: String? = null,
    val photoPaths: List<String> = emptyList(),
    val status: ApplicationStatus = ApplicationStatus.PENDING,
    val rejectionReason: String = "",
    val createdAt: Long = 0L,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val washId: String? = null,
    val existingOwnerId: String? = null,
    val temporaryPassword: String = "",
    val description: String = "",
    val coverPath: String? = null,
)

@Serializable
data class Complaint(
    val id: String,
    val washId: String,
    val title: String,
    val description: String,
    val createdAt: Long,
    val resolved: Boolean = false,
)

@Serializable
data class Employee(
    val id: String,
    val ownerId: String,
    val washId: String,
    val name: String,
    val position: String,
    val active: Boolean = true,
    val phone: String = "",
    val userId: String = id,
)

@Serializable
data class ReceiptClaim(
    val id: String,
    val userId: String,
    val washId: String,
    val amount: Int,
    val createdAt: Long,
    val approved: Boolean? = null,
    val photoPath: String? = null,
    val approvedAt: Long? = null,
    val cashback: Int = 0,
)

@Serializable
data class Subscription(
    val id: String,
    val userId: String,
    val ownerId: String,
    val title: String,
    val remainingVisits: Int,
    val expiresAt: Long,
)

@Serializable
data class WashNetwork(
    val id: String,
    val ownerId: String,
    val name: String,
    val price: Int,
    val washCount: Int,
    val createdAt: Long,
    val active: Boolean = true,
)

@Serializable
data class AppSnapshot(
    val users: List<User> = emptyList(),
    val washes: List<Wash> = emptyList(),
    val services: List<Service> = emptyList(),
    val cars: List<Car> = emptyList(),
    val appointments: List<Appointment> = emptyList(),
    val bonusLots: List<BonusLot> = emptyList(),
    val operations: List<WalletOperation> = emptyList(),
    val rules: List<LoyaltyRules> = emptyList(),
    val washApplications: List<WashApplication> = emptyList(),
    val complaints: List<Complaint> = emptyList(),
    val employees: List<Employee> = emptyList(),
    val receiptClaims: List<ReceiptClaim> = emptyList(),
    val subscriptions: List<Subscription> = emptyList(),
    val networks: List<WashNetwork> = emptyList(),
    /** Отзывы гостей. Только для чтения: приходят из SeedData при каждом запуске и в базе не хранятся. */
    val reviews: List<Review> = emptyList(),
    val currentUserId: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val ready: Boolean = false,
    val loadError: String? = null,
) {
    val currentUser: User? get() = users.find { it.id == currentUserId }
    fun walletBalance(userId: String, ownerId: String, now: Long): Int =
        bonusLots.filter { it.userId == userId && it.ownerId == ownerId && it.expiresAt > now }.sumOf { it.remaining }
    fun availableBonusBalance(userId: String, ownerId: String, now: Long): Int {
        val reserved = appointments.filter { booking -> booking.userId == userId && booking.isReservationActive(now) &&
            washes.any { it.id == booking.washId && it.ownerId == ownerId } }.sumOf { it.bonusSpend }
        return (walletBalance(userId, ownerId, now) - reserved).coerceAtLeast(0)
    }
    fun rulesFor(ownerId: String): LoyaltyRules = rules.find { it.ownerId == ownerId } ?: LoyaltyRules(ownerId)
}
