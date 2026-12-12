package ru.lanwash.ui.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.lanwash.R
import ru.lanwash.domain.AppointmentStatus

class VisitPaymentStatusTest {
    @Test fun upcomingVisitIsPayableAtCashDesk() {
        assertEquals(R.string.client_pay_at_wash, appointmentPaymentLabel(AppointmentStatus.EXPECTED))
    }

    @Test fun completedVisitWasPaidAtCashDesk() {
        assertEquals(R.string.ui_paid, appointmentPaymentLabel(AppointmentStatus.COMPLETED))
    }

    @Test fun cancelledVisitHasNoPaidAmount() {
        assertNull(appointmentPaymentLabel(AppointmentStatus.CANCELLED))
    }
}
