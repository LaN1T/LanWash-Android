package ru.lanwash.data

import javax.inject.Inject

/** Источник текущего времени: тесты сдвигают его, не меняя часы устройства. */
open class AppClock @Inject constructor() {
    open fun now(): Long = System.currentTimeMillis()
}
