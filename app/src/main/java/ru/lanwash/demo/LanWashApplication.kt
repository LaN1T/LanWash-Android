package ru.lanwash.demo

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.yandex.mapkit.MapKitFactory
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class LanWashApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.MAPKIT_API_KEY.isNotBlank()) {
            MapKitFactory.setApiKey(BuildConfig.MAPKIT_API_KEY)
            MapKitFactory.initialize(this)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("visits", getString(R.string.notifications_channel), NotificationManager.IMPORTANCE_DEFAULT))
    }
}
