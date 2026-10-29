package ru.lanwash.demo.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.ui.theme.BrandBlue
import ru.lanwash.demo.ui.theme.extendedColors
import java.text.NumberFormat
import java.util.Locale

// ---------- Форматирование ----------

private val rubles = NumberFormat.getIntegerInstance(Locale.forLanguageTag("ru-RU"))

fun money(amount: Int): String = rubles.format(amount) + " ₽"

fun number(amount: Int): String = rubles.format(amount)

/** Сумма для узкой плашки: от миллиона — «1,2 млн ₽», от ста тысяч — «125 тыс. ₽». */
fun compactMoney(amount: Int): String = when {
    amount >= 1_000_000 -> String.format(java.util.Locale.forLanguageTag("ru"), "%.1f млн ₽", amount / 1_000_000.0).replace(",0 ", " ")
    amount >= 100_000 -> "${amount / 1_000} тыс. ₽"
    else -> money(amount)
}

fun durationText(minutes: Int): String = when {
    minutes < 60 -> "$minutes мин"
    minutes % 60 == 0 -> "${minutes / 60} ч"
    else -> "${minutes / 60} ч ${minutes % 60} мин"
}

/** Русское склонение: 1 бонус, 2 бонуса, 5 бонусов. */
fun plural(count: Int, one: String, few: String, many: String): String {
    val n = kotlin.math.abs(count) % 100
    val last = n % 10
    return when {
        n in 11..14 -> many
        last == 1 -> one
        last in 2..4 -> few
        else -> many
    }
}

fun bonuses(count: Int): String = "${number(count)} ${plural(count, "бонус", "бонуса", "бонусов")}"

// ---------- Тона ----------

enum class Tone { NEUTRAL, BRAND, SUCCESS, WARNING, ERROR }

@Composable
fun toneContainer(tone: Tone): Color = when (tone) {
    Tone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHigh
    Tone.BRAND -> MaterialTheme.colorScheme.primaryContainer
    Tone.SUCCESS -> MaterialTheme.extendedColors.successContainer
    Tone.WARNING -> MaterialTheme.extendedColors.warningContainer
    Tone.ERROR -> MaterialTheme.colorScheme.errorContainer
}

@Composable
fun toneContent(tone: Tone): Color = when (tone) {
    Tone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    Tone.BRAND -> MaterialTheme.colorScheme.onPrimaryContainer
    Tone.SUCCESS -> MaterialTheme.extendedColors.success
    Tone.WARNING -> MaterialTheme.extendedColors.warning
    Tone.ERROR -> MaterialTheme.colorScheme.error
}

// ---------- Поверхности ----------

val CardShape = RoundedCornerShape(24.dp)

@Composable
fun LwCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    shape: Shape = CardShape,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    spacing: Dp = 12.dp,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(spacing), content = content)
    }
    if (onClick != null) Surface(onClick = onClick, modifier = modifier, enabled = enabled, shape = shape, color = color, contentColor = contentColor, border = border, content = body)
    else Surface(modifier = modifier, shape = shape, color = color, contentColor = contentColor, border = border, content = body)
}

/** Группа строк внутри одной карточки, как в настройках iOS/Android. */
@Composable
fun LwGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = CardShape, color = MaterialTheme.colorScheme.surface) {
        Column(content = content)
    }
}

