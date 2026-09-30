package ru.lanwash.demo.domain

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class BookingAvailabilityTest {
    private val day = LocalDate.of(2026, 10, 2)
    private val zone = ZoneId.of("Europe/Moscow")
    private fun at(hour: Int) = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private val wash = Wash("wash", "network", "Мойка", "Москва", WashType.CLASSIC, 55.7, 37.6, 2, 2, 4.8, 20, 0.5)
    private val service = Service("service", "wash", "Мойка", "Кузов", 800, 70)
    private fun booking(id: String, post: Int, status: AppointmentStatus = AppointmentStatus.EXPECTED) = Appointment(
        id, "user", "wash", "car", listOf("service"), at(13), 70, 800, status = status, post = post,
    )
    private fun snapshot(bookings: List<Appointment>) = AppSnapshot(washes = listOf(wash), services = listOf(service), appointments = bookings)

    @Test fun oneBusyPostStillLeavesAvailabilityOnAnother() {
        assertEquals(2, BookingAvailability.availablePost(snapshot(listOf(booking("one", 1))), wash, at(13), 70))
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
    @Test fun selfServiceDoesNotOfferAppointments() {
        val data = snapshot(emptyList()).copy(washes = listOf(wash.copy(type = WashType.SELF_SERVICE)))
        assertTrue(BookingAvailability.availableSlots(data, "wash", day, listOf("service"), at(8), zone).isEmpty())
    }
    @Test fun activeSessionBlocksItsPostUntilFinished() {
        val session = Session("session", "customer", "wash", 1, at(8))
        val data = snapshot(listOf(booking("two", 2))).copy(sessions = listOf(session))
        assertNull(BookingAvailability.availablePost(data, wash, at(13), 70))
        assertEquals(1, BookingAvailability.availablePost(data.copy(sessions = listOf(session.copy(status = SessionStatus.FINISHED))), wash, at(13), 70))
    }

    @Test fun classicOccupancyUsesTheCurrentIntervalInsteadOfStaticSeedCount() {
        val data = snapshot(listOf(booking("one", 1)))
        assertEquals(2, data.freePosts(wash, at(12)))
        assertEquals(1, data.freePosts(wash, at(13)))
        assertEquals(2, data.freePosts(wash, at(15)))
    }

    @Test fun onePostCombinedWashSafelyRespectsExistingReservationsWithoutRepartitioning() {
        val combined = wash.copy(type = WashType.COMBINED, posts = 1)
        val data = snapshot(listOf(booking("one", 1))).copy(washes = listOf(combined))
        assertFalse(data.selfServicePostAvailable(combined, 1, at(12)))
        assertFalse(data.selfServicePostAvailable(combined, 1, at(13)))
        assertEquals(0, data.freePosts(combined, at(12)))
        assertTrue(data.copy(appointments = emptyList()).selfServicePostAvailable(combined, 1, at(12)))
    }

    @Test fun aLegacySessionOnAClassicBookingPostStillBlocksNewBookings() {
        val combined = wash.copy(type = WashType.COMBINED)
        val data = snapshot(emptyList()).copy(washes = listOf(combined), sessions = listOf(Session("old", "customer", "wash", 1, at(8))))
        assertEquals(2, BookingAvailability.availablePost(data, combined, at(13), 40))
        assertEquals(1, data.freePosts(combined, at(13)))
        assertFalse(data.selfServicePostAvailable(combined, 1, at(13)))
    }
}
