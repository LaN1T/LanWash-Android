package ru.lanwash.demo.notifications

import android.Manifest
import android.app.PendingIntent
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import ru.lanwash.demo.MainActivity
import ru.lanwash.demo.R
import ru.lanwash.demo.data.DemoDatabase
import ru.lanwash.demo.data.SettingsStore
import ru.lanwash.demo.domain.AppSnapshot
import ru.lanwash.demo.domain.Appointment
import ru.lanwash.demo.domain.AppointmentStatus
import ru.lanwash.demo.domain.Role
import ru.lanwash.demo.domain.User
import ru.lanwash.demo.domain.WashTime

/** WorkManager can run after completion or device sleep: recheck persisted facts. */
internal object ReminderPolicy {
    fun key(id: String, startAt: Long): String = "$id:$startAt"
    fun shouldNotify(appointment: Appointment?, scheduledStart: Long, now: Long): Boolean =
        appointment != null && appointment.status == AppointmentStatus.EXPECTED &&
            appointment.startAt == scheduledStart && appointment.startAt > now
    fun maySchedule(snapshot: AppSnapshot, appointment: Appointment): Boolean =
        snapshot.currentUser?.role == Role.CLIENT && appointment.userId == snapshot.currentUserId
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface VisitReminderEntryPoint {
    fun database(): DemoDatabase
    fun settings(): SettingsStore
}

/** Caller owns the delivery gate; cancellation must finish before a later post can run. */
private suspend fun cancelReminderWorkAndNotification(context: Context, id: String) {
    WorkManager.getInstance(context).cancelUniqueWork("visit-$id").await()
    NotificationManagerCompat.from(context).cancel(id.hashCode())
}

class VisitReminder(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString("id") ?: return Result.success()
        val dependencies = EntryPointAccessors.fromApplication(applicationContext, VisitReminderEntryPoint::class.java)
        return try {
            dependencies.settings().withReminderDelivery {
                if (!notificationsAllowed(applicationContext) || isStopped) return@withReminderDelivery Result.success()
                val dao = dependencies.database().dao()
                val appointment = dao.appointment(id)?.let { row ->
                    runCatching { persistedJson.decodeFromString<Appointment>(row.payload) }.getOrNull()
                } ?: return@withReminderDelivery Result.success()
                val currentId = dependencies.settings().settings.first().userId
                val currentUser = dao.users().find { it.id == currentId }?.let { row ->
                    runCatching { persistedJson.decodeFromString<User>(row.payload) }.getOrNull()
                }
                if (currentUser?.role != Role.CLIENT || currentUser.id != appointment.userId) {
                    return@withReminderDelivery Result.success()
                }
                // Legacy work lacked startAt; read the current row to keep it harmless.
                val scheduledStart = inputData.getLong("startAt", appointment.startAt)
                val key = ReminderPolicy.key(id, scheduledStart)
                if (key in dependencies.settings().deliveredReminders()) return@withReminderDelivery Result.success()
                val intent = PendingIntent.getActivity(applicationContext, id.hashCode(),
                    Intent(applicationContext, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(applicationContext.getString(R.string.notification_title))
                    .setContentText(inputData.getString("description"))
                    // На заблокированном экране — только «Скоро визит», без мойки и времени.
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setPublicVersion(NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle(applicationContext.getString(R.string.notification_title)).build())
                    .setOnlyAlertOnce(true)
                    .setContentIntent(intent).setAutoCancel(true).build()
                val latest = dao.appointment(id)?.let { row ->
                    runCatching { persistedJson.decodeFromString<Appointment>(row.payload) }.getOrNull()
                }
                if (!ReminderPolicy.shouldNotify(latest, scheduledStart, System.currentTimeMillis()) ||
                    isStopped || !notificationsAllowed(applicationContext)) return@withReminderDelivery Result.success()
                // A crash before this record leaves work recoverable. A retry replaces the same
                // notification instead of creating a second item or alerting an already visible one.
                try {
                    NotificationManagerCompat.from(applicationContext).notify(id.hashCode(), notification)
                } catch (_: SecurityException) {
                    // Android can revoke permission after the check. Keep this visit undelivered
                    // so the next permission grant/resume can schedule it again.
                    return@withReminderDelivery Result.success()
                }
                dependencies.settings().claimReminder(key)
                Result.success()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val CHANNEL_ID = "visits"
        private val persistedJson = Json { ignoreUnknownKeys = true }
        internal fun notificationsAllowed(context: Context): Boolean =
            (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
                NotificationManagerCompat.from(context).areNotificationsEnabled() &&
                context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL_ID)?.importance
                    ?.let { it != NotificationManager.IMPORTANCE_NONE } == true

        fun schedule(context: Context, id: String, startAt: Long, description: String) {
            if (startAt <= System.currentTimeMillis() || !notificationsAllowed(context)) return
            val delay = (startAt - System.currentTimeMillis() - TimeUnit.HOURS.toMillis(2)).coerceAtLeast(0)
            val request = OneTimeWorkRequestBuilder<VisitReminder>()
                .setInputData(workDataOf("id" to id, "startAt" to startAt, "description" to description))
                .setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork("visit-$id", ExistingWorkPolicy.KEEP, request)
        }

        suspend fun cancel(context: Context, id: String) = withContext(NonCancellable) {
            val dependencies = EntryPointAccessors.fromApplication(context, VisitReminderEntryPoint::class.java)
            dependencies.settings().withReminderDelivery {
                cancelReminderWorkAndNotification(context, id)
            }
        }
    }
}

/** Restore missing work after a process died between the Room commit and UI callback. */
@Singleton
class ReminderCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsStore,
) {
    suspend fun reconcile(snapshot: AppSnapshot) {
        if (!snapshot.ready || snapshot.loadError != null) return
        settings.withReminderDelivery {
            val current = snapshot.copy(currentUserId = settings.settings.first().userId)
            val delivered = settings.deliveredReminders()
            val now = System.currentTimeMillis()
            current.appointments.forEach { appointment ->
                if (!ReminderPolicy.maySchedule(current, appointment) ||
                    !ReminderPolicy.shouldNotify(appointment, appointment.startAt, now)) {
                    cancelReminderWorkAndNotification(context, appointment.id)
                } else if (ReminderPolicy.key(appointment.id, appointment.startAt) !in delivered) {
                    val wash = current.washes.find { it.id == appointment.washId }
                    val time = Instant.ofEpochMilli(appointment.startAt).atZone(WashTime.zone)
                        .format(DateTimeFormatter.ofPattern("dd.MM · HH:mm", Locale("ru")))
                    VisitReminder.schedule(context, appointment.id, appointment.startAt, "${wash?.name.orEmpty()} · $time")
                }
            }
        }
    }
}
