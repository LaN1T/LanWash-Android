package ru.lanwash.ui.components

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.lanwash.R

/**
 * Ярлыки на рабочем столе — activity-alias из AndroidManifest.xml. Их имена — из прежних версий
 * (пакет ru.lanwash.demo, по 1.4 включительно) и меняться не должны: иначе после обновления пропадут ярлыки с рабочего стола
 * и сбросится выбранная иконка (система хранит включённый ярлык по имени компонента).
 */
enum class AppIcon(val aliasClass: String, val labelRes: Int, val previewRes: Int) {
    BLUE("ru.lanwash.demo.icon.IconBlue", R.string.client_app_icon_blue, R.drawable.lw_logo),
    DARK("ru.lanwash.demo.icon.IconDark", R.string.client_app_icon_dark, R.drawable.lw_logo_dark),
    LIGHT("ru.lanwash.demo.icon.IconLight", R.string.client_app_icon_light, R.drawable.lw_logo_light);

    fun component(packageName: String) = ComponentName(packageName, aliasClass)
}

object AppIconSwitcher {
    private const val PREFS = "app_icon"
    private const val KEY_CURRENT = "variant"
    private const val KEY_PENDING = "pending"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** То, что выбрал пользователь (может ещё не совпадать с активным алиасом). */
    fun current(context: Context): AppIcon {
        val saved = prefs(context).getString(KEY_PENDING, null) ?: prefs(context).getString(KEY_CURRENT, null)
        return saved?.let { runCatching { AppIcon.valueOf(it) }.getOrNull() } ?: AppIcon.BLUE
    }

    /** Отключаемый алиас убивает запущенную через него Activity, поэтому переключаем в фоне. */
    fun request(context: Context, icon: AppIcon) {
        prefs(context).edit().putString(KEY_PENDING, icon.name).commit()
    }

    fun applyPending(context: Context) {
        runCatching {
            val pending = prefs(context).getString(KEY_PENDING, null)
                ?.let { runCatching { AppIcon.valueOf(it) }.getOrNull() } ?: return
            val pm = context.packageManager
            val pkg = context.packageName
            pm.setComponentEnabledSetting(pending.component(pkg), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            AppIcon.entries.filter { it != pending }.forEach { variant ->
                pm.setComponentEnabledSetting(variant.component(pkg), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
            prefs(context).edit().putString(KEY_CURRENT, pending.name).remove(KEY_PENDING).commit()
        }
    }
}

@Composable
fun AppIconPicker() {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(AppIconSwitcher.current(context)) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppIcon.entries.forEach { icon ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        onClick = { AppIconSwitcher.request(context, icon); selected = icon },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(2.dp, if (icon == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Image(painterResource(icon.previewRes), stringResource(icon.labelRes), Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)))
                    }
                    Text(stringResource(icon.labelRes), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text(stringResource(R.string.client_app_icon_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
