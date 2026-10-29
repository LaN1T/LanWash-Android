package ru.lanwash.demo.domain

object SnapshotMaintenance {
    fun refresh(snapshot: AppSnapshot, now: Long): AppSnapshot {
        val fresh = BonusEngine.expire(snapshot, now)
        val appointments = fresh.appointments.map { booking ->
            when {
                booking.status != AppointmentStatus.EXPECTED -> booking
                !booking.isReservationActive(now) -> booking.copy(status = AppointmentStatus.CANCELLED, cancelReason = CancelReason.EXPIRED)
                // Неявка: клиент так и не заехал в бокс. Резерв бонусов и абонемента освобождается вместе с записью.
                booking.arrivedAt == null && now > booking.noShowAt -> booking.copy(status = AppointmentStatus.CANCELLED, cancelReason = CancelReason.NO_SHOW)
                else -> booking
            }
        }
        val updated = fresh.copy(appointments = appointments)
        return updated.copy(washes = updated.washes.map { wash -> wash.copy(freePosts = updated.freePosts(wash, now)) })
    }
}
