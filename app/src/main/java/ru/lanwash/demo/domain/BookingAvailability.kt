package ru.lanwash.demo.domain

import java.time.LocalDate
import java.time.ZoneId

object BookingAvailability {
    fun availablePost(snapshot: AppSnapshot, wash: Wash, startAt: Long, durationMinutes: Int): Int? {
        val endAt = startAt + durationMinutes * 60_000L
        val onlinePosts = maxOf(1, wash.posts - 1)
        return (1..onlinePosts).firstOrNull { post ->
            snapshot.appointments.none { booking ->
                booking.washId == wash.id && booking.post == post && booking.status != AppointmentStatus.CANCELLED &&
                    startAt < booking.startAt + booking.durationMinutes * 60_000L && booking.startAt < endAt
            }
        }
    }

    private fun workingWindow(hours: String, day: LocalDate, zone: ZoneId): Pair<Long, Long> {
        val fallback = day.atTime(8, 0).atZone(zone).toInstant().toEpochMilli() to day.atTime(22, 0).atZone(zone).toInstant().toEpochMilli()
        val match = Regex("""(\d{1,2}):(\d{2})\s*[–-]\s*(\d{1,2}):(\d{2})""").find(hours) ?: return fallback
        val (openHour, openMinute, closeHour, closeMinute) = match.destructured
        if (openHour.toInt() > 23 || closeHour.toInt() > 23 || openMinute.toInt() > 59 || closeMinute.toInt() > 59) return fallback
        val openAt = day.atTime(openHour.toInt(), openMinute.toInt()).atZone(zone).toInstant().toEpochMilli()
        val closesAt = day.atTime(closeHour.toInt(), closeMinute.toInt()).atZone(zone).toInstant().toEpochMilli()
        return if (closesAt > openAt) openAt to closesAt else fallback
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
        val (openAt, closesAt) = workingWindow(wash.hours, day, zone)
        return generateSequence(openAt) { start -> (start + 15 * 60_000L).takeIf { it < closesAt } }
            .filter { start ->
                start > now && start + duration * 60_000L <= closesAt &&
                    availablePost(snapshot, wash, start, duration) != null
            }.toList()
    }
}
