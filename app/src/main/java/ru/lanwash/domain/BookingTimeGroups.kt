package ru.lanwash.domain

import java.time.Instant
import java.time.ZoneId

enum class BookingTimeGroup {
    MORNING,
    DAY,
    EVENING,
}

object BookingTimeGroups {
    fun group(slots: List<Long>, zone: ZoneId): Map<BookingTimeGroup, List<Long>> {
        val groups = BookingTimeGroup.entries.associateWith { mutableListOf<Long>() }
        slots.forEach { slot ->
            val hour = Instant.ofEpochMilli(slot).atZone(zone).hour
            val group = when {
                hour < 12 -> BookingTimeGroup.MORNING
                hour < 18 -> BookingTimeGroup.DAY
                else -> BookingTimeGroup.EVENING
            }
            groups.getValue(group).add(slot)
        }
        return groups
    }
}
