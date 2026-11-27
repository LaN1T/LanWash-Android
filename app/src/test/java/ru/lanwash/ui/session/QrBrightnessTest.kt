package ru.lanwash.ui.session

import android.app.Application
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(application = Application::class)
@RunWith(RobolectricTestRunner::class)
class QrBrightnessTest {
    @Test fun restoreReturnsThePreviousManualBrightness() {
        val window = Robolectric.buildActivity(android.app.Activity::class.java).get().window
        window.attributes = window.attributes.apply { screenBrightness = 0.35f }

        QrBrightness.boost(window)
        assertEquals(1f, window.attributes.screenBrightness)
        QrBrightness.restore(window)

        assertEquals(0.35f, window.attributes.screenBrightness)
    }

    @Test fun restoreReturnsAutomaticBrightnessAndClearsOverride() {
        val window = Robolectric.buildActivity(android.app.Activity::class.java).get().window
        window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }

        QrBrightness.boost(window)
        QrBrightness.restore(window)

        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, window.attributes.screenBrightness)
    }
}
