package ru.lanwash.demo.notifications

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowNotificationManager
import ru.lanwash.demo.R
import ru.lanwash.demo.data.AppointmentRow
import ru.lanwash.demo.data.DemoDatabase
import ru.lanwash.demo.data.SettingsStore
import ru.lanwash.demo.data.TestSessionCipher
import ru.lanwash.demo.data.UserRow
import ru.lanwash.demo.domain.AppSnapshot
import ru.lanwash.demo.domain.Appointment
import ru.lanwash.demo.domain.AppointmentStatus
import ru.lanwash.demo.domain.Role
import ru.lanwash.demo.domain.User

class ReminderTestApplication : Application(), GeneratedComponentManager<Any> {
    lateinit var reminderDependencies: Any
    override fun generatedComponent(): Any = reminderDependencies
}

@Implements(NotificationManager::class)
class PermissionRevokedNotificationManager : ShadowNotificationManager() {
    var revoked: Boolean = true
    @Implementation
    protected override fun notify(tag: String?, id: Int, notification: Notification) {
        if (revoked) throw SecurityException("Permission revoked immediately before posting")
        super.notify(tag, id, notification)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = ReminderTestApplication::class, sdk = [28])
class VisitReminderIntegrationTest {
    private lateinit var application: ReminderTestApplication
    private lateinit var database: DemoDatabase
    private lateinit var settings: SettingsStore
    private lateinit var notifications: NotificationManager
    private lateinit var appointment: Appointment
    private var deliveredBefore: Set<String> = emptySet()
    private val client = User("reminder-client", "Клиент", "+79000001001", Role.CLIENT)
    private val otherClient = User("reminder-other", "Другой клиент", "+79000001002", Role.CLIENT)
    private val owner = User("reminder-owner", "Владелец", "+79000001003", Role.OWNER)

    @Before fun setUp() = runBlocking {
        application = ApplicationProvider.getApplicationContext()
        notifications = application.getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel("visits", "Записи", NotificationManager.IMPORTANCE_DEFAULT))
        database = Room.inMemoryDatabaseBuilder(application, DemoDatabase::class.java).build()
        settings = SettingsStore(application, TestSessionCipher)
        settings.setUser(client.id)
        deliveredBefore = settings.deliveredReminders()
        appointment = Appointment("reminder-${UUID.randomUUID()}", client.id, "wash", "car", listOf("service"),
            System.currentTimeMillis() + TimeUnit.HOURS.toMillis(3), 40, 800)
        database.dao().insertUsers(listOf(client, otherClient, owner).map { UserRow(it.id, Json.encodeToString(it)) })
        saveAppointment(appointment)
        application.reminderDependencies = object : VisitReminderEntryPoint, GeneratedComponent {
            override fun database(): DemoDatabase = database
            override fun settings(): SettingsStore = settings
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(application,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build())
    }

    @After fun tearDown() {
        WorkManager.getInstance(application).cancelAllWork().result.get(10, TimeUnit.SECONDS)
        WorkManagerTestInitHelper.closeWorkDatabase()
        notifications.cancelAll()
        database.close()
    }

    private suspend fun saveAppointment(value: Appointment) {
        database.dao().insertAppointments(listOf(AppointmentRow(value.id, Json.encodeToString(value))))
    }

    private fun snapshot() = AppSnapshot(users = listOf(client, otherClient, owner),
        appointments = listOf(appointment), currentUserId = client.id, ready = true)

    private fun worker() = TestListenableWorkerBuilder<VisitReminder>(application)
        .setInputData(workDataOf("id" to appointment.id, "startAt" to appointment.startAt, "description" to "Тестовая запись"))
        .build()

    private fun work() = WorkManager.getInstance(application).getWorkInfosForUniqueWork("visit-${appointment.id}")
        .get(10, TimeUnit.SECONDS)

    @Test fun workerRechecksSignedOutAndChangedAccountsAgainstPersistedData() = runBlocking {
        for (id in listOf(otherClient.id, owner.id, null)) {
            settings.setUser(id)
            assertEquals(ListenableWorker.Result.success(), worker().doWork())
            assertTrue(notifications.activeNotifications.isEmpty())
            assertFalse(ReminderPolicy.key(appointment.id, appointment.startAt) in settings.deliveredReminders())
        }
        settings.setUser(client.id)
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertEquals(1, notifications.activeNotifications.size)
    }

    @Test fun coordinatorCancelsPreviousUsersWorkAndVisibleReminderEvenWithStaleSnapshot() = runBlocking {
        val coordinator = ReminderCoordinator(application, settings)
        coordinator.reconcile(snapshot())
        assertEquals(WorkInfo.State.ENQUEUED, work().single().state)
        notifications.notify(appointment.id.hashCode(), NotificationCompat.Builder(application, "visits")
            .setSmallIcon(R.drawable.ic_notification).setContentTitle("Запись предыдущего клиента").build())
        settings.setUser(otherClient.id)
        coordinator.reconcile(snapshot())
        assertEquals(WorkInfo.State.CANCELLED, work().single().state)
        assertTrue(notifications.activeNotifications.isEmpty())
        settings.setUser(client.id)
        coordinator.reconcile(snapshot())
        assertEquals(1, work().count { it.state == WorkInfo.State.ENQUEUED })
    }

