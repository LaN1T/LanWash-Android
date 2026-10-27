package ru.lanwash.demo

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Возврат со страницы оплаты по ссылке `<applicationId>://payment/<id>`. Ничего не показывает: закрывает страницу
 * оплаты поверх приложения и возвращает пользователя в MainActivity, а статус платежа приложение проверяет само.
 * Отдельная activity — чтобы MainActivity оставалась неэкспортируемой (docs/SECURITY-AUDIT.md).
 */
class PaymentReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}
