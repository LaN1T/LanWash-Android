package ru.lanwash.demo.ui.client

import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.BuildConfig
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.auth.PasswordField
import ru.lanwash.demo.ui.auth.PasswordStrength
import ru.lanwash.demo.ui.auth.PhoneField
import ru.lanwash.demo.ui.components.AppIconPicker
import ru.lanwash.demo.ui.components.rememberAppNow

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
    val visits = snapshot.completedVisits().count { it.userId == user.id && it.completedAt <= now }
    var settings by rememberSaveable { mutableStateOf(false) }
    var passwordDialog by rememberSaveable { mutableStateOf(false) }
    var nameDialog by rememberSaveable { mutableStateOf(false) }
    var phoneDialog by rememberSaveable { mutableStateOf(false) }
    var logoutDialog by rememberSaveable { mutableStateOf(false) }
    var aboutDialog by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.client_back)) }
            Text(stringResource(R.string.client_profile_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(68.dp)) {
                Box(contentAlignment = Alignment.Center) { Text(user.name.take(1).uppercase(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(user.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(user.role.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (user.role == Role.CLIENT) {
            OutlinedCard(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.client_profile_level), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.client_profile_visits, visits), style = MaterialTheme.typography.labelLarge)
                    }
                    LinearProgressIndicator(progress = { (visits % 10) / 10f }, modifier = Modifier.fillMaxWidth().height(5.dp))
                    Text(stringResource(R.string.client_profile_progress, 10 - visits % 10), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            ProfileRow(Icons.Default.QrCode, stringResource(R.string.client_qr_personal), stringResource(R.string.client_qr_personal_body), onPersonalQr)
        }
        Text(stringResource(R.string.client_personal_data), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedCard(shape = RoundedCornerShape(14.dp)) {
            Column {
                ProfileDataRow(Icons.Default.PersonOutline, stringResource(R.string.client_name), user.name) { nameDialog = true }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                ProfileDataRow(Icons.Default.Phone, stringResource(R.string.client_phone), displayPhone(user.phone)) { phoneDialog = true }
                if (user.role == Role.CLIENT) {
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    ProfileDataRow(Icons.Default.DirectionsCar, stringResource(R.string.client_garage), cars.joinToString(" · ") { it.title }.ifBlank { stringResource(R.string.client_garage_empty) }, onGarage)
                }
            }
        }
        ProfileRow(Icons.Default.Settings, stringResource(R.string.client_settings), stringResource(R.string.client_settings_body)) { settings = true }
        ProfileRow(Icons.Default.Info, stringResource(R.string.client_about), stringResource(R.string.client_about_version, BuildConfig.VERSION_NAME)) { aboutDialog = true }
        Text(stringResource(R.string.client_local_demo), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        Spacer(Modifier.height(12.dp))
    }
    if (settings) AlertDialog(onDismissRequest = { settings = false }, title = { Text(stringResource(R.string.client_settings)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.client_theme), style = MaterialTheme.typography.labelLarge)
            ThemeMode.entries.forEach { mode ->
                Surface(onClick = { if (!loading) onTheme(mode) }, enabled = !loading, shape = RoundedCornerShape(10.dp), color = if (mode == snapshot.themeMode) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = snapshot.themeMode == mode, onClick = { onTheme(mode) }, enabled = !loading)
                        Text(stringResource(when (mode) { ThemeMode.SYSTEM -> R.string.client_theme_system; ThemeMode.LIGHT -> R.string.client_theme_light; ThemeMode.DARK -> R.string.client_theme_dark }))
                    }
                }
            }
            HorizontalDivider()
            Text(stringResource(R.string.client_app_icon), style = MaterialTheme.typography.labelLarge)
            AppIconPicker()
            HorizontalDivider()
            TextButton(onClick = { settings = false; passwordDialog = true }, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Lock, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.client_change_password)) }
            TextButton(onClick = { settings = false; logoutDialog = true }, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.client_logout), color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = { TextButton(onClick = { settings = false }) { Text(stringResource(R.string.client_close)) } })
    if (nameDialog) {
        var name by rememberSaveable(user.id) { mutableStateOf(user.name) }
        AlertDialog(onDismissRequest = { if (!loading) nameDialog = false }, title = { Text(stringResource(R.string.client_edit_name)) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(), enabled = !loading, singleLine = true, label = { Text(stringResource(R.string.client_name)) }, shape = RoundedCornerShape(14.dp))
            }
        }, confirmButton = { TextButton(onClick = { onUpdateProfile(name.trim(), user.phone) { nameDialog = false } }, enabled = !loading && name.trim().length in 2..60) { Text(stringResource(if (loading) R.string.client_loading else R.string.client_save)) } },
            dismissButton = { TextButton(onClick = { nameDialog = false }, enabled = !loading) { Text(stringResource(R.string.client_cancel)) } })
    }
    if (phoneDialog) {
        var phone by rememberSaveable(user.id) { mutableStateOf(user.phone.filter(Char::isDigit).takeLast(10)) }
        AlertDialog(onDismissRequest = { if (!loading) phoneDialog = false }, title = { Text(stringResource(R.string.client_edit_phone)) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                PhoneField(phone, { phone = it }, enabled = !loading)
            }
        }, confirmButton = { TextButton(onClick = { onUpdateProfile(user.name, "+7$phone") { phoneDialog = false } }, enabled = !loading && phone.length == 10) { Text(stringResource(if (loading) R.string.client_loading else R.string.client_save)) } },
            dismissButton = { TextButton(onClick = { phoneDialog = false }, enabled = !loading) { Text(stringResource(R.string.client_cancel)) } })
    }
    if (passwordDialog) ChangePasswordDialog(loading, error, onDismiss = { passwordDialog = false }, onSave = { current, new -> onChangePassword(current, new) { passwordDialog = false } })
    if (aboutDialog) {
        val darkTheme = when (snapshot.themeMode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
        }
        AlertDialog(onDismissRequest = { aboutDialog = false }, text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(painterResource(if (darkTheme) R.drawable.lw_logo_circle_dark else R.drawable.lw_logo_circle), stringResource(R.string.client_brand_name), Modifier.size(84.dp))
                Text(stringResource(R.string.client_brand_name), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.client_about_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.client_about_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }, confirmButton = { TextButton(onClick = { aboutDialog = false }) { Text(stringResource(R.string.client_close)) } })
    }
    if (logoutDialog) AlertDialog(onDismissRequest = { if (!loading) logoutDialog = false }, title = { Text(stringResource(R.string.client_logout_title)) }, text = { Text(stringResource(R.string.client_logout_body)) },
        confirmButton = { TextButton(onClick = onLogout, enabled = !loading) { Text(stringResource(R.string.client_logout)) } },
        dismissButton = { TextButton(onClick = { logoutDialog = false }, enabled = !loading) { Text(stringResource(R.string.client_cancel)) } })
}

