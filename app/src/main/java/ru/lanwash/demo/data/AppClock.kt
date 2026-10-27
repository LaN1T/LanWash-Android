package ru.lanwash.demo.data

import javax.inject.Inject

/** Tests advance visit dates without changing the device clock. */
open class AppClock @Inject constructor() {
    open fun now(): Long = System.currentTimeMillis()
}
