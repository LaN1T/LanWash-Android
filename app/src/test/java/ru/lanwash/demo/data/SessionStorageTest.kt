package ru.lanwash.demo.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SessionStorageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = SettingsStore(context, TestSessionCipher)

    @Test fun sessionIsStoredSealedNotAsPlainUserId() = runBlocking {
        settings.setUser("client-secret-id")
        assertEquals("client-secret-id", settings.settings.first().userId)
        val file = File(context.filesDir, "datastore/lanwash_settings.preferences_pb")
        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("client-secret-id"))
        settings.setUser(null)
        assertNull(settings.settings.first().userId)
    }

    @Test fun legacyPlainSessionIsIgnoredAndTamperedSessionIsRejected() = runBlocking {
        settings.writeRawForTest("current_user", "admin")
        assertNull(settings.settings.first().userId)
        settings.writeRawForTest("session", "forged-value")
        assertNull(settings.settings.first().userId)
        settings.setUser("client")
        assertNull(settings.readRawForTest("current_user"))
        assertEquals("client", settings.settings.first().userId)
    }
}