@Composable
private fun ProfileRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProfileDataRow(icon: ImageVector, label: String, value: String, onClick: () -> Unit) {
    Surface(onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleSmall)
            }
            Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ChangePasswordDialog(loading: Boolean, error: String?, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var current by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf("") }
    AlertDialog(onDismissRequest = { if (!loading) onDismiss() }, title = { Text(stringResource(R.string.client_change_password)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            PasswordField(current, { current = it }, stringResource(R.string.client_current_password), enabled = !loading)
            PasswordField(password, { password = it }, stringResource(R.string.client_new_password), enabled = !loading)
            PasswordStrength(password)
            PasswordField(repeat, { repeat = it }, stringResource(R.string.client_repeat_password), enabled = !loading, mismatch = repeat.isNotEmpty() && repeat != password)
            if (repeat.isNotEmpty()) Text(stringResource(if (password == repeat) R.string.client_password_match else R.string.client_password_mismatch), color = if (password == repeat) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton(onClick = { onSave(current, password) }, enabled = !loading && current.isNotEmpty() && isValidPassword(password) && password == repeat) { Text(stringResource(if (loading) R.string.client_loading else R.string.client_save)) } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !loading) { Text(stringResource(R.string.client_cancel)) } })
}

private fun displayPhone(phone: String): String {
    val digits = phone.filter(Char::isDigit).takeLast(10)
    return if (digits.length == 10) "+7 (${digits.take(3)}) ${digits.substring(3, 6)}-${digits.substring(6, 8)}-${digits.takeLast(2)}" else phone
}
