package ru.lanwash.demo.data

import java.time.Instant
import ru.lanwash.demo.domain.*

internal object DemoData {
    const val DEMO_PASSWORD = "LanWash2026!"

    fun create(now: Long): AppSnapshot {
        val zone = WashTime.zone
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun at(days: Long, hour: Int) = today.plusDays(days).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        val users = listOf(
            User("client", "Евгений", "+79851955116", Role.CLIENT),
            User("owner", "Алексей Морозов", "+79000000002", Role.OWNER, ownerId = "owner", taxId = "7700000009"),
            User("employee", "Анна Соколова", "+79000000003", Role.EMPLOYEE, ownerId = "owner", washId = "arbat"),
            User("admin", "Администратор", "+79000000004", Role.ADMIN),
            User("client-2", "Мария", "+79000000005", Role.CLIENT),
        )
        val washes = listOf(
            Wash("arbat", "owner", "Чистый город · Арбат", "Москва, Никитский бульвар, 12", WashType.COMBINED,
                55.7556, 37.6002, 4, 2, 4.8, 126, 0.8),
            Wash("tverskaya", "owner", "Чистый город · Тверская", "Москва, 1-я Тверская-Ямская, 18", WashType.SELF_SERVICE,
                55.7742, 37.5888, 6, 4, 4.7, 89, 2.1, hours = "Круглосуточно"),
            Wash("petrovka", "owner-shine", "Блеск · Петровка", "Москва, Петровка, 24", WashType.CLASSIC,
                55.7671, 37.6161, 3, 1, 4.9, 203, 1.4),
            Wash("aqua", "owner-aqua", "Аква · Новая мойка", "Москва, Большая Никитская, 24", WashType.CLASSIC,
                55.7584, 37.5973, 2, 2, 0.0, 0, 1.2, published = false),
        )
        val services = washes.flatMap { wash ->
            if (wash.type == WashType.SELF_SERVICE) listOf(
                Service("${wash.id}-pressure", wash.id, "Вода под давлением", "Тариф за минуту", 30, 1),
                Service("${wash.id}-foam", wash.id, "Активная пена", "Тариф за минуту", 40, 1),
                Service("${wash.id}-wax", wash.id, "Воск", "Тариф за минуту", 35, 1),
            ) else listOf(
                Service("${wash.id}-basic", wash.id, "Базовая мойка", "Кузов и коврики", 800, 40),
                Service("${wash.id}-complex", wash.id, "Комплексная мойка", "Кузов, салон и воск", 1500, 70),
                Service("${wash.id}-tires", wash.id, "Чернение шин", "Защита и глубокий чёрный цвет", 300, 10, extra = true),
                Service("${wash.id}-vacuum", wash.id, "Пылесос салона", "Салон и багажник", 200, 15, extra = true),
            )
        }
        val cars = listOf(
            Car("camry", "client", "Toyota", "Camry", "Т437КК", "797", true),
            Car("rio", "client", "Kia", "Rio", "М456ММ", "799"),
            Car("bmw", "client-2", "BMW", "X3", "А123АА", "777", true),
        )
        val history = (1L..7L).map { days ->
            val total = if (days % 2L == 0L) 1500 else 800
            Appointment("history-$days", if (days % 3L == 0L) "client-2" else "client", "arbat",
                if (days % 3L == 0L) "bmw" else "camry",
                listOf(if (days % 2L == 0L) "arbat-complex" else "arbat-basic"),
                at(-days, 11 + (days % 4L).toInt()), if (total == 1500) 70 else 40, total,
                cashback = total / 10, status = AppointmentStatus.COMPLETED, post = (days % 4L + 1L).toInt(),
                completedAt = at(-days, 13 + (days % 4L).toInt()))
        }
        val bookings = listOf(
            Appointment("appointment-demo", "client", "arbat", "camry", listOf("arbat-complex", "arbat-tires"),
                at(1, 13), 80, 1800, bonusSpend = 240, post = 1),
            Appointment("appointment-today-1", "client-2", "arbat", "bmw", listOf("arbat-basic"),
                at(0, 18), 40, 800, post = 2),
            Appointment("appointment-today-2", "client", "arbat", "rio", listOf("arbat-complex"),
                at(0, 19), 70, 1500, post = 3),
        )
        val historyOperations = history.flatMap { booking -> listOf(
            WalletOperation("payment:${booking.id}", booking.userId, "owner", OperationType.PAYMENT, booking.total,
                booking.completedAt!!, "Мойка · Арбат", booking.id, booking.washId),
            WalletOperation("cashback:${booking.id}", booking.userId, "owner", OperationType.CASHBACK, booking.cashback,
                booking.completedAt, "Кешбэк за мойку", booking.id, booking.washId),
        ) }
        return DemoAccounts.complete(AppSnapshot(
            users = users,
            washes = washes,
            services = services,
            cars = cars,
            appointments = (bookings + history).map { appointment ->
                val car = cars.first { it.id == appointment.carId }
                appointment.copy(serviceQuotes = services.filter { it.id in appointment.serviceIds }.map { BookedService(it.id, it.name, it.price) },
                    carTitle = car.title, carPlate = car.plate, carRegion = car.region, loyaltyRulesQuote = LoyaltyRules("owner"))
            },
            bonusLots = listOf(
                BonusLot("welcome-1", "client", "owner", 900, 900, at(60, 0), at(-30, 12)),
                BonusLot("welcome-2", "client", "owner", 340, 340, at(9, 0), at(-81, 12)),
                BonusLot("welcome-3", "client", "owner-shine", 420, 420, at(60, 0), at(-30, 12)),
            ),
            operations = historyOperations,
            rules = listOf(LoyaltyRules("owner"), LoyaltyRules("owner-shine", 7, 20, 60), LoyaltyRules("owner-aqua")),
            applications = listOf(BusinessApplication("application-aqua", "owner-aqua", "aqua", "Аква · Новая мойка",
                "Москва, Большая Никитская, 24", "7710123458", 2, WashType.CLASSIC)),
            complaints = listOf(
                Complaint("complaint-1", "petrovka", "Слабый напор пены на посту 2", "Пена подаётся неравномерно. Просим проверить оборудование.", at(-2, 15)),
                Complaint("complaint-2", "tverskaya", "Не пришёл электронный чек", "После мойки не получил чек. Оплата 300 ₽.", at(-1, 17)),
            ),
            employees = listOf(
                Employee("employee", "owner", "arbat", "Анна Соколова", "Кассир", phone = "+79000000003"),
                Employee("employee-manager", "owner", "tverskaya", "Дмитрий Орлов", "Оператор", phone = "+79000000006"),
            ),
            receiptClaims = listOf(
                ReceiptClaim("receipt-demo-1", "client", "arbat", 800, at(-1, 14)),
                ReceiptClaim("receipt-demo-2", "client-2", "arbat", 1200, at(0, 10)),
            ),
            subscriptions = listOf(Subscription("subscription-demo", "client", "owner", "10 базовых моек", 7, at(25, 0))),
            ready = true,
        ))
    }
}
