package ru.lanwash.domain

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
    @Test fun staggeredHourVisitsBlockEveryOverlappingQuarterOnlyOnTheirPosts() {
        val first = booking("first", 1).copy(durationMinutes = 60)
        val second = booking("second", 2).copy(startAt = at(13, 15), durationMinutes = 60)
        val data = snapshot(listOf(first, second))

        assertNull(BookingAvailability.availablePost(data, wash, at(13, 15), 60))
        assertEquals(1, BookingAvailability.availablePost(data, wash, at(14), 60))
        assertEquals(1, BookingAvailability.availablePost(data, wash, at(14, 15), 60))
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

    @Test fun classicOccupancyUsesTheCurrentIntervalInsteadOfStaticSeedCount() {
        val data = snapshot(listOf(booking("one", 1)))
        assertEquals(2, data.freePosts(wash, at(12)))
        assertEquals(1, data.freePosts(wash, at(13)))
        assertEquals(2, data.freePosts(wash, at(15)))
    }

    @Test fun slotsAreOfferedEveryFifteenMinutes() {
        val slots = BookingAvailability.availableSlots(snapshot(emptyList()), "wash", day, listOf("service"), at(8), zone)
        assertEquals(51, slots.size)
        assertEquals(at(9, 30), slots[5])
        assertEquals(at(20, 45), slots.last())
    }

    @Test fun slotsAreGroupedIntoMorningDayAndEvening() {
        val groups = BookingTimeGroups.group(listOf(at(9), at(11, 45), at(12), at(17, 45), at(18)), zone)
        assertEquals(2, groups.getValue(BookingTimeGroup.MORNING).size)
        assertEquals(2, groups.getValue(BookingTimeGroup.DAY).size)
        assertEquals(1, groups.getValue(BookingTimeGroup.EVENING).size)
    }

    private fun at(hour: Int, minute: Int) = day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
}
