package ru.lanwash.demo

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Bundle
import com.yandex.mapkit.MapKitFactory
import dagger.hilt.android.HiltAndroidApp
import ru.lanwash.demo.ui.components.AppIconSwitcher

@HiltAndroidApp
class LanWashApplication : Application() {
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
