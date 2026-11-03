package ru.lanwash.demo.ui.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as ControlRole
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.BuildConfig
import ru.lanwash.demo.Edition
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.Role
import ru.lanwash.demo.domain.isValidPassword
import ru.lanwash.demo.domain.passwordScore
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.theme.BrandBlue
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
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var consent by rememberSaveable { mutableStateOf(false) }
    var termsAccepted by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = register) { register = false }
    val missing = buildList {
        if (register && name.trim().isEmpty()) add(stringResource(R.string.ui_missing_name))
        if (phone.length != 10) add(stringResource(R.string.ui_missing_phone))
        if (password.isBlank()) add(stringResource(R.string.ui_missing_password))
        else if (register && !isValidPassword(password)) add(stringResource(R.string.ui_missing_strong_password))
        if (register && password.isNotBlank() && password != repeat) add(stringResource(R.string.ui_missing_repeat))
        if (register && !consent) add(stringResource(R.string.ui_missing_consent))
        if (register && !termsAccepted) add(stringResource(R.string.ui_missing_consent))
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) {
        Hero(register)
        Surface(
            Modifier.padding(horizontal = 16.dp).offset(y = (-36).dp).fillMaxWidth().shadow(18.dp, RoundedCornerShape(30.dp), clip = false),
            shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // В «LanWash Бизнес» аккаунты выдают владелец и администратор: регистрации нет, только вход.
                if (Edition.registration) LwSegmented(listOf(false to stringResource(R.string.client_sign_in), true to stringResource(R.string.client_register)), register, { register = it })
                AnimatedVisibility(register) {
                    LwTextField(name, { name = it.take(60) }, stringResource(R.string.client_name), leadingIcon = Icons.Rounded.Person, enabled = !loading,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next))
                }
                PhoneField(phone, { phone = it }, enabled = !loading)
                PasswordField(password, { password = it }, stringResource(if (register) R.string.ui_new_password else R.string.client_password), enabled = !loading)
                AnimatedVisibility(register) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PasswordStrength(password)
                        PasswordField(repeat, { repeat = it }, stringResource(R.string.client_repeat_password), enabled = !loading,
                            mismatch = repeat.isNotEmpty() && repeat != password)
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).toggleable(consent, enabled = !loading, role = ControlRole.Checkbox) { consent = it }
                            .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(consent, onCheckedChange = null, enabled = !loading, modifier = Modifier.padding(12.dp))
                            ConsentText()
                        }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).toggleable(termsAccepted, enabled = !loading, role = ControlRole.Checkbox) { termsAccepted = it }
                            .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(termsAccepted, onCheckedChange = null, enabled = !loading, modifier = Modifier.padding(12.dp))
                            TermsText()
                        }
                    }
                }
                LwErrorText(error)
                // Бизнес-аккаунт в клиентском приложении: тот же человек может быть и клиентом — предлагаем регистрацию на этот номер.
                if (Edition.registration && !register && error?.contains("бизнес-аккаунт", ignoreCase = true) == true)
                    LwButton(stringResource(R.string.auth_register_as_client), { register = true; password = "" }, Modifier.fillMaxWidth(),
                        LwButtonStyle.SECONDARY, icon = Icons.Rounded.PersonAdd, enabled = !loading)
                LwButton(
                    stringResource(if (register) R.string.client_create_account else R.string.client_sign_in),
                    { if (register) onRegister(name.trim(), "+7$phone", password) else onSignIn("+7$phone", password) },
                    Modifier.fillMaxWidth(), enabled = missing.isEmpty(), loading = loading,
                )
                if (phone.isNotEmpty() || password.isNotEmpty() || register) LwMissingHint(missing)
            }
        }
        Column(Modifier.padding(horizontal = 20.dp).offset(y = (-16).dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Четыре кнопки демо-входа есть только в demo-сборке: в client и business нет встроенных аккаунтов.
            if (BuildConfig.DEMO) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.client_demo_title), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.client_demo_subtitle), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DemoTile(Role.CLIENT, Icons.Rounded.DirectionsCar, R.string.client_role_customer, R.string.client_demo_customer, Modifier.weight(1f), !loading, onDemo)
                    DemoTile(Role.EMPLOYEE, Icons.Rounded.QrCodeScanner, R.string.client_role_employee, R.string.client_demo_employee, Modifier.weight(1f), !loading, onDemo)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DemoTile(Role.OWNER, Icons.Rounded.Insights, R.string.client_role_owner, R.string.client_demo_owner, Modifier.weight(1f), !loading, onDemo)
                    DemoTile(Role.ADMIN, Icons.Rounded.AdminPanelSettings, R.string.client_role_admin, R.string.client_demo_admin, Modifier.weight(1f), !loading, onDemo)
                }
            }
            if (Edition.businessApply) LwCard(Modifier.fillMaxWidth().padding(top = 6.dp), onClick = onBusiness, enabled = !loading,
                color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Storefront, null, tint = MaterialTheme.colorScheme.primary)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.client_business_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.client_business_subtitle), style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null)
                }
            }
            Text(stringResource(R.string.client_local_demo), Modifier.fillMaxWidth().padding(vertical = 8.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ConsentText() {
    val document = stringResource(R.string.auth_consent_document)
    val template = stringResource(R.string.auth_consent, "\u0001", "\u0002")
    val link = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    val text = buildAnnotatedString {
        val (before, rest) = template.split("\u0001", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        val (middle, after) = rest.split("\u0002", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        append(before)
        withLink(LinkAnnotation.Url("https://lanwash.ru/consent.html", link)) { append(document) }
        append(middle)
        append(after)
    }
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TermsText() {
    val terms = stringResource(R.string.auth_consent_terms)
    val template = stringResource(R.string.auth_terms_accept, "\u0001", "\u0002")
    val link = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    val text = buildAnnotatedString {
        val (before, rest) = template.split("\u0001", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        val (middle, after) = rest.split("\u0002", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        append(before)
        withLink(LinkAnnotation.Url("https://lanwash.ru/terms.html", link)) { append(terms) }
        append(middle)
        append(after)
    }
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Hero(register: Boolean) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp)).background(BrandBlue)) {
        Image(painterResource(R.drawable.lw_logo_white), null, Modifier.align(Alignment.BottomEnd).offset(x = 60.dp, y = 30.dp).size(width = 300.dp, height = 120.dp),
            contentScale = ContentScale.Fit, alpha = .10f)
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 64.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(painterResource(R.drawable.lw_logo_white), stringResource(R.string.client_brand_name), Modifier.height(40.dp).width(100.dp),
                contentScale = ContentScale.Fit, alignment = Alignment.CenterStart)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(if (register) R.string.client_register_title else R.string.client_login_title),
                style = MaterialTheme.typography.displaySmall, color = Color.White)
            Text(stringResource(if (register) R.string.client_register_subtitle else R.string.client_login_subtitle),
                style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = .86f))
        }
    }
}

@Composable
private fun DemoTile(role: Role, icon: ImageVector, title: Int, subtitle: Int, modifier: Modifier, enabled: Boolean, onDemo: (Role) -> Unit) {
    LwCard(modifier, onClick = { onDemo(role) }, enabled = enabled, contentPadding = PaddingValues(16.dp), spacing = 10.dp) {
        LwIconTile(icon)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(subtitle), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 2, maxLines = 2)
        }
    }
}

