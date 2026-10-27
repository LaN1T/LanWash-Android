package ru.lanwash.demo.domain

object SnapshotMaintenance {
    fun refresh(snapshot: AppSnapshot, now: Long): AppSnapshot {
        val fresh = BonusEngine.expire(snapshot, now)
        val appointments = fresh.appointments.map { booking ->
            if (booking.status == AppointmentStatus.EXPECTED && !booking.isReservationActive(now))
                booking.copy(status = AppointmentStatus.CANCELLED) else booking
        }
        val updated = fresh.copy(appointments = appointments)
        return updated.copy(washes = updated.washes.map { wash -> wash.copy(freePosts = updated.freePosts(wash, now)) })
    }
}
