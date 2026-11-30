package ru.lanwash.domain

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
    /** Заполнен только у собственного отзыва клиента: по нему приложение предлагает отзыв изменить. */
    val userId: String? = null,
    val replyText: String = "",
    val replyAt: Long? = null,
    val replyBy: String = "",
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

/** Почему отменена запись. Пустая строка — записи, отменённые до появления причин. */
object CancelReason {
    const val CLIENT = "CLIENT"
    const val WASH = "WASH"
    /** Клиент не заехал в бокс в течение [NO_SHOW_MINUTES] после начала записи. */
    const val NO_SHOW = "NO_SHOW"
    /** Ожидающая запись прошедшего дня. */
    const val EXPIRED = "EXPIRED"
    const val NO_SHOW_MINUTES = 20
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
    /** Когда сотрудник отметил «Заехал в бокс». */
    val arrivedAt: Long? = null,
    /** [CancelReason] у отменённой записи. */
    val cancelReason: String = "",
    /** Визит без записи, проведённый по личному QR клиента: без поста и автомобиля. */
    val walkIn: Boolean = false,
) {
    val moneyPaid: Int get() = if (subscriptionId != null) 0 else total - bonusSpend
    /** Без отметки заезда запись отменится в этот момент. */
    val noShowAt: Long get() = startAt + CancelReason.NO_SHOW_MINUTES * 60_000L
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
    /** Только для совместимости с сервером и версиями до 1.4: абонементы теперь — [SubscriptionPlan]. */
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
    /**
     * Пароль нового владельца — только от сервера до версии с одноразовой выдачей. Сейчас пароль выдаётся
     * один раз через [OwnerCredentials]. В кэш на диске не сохраняется.
     */
    val temporaryPassword: String = "",
    val description: String = "",
    val coverPath: String? = null,
    /** Сервер: заявка одобрена для нового владельца, пароль ещё не выдан и не истёк — его можно получить на этом телефоне. */
    val credentialsReady: Boolean = false,
)

/** Страница истории старше снимка (`GET /v1/history/...`): [next] — курсор следующей страницы, null — это всё. */
@Serializable
data class HistoryPage<T>(val items: List<T> = emptyList(), val next: Long? = null)

/** Логин и временный пароль нового владельца. Показывается один раз и хранится только в памяти. */
@Serializable
data class OwnerCredentials(val phone: String, val temporaryPassword: String)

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
    /** Выданный пароль; владелец видит его, пока сотрудник не сменит пароль. В кэш на диске не сохраняется. */
    val temporaryPassword: String = "",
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
    val planId: String? = null,
    val totalVisits: Int = 10,
    /** Абонемент покрывает одну основную услугу без дополнительных не дороже этой суммы, ₽. */
    val maxVisitTotal: Int = 800,
)

/** Абонемент, который продаёт сеть. Его настраивает владелец в программе лояльности. */
@Serializable
data class SubscriptionPlan(
    val id: String,
    val ownerId: String,
    val title: String,
    val visits: Int,
    val price: Int,
    val validityDays: Int,
    val maxVisitTotal: Int,
    val active: Boolean = true,
    val createdAt: Long = 0L,
) {
    companion object {
        const val MAX_ACTIVE = 10
        fun validate(title: String, visits: Int, price: Int, validityDays: Int, maxVisitTotal: Int) {
            require(title.trim().length in 2..60 && title.none { it.isISOControl() }) { "Название абонемента — от 2 до 60 символов" }
            require(visits in 1..100) { "Количество моек — от 1 до 100" }
            require(price in 100..100_000) { "Цена абонемента — от 100 до 100 000 ₽" }
            require(validityDays in 1..365) { "Срок действия — от 1 до 365 дней" }
            require(maxVisitTotal in 100..100_000) { "Стоимость одной мойки — от 100 до 100 000 ₽" }
        }
    }
}

/**
 * Личный QR клиента для кассы: `lanwash:pass:<userId>.<yyyymmdd>.<подпись>`. Код одинаков на всех устройствах аккаунта
 * (Android и сайт), меняется в полночь по Москве и после смены пароля. Хранится только в памяти.
 */
@Serializable
data class ClientPass(val code: String, val validUntil: Long)

/** Клиент по личному QR — для визита без записи на кассе. */
@Serializable
data class ClientCard(
    val users: List<User> = emptyList(),
    val bonusLots: List<BonusLot> = emptyList(),
    val subscriptions: List<Subscription> = emptyList(),
    val appointments: List<Appointment> = emptyList(),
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
    val validUntil: Long = 0,
    val billingPeriod: NetworkPeriod = NetworkPeriod.ONE_TIME,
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
    /** Отзывы гостей; полный список мойки загружается отдельно (LanWashRepository.reviews). */
    val reviews: List<Review> = emptyList(),
    val subscriptionPlans: List<SubscriptionPlan> = emptyList(),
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
    fun plansFor(ownerId: String): List<SubscriptionPlan> =
        subscriptionPlans.filter { it.ownerId == ownerId && it.active }.sortedWith(compareBy<SubscriptionPlan> { it.price }.thenBy { it.createdAt })
    /** Клиент был в мойке: оплаченная запись или принятый чек — можно оставить отзыв. */
    fun visited(userId: String, washId: String): Boolean =
        appointments.any { it.userId == userId && it.washId == washId && it.status == AppointmentStatus.COMPLETED } ||
            receiptClaims.any { it.userId == userId && it.washId == washId && it.approved == true }
}