@Composable
fun LwDivider(inset: Dp = 72.dp) {
    HorizontalDivider(Modifier.padding(start = inset, end = 16.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

/** Фирменный синий блок со знаком LW. Главная вещь на экране: кошелёк, ближайший визит. */
@Composable
fun LwHeroCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(22.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    val body: @Composable () -> Unit = {
        Box {
            Image(
                painterResource(R.drawable.lw_logo_white), null,
                Modifier.align(Alignment.BottomEnd).offset(x = 40.dp, y = 26.dp).size(width = 230.dp, height = 92.dp).alpha(.13f),
                contentScale = ContentScale.Fit,
            )
            Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
    if (onClick != null) Surface(onClick = onClick, modifier = modifier, shape = shape, color = BrandBlue, contentColor = Color.White, content = body)
    else Surface(modifier = modifier, shape = shape, color = BrandBlue, contentColor = Color.White, content = body)
}

/** Полупрозрачная плашка внутри синего героя. */
@Composable
fun HeroChip(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(modifier.clip(CircleShape).background(Color.White.copy(alpha = .16f)).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = Color.White)
        Text(text, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------- Кнопки ----------

enum class LwButtonStyle { PRIMARY, SECONDARY, OUTLINE, GHOST, DANGER, ON_HERO, ON_HERO_SOFT }

@Composable
fun LwButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: LwButtonStyle = LwButtonStyle.PRIMARY,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    height: Dp = 56.dp,
) {
    val cs = MaterialTheme.colorScheme
    val (container, content) = when (style) {
        LwButtonStyle.PRIMARY -> cs.primary to cs.onPrimary
        LwButtonStyle.SECONDARY -> cs.primaryContainer to cs.onPrimaryContainer
        LwButtonStyle.OUTLINE -> Color.Transparent to cs.primary
        LwButtonStyle.GHOST -> Color.Transparent to cs.primary
        LwButtonStyle.DANGER -> cs.errorContainer to cs.error
        LwButtonStyle.ON_HERO -> Color.White to BrandBlue
        LwButtonStyle.ON_HERO_SOFT -> Color.White.copy(alpha = .18f) to Color.White
    }
    val transparent = style == LwButtonStyle.GHOST || style == LwButtonStyle.OUTLINE
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = height),
        enabled = enabled && !loading,
        shape = CircleShape,
        border = if (style == LwButtonStyle.OUTLINE) BorderStroke(1.5.dp, cs.outline) else null,
        colors = ButtonDefaults.buttonColors(
            containerColor = container, contentColor = content,
            disabledContainerColor = if (transparent) Color.Transparent else cs.onSurface.copy(alpha = .08f),
            disabledContentColor = cs.onSurface.copy(alpha = .38f),
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = if (style == LwButtonStyle.GHOST) 12.dp else 22.dp, vertical = 8.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), color = content, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
        } else if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Две кнопки в ряд. На узком экране или при крупном системном шрифте встают друг под другом,
 * чтобы подписи не сжимались до «Зап…» или одной точки. [equal] — делить ширину поровну.
 */
@Composable
fun LwButtonPair(
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    equal: Boolean = true,
    minRowWidth: Dp = 300.dp,
) {
    BoxWithConstraints(modifier) {
        if (maxWidth / LocalDensity.current.fontScale < minRowWidth) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            first(Modifier.fillMaxWidth())
            second(Modifier.fillMaxWidth())
        } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            first(Modifier.weight(1f))
            second(if (equal) Modifier.weight(1f) else Modifier)
        }
    }
}

@Composable
fun LwPrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) =
    LwButton(text, onClick, modifier, LwButtonStyle.PRIMARY, enabled, icon = icon)

@Composable
fun LwIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surface, tint: Color = MaterialTheme.colorScheme.onSurface, size: Dp = 48.dp, enabled: Boolean = true) {
    Surface(onClick = onClick, enabled = enabled, modifier = modifier.size(size), shape = CircleShape, color = container, contentColor = tint) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription, Modifier.size(22.dp)) }
    }
}

// ---------- Чипы и переключатели ----------

