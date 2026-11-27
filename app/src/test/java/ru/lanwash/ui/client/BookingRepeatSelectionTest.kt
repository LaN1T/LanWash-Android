package ru.lanwash.ui.client

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.lanwash.domain.Service

class BookingRepeatSelectionTest {
    @Test fun repeatRestoresCarBaseServiceAndExtras() {
        val services = listOf(
            Service("base", "wash", "Мойка", "", 800, 40),
            Service("extra", "wash", "Воск", "", 300, 10, extra = true),
        )

        val selection = bookingRepeatSelection("car-1", listOf("base", "extra"), services)

        assertEquals("car-1", selection.carId)
        assertEquals("base", selection.serviceId)
        assertEquals(listOf("extra"), selection.extraIds)
    }
}
