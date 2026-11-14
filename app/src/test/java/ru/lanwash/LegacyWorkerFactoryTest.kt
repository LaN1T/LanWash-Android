package ru.lanwash

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.lanwash.notifications.VisitReminder

/** Напоминание, поставленное версией 1.4 под старым именем класса, после обновления выполняет VisitReminder. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class LegacyWorkerFactoryTest {
    @Test fun legacyReminderClassNameCreatesTheCurrentWorker() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var parameters: WorkerParameters? = null
        val capture = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? {
                parameters = workerParameters
                return null
            }
        }
        TestListenableWorkerBuilder.from(context, VisitReminder::class.java).setWorkerFactory(capture).build()
        val params = requireNotNull(parameters)
        assertTrue(LegacyWorkerFactory.createWorker(context, "ru.lanwash.demo.notifications.VisitReminder", params) is VisitReminder)
        // Остальные классы создаёт стандартная фабрика WorkManager.
        assertNull(LegacyWorkerFactory.createWorker(context, VisitReminder::class.java.name, params))
    }
}
