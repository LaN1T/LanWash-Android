package ru.lanwash.domain

import java.time.Instant
import java.time.ZoneId

object WashTime {
    val zone: ZoneId = ZoneId.of("Europe/Moscow")

    /** Начало следующих суток по Москве, мс. */
    fun nextMidnight(now: Long): Long =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
}
