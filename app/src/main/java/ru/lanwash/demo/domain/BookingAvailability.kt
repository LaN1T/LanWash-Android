package ru.lanwash.demo.domain

import java.time.LocalDate
import java.time.ZoneId

object BookingAvailability {
    fun availablePost(snapshot: AppSnapshot, wash: Wash, startAt: Long, durationMinutes: Int): Int? {
        val endAt = startAt + durationMinutes * 60_000L
        return (1..wash.posts).firstOrNull { post ->
            snapshot.sessions.none { session -> session.washId == wash.id && session.post == post && session.status == SessionStatus.ACTIVE } &&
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
        if (!wash.published || !wash.open || wash.type == WashType.SELF_SERVICE) return emptyList()
        val selected = snapshot.services.filter { it.id in serviceIds && it.washId == wash.id && it.enabled }
        if (selected.count { !it.extra } != 1 || selected.size != serviceIds.distinct().size) return emptyList()
        val duration = selected.sumOf { it.durationMinutes }
        val closesAt = day.atTime(22, 0).atZone(zone).toInstant().toEpochMilli()
        return (8 until 22).map { hour -> day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli() }
            .filter { start ->
                start > now && start + duration * 60_000L <= closesAt &&
                    availablePost(snapshot, wash, start, duration) != null
            }
    }
}
