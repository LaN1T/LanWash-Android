package ru.lanwash

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.yandex.mapkit.MapKitFactory
import dagger.hilt.android.HiltAndroidApp
import ru.lanwash.notifications.VisitReminder
import ru.lanwash.ui.components.AppIconSwitcher

/**
 * Задачи WorkManager хранят имя класса Worker. Напоминания, поставленные версиями по 1.4 включительно
 * (пакет ru.lanwash.demo), после обновления выполняются тем же VisitReminder, а не падают на старом имени.
 */
internal object LegacyWorkerFactory : WorkerFactory() {
    const val LEGACY_VISIT_REMINDER = "ru.lanwash.demo.notifications.VisitReminder"

    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? =
        if (workerClassName == LEGACY_VISIT_REMINDER) VisitReminder(appContext, workerParameters) else null
}

@HiltAndroidApp
class LanWashApplication : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(LegacyWorkerFactory).build()

    private var startedActivities = 0

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.MAPKIT_API_KEY.isNotBlank()) {
            MapKitFactory.setApiKey(BuildConfig.MAPKIT_API_KEY)
            // Интерфейс только на русском — подписи на карте тоже, даже если язык системы другой.
            MapKitFactory.setLocale("ru_RU")
            MapKitFactory.initialize(this)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("visits", getString(R.string.notifications_channel), NotificationManager.IMPORTANCE_DEFAULT))
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { startedActivities++ }
            override fun onActivityStopped(activity: Activity) {
                startedActivities--
                if (startedActivities == 0) AppIconSwitcher.applyPending(this@LanWashApplication)
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
