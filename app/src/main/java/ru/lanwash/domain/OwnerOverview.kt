package ru.lanwash.domain

import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

enum class PostStatus { FREE, BOOKED, IN_BOX }

data class OwnerPost(
    val post: Int,
    val status: PostStatus,
    val current: Appointment?,
    val next: Appointment?,
)

data class WashDayOverview(
    val wash: Wash?,
    val posts: List<OwnerPost>,
    val upcoming: List<Appointment>,
) {
    val freePosts: Int get() = posts.count { it.status == PostStatus.FREE }
}

private fun currentForPost(appointments: List<Appointment>, post: Int, now: Long) = appointments
    .filter { it.post == post && it.status == AppointmentStatus.EXPECTED &&
        (it.arrivedAt != null || now >= it.startAt && now < it.startAt + it.durationMinutes * 60_000L && now < it.noShowAt) }
    .sortedWith(compareByDescending<Appointment> { it.arrivedAt != null }.thenBy { it.startAt })
    .firstOrNull()

fun ownerWashDay(snapshot: AppSnapshot, washId: String, now: Long): WashDayOverview {
    val wash = snapshot.washes.find { it.id == washId }
    val appointments = snapshot.appointments.filter { it.washId == washId && !it.walkIn }
    val posts = (1..(wash?.posts ?: 0)).map { post ->
        val current = currentForPost(appointments, post, now)
        val next = appointments.filter { it.post == post && it.status == AppointmentStatus.EXPECTED && it.arrivedAt == null && it.startAt > now }
            .minByOrNull { it.startAt }
        OwnerPost(post, current?.let { if (it.arrivedAt != null) PostStatus.IN_BOX else PostStatus.BOOKED } ?: PostStatus.FREE, current, next)
    }
    val upcoming = appointments.filter { it.status == AppointmentStatus.EXPECTED && it.arrivedAt == null && localWashDate(it.startAt) == localWashDate(now) && now < it.noShowAt }
        .sortedBy { it.startAt }
    return WashDayOverview(wash, posts, upcoming)
}

data class OwnerRevenue(
    val revenue: Int,
    val previousRevenue: Int,
    val trend: Int?,
    val visits: Int,
    val previousVisits: Int,
    val averageCheck: Int,
    val clients: Int,
)

fun ownerRevenue(snapshot: AppSnapshot, ownerId: String, now: Long, period: Int): OwnerRevenue {
    val cutoff = now - period * BonusEngine.DAY_MILLIS
    val visits = snapshot.completedVisits().filter { it.ownerId == ownerId && it.completedAt in (now - 2 * period * BonusEngine.DAY_MILLIS)..now }
    val current = visits.filter { it.completedAt >= cutoff }
    val previous = visits.filter { it.completedAt < cutoff }
    val revenue = current.sumOf { it.moneyPaid }
    val previousRevenue = previous.sumOf { it.moneyPaid }
    val paidVisits = current.count { it.moneyPaid > 0 }
    return OwnerRevenue(revenue, previousRevenue,
        if (previousRevenue > 0) ((revenue - previousRevenue).toDouble() * 100 / previousRevenue).roundToInt() else null,
        current.size, previous.size, if (paidVisits > 0) revenue / paidVisits else 0, current.map { it.userId }.distinct().size)
}

data class OwnerRevenuePoint(
    val day: LocalDate,
    val revenue: Int,
    val visits: Int,
)

fun ownerRevenueSeries(snapshot: AppSnapshot, ownerId: String, now: Long, period: Int): List<OwnerRevenuePoint> {
    val today = localWashDate(now)
    val firstDay = today.minusDays((period - 1).toLong())
    val visits = snapshot.completedVisits().filter { visit ->
        visit.ownerId == ownerId && localWashDate(visit.completedAt) in firstDay..today
    }
    return (0 until period).map { offset ->
        val day = firstDay.plusDays(offset.toLong())
        val daily = visits.filter { localWashDate(it.completedAt) == day }
        OwnerRevenuePoint(day, daily.sumOf { it.moneyPaid }, daily.size)
    }
}

data class StaffShiftSummary(
    val working: List<Employee>,
    val later: List<Employee>,
    val scheduled: Int,
)

fun staffShiftSummary(employees: List<Employee>, availability: List<EmployeeAvailability>, now: Long): StaffShiftSummary {
    val active = employees.filter { it.active }
    val currentMinutes = Instant.ofEpochMilli(now).atZone(WashTime.zone).let { it.hour * 60 + it.minute }
    val shifts = availability.filter { shift -> shift.status == AvailabilityStatus.AVAILABLE && localWashDate(shift.day) == localWashDate(now) && active.any { it.id == shift.employeeId } }
    val working = active.filter { employee -> shifts.any { it.employeeId == employee.id &&
        (it.startMinute == null && it.endMinute == null || it.startMinute != null && it.endMinute != null && it.startMinute <= currentMinutes && currentMinutes < it.endMinute) } }
    val later = active.filter { employee -> shifts.any { it.employeeId == employee.id && it.startMinute != null && it.startMinute > currentMinutes } }
    return StaffShiftSummary(working, later, shifts.map { it.employeeId }.distinct().size)
}

fun localWashDate(timestamp: Long): LocalDate = Instant.ofEpochMilli(timestamp).atZone(WashTime.zone).toLocalDate()
