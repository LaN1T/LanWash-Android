package ru.lanwash.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkPricingTest {
    @Test fun monthlyAndYearlyPricesMatchTheNewTariff() {
        assertEquals(1490, networkMonthlyPrice(1))
        assertEquals(2280, networkMonthlyPrice(2))
        assertEquals(3860, networkMonthlyPrice(4))
        assertEquals(22800, networkInvoicePrice(2, NetworkPeriod.YEAR))
    }

    @Test fun networkIsActiveOnlyDuringItsPaidOrTrialPeriod() {
        val legacy = WashNetwork("network", "owner", "Сеть", 1999, 2, 100, active = true)
        val trial = legacy.copy(validUntil = 200, billingPeriod = NetworkPeriod.TRIAL)

        assertTrue(legacy.isActiveAt(150))
        assertTrue(trial.isActiveAt(199))
        assertFalse(trial.isActiveAt(200))
        assertFalse(trial.copy(active = false).isActiveAt(150))
    }
}
