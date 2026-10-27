package ru.lanwash.demo.data

import android.content.Context
import android.content.res.Configuration
import ru.lanwash.demo.domain.ThemeMode

/**
 * Синхронное зеркало выбранной темы: DataStore читается асинхронно, а тема окна
 * (фон сплэша) нужна до создания Activity. Пишется вместе с SettingsStore.setTheme.
 */
object ThemePrefs {
    private const val PREFS = "lanwash_theme"
    private const val KEY = "mode"

    fun save(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, mode.name).commit()
    }

    fun load(context: Context): ThemeMode = runCatching {
        ThemeMode.valueOf(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null).orEmpty())
    }.getOrDefault(ThemeMode.SYSTEM)

    fun isDark(context: Context): Boolean = when (load(context)) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM ->
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }
}
