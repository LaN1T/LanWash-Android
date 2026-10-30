package ru.lanwash.demo.ui.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.BuildConfig
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.auth.PasswordField
import ru.lanwash.demo.ui.auth.PasswordStrength
import ru.lanwash.demo.ui.auth.PhoneField
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.roleIcon
import ru.lanwash.demo.ui.theme.extendedColors

@Composable
fun ProfileScreen(
    snapshot: AppSnapshot,
    onGarage: () -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onChangePassword: (String, String, () -> Unit) -> Unit,
    onUpdateProfile: (String, String, () -> Unit) -> Unit,
    onLogout: () -> Unit,
    onPersonalQr: () -> Unit,
    error: String? = null,
    onBack: (() -> Unit)? = null,
    loading: Boolean = false,
) {
    val user = snapshot.currentUser ?: return
    val cars = snapshot.cars.filter { it.userId == user.id }
    val now = rememberAppNow()
    val visits = remember(snapshot, user.id, now / 60_000) { snapshot.completedVisits().count { it.userId == user.id && it.completedAt <= now } }
    var passwordSheet by rememberSaveable { mutableStateOf(false) }
    var nameSheet by rememberSaveable { mutableStateOf(false) }
    var phoneSheet by rememberSaveable { mutableStateOf(false) }
    var logoutSheet by rememberSaveable { mutableStateOf(false) }
    var aboutSheet by rememberSaveable { mutableStateOf(false) }
    val dark = MaterialTheme.extendedColors.dark
    val level = clientLevel(visits)
    val levelStart = when { visits < 10 -> 0; visits < 25 -> 10; visits < 50 -> 25; else -> 50 }
    val levelEnd = when { visits < 10 -> 10; visits < 25 -> 25; visits < 50 -> 50; else -> 50 }
    val levelProgress = if (levelEnd == levelStart) 1f else (visits - levelStart).toFloat() / (levelEnd - levelStart)

    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.client_profile_title), onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(ScreenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LwCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    LwAvatar(user.name, size = 64.dp)
                    // Роль — под телефоном, а не справа: иначе длинная «Администратор» ломает имя и номер посимвольно.
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(user.name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(displayPhone(user.phone), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, softWrap = false)
                        LwStatus(user.role.title, Tone.BRAND, icon = roleIcon(user.role))
                    }
                }
                if (user.role == Role.CLIENT) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(level.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.ui_visits_count, visits, plural(visits, "визит", "визита", "визитов")), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary)
                    }
                    LinearProgressIndicator(progress = { levelProgress }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
                    Text(if (level.nextTitle != null) stringResource(R.string.client_profile_next_level, level.nextTitle, level.visitsToNext,
                        plural(level.visitsToNext, "мойка", "мойки", "моек")) else stringResource(R.string.client_profile_max_level),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val place = when (user.role) {
                        Role.EMPLOYEE -> {
                            val employee = snapshot.employees.find { it.userId == user.id }
                            listOfNotNull(employee?.position, snapshot.washes.find { it.id == user.washId }?.name).joinToString(" · ")
                        }
                        Role.OWNER -> {
                            val ownerId = user.ownerId ?: user.id
                            val count = snapshot.washes.count { it.ownerId == ownerId }
                            listOfNotNull(networkName(snapshot, ownerId).takeIf { it.isNotBlank() },
                                "$count ${plural(count, "мойка", "мойки", "моек")}").joinToString(" · ")
                        }
                        else -> stringResource(R.string.business_platform_moderation)
                    }
                    if (place.isNotBlank()) LwNote(place, tone = Tone.NEUTRAL, icon = Icons.Rounded.Storefront)
                }
            }
            if (user.role == Role.CLIENT) LwGroup {
                LwListRow(stringResource(R.string.client_qr_personal), subtitle = stringResource(R.string.client_qr_personal_body), icon = Icons.Rounded.QrCode2, onClick = onPersonalQr)
                LwDivider()
                LwListRow(stringResource(R.string.client_garage), subtitle = cars.joinToString(" · ") { it.title }.ifBlank { stringResource(R.string.client_garage_empty) },
                    icon = Icons.Rounded.DirectionsCar, onClick = onGarage)
            }

            LwSectionTitle(stringResource(R.string.client_personal_data))
            LwGroup {
                LwListRow(stringResource(R.string.client_name), subtitle = user.name, icon = Icons.Rounded.Badge, tone = Tone.NEUTRAL, onClick = { nameSheet = true }, enabled = !loading)
                LwDivider()
                LwListRow(stringResource(R.string.client_phone), subtitle = displayPhone(user.phone) + " · " + stringResource(R.string.ui_phone_is_login),
                    icon = Icons.Rounded.Phone, tone = Tone.NEUTRAL, onClick = { phoneSheet = true }, enabled = !loading)
                LwDivider()
                LwListRow(stringResource(R.string.client_change_password), icon = Icons.Rounded.Lock, tone = Tone.NEUTRAL, onClick = { passwordSheet = true }, enabled = !loading)
            }

            LwSectionTitle(stringResource(R.string.ui_appearance))
            LwCard(spacing = 14.dp) {
                Text(stringResource(R.string.ui_theme_label), style = MaterialTheme.typography.titleSmall)
                LwSegmented(listOf(
                    ThemeMode.SYSTEM to stringResource(R.string.ui_theme_system_short),
                    ThemeMode.LIGHT to stringResource(R.string.client_theme_light),
                    ThemeMode.DARK to stringResource(R.string.client_theme_dark),
                ), snapshot.themeMode, { if (!loading) onTheme(it) })
                Text(stringResource(R.string.client_app_icon), style = MaterialTheme.typography.titleSmall)
                AppIconChooser()
            }

            LwGroup {
                LwListRow(stringResource(R.string.client_about), subtitle = stringResource(R.string.client_about_version, BuildConfig.VERSION_NAME),
                    icon = Icons.Rounded.Info, tone = Tone.NEUTRAL, onClick = { aboutSheet = true })
                LwDivider()
                LwListRow(stringResource(R.string.client_logout), icon = Icons.AutoMirrored.Rounded.Logout, tone = Tone.ERROR,
                    titleColor = MaterialTheme.colorScheme.error, onClick = { logoutSheet = true }, enabled = !loading, trailing = {})
            }
            Text(stringResource(R.string.client_local_demo), Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (nameSheet) {
        var name by rememberSaveable(user.id) { mutableStateOf(user.name) }
        LwSheet({ nameSheet = false }, locked = loading) {
            LwSheetTitle(stringResource(R.string.client_edit_name))
            LwTextField(name, { name = it.take(60) }, stringResource(R.string.client_name), enabled = !loading, leadingIcon = Icons.Rounded.Badge)
            LwErrorText(error)
            LwButton(stringResource(R.string.client_save), { onUpdateProfile(name.trim(), user.phone) { nameSheet = false } }, Modifier.fillMaxWidth(),
                enabled = name.trim().length in 2..60 && name.trim() != user.name, loading = loading)
        }
    }
    if (phoneSheet) {
        var phone by rememberSaveable(user.id) { mutableStateOf(user.phone.filter(Char::isDigit).takeLast(10)) }
        LwSheet({ phoneSheet = false }, locked = loading) {
            LwSheetTitle(stringResource(R.string.client_edit_phone), stringResource(R.string.ui_phone_login_warning), Icons.Rounded.Phone)
            PhoneField(phone, { phone = it }, enabled = !loading)
            LwErrorText(error)
            LwButton(stringResource(R.string.client_save), { onUpdateProfile(user.name, "+7$phone") { phoneSheet = false } }, Modifier.fillMaxWidth(),
                enabled = phone.length == 10 && "+7$phone" != user.phone, loading = loading)
        }
    }
    if (passwordSheet) ChangePasswordSheet(loading, error, onDismiss = { passwordSheet = false },
        onSave = { current, new -> onChangePassword(current, new) { passwordSheet = false } })
    if (aboutSheet) LwSheet({ aboutSheet = false }) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(painterResource(if (dark) R.drawable.lw_logo_circle_dark else R.drawable.lw_logo_circle), stringResource(R.string.client_brand_name), Modifier.size(88.dp))
            Text(stringResource(R.string.client_brand_name), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.client_about_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.client_about_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
    if (logoutSheet) LwConfirmSheet(
        title = stringResource(R.string.client_logout_title),
        body = stringResource(if (user.role == Role.CLIENT) R.string.client_logout_body else R.string.ui_logout_business_body),
        confirm = stringResource(R.string.client_logout), onConfirm = onLogout, onDismiss = { logoutSheet = false },
        destructive = true, loading = loading, icon = Icons.AutoMirrored.Rounded.Logout)
}

@Composable
private fun AppIconChooser() {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(AppIconSwitcher.current(context)) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppIcon.entries.forEach { icon ->
            val on = icon == selected
            Surface(onClick = { AppIconSwitcher.request(context, icon); selected = icon }, modifier = Modifier.weight(1f).semantics { this.selected = on },
                shape = RoundedCornerShape(20.dp), color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                border = if (on) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null) {
                Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Image(painterResource(icon.previewRes), null, Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)))
                    Text(stringResource(icon.labelRes), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    Text(stringResource(R.string.client_app_icon_hint), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ChangePasswordSheet(loading: Boolean, error: String?, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var current by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    LwSheet(onDismiss, locked = loading) {
        LwSheetTitle(stringResource(R.string.client_change_password), icon = Icons.Rounded.Lock)
        PasswordField(current, { current = it }, stringResource(R.string.client_current_password), enabled = !loading)
        PasswordField(password, { password = it }, stringResource(R.string.client_new_password), enabled = !loading)
        PasswordStrength(password)
        PasswordField(repeat, { repeat = it }, stringResource(R.string.client_repeat_password), enabled = !loading, mismatch = repeat.isNotEmpty() && repeat != password)
        LwErrorText(error)
        LwButton(stringResource(R.string.client_save), { onSave(current, password) }, Modifier.fillMaxWidth(),
            enabled = current.isNotEmpty() && isValidPassword(password) && password == repeat, loading = loading)
    }
}

internal fun displayPhone(phone: String): String {
    val digits = phone.filter(Char::isDigit).takeLast(10)
    return if (digits.length == 10) "+7 (${digits.take(3)}) ${digits.substring(3, 6)}-${digits.substring(6, 8)}-${digits.takeLast(2)}" else phone
}
