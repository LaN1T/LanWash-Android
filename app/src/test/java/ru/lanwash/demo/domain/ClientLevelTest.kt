package ru.lanwash.demo.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClientLevelTest {
    @Test fun levelsUseCompletedVisitsAndNextThreshold() {
        assertEquals(ClientLevel("На старте", "Знакомый", 10), clientLevel(0))
        assertEquals(ClientLevel("На старте", "Знакомый", 1), clientLevel(9))
        assertEquals(ClientLevel("Знакомый", "Свой", 15), clientLevel(10))
        assertEquals(ClientLevel("Свой", "Легенда мойки", 25), clientLevel(25))
        assertEquals(ClientLevel("Легенда мойки", null, 0), clientLevel(50))
    }

    @Test fun negativeVisitsCannotBreakProgress() {
        assertEquals(ClientLevel("На старте", "Знакомый", 10), clientLevel(-1))
    }
}
