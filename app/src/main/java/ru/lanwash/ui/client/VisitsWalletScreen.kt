package ru.lanwash.ui.client

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.lanwash.R
import kotlinx.coroutines.launch
import ru.lanwash.domain.*
import ru.lanwash.ui.components.*
import ru.lanwash.ui.theme.extendedColors
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

// ======================= Записи =======================

@Composable
fun VisitsScreen(
    snapshot: AppSnapshot,
    onCancelBooking: (String, () -> Unit) -> Unit,
    onQr: (String) -> Unit,
    onMap: () -> Unit,
    onRepeat: (String, Appointment?) -> Unit,
    onWallet: () -> Unit,
    onUseSubscription: (String, String, () -> Unit) -> Unit = { _, _, _ -> },
    onSubmitReview: ((String, Int, String, () -> Unit) -> Unit)? = null,
    loading: Boolean = false,
    error: String? = null,
    /** Записи старше снимка (`/v1/history`); null — кнопки «Показать раньше» нет. */
    loadOlderAppointments: (suspend (Long) -> HistoryPage<Appointment>)? = null,
) {
    val user = snapshot.currentUser ?: return
    val now = rememberAppNow()
    val older = remember(user.id) { loadOlderAppointments?.let { OlderHistory(it) } }
    val scope = rememberCoroutineScope()
    var history by rememberSaveable { mutableStateOf(false) }
    var reviewWashId by rememberSaveable { mutableStateOf<String?>(null) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var cancelId by rememberSaveable { mutableStateOf<String?>(null) }
    var subscriptionAppointmentId by rememberSaveable { mutableStateOf<String?>(null) }
    val upcoming = snapshot.appointments.filter { it.userId == user.id && it.status == AppointmentStatus.EXPECTED }.sortedBy { it.startAt }
    val loadedPast = older?.items.orEmpty().filter { old -> old.userId == user.id && snapshot.appointments.none { it.id == old.id } }
    val past = snapshot.appointments.filter { it.userId == user.id && it.status != AppointmentStatus.EXPECTED } +
        loadedPast.filter { it.status != AppointmentStatus.EXPECTED }.distinctBy { it.id }
    val findAppointment: (String?) -> Appointment? = { id -> snapshot.appointments.find { it.id == id } ?: loadedPast.find { it.id == id } }
    val receiptVisits = snapshot.completedVisits().filter { it.userId == user.id && it.kind == VisitKind.RECEIPT }
    val context = LocalContext.current

    Column(Modifier.fillMaxSize()) {
    LwHeader(stringResource(R.string.nav_visits),
        subtitle = if (upcoming.isEmpty()) stringResource(R.string.ui_visits_none_upcoming) else pluralUpcoming(upcoming.size),
        actions = { LwIconButton(Icons.Rounded.QrCode2, stringResource(R.string.client_qr_personal), { onQr("personal") }, tint = MaterialTheme.colorScheme.primary) })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            LwSegmented(listOf(false to (stringResource(R.string.client_active) + if (upcoming.isNotEmpty()) " · ${upcoming.size}" else ""),
                true to stringResource(R.string.client_history)), history, { history = it })
        }
        if (!history) {
            if (upcoming.isEmpty()) item {
                LwEmptyState(Icons.Rounded.EventAvailable, stringResource(R.string.client_empty_active), body = stringResource(R.string.client_empty_active_body),
                    action = stringResource(R.string.ui_find_wash), onAction = onMap)
            }
            upcoming.firstOrNull()?.let { next ->
                item(key = next.id) {
                    NextVisitHero(snapshot, next, now, onQr = { onQr(next.id) }, onDetails = { detailId = next.id }, onCancel = { cancelId = next.id },
                        onRoute = {
                            snapshot.washes.find { it.id == next.washId }?.let { wash ->
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://yandex.ru/maps/?rtext=~${wash.latitude},${wash.longitude}"))) }
                            }
                        })
                }
            }
            if (upcoming.size > 1) {
                item { LwSectionTitle(stringResource(R.string.ui_later)) }
                item {
                    LwGroup {
                        upcoming.drop(1).forEachIndexed { index, appointment ->
                            if (index > 0) LwDivider()
                            AppointmentRow(snapshot, appointment, now) { detailId = appointment.id }
                        }
                    }
                }
            }
        } else {
            val records = (past.map { HistoryEntry(it.id, it.washId, it.completedAt ?: it.startAt, it) } +
                receiptVisits.map { HistoryEntry(it.sourceId, it.washId, it.completedAt, null, it) }).sortedByDescending { it.time }
            if (records.isEmpty()) item { LwEmptyState(Icons.Rounded.History, stringResource(R.string.client_empty_history), body = stringResource(R.string.ui_history_empty_body)) }
            records.groupBy { monthTitle(it.time) }.forEach { (month, entries) ->
                item(key = "month-$month") { LwSectionTitle(month) }
                item(key = "group-$month") {
                    LwGroup {
                        entries.forEachIndexed { index, entry ->
                            if (index > 0) LwDivider()
                            HistoryRow(snapshot, entry, onOpen = { entry.appointment?.let { detailId = it.id } }, onRepeat = { onRepeat(entry.washId, entry.appointment) })
                        }
                    }
                }
            }
            if (older != null && !older.exhausted) item(key = "older") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LwErrorText(older.error)
                    LwButton(stringResource(R.string.ui_show_earlier), {
                        val oldest = (snapshot.appointments.filter { it.userId == user.id } + older.items).minOfOrNull { it.startAt }
                        scope.launch { older.loadMore(oldest ?: System.currentTimeMillis()) }
                    }, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY, loading = older.loading, icon = Icons.Rounded.History, height = 46.dp)
                }
            }
            item {
                LwCard(onClick = onWallet, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ReceiptLong, null)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.ui_receipt_cta_title), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.ui_receipt_cta_body), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
    }

    findAppointment(detailId)?.let { appointment ->
        AppointmentSheet(snapshot, appointment, now, loading, onDismiss = { detailId = null },
            onQr = { detailId = null; onQr(appointment.id) },
            onCancel = { detailId = null; cancelId = appointment.id },
            onPayWithSubscription = { detailId = null; subscriptionAppointmentId = appointment.id },
            onPayAtWash = { onUseSubscription(appointment.id, "") { detailId = null } },
            onRepeat = { detailId = null; onRepeat(appointment.washId, appointment) },
            onRate = if (onSubmitReview != null && appointment.status == AppointmentStatus.COMPLETED) {
                { detailId = null; reviewWashId = appointment.washId } } else null)
    }
    reviewWashId?.let { washId ->
        ru.lanwash.ui.map.ReviewSheet(snapshot.washes.find { it.id == washId }?.name.orEmpty(), null, loading, error,
            onDismiss = { reviewWashId = null }) { rating, text -> onSubmitReview?.invoke(washId, rating, text) { reviewWashId = null } }
    }
    snapshot.appointments.find { it.id == cancelId }?.let { appointment ->
        LwConfirmSheet(
            title = stringResource(R.string.ui_cancel_title, relativeDayTime(appointment.startAt)),
            body = stringResource(R.string.client_cancel_booking_body) + if (appointment.bonusSpend > 0) "\n" + stringResource(R.string.ui_cancel_bonus_back, bonuses(appointment.bonusSpend)) else "",
            confirm = stringResource(R.string.client_cancel_booking), onConfirm = { onCancelBooking(appointment.id) { cancelId = null } },
            onDismiss = { cancelId = null }, destructive = true, loading = loading, error = error, icon = Icons.Rounded.EventBusy,
            dismiss = stringResource(R.string.client_keep_booking))
    }
    snapshot.appointments.find { it.id == subscriptionAppointmentId }?.let { appointment ->
        val wash = snapshot.washes.find { it.id == appointment.washId }
        val options = snapshot.subscriptions.filter { it.userId == user.id && it.ownerId == wash?.ownerId && availableSubscriptionVisits(snapshot, it) > 0 && it.expiresAt > maxOf(now, appointment.startAt) }.sortedBy(Subscription::expiresAt)
        LwSheet({ subscriptionAppointmentId = null }, locked = loading) {
            LwSheetTitle(stringResource(R.string.client_subscription_pay_title), stringResource(R.string.client_subscription_conditions), Icons.Rounded.CardMembership)
            LwErrorText(error)
            options.forEach { subscription ->
                LwCard(Modifier.fillMaxWidth(), onClick = { onUseSubscription(appointment.id, subscription.id) { subscriptionAppointmentId = null } }, enabled = !loading,
                    color = MaterialTheme.colorScheme.surfaceContainer, contentPadding = PaddingValues(0.dp)) {
                    LwListRow(subscription.title, subtitle = stringResource(R.string.client_subscription_remaining, availableSubscriptionVisits(snapshot, subscription), clientDate(subscription.expiresAt)),
                        icon = Icons.Rounded.CardMembership)
                }
            }
            if (options.isEmpty()) LwNote(stringResource(R.string.client_subscriptions_empty), tone = Tone.NEUTRAL)
            LwButton(stringResource(R.string.cancel), { subscriptionAppointmentId = null }, Modifier.fillMaxWidth(), LwButtonStyle.GHOST, enabled = !loading)
        }
    }
}

