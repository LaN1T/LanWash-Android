package ru.lanwash.demo.notifications

import org.junit.Assert.*
import org.junit.Test
import ru.lanwash.demo.domain.Appointment
import ru.lanwash.demo.domain.AppointmentStatus
import ru.lanwash.demo.domain.AppSnapshot
import ru.lanwash.demo.domain.User
import ru.lanwash.demo.domain.Role

class ReminderPolicyTest {
    private val now = 1_800_000_000_000L
    private val appointment = Appointment("booking", "client", "wash", "car", listOf("service"), now + 3_600_000L, 40, 800)

    @Test fun delayedWorkerCannotRemindCancelledOrCompletedVisits() {
        assertTrue(ReminderPolicy.shouldNotify(appointment, appointment.startAt, now))
        assertFalse(ReminderPolicy.shouldNotify(appointment.copy(status = AppointmentStatus.CANCELLED), appointment.startAt, now))
        assertFalse(ReminderPolicy.shouldNotify(appointment.copy(status = AppointmentStatus.COMPLETED), appointment.startAt, now))
    }

    @Test fun wakeAfterVisitStartOrMissingBookingProducesNoReminder() {
        assertFalse(ReminderPolicy.shouldNotify(appointment, appointment.startAt, appointment.startAt))
        assertFalse(ReminderPolicy.shouldNotify(appointment, appointment.startAt, appointment.startAt + 60_000))
        assertFalse(ReminderPolicy.shouldNotify(null, appointment.startAt, now))
    }

    @Test fun staleScheduledTimeCannotNotifyChangedVisit() {
        val changed = appointment.copy(startAt = appointment.startAt + 3_600_000)
        assertFalse(ReminderPolicy.shouldNotify(changed, appointment.startAt, now))
        assertTrue(ReminderPolicy.shouldNotify(changed, changed.startAt, now))
        assertNotEquals(ReminderPolicy.key(appointment.id, appointment.startAt), ReminderPolicy.key(changed.id, changed.startAt))
    }
    @Test fun reconciliationSchedulesOnlyCurrentClientsOwnVisits() {
        val client = User("client", "Клиент", "+79991112233", Role.CLIENT)
        val owner = User("owner", "Владелец", "+79991112234", Role.OWNER)
        val snapshot = AppSnapshot(users = listOf(client, owner), currentUserId = client.id)
        assertTrue(ReminderPolicy.maySchedule(snapshot, appointment))
        assertFalse(ReminderPolicy.maySchedule(snapshot, appointment.copy(userId = "other-client")))
        assertFalse(ReminderPolicy.maySchedule(snapshot.copy(currentUserId = owner.id), appointment))
        assertFalse(ReminderPolicy.maySchedule(snapshot.copy(currentUserId = null), appointment))
    }
}
