package ru.lanwash.ui.session

import android.view.Window
import android.view.WindowManager

object QrBrightness {
    private var previousBrightness: Float? = null

    fun boost(window: Window) {
        if (previousBrightness == null) previousBrightness = window.attributes.screenBrightness
        window.attributes = window.attributes.apply {
            screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
        }
    }

    fun restore(window: Window) {
        val previous = previousBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = window.attributes.apply { screenBrightness = previous }
        previousBrightness = null
    }
}
