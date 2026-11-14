package ru.lanwash.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.lanwash.ui.components.nextMinuteDelay

class RefreshPolicyTest {
    @Test fun successKeepsThirtySecondsAndErrorsBackOffUpToFiveMinutes() {
        assertEquals(30_000L, RefreshPolicy.delayAfter(0))
        // Без случайного укорочения: 1, 2, 4 минуты, дальше потолок 5 минут.
        assertEquals(60_000L, RefreshPolicy.delayAfter(1, random = 1.0))
        assertEquals(120_000L, RefreshPolicy.delayAfter(2, random = 1.0))
        assertEquals(240_000L, RefreshPolicy.delayAfter(3, random = 1.0))
        assertEquals(300_000L, RefreshPolicy.delayAfter(4, random = 1.0))
        assertEquals(300_000L, RefreshPolicy.delayAfter(1_000, random = 1.0))
    }

    @Test fun jitterOnlyShortensThePauseByAQuarter() {
        assertEquals(45_000L, RefreshPolicy.delayAfter(1, random = 0.0))
        assertEquals(225_000L, RefreshPolicy.delayAfter(9, random = 0.0))
        (1..20).forEach { failures ->
            val pause = RefreshPolicy.delayAfter(failures)
            assertTrue(pause in 45_000L..RefreshPolicy.MAX_BACKOFF_MILLIS)
        }
    }

    @Test fun clockTicksAtTheNextMinuteBoundary() {
        assertEquals(60_050L, nextMinuteDelay(120_000L))
        assertEquals(1_050L, nextMinuteDelay(179_000L))
        assertEquals(50L + 1, nextMinuteDelay(179_999L))
    }
}
