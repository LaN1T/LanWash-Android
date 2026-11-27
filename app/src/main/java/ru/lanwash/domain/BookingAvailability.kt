package ru.lanwash.domain

import java.time.LocalDate
import java.time.ZoneId

object BookingAvailability {
    fun availablePost(snapshot: AppSnapshot, wash: Wash, startAt: Long, durationMinutes: Int): Int? {
        val endAt = startAt + durationMinutes * 60_000L
        return (1..wash.posts).firstOrNull { post ->
            snapshot.appointments.none { booking ->
                booking.washId == wash.id && booking.post == post && booking.status != AppointmentStatus.CANCELLED &&
                    startAt < booking.startAt + booking.durationMinutes * 60_000L && booking.startAt < endAt
            }
        }
    }

    fun availableSlots(
        snapshot: AppSnapshot,
        washId: String,
        day: LocalDate,
        serviceIds: List<String>,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = WashTime.zone,
    ): List<Long> {
        val wash = snapshot.washes.find { it.id == washId } ?: return emptyList()
        if (!wash.published || !wash.open) return emptyList()
        val selected = snapshot.services.filter { it.id in serviceIds && it.washId == wash.id && it.enabled }
        if (selected.count { !it.extra } != 1 || selected.size != serviceIds.distinct().size) return emptyList()
        val duration = selected.sumOf { it.durationMinutes }
        val closesAt = day.atTime(22, 0).atZone(zone).toInstant().toEpochMilli()
        return (0 until 56).map { quarter -> day.atTime(8, 0).plusMinutes(quarter * 15L).atZone(zone).toInstant().toEpochMilli() }
            .filter { start ->
                start > now && start + duration * 60_000L <= closesAt &&
                    availablePost(snapshot, wash, start, duration) != null
            }
    }
}
