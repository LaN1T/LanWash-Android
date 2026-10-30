package ru.lanwash.demo.domain

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class BookingAvailabilityTest {
    private val day = LocalDate.of(2026, 10, 2)
    private val zone = ZoneId.of("Europe/Moscow")
    private fun at(hour: Int) = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private val wash = Wash("wash", "network", "Мойка", "Москва", 55.7, 37.6, 2, 2, 4.8, 20, 0.5)
    private val service = Service("service", "wash", "Мойка", "Кузов", 800, 70)
    private fun booking(id: String, post: Int, status: AppointmentStatus = AppointmentStatus.EXPECTED) = Appointment(
        id, "user", "wash", "car", listOf("service"), at(13), 70, 800, status = status, post = post,
    )
    private fun snapshot(bookings: List<Appointment>) = AppSnapshot(washes = listOf(wash), services = listOf(service), appointments = bookings)

    @Test fun twoPostsKeepOneForWalkInQueue() {
        assertNull(BookingAvailability.availablePost(snapshot(listOf(booking("one", 1))), wash, at(13), 70))
    }

    @Test fun singlePostIsSharedAndThreePostsOfferTwoOnline() {
        val single = wash.copy(posts = 1)
        assertEquals(1, BookingAvailability.availablePost(snapshot(emptyList()), single, at(13), 70))
        assertNull(BookingAvailability.availablePost(snapshot(listOf(booking("one", 1))), single, at(13), 70))
        val three = wash.copy(posts = 3)
        assertEquals(2, BookingAvailability.availablePost(snapshot(listOf(booking("one", 1))), three, at(13), 70))
        assertNull(BookingAvailability.availablePost(snapshot(listOf(booking("one", 1), booking("two", 2))), three, at(13), 70))
    }

    @Test fun overlappingLongServiceBlocksAdjacentHour() {
        val data = snapshot(listOf(booking("one", 1), booking("two", 2)))
        assertNull(BookingAvailability.availablePost(data, wash, at(14), 40))
        assertFalse(at(13) in BookingAvailability.availableSlots(data, "wash", day, listOf("service"), at(8), zone))
        assertFalse(at(14) in BookingAvailability.availableSlots(data, "wash", day, listOf("service"), at(8), zone))
        assertTrue(at(15) in BookingAvailability.availableSlots(data, "wash", day, listOf("service"), at(8), zone))
    }

    @Test fun cancelledBookingFreesItsPost() {
        val data = snapshot(listOf(booking("one", 1, AppointmentStatus.CANCELLED), booking("two", 2)))
        assertEquals(1, BookingAvailability.availablePost(data, wash, at(13), 70))
    }

    @Test fun serviceMustFinishBeforeClosingAndStartInFuture() {
        val slots = BookingAvailability.availableSlots(snapshot(emptyList()), "wash", day, listOf("service"), at(10), zone)
        assertFalse(at(10) in slots)
        assertTrue(at(20) in slots)
        assertFalse(at(21) in slots)
    }

    @Test fun washHoursAndFifteenMinuteSlotsAreRespected() {
        val custom = wash.copy(hours = "09:30–20:00")
        val data = AppSnapshot(washes = listOf(custom), services = listOf(service))
        val slots = BookingAvailability.availableSlots(data, custom.id, day, listOf("service"), at(8), zone)
        assertFalse(at(9) in slots)
        assertTrue(at(9) + 30 * 60_000L in slots)
        assertTrue(at(18) + 45 * 60_000L in slots)
        assertFalse(at(19) in slots)
    }

    @Test fun classicOccupancyUsesTheCurrentIntervalInsteadOfStaticSeedCount() {
        val data = snapshot(listOf(booking("one", 1)))
        assertEquals(2, data.freePosts(wash, at(12)))
        assertEquals(1, data.freePosts(wash, at(13)))
        assertEquals(2, data.freePosts(wash, at(15)))
    }
}