@Composable
fun LwChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, enabled = enabled,
        modifier = modifier.heightIn(min = 40.dp).semantics { this.selected = selected },
        shape = CircleShape,
        color = if (selected) cs.primary else cs.surface,
        contentColor = if (selected) cs.onPrimary else cs.onSurface,
        border = if (selected) null else BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (icon != null) Icon(icon, null, Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
fun <T> LwSegmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val dark = MaterialTheme.extendedColors.dark
    Row(modifier.fillMaxWidth().clip(CircleShape).background(cs.surfaceContainerHigh).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Surface(
                onClick = { onSelect(value) },
                modifier = Modifier.weight(1f).heightIn(min = 44.dp).semantics { this.selected = on; role = Role.Tab },
                shape = CircleShape,
                color = if (on) (if (dark) cs.surfaceContainerHighest else cs.surface) else Color.Transparent,
                contentColor = if (on) cs.onSurface else cs.onSurfaceVariant,
                shadowElevation = if (on && !dark) 1.dp else 0.dp,
            ) {
                Box(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun LwSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier,
    subtitle: String? = null, enabled: Boolean = true, icon: ImageVector? = null) {
    Row(modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) }
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (icon != null) LwIconTile(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onCheckedChange = null, enabled = enabled, colors = SwitchDefaults.colors(
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            uncheckedBorderColor = MaterialTheme.colorScheme.outline,
            uncheckedThumbColor = MaterialTheme.colorScheme.outline,
        ))
    }
}

// ---------- Статусы и бейджи ----------

@Composable
fun LwStatus(text: String, tone: Tone, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val fg = toneContent(tone)
    Row(modifier.clip(CircleShape).background(toneContainer(tone)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (icon != null) Icon(icon, null, Modifier.size(14.dp), tint = fg)
        else Box(Modifier.size(6.dp).background(fg, CircleShape))
        Text(text, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun LwBadge(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Text(text, Modifier.clip(CircleShape).background(color.copy(alpha = .12f)).padding(horizontal = 10.dp, vertical = 5.dp),
        style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
}

@Composable
fun LwIconTile(icon: ImageVector, modifier: Modifier = Modifier, tone: Tone = Tone.BRAND, size: Dp = 42.dp) {
    Box(modifier.size(size).clip(RoundedCornerShape(size * .34f)).background(toneContainer(tone)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size * .5f), tint = toneContent(tone))
    }
}

@Composable
fun LwAvatar(name: String, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    Box(modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase().ifBlank { "•" }, color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = if (size >= 64.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge)
    }
}

// ---------- Заголовки и строки ----------

@Composable
fun LwHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(modifier.fillMaxWidth().padding(start = if (onBack != null) 12.dp else 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (onBack != null) LwIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack, container = MaterialTheme.colorScheme.surface)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, Modifier.semantics { heading() },
                style = if (onBack != null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

@Composable
fun LwTopBar(title: String, onBack: (() -> Unit)? = null, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) =
    LwHeader(title, subtitle = subtitle, onBack = onBack, actions = actions)

@Composable
fun LwSectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        if (action != null) TextButton(onClick = onAction) { Text(action, style = MaterialTheme.typography.labelMedium) }
    }
}

@Composable
fun LwListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    tone: Tone = Tone.BRAND,
    titleColor: Color = Color.Unspecified,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    titleMaxLines: Int = Int.MAX_VALUE,
    subtitleMaxLines: Int = Int.MAX_VALUE,
    below: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 64.dp)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when {
            leading != null -> leading()
            icon != null -> LwIconTile(icon, tone = tone)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = titleColor, maxLines = titleMaxLines, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = subtitleMaxLines, overflow = TextOverflow.Ellipsis)
            if (below != null) Box(Modifier.padding(top = 4.dp)) { below() }
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun LwKeyValue(label: String, value: String, modifier: Modifier = Modifier, emphasized: Boolean = false, valueColor: Color = Color.Unspecified) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, Modifier.weight(1f), style = if (emphasized) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = if (emphasized) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = if (emphasized) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleSmall,
            color = valueColor, textAlign = TextAlign.End)
    }
}

@Composable
fun LwMetric(value: String, label: String, modifier: Modifier = Modifier, icon: ImageVector? = null, valueColor: Color = Color.Unspecified) {
    LwCard(modifier, spacing = 6.dp, contentPadding = PaddingValues(16.dp)) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        // Значение уменьшается, чтобы поместиться в узкую плашку целиком, а не обрезаться многоточием.
        var scale by remember(value) { mutableFloatStateOf(1f) }
        val base = MaterialTheme.typography.headlineMedium
        Text(value, style = base.copy(fontSize = base.fontSize * scale), color = valueColor, maxLines = 1, softWrap = false,
            onTextLayout = { layout -> if (layout.hasVisualOverflow && scale > .55f) scale -= .08f })
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

/** Плашка-подсказка: что важно знать и почему. */
@Composable
fun LwNote(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.BRAND, icon: ImageVector? = null) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(toneContainer(tone)).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = toneContent(tone))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = toneContent(tone))
    }
}

