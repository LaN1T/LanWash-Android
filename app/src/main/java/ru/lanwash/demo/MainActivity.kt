package ru.lanwash.demo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import ru.lanwash.demo.ui.LanWashApp

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(if (ru.lanwash.demo.data.ThemePrefs.isDark(this)) R.style.Theme_LanWash_Dark else R.style.Theme_LanWash)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { LanWashApp() }
    }
}
