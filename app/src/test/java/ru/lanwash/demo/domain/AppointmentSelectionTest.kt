package ru.lanwash.demo.domain

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class AppointmentSelectionTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val day = LocalDate.of(2026, 10, 12)
    private fun time(hour: Int, offset: Long = 0) = day.plusDays(offset).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private fun booking(id: String, hour: Int, offset: Long = 0, user: String = "client", wash: String = "wash",
        status: AppointmentStatus = AppointmentStatus.EXPECTED) =
        Appointment(id, user, wash, "car", listOf("service"), time(hour, offset), 40, 800, status = status)

    @Test fun scansNearestVisitTodayInsteadOfOldestUnfinishedVisit() {
        val bookings = listOf(booking("yesterday", 18, -1), booking("morning", 9),
            booking("evening", 18), booking("tomorrow", 8, 1))
        assertEquals("evening", AppointmentSelection.nearestToday(bookings, "wash", "client", time(17), zone)?.id)
    }

    @Test fun ignoresOtherCustomersWashesAndFinalizedVisits() {
        val bookings = listOf(booking("other-client", 17, user = "other"), booking("other-wash", 17, wash = "other"),
            booking("completed", 17, status = AppointmentStatus.COMPLETED),
            booking("cancelled", 17, status = AppointmentStatus.CANCELLED), booking("late", 16))
        assertEquals("late", AppointmentSelection.nearestToday(bookings, "wash", "client", time(17), zone)?.id)
    }

    @Test fun doesNotChooseFutureOrPastDayWhenCustomerHasNoVisitToday() {
        assertNull(AppointmentSelection.nearestToday(listOf(booking("old", 17, -1), booking("future", 17, 1)),
            "wash", "client", time(17), zone))
    }

    @Test fun demoScanSelectsAnEligibleVisitAcrossCustomers() {
        assertEquals("maria", AppointmentSelection.nearestToday(listOf(booking("alex", 9), booking("maria", 18, user = "maria")),
            "wash", now = time(17), zone = zone)?.id)
    }

    @Test fun bookingQrAndCashierRequireExpectedVisitOnMoscowDate() {
        assertTrue(AppointmentSelection.isExpectedToday(booking("today", 18), time(17), zone))
        listOf(booking("future", 18, 1), booking("past", 18, -1),
            booking("paid", 18, status = AppointmentStatus.COMPLETED),
            booking("cancelled", 18, status = AppointmentStatus.CANCELLED)).forEach {
            assertFalse(AppointmentSelection.isExpectedToday(it, time(17), zone))
            assertNull(AppointmentSelection.nearestToday(listOf(it), "wash", now = time(17), zone = zone))
        }
    }
}