// ---------- Пустые состояния ----------

@Composable
fun LwEmptyState(icon: ImageVector, title: String, modifier: Modifier = Modifier, body: String? = null, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(84.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(38.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (body != null) Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) LwButton(action, onAction, style = LwButtonStyle.SECONDARY, height = 48.dp)
    }
}

@Composable
fun LwEmpty(title: String, action: String? = null, onAction: () -> Unit = {}) =
    LwEmptyState(Icons.Rounded.Inbox, title, action = action, onAction = onAction)

// ---------- Поля ----------

@Composable
fun LwTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    leadingIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    placeholder: String? = null,
    supporting: String? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    suffix: String? = null,
) {
    val cs = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value, onValueChange = onValueChange, modifier = modifier.fillMaxWidth(), enabled = enabled,
        singleLine = singleLine, minLines = minLines, maxLines = maxLines,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        leadingIcon = leadingIcon?.let { { Icon(it, null) } },
        trailingIcon = trailing,
        supportingText = supporting?.let { { Text(it) } },
        suffix = suffix?.let { { Text(it) } },
        isError = isError,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        shape = RoundedCornerShape(18.dp),
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = cs.surface, unfocusedContainerColor = cs.surface, disabledContainerColor = cs.surfaceContainer,
            errorContainerColor = cs.surface,
            unfocusedBorderColor = cs.outlineVariant, focusedBorderColor = cs.primary,
        ),
    )
}

/** Строка «Осталось: …» над неактивной кнопкой — человек видит, почему нельзя продолжить. */
@Composable
fun LwMissingHint(missing: List<String>, modifier: Modifier = Modifier) {
    if (missing.isEmpty()) return
    Text(stringResource(R.string.ui_missing, missing.joinToString(", ")), modifier.fillMaxWidth(), textAlign = TextAlign.Center,
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ---------- Нижняя панель действия ----------

@Composable
fun LwBottomBar(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

// ---------- Нижние листы ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LwSheet(onDismiss: () -> Unit, locked: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val isLocked by rememberUpdatedState(locked)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { it != SheetValue.Hidden || !isLocked })
    ModalBottomSheet(
        onDismissRequest = { if (!isLocked) onDismiss() },
        sheetState = state,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outline) },
    ) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

@Composable
fun LwSheetTitle(title: String, body: String? = null, icon: ImageVector? = null, tone: Tone = Tone.BRAND) {
    if (icon != null) LwIconTile(icon, tone = tone, size = 56.dp)
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
    if (body != null) Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun LwErrorText(error: String?) {
    if (!error.isNullOrBlank()) LwNote(error, tone = Tone.ERROR)
}

/** Подтверждение необратимого действия: последствия простыми словами и две кнопки. */
@Composable
fun LwConfirmSheet(
    title: String,
    body: String?,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    loading: Boolean = false,
    error: String? = null,
    icon: ImageVector? = null,
    dismiss: String? = null,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    LwSheet(onDismiss, locked = loading) {
        LwSheetTitle(title, body, icon, if (destructive) Tone.ERROR else Tone.BRAND)
        extra()
        LwErrorText(error)
        LwButton(confirm, onConfirm, Modifier.fillMaxWidth(), if (destructive) LwButtonStyle.DANGER else LwButtonStyle.PRIMARY, loading = loading)
        LwButton(dismiss ?: stringResource(R.string.cancel), onDismiss, Modifier.fillMaxWidth(), LwButtonStyle.GHOST, enabled = !loading)
    }
}

/** Контейнер содержимого экрана: единые поля и отступ снизу. */
val ScreenPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp)

@Composable
fun LwPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = LwCard(modifier, content = content)

@Composable
fun BigNumber(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Text(text, modifier, style = MaterialTheme.typography.displayMedium, color = color, fontWeight = FontWeight.ExtraBold, maxLines = 1)
}
