package ru.lanwash.demo.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as ControlRole
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.Role
import ru.lanwash.demo.domain.isValidPassword
import ru.lanwash.demo.domain.passwordScore
import ru.lanwash.demo.ui.theme.extendedColors

@Composable
fun AuthScreen(
    error: String? = null,
    loading: Boolean = false,
    onSignIn: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit,
    onDemo: (Role) -> Unit,
    onBusiness: () -> Unit = {},
) {
    var register by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf("") }
    var consent by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        if (register) {
            Row(Modifier.padding(start = 8.dp, top = 12.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { register = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.client_back)) }
                Text(stringResource(R.string.client_register_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            Text(stringResource(R.string.client_register_subtitle), Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary, RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)).padding(horizontal = 28.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.lw_logo_white), contentDescription = stringResource(R.string.client_brand_name), modifier = Modifier.size(54.dp), colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onPrimary))
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.client_brand_name), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(24.dp))
                Text(stringResource(R.string.client_login_title), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.client_login_subtitle), color = MaterialTheme.colorScheme.onPrimary.copy(alpha = .82f), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (register) {
                OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.client_name)) }, leadingIcon = { Icon(Icons.Default.PersonOutline, null) },
                    shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next))
            }
            PhoneField(phone, { phone = it }, enabled = !loading)
            PasswordField(password, { password = it }, stringResource(R.string.client_password), enabled = !loading)
            if (register) {
                PasswordStrength(password)
                PasswordField(repeat, { repeat = it }, stringResource(R.string.client_repeat_password), enabled = !loading,
                    mismatch = repeat.isNotEmpty() && repeat != password)
                if (repeat.isNotEmpty()) {
                    Text(stringResource(if (repeat == password) R.string.client_password_match else R.string.client_password_mismatch),
                        color = if (repeat == password) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                    value = consent,
                    enabled = !loading,
                    role = ControlRole.Checkbox,
                    onValueChange = { consent = it },
                ), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(consent, onCheckedChange = null, enabled = !loading, modifier = Modifier.size(48.dp))
                    Text(stringResource(R.string.client_consent), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (!error.isNullOrBlank()) {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
                    Text(error, Modifier.fillMaxWidth().padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                }
            }
            val canSubmit = phone.length == 10 && password.isNotBlank() &&
                (!register || (name.trim().isNotEmpty() && isValidPassword(password) && password == repeat && consent))
            Button(
                onClick = { if (register) onRegister(name.trim(), "+7$phone", password) else onSignIn("+7$phone", password) },
                enabled = canSubmit && !loading, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
            ) {
                if (loading) { CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)) }
                Text(stringResource(if (loading) R.string.client_loading else if (register) R.string.client_register else R.string.client_sign_in))
            }
            if (register) {
                TextButton(onClick = { register = false }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.client_have_account)) }
            } else {
                OutlinedButton(onClick = { register = true }, enabled = !loading, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
                    Text(stringResource(R.string.client_create_account))
                }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.client_demo_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.client_demo_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DemoAccount(Role.CLIENT, Icons.Default.PersonOutline, R.string.client_role_customer, R.string.client_demo_customer, Modifier.weight(1f), !loading, onDemo)
                DemoAccount(Role.OWNER, Icons.Default.Storefront, R.string.client_role_owner, R.string.client_demo_owner, Modifier.weight(1f), !loading, onDemo)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DemoAccount(Role.EMPLOYEE, Icons.Default.Badge, R.string.client_role_employee, R.string.client_demo_employee, Modifier.weight(1f), !loading, onDemo)
                DemoAccount(Role.ADMIN, Icons.Default.AdminPanelSettings, R.string.client_role_admin, R.string.client_demo_admin, Modifier.weight(1f), !loading, onDemo)
            }
            Text(stringResource(R.string.client_local_demo), Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            Text(stringResource(R.string.client_business_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.client_business_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = onBusiness, enabled = !loading, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.Storefront, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.client_business_connect))
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun DemoAccount(role: Role, icon: ImageVector, title: Int, subtitle: Int, modifier: Modifier, enabled: Boolean, onDemo: (Role) -> Unit) {
    OutlinedCard(onClick = { onDemo(role) }, modifier = modifier, enabled = enabled, shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
            Text(stringResource(subtitle), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 2)
        }
    }
}

@Composable
fun PhoneField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedTextField(value = value, onValueChange = { input ->
        var digits = input.filter(Char::isDigit)
        if (digits.length > 10 && (input.trimStart().startsWith("+") || value.length < 10) && (digits.startsWith("7") || digits.startsWith("8"))) digits = digits.drop(1)
        onValueChange(digits.take(10))
    }, modifier = modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
        label = { Text(stringResource(R.string.client_phone)) }, placeholder = { Text(stringResource(R.string.client_phone_hint)) },
        leadingIcon = { Icon(Icons.Default.Phone, null) }, shape = RoundedCornerShape(14.dp),
        visualTransformation = PhoneVisualTransformation, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next))
}

private object PhoneVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val value = text.text.take(10)
        if (value.isEmpty()) return TransformedText(AnnotatedString(""), OffsetMapping.Identity)
        val output = StringBuilder("+7 (")
        val positions = mutableListOf<Int>()
        value.forEachIndexed { index, char ->
            if (index == 3) output.append(") ")
            if (index == 6 || index == 8) output.append('-')
            positions += output.length
            output.append(char)
        }
        val rendered = output.toString()
        return TransformedText(AnnotatedString(rendered), object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = if (offset >= value.length) rendered.length else positions[offset.coerceAtLeast(0)]
            override fun transformedToOriginal(offset: Int): Int = positions.count { it < offset }.coerceIn(0, value.length)
        })
    }
}

@Composable
fun PasswordField(value: String, onValueChange: (String) -> Unit, label: String, enabled: Boolean = true, mismatch: Boolean = false) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(value, onValueChange, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = enabled, isError = mismatch,
        label = { Text(label) }, leadingIcon = { Icon(Icons.Default.Lock, null) },
        trailingIcon = { IconButton(onClick = { visible = !visible }) { Icon(if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
            stringResource(if (visible) R.string.client_password_hide else R.string.client_password_show)) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(), shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next))
}

@Composable
fun PasswordStrength(password: String) {
    val score = passwordScore(password)
    val color = when (score) { 0 -> MaterialTheme.colorScheme.outlineVariant; 1 -> MaterialTheme.colorScheme.error; 2 -> MaterialTheme.extendedColors.warning; else -> MaterialTheme.extendedColors.success }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(4) { index -> Box(Modifier.weight(1f).height(4.dp).background(if (index < score) color else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) }
        }
        val level = when (score) { 0 -> R.string.client_password_empty; 1 -> R.string.client_password_weak; 2 -> R.string.client_password_medium; 3 -> R.string.client_password_good; else -> R.string.client_password_strong }
        Text(stringResource(level), color = color, style = MaterialTheme.typography.labelMedium)
        val rules = listOf((password.length >= 8) to R.string.client_password_length,
            (password.any(Char::isUpperCase) && password.any(Char::isLowerCase)) to R.string.client_password_case,
            password.any(Char::isDigit) to R.string.client_password_digit,
            password.any { !it.isLetterOrDigit() && !it.isWhitespace() } to R.string.client_password_symbol)
        rules.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (satisfied, label) ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (satisfied) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null, modifier = Modifier.size(13.dp), tint = if (satisfied) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
