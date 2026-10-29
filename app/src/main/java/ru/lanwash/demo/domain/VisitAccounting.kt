package ru.lanwash.demo.domain

import java.time.Instant

private val washZone = WashTime.zone

fun Appointment.isReservationActive(now: Long): Boolean = status == AppointmentStatus.EXPECTED &&
    Instant.ofEpochMilli(startAt).atZone(washZone).toLocalDate() >=
    Instant.ofEpochMilli(now).atZone(washZone).toLocalDate()

data class AppointmentPaymentQuote(
    val moneyPaid: Int,
    val bonusSpend: Int,
    val cashback: Int,
    val subscription: Boolean,
    val subscriptionId: String? = null,
)

/** A reservation does not extend a bonus lot's lifetime. Requote before the cashier confirms. */
fun AppSnapshot.paymentQuote(appointment: Appointment, now: Long = System.currentTimeMillis()): AppointmentPaymentQuote {
    if (appointment.subscriptionId != null) return AppointmentPaymentQuote(0, 0, 0, true, appointment.subscriptionId)
    val wash = washes.find { it.id == appointment.washId } ?: error("Мойка не найдена")
    val rules = appointment.loyaltyRulesQuote ?: rulesFor(wash.ownerId)
    val otherReservations = appointments.filter { it.id != appointment.id && it.userId == appointment.userId &&
        it.isReservationActive(now) && washes.any { wash -> wash.id == it.washId && wash.ownerId == rules.ownerId } }
        .sumOf { it.bonusSpend }
    val available = (walletBalance(appointment.userId, wash.ownerId, now) - otherReservations).coerceAtLeast(0)
    val spend = minOf(appointment.bonusSpend, BonusEngine.maxSpend(appointment.total, available, rules))
    return AppointmentPaymentQuote(appointment.total - spend, spend,
        BonusEngine.cashback(appointment.total, spend, rules), false)
}

/** Пост занят по расписанию записи или машиной, которая заехала в бокс и ещё не оплатила визит. */
fun AppSnapshot.freePosts(wash: Wash, now: Long = System.currentTimeMillis()): Int = (1..wash.posts).count { post ->
    appointments.none { booking -> booking.washId == wash.id && booking.post == post && booking.status == AppointmentStatus.EXPECTED &&
        (booking.arrivedAt != null || now >= booking.startAt && now < booking.startAt + booking.durationMinutes * 60_000L) }
}

/** Машины в боксах мойки прямо сейчас: отмечен заезд, визит ещё не оплачен. */
fun AppSnapshot.carsInBoxes(washId: String): List<Appointment> =
    appointments.filter { it.washId == washId && it.status == AppointmentStatus.EXPECTED && it.arrivedAt != null }

enum class VisitKind { APPOINTMENT, RECEIPT }

data class VisitRecord(
    val sourceId: String,
    val userId: String,
    val ownerId: String,
    val washId: String,
    val completedAt: Long,
    val moneyPaid: Int,
    val cashback: Int,
    val bonusSpend: Int,
    val kind: VisitKind,
)

fun AppSnapshot.completedVisits(): List<VisitRecord> {
    val ownerByWash = washes.associate { it.id to it.ownerId }
    val booked = appointments.filter { it.status == AppointmentStatus.COMPLETED }.mapNotNull { booking ->
        ownerByWash[booking.washId]?.let { owner -> VisitRecord(booking.id, booking.userId, owner, booking.washId,
            booking.completedAt ?: booking.startAt, booking.moneyPaid, booking.cashback, booking.bonusSpend, VisitKind.APPOINTMENT) }
    }
    val receipts = receiptClaims.filter { it.approved == true }.mapNotNull { claim ->
        ownerByWash[claim.washId]?.let { owner ->
            val source = "receipt:${claim.id}"
            val payment = operations.find { it.id == "payment:$source" }
            val earned = operations.find { it.id == "cashback:$source" }?.amount ?: claim.cashback
            VisitRecord(source, claim.userId, owner, claim.washId,
                claim.approvedAt ?: payment?.createdAt ?: claim.createdAt, payment?.amount ?: claim.amount,
                earned, 0, VisitKind.RECEIPT)
        }
    }
    return booked + receipts
}
