package ru.lanwash.domain

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

private fun atWashTime(day: LocalDate, hour: Int, minute: Int = 0) = day.atTime(hour, minute).atZone(WashTime.zone).toInstant().toEpochMilli()

class OwnerOverviewTest {
    private val day = LocalDate.of(2026, 12, 1)
    private val now = atWashTime(day, 12, 30)
    private val wash = Wash("wash", "owner", "LanWash на Ленина", "", 0.0, 0.0, 4, 4, 5.0, 0, 0.0)

    private fun booking(id: String, startAt: Long, post: Int = 1, status: AppointmentStatus = AppointmentStatus.EXPECTED,
        arrivedAt: Long? = null, walkIn: Boolean = false, washId: String = wash.id) =
        Appointment(id, "client", washId, "car", listOf("service"), startAt, 60, 800, status = status, post = post,
            arrivedAt = arrivedAt, walkIn = walkIn)

    @Test fun explainsCurrentAndNextBookingForEveryPost() {
        val result = ownerWashDay(AppSnapshot(washes = listOf(wash), appointments = listOf(
            booking("arrived", atWashTime(day, 11), arrivedAt = atWashTime(day, 11, 5)),
            booking("reserved", atWashTime(day, 12, 20), post = 2),
            booking("next", atWashTime(day, 14), post = 3),
            booking("other", atWashTime(day, 14), post = 4, washId = "other"),
        )), wash.id, now)
        assertEquals(listOf(PostStatus.IN_BOX, PostStatus.BOOKED, PostStatus.FREE, PostStatus.FREE), result.posts.map { it.status })
        assertEquals("arrived", result.posts[0].current?.id)
        assertEquals("reserved", result.posts[1].current?.id)
        assertEquals("next", result.posts[2].next?.id)
        assertEquals(2, result.freePosts)
    }

    @Test fun noShowDoesNotHoldPostAndArrivalStaysUntilPayment() {
        val result = ownerWashDay(AppSnapshot(washes = listOf(wash), appointments = listOf(
            booking("late", atWashTime(day, 11)),
            booking("walk-in", atWashTime(day, 11), post = 2, arrivedAt = atWashTime(day, 11), walkIn = true),
            booking("arrived-yesterday", atWashTime(day.minusDays(1), 23), post = 3, arrivedAt = atWashTime(day.minusDays(1), 23)),
        )), wash.id, now)
        assertEquals(PostStatus.FREE, result.posts[0].status)
        assertEquals(PostStatus.FREE, result.posts[1].status)
        assertEquals(PostStatus.IN_BOX, result.posts[2].status)
        assertFalse(result.upcoming.any { it.id == "late" })
    }

    @Test fun upcomingBookingsAreSortedAndExcludeFinalizedAndArrivedVisits() {
        val result = ownerWashDay(AppSnapshot(washes = listOf(wash), appointments = listOf(
            booking("second", atWashTime(day, 15)), booking("first", atWashTime(day, 13)),
            booking("arrived", atWashTime(day, 12, 20), arrivedAt = atWashTime(day, 12, 20)),
            booking("cancelled", atWashTime(day, 14), status = AppointmentStatus.CANCELLED),
            booking("tomorrow", atWashTime(day.plusDays(1), 13)),
        )), wash.id, now)
        assertEquals(listOf("first", "second"), result.upcoming.map { it.id })
    }

    @Test fun revenueUsesEqualPeriodsAndCompletedVisits() {
        fun completed(id: String, at: Long, user: String = "client", subscription: String? = null) =
            booking(id, at - 3_600_000, status = AppointmentStatus.COMPLETED).copy(userId = user, completedAt = at,
                bonusSpend = if (id == "paid") 100 else 0, subscriptionId = subscription)
        val result = ownerRevenue(AppSnapshot(washes = listOf(wash), appointments = listOf(
            completed("paid", now - BonusEngine.DAY_MILLIS),
            completed("subscription", now - 2 * BonusEngine.DAY_MILLIS, user = "client-2", subscription = "sub"),
            completed("previous", now - 8 * BonusEngine.DAY_MILLIS).copy(total = 500),
            completed("too-old", now - 15 * BonusEngine.DAY_MILLIS).copy(total = 1000),
        )), "owner", now, 7)
        assertEquals(700, result.revenue)
        assertEquals(500, result.previousRevenue)
        assertEquals(40, result.trend)
        assertEquals(2, result.visits)
        assertEquals(700, result.averageCheck)
        assertEquals(2, result.clients)
        assertNull(ownerRevenue(AppSnapshot(washes = listOf(wash)), "owner", now, 30).trend)
    }

    @Test fun revenueChartContainsEveryCalendarDayIncludingEmptyDays() {
        fun completed(id: String, at: Long, amount: Int) = booking(id, at - 3_600_000,
            status = AppointmentStatus.COMPLETED).copy(completedAt = at, bonusSpend = 800 - amount)

        val result = ownerRevenueSeries(AppSnapshot(washes = listOf(wash), appointments = listOf(
            completed("today", atWashTime(day, 10), 800),
            completed("two-days-ago", atWashTime(day.minusDays(2), 15), 500),
            completed("outside-period", atWashTime(day.minusDays(4), 15), 900),
        )), "owner", now, 3)

        assertEquals(listOf(day.minusDays(2), day.minusDays(1), day), result.map { it.day })
        assertEquals(listOf(500, 0, 800), result.map { it.revenue })
        assertEquals(listOf(1, 0, 1), result.map { it.visits })
    }

    @Test fun shiftsUseMoscowTimeAndOnlyActiveEmployees() {
        fun employee(id: String, active: Boolean = true) = Employee(id, "owner", wash.id, id, "Мойщик", active)
        fun shift(id: String, start: Int?, end: Int?, status: AvailabilityStatus = AvailabilityStatus.AVAILABLE, date: LocalDate = day) =
            EmployeeAvailability(id, atWashTime(date, 0), status, start, end)
        val result = staffShiftSummary(listOf(employee("Текущая"), employee("Поздняя"), employee("Весь день"), employee("Выходной"), employee("Уволен", false)), listOf(
            shift("Текущая", 9 * 60, 18 * 60), shift("Поздняя", 14 * 60, 20 * 60), shift("Весь день", null, null),
            shift("Выходной", null, null, AvailabilityStatus.UNAVAILABLE), shift("Уволен", null, null),
            shift("Текущая", 9 * 60, 18 * 60, date = day.plusDays(1)),
        ), now)
        assertEquals(listOf("Текущая", "Весь день"), result.working.map { it.id })
        assertEquals(listOf("Поздняя"), result.later.map { it.id })
        assertEquals(3, result.scheduled)
    }
}