@Composable
fun PhoneField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    LwTextField(value, { input ->
        var digits = input.filter(Char::isDigit)
        if (digits.length > 10 && (input.trimStart().startsWith("+") || value.length < 10) && (digits.startsWith("7") || digits.startsWith("8"))) digits = digits.drop(1)
        onValueChange(digits.take(10))
    }, stringResource(R.string.client_phone), modifier, enabled = enabled, leadingIcon = Icons.Rounded.Phone,
        placeholder = stringResource(R.string.client_phone_hint), visualTransformation = PhoneVisualTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next))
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
    var visible by remember { mutableStateOf(false) }
    LwTextField(value, onValueChange, label, enabled = enabled, isError = mismatch, leadingIcon = Icons.Rounded.Lock,
        supporting = if (mismatch) stringResource(R.string.client_password_mismatch) else null,
        trailing = {
            IconButton(onClick = { visible = !visible }) {
                Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    stringResource(if (visible) R.string.client_password_hide else R.string.client_password_show))
            }
        },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next))
}

@Composable
fun PasswordStrength(password: String) {
    val score = passwordScore(password)
    val color = when (score) {
        0 -> MaterialTheme.colorScheme.outline
        1 -> MaterialTheme.colorScheme.error
        2 -> MaterialTheme.extendedColors.warning
        else -> MaterialTheme.extendedColors.success
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(4) { index -> Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(if (index < score) color else MaterialTheme.colorScheme.surfaceContainerHigh)) }
            }
            val level = when (score) { 0 -> R.string.client_password_empty; 1 -> R.string.client_password_weak; 2 -> R.string.client_password_medium; 3 -> R.string.client_password_good; else -> R.string.client_password_strong }
            Text(stringResource(level), color = color, style = MaterialTheme.typography.labelMedium)
        }
        val rules = listOf((password.length >= 8) to R.string.client_password_length,
            (password.any(Char::isUpperCase) && password.any(Char::isLowerCase)) to R.string.client_password_case,
            password.any(Char::isDigit) to R.string.client_password_digit,
            password.any { !it.isLetterOrDigit() && !it.isWhitespace() } to R.string.client_password_symbol)
        rules.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (satisfied, label) ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(if (satisfied) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(16.dp),
                            tint = if (satisfied) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.outline)
                        Text(stringResource(label), style = MaterialTheme.typography.labelSmall,
                            color = if (satisfied) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
