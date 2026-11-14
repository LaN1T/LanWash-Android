package ru.lanwash.domain

import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** Кассир сканирует QR клиента: какую запись проводить сегодня, в том числе опоздавшую. */
object AppointmentSelection {
    fun isExpectedToday(appointment: Appointment, now: Long, zone: ZoneId = WashTime.zone): Boolean =
        appointment.status == AppointmentStatus.EXPECTED &&
            Instant.ofEpochMilli(appointment.startAt).atZone(zone).toLocalDate() ==
            Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    /** Запись на сегодня или на будущий день: кассир может провести её сейчас, если клиент перепутал дату. */
    fun isPayableNow(appointment: Appointment, now: Long, zone: ZoneId = WashTime.zone): Boolean =
        appointment.status == AppointmentStatus.EXPECTED &&
            !Instant.ofEpochMilli(appointment.startAt).atZone(zone).toLocalDate().isBefore(Instant.ofEpochMilli(now).atZone(zone).toLocalDate())

    /** Ближайшая по времени сегодняшняя ожидающая запись клиента [userId] в мойке [washId]. */
    fun nearestToday(
        appointments: List<Appointment>,
        washId: String,
        userId: String,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = WashTime.zone,
    ): Appointment? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return appointments.asSequence()
            .filter { appointment ->
                appointment.washId == washId &&
                    appointment.userId == userId &&
                    appointment.status == AppointmentStatus.EXPECTED &&
                    Instant.ofEpochMilli(appointment.startAt).atZone(zone).toLocalDate() == today
            }
            .minWithOrNull(compareBy<Appointment> { abs(it.startAt - now) }.thenBy { it.startAt }.thenBy { it.id })
    }
}