private data class HistoryEntry(val id: String, val washId: String, val time: Long, val appointment: Appointment? = null, val receipt: VisitRecord? = null)

@Composable
private fun pluralUpcoming(count: Int): String = stringResource(R.string.ui_visits_upcoming, count, plural(count, "запись", "записи", "записей"))

private val monthFormat = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.forLanguageTag("ru-RU"))
private fun monthTitle(time: Long): String = Instant.ofEpochMilli(time).atZone(WashTime.zone).format(monthFormat).replaceFirstChar { it.titlecase(Locale.forLanguageTag("ru-RU")) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NextVisitHero(snapshot: AppSnapshot, appointment: Appointment, now: Long, onQr: () -> Unit, onDetails: () -> Unit, onCancel: () -> Unit, onRoute: () -> Unit) {
    val wash = snapshot.washes.find { it.id == appointment.washId }
    val quote = snapshot.paymentQuote(appointment, now)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LwHeroCard(onClick = onDetails) {
            HeroChip(relativeDay(appointment.startAt) + " · " + untilText(appointment.startAt, now), icon = Icons.Rounded.Schedule)
            Text(clientTime(appointment.startAt), style = MaterialTheme.typography.displayLarge)
            Text(wash?.name.orEmpty(), style = MaterialTheme.typography.titleLarge)
            Text(bookedServices(snapshot, appointment).joinToString(" + ") { it.name } + " · " + stringResource(R.string.ui_post, appointment.post),
                style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .88f))
            // На узком экране сумма уходит под номер целиком, а не рвётся на «1 80 / 0 ₽».
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (appointment.carPlate.isNotBlank()) RegistrationPlate(appointment.carPlate, appointment.carRegion, Modifier.align(Alignment.CenterVertically), compact = true)
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (appointment.subscriptionId != null) stringResource(R.string.client_subscription_paid) else money(quote.moneyPaid), style = MaterialTheme.typography.titleLarge,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(R.string.ui_at_wash), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .8f), maxLines = 1)
                }
            }
            LwButtonPair(
                { LwButton(stringResource(R.string.qr_title), onQr, it, LwButtonStyle.ON_HERO, icon = Icons.Rounded.QrCode2, height = 50.dp) },
                { LwButton(stringResource(R.string.ui_route), onRoute, it, LwButtonStyle.ON_HERO_SOFT, icon = Icons.Rounded.Directions, height = 50.dp) },
                Modifier.padding(top = 6.dp),
                equal = false,
            )
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onDetails) { Text(stringResource(R.string.ui_details_and_payment), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            TextButton(onCancel) { Text(stringResource(R.string.client_cancel_booking), color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun AppointmentRow(snapshot: AppSnapshot, appointment: Appointment, now: Long, onClick: () -> Unit) {
    val wash = snapshot.washes.find { it.id == appointment.washId }
    val quote = snapshot.paymentQuote(appointment, now)
    LwListRow(
        title = relativeDayTime(appointment.startAt),
        subtitle = listOfNotNull(wash?.name, appointment.carTitle.takeIf { it.isNotBlank() }).joinToString(" · "),
        leading = { DateBadge(appointment.startAt) },
        trailing = {},
        onClick = onClick,
        titleMaxLines = 1,
        subtitleMaxLines = 1,
        below = {
            RowMeta({ AppointmentBadge(appointment.status) },
                if (appointment.subscriptionId != null) stringResource(R.string.ui_subscription_short) else money(quote.moneyPaid))
        },
    )
}

/** Нижняя строка записи: статус слева, сумма и кешбэк справа; при нехватке ширины сумма уходит на новую строку. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RowMeta(badge: @Composable () -> Unit, amount: String?, cashback: Int = 0) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        badge()
        if (amount != null) Column(horizontalAlignment = Alignment.End) {
            Text(amount, style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            if (cashback > 0) Text("+" + bonuses(cashback), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.success,
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DateBadge(time: Long) {
    val date = Instant.ofEpochMilli(time).atZone(WashTime.zone)
    Column(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(date.format(DateTimeFormatter.ofPattern("MMM", Locale.forLanguageTag("ru-RU"))).trimEnd('.'), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun HistoryRow(snapshot: AppSnapshot, entry: HistoryEntry, onOpen: () -> Unit, onRepeat: () -> Unit) {
    val wash = snapshot.washes.find { it.id == entry.washId }
    val appointment = entry.appointment
    val receipt = entry.receipt
    val cancelled = appointment?.status == AppointmentStatus.CANCELLED
    val title = when {
        receipt != null -> stringResource(R.string.client_receipt_visit)
        appointment != null -> bookedServices(snapshot, appointment).joinToString(" + ") { it.name }.ifBlank { wash?.name.orEmpty() }
        else -> ""
    }
    val paid = receipt?.moneyPaid ?: appointment?.moneyPaid ?: 0
    val cashback = receipt?.cashback ?: appointment?.cashback ?: 0
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // Статус и сумма живут под подзаголовком, а не справа: иначе чип «Отменено» съедает ширину
        // названия и длинное слово вроде «Комплексная» рвётся посимвольно. Название — в одну строку.
        LwListRow(
            title = title,
            subtitle = listOfNotNull(clientDate(entry.time), wash?.name?.substringAfter("·")?.trim(),
                stringResource(R.string.walkin_short).takeIf { appointment?.walkIn == true }).joinToString(" · "),
            leading = { DateBadge(entry.time) },
            trailing = {},
            onClick = if (appointment != null) onOpen else null,
            modifier = Modifier.weight(1f),
            titleMaxLines = 1,
            subtitleMaxLines = 1,
            below = {
                RowMeta({ appointment?.let { AppointmentBadge(it.status, it.cancelReason, shortNoShow = true) } ?: LwStatus(stringResource(R.string.ui_receipt_badge), Tone.BRAND, icon = Icons.Rounded.Receipt) },
                    if (cancelled) null else money(paid), cashback)
            },
        )
        if (wash?.published == true) IconButton(onRepeat, Modifier.padding(end = 8.dp)) {
            Icon(Icons.Rounded.Replay, stringResource(R.string.ui_repeat), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

internal fun appointmentPaymentLabel(status: AppointmentStatus): Int? = when (status) {
    AppointmentStatus.EXPECTED -> R.string.client_pay_at_wash
    AppointmentStatus.COMPLETED -> R.string.ui_paid
    AppointmentStatus.CANCELLED -> null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppointmentSheet(
    snapshot: AppSnapshot,
    appointment: Appointment,
    now: Long,
    loading: Boolean,
    onDismiss: () -> Unit,
    onQr: () -> Unit,
    onCancel: () -> Unit,
    onPayWithSubscription: () -> Unit,
    onPayAtWash: () -> Unit,
    onRepeat: () -> Unit,
    onRate: (() -> Unit)? = null,
) {
    val user = snapshot.currentUser ?: return
    val expected = appointment.status == AppointmentStatus.EXPECTED
    val quote = if (expected) snapshot.paymentQuote(appointment, now) else null
    val wash = snapshot.washes.find { it.id == appointment.washId }
    val base = snapshot.services.find { it.id == appointment.serviceIds.singleOrNull() }
    val usable = snapshot.subscriptions.filter { it.userId == user.id && it.ownerId == wash?.ownerId && availableSubscriptionVisits(snapshot, it) > 0 &&
        it.expiresAt > maxOf(now, appointment.startAt) }
    // Абонемент покрывает одну основную услугу без дополнительных не дороже своего потолка.
    val eligible = expected && appointment.serviceIds.size == 1 && base?.extra == false &&
        usable.any { appointment.total in 1..it.maxVisitTotal }
    val hasSubscription = usable.isNotEmpty()
    LwSheet(onDismiss, locked = loading) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column {
                Text(relativeDayTime(appointment.startAt), style = MaterialTheme.typography.headlineSmall, maxLines = 1)
                Text(wash?.name.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (appointment.cancelReason != CancelReason.NO_SHOW) AppointmentBadge(appointment.status, appointment.cancelReason, shortNoShow = true)
        }
        if (appointment.status == AppointmentStatus.CANCELLED && appointment.cancelReason == CancelReason.NO_SHOW)
            LwNote(stringResource(R.string.cancel_reason_no_show) + ". " + stringResource(R.string.ui_cancel_bonus_released), tone = Tone.WARNING, icon = Icons.Rounded.Info)
        if (appointment.carTitle.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(appointment.carTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            RegistrationPlate(appointment.carPlate, appointment.carRegion, compact = true)
        }
        LwCard(color = MaterialTheme.colorScheme.surfaceContainer, spacing = 8.dp) {
            bookedServices(snapshot, appointment).forEach { LwKeyValue(it.name, money(it.price)) }
            val spent = quote?.bonusSpend ?: appointment.bonusSpend
            if (spent > 0 && appointment.status != AppointmentStatus.CANCELLED) LwKeyValue(stringResource(R.string.ui_paid_with_bonuses), "−" + number(spent), valueColor = MaterialTheme.extendedColors.success)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            when {
                appointment.status == AppointmentStatus.CANCELLED -> LwKeyValue(stringResource(R.string.client_payment_status), stringResource(R.string.client_payment_not_made), emphasized = true)
                appointment.subscriptionId != null -> LwKeyValue(stringResource(R.string.client_subscription_payment), stringResource(R.string.client_subscription_paid), emphasized = true)
                else -> appointmentPaymentLabel(appointment.status)?.let { label ->
                    LwKeyValue(stringResource(label), money(quote?.moneyPaid ?: appointment.moneyPaid), emphasized = true)
                }
            }
            if (appointment.status == AppointmentStatus.COMPLETED && appointment.cashback > 0) LwStatus("+" + bonuses(appointment.cashback), Tone.SUCCESS, icon = Icons.Rounded.AutoAwesome)
        }
        if (expected) {
            when {
                appointment.subscriptionId != null -> LwButton(stringResource(R.string.client_subscription_pay_at_wash), onPayAtWash, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY, enabled = !loading)
                eligible && hasSubscription -> LwButton(stringResource(R.string.client_subscription_pay), onPayWithSubscription, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY,
                    icon = Icons.Rounded.CardMembership, enabled = !loading)
                hasSubscription -> LwNote(stringResource(R.string.ui_subscription_not_eligible), tone = Tone.NEUTRAL, icon = Icons.Rounded.Info)
            }
            LwButton(stringResource(R.string.client_show_qr), onQr, Modifier.fillMaxWidth(), icon = Icons.Rounded.QrCode2, enabled = !loading)
            LwButton(stringResource(R.string.client_cancel_booking), onCancel, Modifier.fillMaxWidth(), LwButtonStyle.GHOST, enabled = !loading)
        } else if (wash?.published == true) {
            if (onRate != null) LwButton(stringResource(R.string.review_rate), onRate, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY, icon = Icons.Rounded.RateReview)
            LwButton(stringResource(R.string.ui_repeat_booking), onRepeat, Modifier.fillMaxWidth(), icon = Icons.Rounded.Replay)
        }
    }
}

@Composable
internal fun AppointmentBadge(status: AppointmentStatus, cancelReason: String = "", shortNoShow: Boolean = false) {
    when (status) {
        AppointmentStatus.EXPECTED -> LwStatus(stringResource(R.string.client_status_expected), Tone.WARNING, icon = Icons.Rounded.Schedule)
        AppointmentStatus.COMPLETED -> LwStatus(stringResource(R.string.client_status_done), Tone.SUCCESS, icon = Icons.Rounded.Check)
        // Причина видна прямо в истории: неявка, отмена клиентом или мойкой.
        AppointmentStatus.CANCELLED -> when (cancelReason) {
            CancelReason.NO_SHOW -> if (shortNoShow) LwStatus("Опоздание", Tone.ERROR, icon = Icons.Rounded.TimerOff)
                else LwStatus(stringResource(R.string.cancel_reason_no_show), Tone.ERROR, icon = Icons.Rounded.TimerOff)
            CancelReason.CLIENT -> LwStatus(stringResource(R.string.cancel_reason_client), Tone.NEUTRAL, icon = Icons.Rounded.Close)
            CancelReason.WASH -> LwStatus(stringResource(R.string.cancel_reason_wash), Tone.NEUTRAL, icon = Icons.Rounded.Close)
            CancelReason.EXPIRED -> LwStatus(stringResource(R.string.cancel_reason_expired), Tone.NEUTRAL, icon = Icons.Rounded.Close)
            else -> LwStatus(stringResource(R.string.client_status_canceled), Tone.NEUTRAL, icon = Icons.Rounded.Close)
        }
    }
}

// ======================= Кошелёк =======================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WalletScreen(
    snapshot: AppSnapshot,
    onQr: () -> Unit,
    onMap: () -> Unit,
    onPurchaseSubscription: (String, () -> Unit) -> Unit,
    onSubmitReceipt: (String, Int, String?, () -> Unit) -> Unit,
    loading: Boolean = false,
    error: String? = null,
) {
    val user = snapshot.currentUser ?: return
    val now = rememberAppNow()
    val owners = (
        snapshot.bonusLots.filter { it.userId == user.id }.map { it.ownerId } +
            snapshot.operations.filter { it.userId == user.id }.map { it.ownerId } +
            snapshot.subscriptions.filter { it.userId == user.id }.map { it.ownerId } +
            snapshot.washes.filter { it.published }.map { it.ownerId }
        ).distinct()
    var selectedOwner by rememberSaveable { mutableStateOf(owners.firstOrNull().orEmpty()) }
    var operationsSheet by rememberSaveable { mutableStateOf(false) }
    var buyPlanId by rememberSaveable { mutableStateOf<String?>(null) }
    var receiptSheet by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(owners) { if (selectedOwner !in owners) selectedOwner = owners.firstOrNull().orEmpty() }
    val rules = snapshot.rulesFor(selectedOwner)
    val balance = snapshot.walletBalance(user.id, selectedOwner, now)
    val available = snapshot.availableBonusBalance(user.id, selectedOwner, now)
    val expiryLot = snapshot.bonusLots.filter { it.userId == user.id && it.ownerId == selectedOwner && it.remaining > 0 && it.expiresAt > now }.minByOrNull { it.expiresAt }
    val operations = snapshot.operations.filter { it.userId == user.id && it.ownerId == selectedOwner }.sortedByDescending(WalletOperation::createdAt)
    val subscriptions = snapshot.subscriptions.filter { it.userId == user.id && it.ownerId == selectedOwner }
    val plans = snapshot.plansFor(selectedOwner)
    val claims = snapshot.receiptClaims.filter { it.userId == user.id }.sortedByDescending(ReceiptClaim::createdAt)

    Column(Modifier.fillMaxSize()) {
    LwHeader(stringResource(R.string.nav_wallet), subtitle = stringResource(R.string.ui_wallet_subtitle))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (owners.size > 1) item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                owners.forEach { owner ->
                    val ownerBalance = snapshot.walletBalance(user.id, owner, now)
                    LwChip(networkName(snapshot, owner) + if (ownerBalance > 0) " · ${number(ownerBalance)}" else "", owner == selectedOwner, { selectedOwner = owner })
                }
            }
        }
        item {
            LwHeroCard {
                Text(networkName(snapshot, selectedOwner), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = .86f))
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(number(balance), style = MaterialTheme.typography.displayLarge)
                    Text(plural(balance, "бонус", "бонуса", "бонусов"), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
                }
                Text(stringResource(R.string.ui_wallet_rule, rules.maxSpendPercent, rules.cashbackPercent), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .9f))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (available < balance) HeroChip(stringResource(R.string.ui_wallet_reserved, bonuses(balance - available)), icon = Icons.Rounded.Lock)
                    if (expiryLot != null) HeroChip(stringResource(R.string.ui_wallet_expiry, bonuses(expiryLot.remaining), clientDate(expiryLot.expiresAt)), icon = Icons.Rounded.HourglassBottom)
                    if (balance == 0) HeroChip(stringResource(R.string.client_wallet_no_balance), icon = Icons.Rounded.AutoAwesome)
                }
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LwButton(stringResource(R.string.ui_show_qr), onQr, Modifier.weight(1f), LwButtonStyle.ON_HERO, height = 50.dp)
                    LwButton(stringResource(R.string.ui_where_to_spend), onMap, Modifier.weight(1f), LwButtonStyle.ON_HERO_SOFT, height = 50.dp)
                }
            }
        }
        // Абонементы настраивает владелец сети; если ни одного нет в продаже, предложений нет.
        if (subscriptions.isNotEmpty() || plans.isNotEmpty()) item { LwSectionTitle(stringResource(R.string.client_subscriptions)) }
        items(subscriptions, key = { it.id }) { subscription -> SubscriptionCard(snapshot, subscription) }
        items(plans, key = { "plan-" + it.id }) { plan ->
            LwCard(spacing = 10.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LwIconTile(Icons.Rounded.CardMembership)
                    Column(Modifier.weight(1f)) {
                        Text(plan.title, style = MaterialTheme.typography.titleSmall)
                        Text(planOffer(plan), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(money(plan.price), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                LwButton(stringResource(R.string.client_subscription_buy), { buyPlanId = plan.id }, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY, height = 48.dp,
                    enabled = !loading)
            }
        }
        item { LwSectionTitle(stringResource(R.string.ui_operations), action = if (operations.size > 4) stringResource(R.string.ui_all) else null, onAction = { operationsSheet = true }) }
        item {
            if (operations.isEmpty()) LwNote(stringResource(R.string.client_empty_operations), tone = Tone.NEUTRAL)
            else LwGroup {
                operations.take(4).forEachIndexed { index, operation ->
                    if (index > 0) LwDivider()
                    OperationRow(snapshot, operation)
                }
            }
        }
        item { LwSectionTitle(stringResource(R.string.client_receipt_title)) }
        item {
            LwCard(spacing = 12.dp) {
                Text(stringResource(R.string.client_receipt_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                claims.take(3).forEach { claim ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(money(claim.amount) + " · " + snapshot.washes.find { it.id == claim.washId }?.name.orEmpty(), style = MaterialTheme.typography.titleSmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(clientDate(claim.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        when (claim.approved) {
                            true -> LwStatus(stringResource(R.string.client_receipt_approved), Tone.SUCCESS)
                            false -> LwStatus(stringResource(R.string.client_receipt_rejected), Tone.ERROR)
                            null -> LwStatus(stringResource(R.string.client_receipt_pending), Tone.WARNING)
                        }
                    }
                }
                LwButton(stringResource(R.string.ui_send_receipt), { receiptSheet = true }, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY,
                    icon = Icons.Rounded.AddAPhoto, height = 48.dp, enabled = !loading)
            }
        }
    }
    }

    if (operationsSheet) LwSheet({ operationsSheet = false }) {
        LwSheetTitle(stringResource(R.string.client_wallet_history), networkName(snapshot, selectedOwner))
        LwGroup { operations.forEachIndexed { index, op -> if (index > 0) LwDivider(); OperationRow(snapshot, op) } }
    }
    snapshot.subscriptionPlans.find { it.id == buyPlanId && it.active }?.let { plan ->
        LwConfirmSheet(
            title = stringResource(R.string.plans_buy_title, plan.title),
            body = stringResource(R.string.plans_buy_body, money(plan.price), "${plan.visits} ${plural(plan.visits, "мойка", "мойки", "моек")}",
                "${plan.validityDays} ${plural(plan.validityDays, "день", "дня", "дней")}", networkName(snapshot, plan.ownerId), money(plan.maxVisitTotal)) +
                "\n" + stringResource(R.string.ui_subscription_buy_note),
            confirm = stringResource(R.string.plans_buy, money(plan.price)),
            onConfirm = { onPurchaseSubscription(plan.id) { buyPlanId = null } },
            onDismiss = { buyPlanId = null }, loading = loading, error = error, icon = Icons.Rounded.CardMembership)
    }
    if (receiptSheet) ReceiptSheet(snapshot, loading, error, onDismiss = { receiptSheet = false }) { washId, amount, photo ->
        onSubmitReceipt(washId, amount, photo) { receiptSheet = false }
    }
}

@Composable
private fun SubscriptionCard(snapshot: AppSnapshot, subscription: Subscription) {
    val left = availableSubscriptionVisits(snapshot, subscription)
    val total = maxOf(subscription.totalVisits, subscription.remainingVisits)
    LwCard(spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(subscription.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            LwStatus(stringResource(R.string.ui_until, clientDate(subscription.expiresAt)), Tone.NEUTRAL)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(total) { index ->
                Box(Modifier.weight(1f).height(10.dp).clip(CircleShape).background(if (index < left) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh))
            }
        }
        Text(stringResource(R.string.ui_subscription_left, left, plural(left, "мойка", "мойки", "моек")) + " · " +
            stringResource(R.string.plans_cap_line, money(subscription.maxVisitTotal)), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun planOffer(plan: SubscriptionPlan): String = stringResource(R.string.plans_offer_body,
    "${plan.visits} ${plural(plan.visits, "мойка", "мойки", "моек")}", stringResource(R.string.plans_cap_line, money(plan.maxVisitTotal)),
    "${plan.validityDays} ${plural(plan.validityDays, "день", "дня", "дней")}")

@Composable
private fun OperationRow(snapshot: AppSnapshot, operation: WalletOperation) {
    val (icon, tone, sign) = when (operation.type) {
        OperationType.CASHBACK -> Triple(Icons.Rounded.AutoAwesome, Tone.SUCCESS, "+")
        OperationType.SPEND -> Triple(Icons.Rounded.Redeem, Tone.BRAND, "−")
        OperationType.EXPIRED -> Triple(Icons.Rounded.HourglassBottom, Tone.NEUTRAL, "−")
        OperationType.PAYMENT -> Triple(Icons.Rounded.Payments, Tone.NEUTRAL, "")
        OperationType.TOP_UP -> Triple(Icons.Rounded.AddCard, Tone.NEUTRAL, "")
    }
    val title = stringResource(when (operation.type) {
        OperationType.CASHBACK -> R.string.client_cashback_operation; OperationType.SPEND -> R.string.client_spend_operation
        OperationType.EXPIRED -> R.string.client_expired_operation; OperationType.PAYMENT -> R.string.client_payment_operation
        OperationType.TOP_UP -> R.string.client_topup_operation
    })
    val value = if (operation.type == OperationType.PAYMENT || operation.type == OperationType.TOP_UP) money(operation.amount) else sign + number(operation.amount)
    LwListRow(title, subtitle = clientDate(operation.createdAt) + " · " + (operation.washId?.let { id -> snapshot.washes.find { it.id == id }?.name?.substringAfter("·")?.trim() } ?: operation.description),
        icon = icon, tone = tone,
        trailing = { Text(value, style = MaterialTheme.typography.titleSmall, color = if (operation.type == OperationType.CASHBACK) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.onSurface) })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReceiptSheet(snapshot: AppSnapshot, loading: Boolean, error: String?, onDismiss: () -> Unit, onSubmit: (String, Int, String?) -> Unit) {
    val user = snapshot.currentUser
    val washes = snapshot.washes.filter { it.published }
    val lastWash = snapshot.appointments.filter { it.userId == user?.id && it.status == AppointmentStatus.COMPLETED }.maxByOrNull { it.startAt }?.washId
    var washId by rememberSaveable { mutableStateOf(lastWash ?: washes.firstOrNull()?.id.orEmpty()) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var photoUri by rememberSaveable { mutableStateOf<String?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) photoUri = uri.toString() }
    val amount = amountText.toIntOrNull()
    val missing = buildList {
        if (washId.isEmpty()) add(stringResource(R.string.ui_missing_wash))
        if (amount == null || amount !in 1..100_000) add(stringResource(R.string.ui_missing_amount))
    }
    LwSheet(onDismiss, locked = loading) {
        LwSheetTitle(stringResource(R.string.client_receipt_title), stringResource(R.string.ui_receipt_sheet_body), Icons.AutoMirrored.Rounded.ReceiptLong)
        Text(stringResource(R.string.ui_which_wash), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            washes.forEach { wash -> LwChip(wash.name, wash.id == washId, { washId = wash.id }, enabled = !loading) }
        }
        LwTextField(amountText, { amountText = it.filter(Char::isDigit).take(6) }, stringResource(R.string.client_receipt_amount), enabled = !loading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), suffix = "₽",
            supporting = amount?.let { stringResource(R.string.ui_receipt_cashback_hint, bonuses(it * snapshot.rulesFor(washes.find { w -> w.id == washId }?.ownerId.orEmpty()).cashbackPercent / 100)) })
        if (photoUri != null) LwNote(stringResource(R.string.client_receipt_photo_attached), tone = Tone.SUCCESS, icon = Icons.Rounded.CheckCircle)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LwButton(stringResource(if (photoUri == null) R.string.client_receipt_photo_add else R.string.client_receipt_photo_change),
                { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.weight(1f), LwButtonStyle.SECONDARY,
                icon = Icons.Rounded.AddAPhoto, enabled = !loading, height = 48.dp)
            if (photoUri != null) LwButton(stringResource(R.string.client_receipt_photo_remove), { photoUri = null }, style = LwButtonStyle.GHOST, enabled = !loading, height = 48.dp)
        }
        LwErrorText(error)
        LwButton(stringResource(R.string.client_receipt_send), { amount?.let { onSubmit(washId, it, photoUri) } }, Modifier.fillMaxWidth(),
            enabled = missing.isEmpty(), loading = loading)
        LwMissingHint(missing)
    }
}

internal fun networkName(snapshot: AppSnapshot, ownerId: String): String =
    snapshot.networks.find { it.ownerId == ownerId && it.active }?.name
        ?: snapshot.washes.find { it.ownerId == ownerId }?.name?.substringBefore('·')?.trim().orEmpty()

internal fun bookedServices(snapshot: AppSnapshot, appointment: Appointment): List<BookedService> = appointment.serviceQuotes.ifEmpty {
    snapshot.services.filter { it.id in appointment.serviceIds }.map { BookedService(it.id, it.name, it.price) }
}

internal fun availableSubscriptionVisits(snapshot: AppSnapshot, subscription: Subscription): Int =
    (subscription.remainingVisits - snapshot.appointments.count { it.subscriptionId == subscription.id && it.status == AppointmentStatus.EXPECTED }).coerceAtLeast(0)
