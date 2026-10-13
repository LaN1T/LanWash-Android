package ru.lanwash.demo.ui

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.lanwash.demo.ui.components.durationText

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class DurationTextTest {
    @Test fun minutesUnderAnHourStayInMinutes() {
        assertEquals("40 мин", durationText(40))
    }
    @Test fun fullHoursDropMinutes() {
        assertEquals("1 ч", durationText(60))
        assertEquals("2 ч", durationText(120))
    }
    @Test fun mixedHoursAndMinutes() {
        assertEquals("1 ч 30 мин", durationText(90))
        assertEquals("2 ч 30 мин", durationText(150))
    }
}