    @Test fun interruptedPostBeforePersistenceRecoversWithSameNotificationAndLegacyRecordsStayDelivered() = runBlocking {
        settings = object : SettingsStore(application, TestSessionCipher) {
            override suspend fun claimReminder(key: String): Boolean = throw CancellationException("Процесс остановлен после notify")
        }
        assertTrue(runCatching { worker().doWork() }.exceptionOrNull() is CancellationException)
        assertEquals(1, notifications.activeNotifications.size)
        assertFalse(ReminderPolicy.key(appointment.id, appointment.startAt) in settings.deliveredReminders())
        settings = SettingsStore(application, TestSessionCipher)
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        val notification = notifications.activeNotifications.single()
        assertEquals(appointment.id.hashCode(), notification.id)
        assertTrue(notification.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertTrue(ReminderPolicy.key(appointment.id, appointment.startAt) in settings.deliveredReminders())
        notifications.cancelAll()
        // This is also the old persistent format: records must not be reset or delivered again.
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertTrue(notifications.activeNotifications.isEmpty())
    }

    @Test fun competingWorkersProduceOneVisibleReminderAndOneDeliveryRecord() = runBlocking {
        coroutineScope { (1..5).map { async { worker().doWork() } }.awaitAll() }
        assertEquals(1, notifications.activeNotifications.size)
        assertEquals(setOf(ReminderPolicy.key(appointment.id, appointment.startAt)), settings.deliveredReminders() - deliveredBefore)
    }

    @Test fun explicitCancellationWaitsForInFlightDeliveryAndLeavesNoLateNotification() = runBlocking {
        val posted = CompletableDeferred<Unit>()
        val allowRecord = CompletableDeferred<Unit>()
        settings = object : SettingsStore(application, TestSessionCipher) {
            override suspend fun claimReminder(key: String): Boolean {
                posted.complete(Unit)
                allowRecord.await()
                return super.claimReminder(key)
            }
        }
        val delivery = async(Dispatchers.Default) { worker().doWork() }
        withTimeout(10_000) { posted.await() }
        assertEquals(1, notifications.activeNotifications.size)
        saveAppointment(appointment.copy(status = AppointmentStatus.CANCELLED))
        val cancellation = async(start = CoroutineStart.UNDISPATCHED) { VisitReminder.cancel(application, appointment.id) }
        try {
            assertFalse("Cancellation must wait until the in-flight post has completed", cancellation.isCompleted)
        } finally {
            allowRecord.complete(Unit)
        }
        withTimeout(10_000) { delivery.await(); cancellation.await() }
        assertTrue(notifications.activeNotifications.isEmpty())
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertTrue(notifications.activeNotifications.isEmpty())
    }

    @Test fun cancellationBeforeDeliveryDoesNotPoisonPersistentDeliveryRecord() = runBlocking {
        val stopped = worker()
        stopped.stop(WorkInfo.STOP_REASON_CANCELLED_BY_APP)
        assertEquals(ListenableWorker.Result.success(), stopped.doWork())
        assertFalse(ReminderPolicy.key(appointment.id, appointment.startAt) in settings.deliveredReminders())
        assertTrue(notifications.activeNotifications.isEmpty())
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertEquals(1, notifications.activeNotifications.size)
    }

    @Test fun permissionReconciliationRestoresMissingWorkWithoutChangingBooking() = runBlocking {
        val coordinator = ReminderCoordinator(application, settings)
        shadowOf(notifications).setNotificationsEnabled(false)
        coordinator.reconcile(snapshot())
        assertTrue(work().isEmpty())
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertFalse(ReminderPolicy.key(appointment.id, appointment.startAt) in settings.deliveredReminders())
        shadowOf(notifications).setNotificationsEnabled(true)
        coordinator.reconcile(snapshot())
        assertEquals(WorkInfo.State.ENQUEUED, work().single().state)
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertEquals(1, notifications.activeNotifications.size)
    }

    @Test
    @Config(shadows = [PermissionRevokedNotificationManager::class])
    fun permissionRevokedBetweenCheckAndPostLeavesDeliveryRecoverable() = runBlocking {
        assertTrue(VisitReminder.notificationsAllowed(application))
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertTrue(notifications.activeNotifications.isEmpty())
        assertFalse(ReminderPolicy.key(appointment.id, appointment.startAt) in settings.deliveredReminders())
        Shadow.extract<PermissionRevokedNotificationManager>(notifications).revoked = false
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertEquals(1, notifications.activeNotifications.size)
        assertTrue(ReminderPolicy.key(appointment.id, appointment.startAt) in settings.deliveredReminders())
    }

    @Test fun workerIgnoresCancelledBookingAndDisabledChannelWithoutRecordingDelivery() = runBlocking {
        saveAppointment(appointment.copy(status = AppointmentStatus.CANCELLED))
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertTrue(notifications.activeNotifications.isEmpty())
        assertFalse(ReminderPolicy.key(appointment.id, appointment.startAt) in settings.deliveredReminders())
        saveAppointment(appointment)
        notifications.deleteNotificationChannel("visits")
        notifications.createNotificationChannel(NotificationChannel("visits", "Записи", NotificationManager.IMPORTANCE_NONE))
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertTrue(notifications.activeNotifications.isEmpty())
        assertFalse(ReminderPolicy.key(appointment.id, appointment.startAt) in settings.deliveredReminders())
    }
}
