package ru.lanwash.data.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckoutUrlTest {
    @Test fun onlyWebPagesOpenAsCheckout() {
        assertTrue(isSafeCheckoutUrl("https://yoomoney.ru/checkout/payments/v2/contract?orderId=1", allowHttp = false))
        assertFalse(isSafeCheckoutUrl("http://pay.example.ru/1", allowHttp = false))
        assertTrue(isSafeCheckoutUrl("http://10.0.2.2:8080/v1/test-gateway/1", allowHttp = true))
        listOf("intent://scan#Intent;scheme=zxing;end", "javascript:alert(1)", "file:///data/data/ru.lanwash.app/files",
            "content://ru.lanwash.app/x", "ru.lanwash.app://payment/1", "https:///nohost", "", "не ссылка").forEach {
            assertFalse(it, isSafeCheckoutUrl(it, allowHttp = true))
        }
    }
}
