package ru.lanwash.ui.business

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.lanwash.R
import ru.lanwash.domain.*
import ru.lanwash.data.media.decodeReceiptPhoto
import ru.lanwash.ui.client.RegistrationPlate
import ru.lanwash.ui.components.*
import ru.lanwash.ui.theme.extendedColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class EmployeeSection { BOOKINGS, RECEIPTS }

@Composable
fun EmployeeScreen(
    snapshot: AppSnapshot,
    section: EmployeeSection = EmployeeSection.BOOKINGS,
    onSection: (EmployeeSection) -> Unit,
    onScan: () -> Unit,
    onComplete: (String, AppointmentPaymentQuote, () -> Unit) -> Unit,
    onDecideReceipt: (String, Boolean, () -> Unit) -> Unit,
    onArrival: (String, Boolean, () -> Unit) -> Unit = { _, _, _ -> },
    loading: Boolean = false,
    error: String? = null,
) {
    val user = snapshot.currentUser
    val washId = user?.washId.orEmpty()
    if (section == EmployeeSection.BOOKINGS) EmployeeBookings(snapshot, washId, loading, error, onScan, onComplete, onArrival) { onSection(EmployeeSection.RECEIPTS) }
    else EmployeeReceipts(snapshot, washId, loading, error, onDecideReceipt)
}

@Composable
private fun EmployeeBookings(snapshot: AppSnapshot, washId: String, loading: Boolean, error: String?, onScan: () -> Unit,
    onComplete: (String, AppointmentPaymentQuote, () -> Unit) -> Unit, onArrival: (String, Boolean, () -> Unit) -> Unit, onReceipts: () -> Unit) {
    var selectedPaymentId by rememberSaveable { mutableStateOf<String?>(null) }
    // Отметка заезда: id записи и новое значение — подтверждается в листе, вдруг оператор ошибся.
    var arrival by rememberSaveable { mutableStateOf<Pair<String, Boolean>?>(null) }
    val now = rememberAppNow()
    val user = snapshot.currentUser
    val wash = snapshot.washes.find { it.id == washId }
    val employee = snapshot.employees.find { it.userId == user?.id }
    val today = LocalDate.now(WashTime.zone)
    // Сегодняшние записи и визиты, плюс запись на другой день, если клиент приехал раньше и машина уже в боксе.
    val bookings = snapshot.appointments.filter { it.washId == washId && (localDate(it.startAt) == today ||
        it.status == AppointmentStatus.EXPECTED && it.arrivedAt != null) }.sortedBy { it.startAt }
    val waiting = bookings.filter { it.status == AppointmentStatus.EXPECTED }
    val done = bookings.filter { it.status == AppointmentStatus.COMPLETED }
    val next = waiting.firstOrNull()
    val receiptCount = snapshot.receiptClaims.count { it.washId == washId && it.approved == null }
    Column(Modifier.fillMaxSize()) {
        LwHeader(wash?.name?.substringAfter("·")?.trim()?.let { stringResource(R.string.ui_today_at, it) } ?: stringResource(R.string.business_employee_today),
            subtitle = today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", russian)).replaceFirstChar { it.titlecase(russian) } +
                " · " + listOfNotNull(user?.name?.substringBefore(' '), employee?.position?.lowercase(russian)).joinToString(", "))
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LwMetric(waiting.size.toString(), stringResource(R.string.business_waiting), Modifier.weight(1f).fillMaxHeight(), valueColor = MaterialTheme.extendedColors.warning)
                    LwMetric(done.size.toString(), stringResource(R.string.business_done), Modifier.weight(1f).fillMaxHeight(), valueColor = MaterialTheme.extendedColors.success)
                    Box(Modifier.weight(1f).fillMaxHeight().clip(CardShape).clickable(onClick = onReceipts)) {
                        LwMetric(receiptCount.toString(), stringResource(R.string.business_receipts), Modifier.fillMaxSize(),
                            valueColor = if (receiptCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            if (next != null) item(key = "next-${next.id}") {
                NextCarHero(snapshot, next, now, loading, { arrival = next.id to (next.arrivedAt == null) }) { selectedPaymentId = next.id }
            } else item {
                LwEmptyState(Icons.Rounded.EventAvailable, stringResource(R.string.ui_no_more_today), body = stringResource(R.string.ui_no_more_today_body))
            }
            if (waiting.size > 1) {
                item { LwSectionTitle(stringResource(R.string.ui_later_today)) }
                item {
                    LwGroup {
                        waiting.drop(1).forEachIndexed { index, appointment ->
                            if (index > 0) LwDivider()
                            BookingRow(snapshot, appointment, now) { selectedPaymentId = appointment.id }
                        }
                    }
                }
            }
            if (bookings.any { it.status != AppointmentStatus.EXPECTED }) {
                item { LwSectionTitle(stringResource(R.string.ui_done_today)) }
                item {
                    LwGroup {
                        bookings.filter { it.status != AppointmentStatus.EXPECTED }.forEachIndexed { index, appointment ->
                            if (index > 0) LwDivider()
                            BookingRow(snapshot, appointment, now, null)
                        }
                    }
                }
            }
        }
        LwBottomBar {
            LwButton(stringResource(R.string.business_scan_customer), onScan, Modifier.fillMaxWidth(), icon = Icons.Rounded.QrCodeScanner, height = 58.dp)
        }
    }
    snapshot.appointments.find { it.id == selectedPaymentId }?.let { appointment ->
        PaymentConfirmation(snapshot, appointment, { selectedPaymentId = null }, loading, error,
            onArrival = { arrived -> selectedPaymentId = null; arrival = appointment.id to arrived }) { quote ->
            onComplete(appointment.id, quote) { selectedPaymentId = null }
        }
    }
    arrival?.let { (id, arrived) ->
        snapshot.appointments.find { it.id == id }?.let { appointment ->
            ArrivalSheet(snapshot, appointment, arrived, now, loading, error, onDismiss = { arrival = null }) {
                onArrival(appointment.id, arrived) { arrival = null }
            }
        }
    }
}

/** Подтверждение «Заехал в бокс» или снятия ошибочной отметки. */
@Composable
internal fun ArrivalSheet(snapshot: AppSnapshot, appointment: Appointment, arrived: Boolean, now: Long, loading: Boolean, error: String?,
    onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val client = snapshot.users.find { it.id == appointment.userId }?.name.orEmpty()
    LwConfirmSheet(
        title = stringResource(if (arrived) R.string.arrival_confirm_title else R.string.arrival_undo_title),
        body = when {
            arrived -> stringResource(R.string.arrival_confirm_body, listOf(client, bookedCarTitle(snapshot, appointment)).filter { it.isNotBlank() }
                .joinToString(" · "), stringResource(R.string.ui_post, appointment.post))
            now > appointment.noShowAt -> stringResource(R.string.arrival_undo_late_body)
            else -> stringResource(R.string.arrival_undo_body, timeText(appointment.noShowAt))
        },
        confirm = stringResource(if (arrived) R.string.arrival_mark else R.string.arrival_undo),
        onConfirm = onConfirm, onDismiss = onDismiss, destructive = !arrived, loading = loading, error = error,
        icon = if (arrived) Icons.Rounded.DirectionsCar else Icons.AutoMirrored.Rounded.Undo)
}

@Composable
private fun NextCarHero(snapshot: AppSnapshot, appointment: Appointment, now: Long, loading: Boolean, onArrival: () -> Unit, onPay: () -> Unit) {
    val client = snapshot.users.find { it.id == appointment.userId }
    val quote = snapshot.paymentQuote(appointment, now)
    val arrivedAt = appointment.arrivedAt
    LwHeroCard {
        if (arrivedAt != null) HeroChip(stringResource(R.string.arrival_in_box, timeText(arrivedAt)), icon = Icons.Rounded.DirectionsCar)
        else HeroChip(stringResource(R.string.ui_next_car) + " · " + untilText(appointment.startAt, now), icon = Icons.Rounded.Schedule)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(timeText(appointment.startAt), Modifier.weight(1f), style = MaterialTheme.typography.displayLarge)
            Text(stringResource(R.string.ui_post, appointment.post), Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.titleLarge)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(bookedCarTitle(snapshot, appointment), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(client?.name.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .86f))
            }
            if (appointment.carPlate.isNotBlank()) RegistrationPlate(appointment.carPlate, appointment.carRegion, compact = true)
        }
        Text(appointmentServices(snapshot, appointment), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .9f))
        HeroChip(if (quote.subscription) stringResource(R.string.business_subscription_payment)
            else stringResource(R.string.ui_to_collect, money(quote.moneyPaid)) + if (quote.bonusSpend > 0) " · " + stringResource(R.string.ui_plus_bonuses, bonuses(quote.bonusSpend)) else "",
            icon = Icons.Rounded.Payments)
        // Время записи наступило, а заезд не отмечен: через 20 минут запись отменится как неявка.
        if (arrivedAt == null && now >= appointment.startAt) HeroChip(stringResource(R.string.arrival_warning, timeText(appointment.noShowAt)), icon = Icons.Rounded.Warning)
        // Сканер QR — кнопкой внизу экрана; здесь отмечается заезд в бокс, чтобы владелец видел занятость постов.
        // Кнопки друг под другом: рядом длинные подписи обрезаются на узких экранах.
        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LwButton(stringResource(if (quote.subscription) R.string.business_subscription_finish else R.string.business_confirm_payment), onPay, Modifier.fillMaxWidth(),
                LwButtonStyle.ON_HERO, enabled = !loading, height = 52.dp)
            LwButton(stringResource(if (arrivedAt == null) R.string.arrival_mark else R.string.arrival_undo), onArrival, Modifier.fillMaxWidth(),
                LwButtonStyle.ON_HERO_SOFT, icon = if (arrivedAt == null) Icons.Rounded.DirectionsCar else Icons.AutoMirrored.Rounded.Undo, enabled = !loading, height = 48.dp)
        }
    }
}

@Composable
private fun BookingRow(snapshot: AppSnapshot, appointment: Appointment, now: Long, onClick: (() -> Unit)?) {
    val client = snapshot.users.find { it.id == appointment.userId }
    val arrivedAt = appointment.arrivedAt
    LwListRow(
        title = if (appointment.walkIn) timeText(appointment.completedAt ?: appointment.startAt) + " · " + stringResource(R.string.walkin_short)
            else timeText(appointment.startAt) + " · " + bookedCarTitle(snapshot, appointment),
        subtitle = listOfNotNull(client?.name, appointmentServices(snapshot, appointment),
            stringResource(R.string.ui_post, appointment.post).takeIf { !appointment.walkIn },
            arrivedAt?.takeIf { appointment.status == AppointmentStatus.EXPECTED }?.let { stringResource(R.string.arrival_in_box, timeText(it)) },
            cancelReasonBusiness(appointment)).joinToString(" · "),
        leading = {
            LwIconTile(when (appointment.status) {
                AppointmentStatus.EXPECTED -> if (arrivedAt != null) Icons.Rounded.DirectionsCar else Icons.Rounded.Schedule
                AppointmentStatus.COMPLETED -> Icons.Rounded.Check
                AppointmentStatus.CANCELLED -> Icons.Rounded.Close
            }, tone = when (appointment.status) {
                AppointmentStatus.EXPECTED -> if (arrivedAt != null) Tone.BRAND else Tone.WARNING
                AppointmentStatus.COMPLETED -> Tone.SUCCESS
                AppointmentStatus.CANCELLED -> Tone.NEUTRAL
            })
        },
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                Text(if (appointment.subscriptionId != null) stringResource(R.string.ui_subscription_short)
                    else money(if (appointment.status == AppointmentStatus.EXPECTED) snapshot.paymentQuote(appointment, now).moneyPaid else appointment.moneyPaid),
                    style = MaterialTheme.typography.titleSmall)
                if (appointment.status == AppointmentStatus.COMPLETED && appointment.cashback > 0)
                    Text("+" + bonuses(appointment.cashback), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.success)
            }
        },
        onClick = onClick,
    )
}

/** Лист оплаты на кассе: одна крупная сумма, расшифровка ниже и одно главное действие. */
@Composable
fun PaymentConfirmation(snapshot: AppSnapshot, appointment: Appointment, onDismiss: () -> Unit, loading: Boolean = false, error: String? = null,
    onArrival: ((Boolean) -> Unit)? = null, onConfirm: (AppointmentPaymentQuote) -> Unit) {
    val now = rememberAppNow()
    val quote = snapshot.paymentQuote(appointment, now)
    val subscription = quote.subscription
    val client = snapshot.users.find { it.id == appointment.userId }
    LwSheet(onDismiss, locked = loading) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(timeText(appointment.startAt) + " · " + stringResource(R.string.ui_post, appointment.post), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(listOfNotNull(client?.name, bookedCarTitle(snapshot, appointment).takeIf { it.isNotBlank() }).joinToString(" · "), style = MaterialTheme.typography.headlineSmall)
            }
            if (appointment.carPlate.isNotBlank()) RegistrationPlate(appointment.carPlate, appointment.carRegion, compact = true)
        }
        // Клиент перепутал день и приехал раньше: запись на будущую дату проводится как визит сейчас.
        if (localDate(appointment.startAt).isAfter(localDate(now))) LwNote(stringResource(R.string.arrival_future_booking,
            relativeDayTime(appointment.startAt)), tone = Tone.WARNING, icon = Icons.Rounded.EventRepeat)
        if (quote.bonusSpend != appointment.bonusSpend) LwNote(stringResource(R.string.business_payment_requoted), tone = Tone.WARNING, icon = Icons.Rounded.Info)
        LwCard(color = MaterialTheme.colorScheme.surfaceContainer, spacing = 8.dp) {
            appointment.serviceQuotes.ifEmpty { snapshot.services.filter { it.id in appointment.serviceIds }.map { BookedService(it.id, it.name, it.price) } }
                .forEach { LwKeyValue(it.name, money(it.price)) }
            if (!subscription && quote.bonusSpend > 0) LwKeyValue(stringResource(R.string.ui_paid_with_bonuses), "−" + number(quote.bonusSpend), valueColor = MaterialTheme.extendedColors.success)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (subscription) LwKeyValue(stringResource(R.string.business_subscription_payment), stringResource(R.string.ui_one_visit), emphasized = true)
            else {
                Text(stringResource(R.string.ui_to_collect_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BigNumber(money(quote.moneyPaid))
                if (quote.cashback > 0) LwStatus(stringResource(R.string.ui_client_gets, bonuses(quote.cashback)), Tone.SUCCESS, icon = Icons.Rounded.AutoAwesome)
            }
        }
        Text(stringResource(if (subscription) R.string.ui_subscription_confirm_note else R.string.business_payment_confirmation_note),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LwErrorText(error)
        LwButton(if (subscription) stringResource(R.string.business_subscription_confirm) else stringResource(R.string.ui_payment_received_amount, money(quote.moneyPaid)),
            { onConfirm(quote) }, Modifier.fillMaxWidth(), enabled = appointment.status == AppointmentStatus.EXPECTED, loading = loading, height = 58.dp)
        if (onArrival != null && appointment.status == AppointmentStatus.EXPECTED) {
            val arrived = appointment.arrivedAt != null
            LwButton(stringResource(if (arrived) R.string.arrival_undo else R.string.arrival_mark), { onArrival(!arrived) }, Modifier.fillMaxWidth(),
                LwButtonStyle.SECONDARY, icon = if (arrived) Icons.AutoMirrored.Rounded.Undo else Icons.Rounded.DirectionsCar, enabled = !loading, height = 50.dp)
        }
        LwButton(stringResource(R.string.business_cancel), onDismiss, Modifier.fillMaxWidth(), LwButtonStyle.GHOST, enabled = !loading)
    }
}

@Composable
internal fun cancelReasonBusiness(appointment: Appointment): String? = if (appointment.status != AppointmentStatus.CANCELLED) null else when (appointment.cancelReason) {
    CancelReason.NO_SHOW -> stringResource(R.string.cancel_reason_no_show_business)
    CancelReason.CLIENT -> stringResource(R.string.cancel_reason_client_business)
    else -> null
}

private fun appointmentServices(snapshot: AppSnapshot, appointment: Appointment): String =
    appointment.serviceQuotes.ifEmpty { snapshot.services.filter { it.id in appointment.serviceIds }.map { BookedService(it.id, it.name, it.price) } }
        .joinToString(" + ") { it.name }

internal fun bookedCarTitle(snapshot: AppSnapshot, appointment: Appointment): String =
    appointment.carTitle.ifBlank { snapshot.cars.find { it.id == appointment.carId }?.title.orEmpty() }

@Composable
private fun EmployeeReceipts(snapshot: AppSnapshot, washId: String, loading: Boolean, error: String?, onDecide: (String, Boolean, () -> Unit) -> Unit) {
    val receipts = snapshot.receiptClaims.filter { it.washId == washId }.sortedWith(compareBy<ReceiptClaim> { it.approved != null }.thenByDescending { it.createdAt })
    val pending = receipts.filter { it.approved == null }
    var decision by remember { mutableStateOf<Pair<ReceiptClaim, Boolean>?>(null) }
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.business_receipts), subtitle = stringResource(R.string.business_receipt_review_note))
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (receipts.isEmpty()) item { LwEmptyState(Icons.AutoMirrored.Rounded.ReceiptLong, stringResource(R.string.business_no_receipts), body = stringResource(R.string.ui_receipts_empty_body)) }
            if (pending.isNotEmpty()) item { LwSectionTitle(stringResource(R.string.ui_receipts_pending, pending.size)) }
            items(receipts, key = { it.id }) { claim ->
                val client = snapshot.users.find { it.id == claim.userId }
                val rules = snapshot.rulesFor(snapshot.washes.find { it.id == claim.washId }?.ownerId.orEmpty())
                val cashback = claim.amount * rules.cashbackPercent / 100
                LwCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LwAvatar(client?.name.orEmpty(), size = 44.dp)
                        Column(Modifier.weight(1f)) {
                            Text(client?.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                            Text(dateTimeText(claim.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(money(claim.amount), style = MaterialTheme.typography.headlineSmall)
                    }
                    claim.photoPath?.let { ReceiptPhoto(it) } ?: LwNote(stringResource(R.string.ui_receipt_no_photo), tone = Tone.NEUTRAL, icon = Icons.Rounded.HideImage)
                    when (claim.approved) {
                        null -> {
                            Text(stringResource(R.string.ui_receipt_will_credit, bonuses(cashback)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LwButton(stringResource(R.string.business_reject), { decision = claim to false }, style = LwButtonStyle.DANGER, enabled = !loading, height = 50.dp)
                                LwButton(stringResource(R.string.ui_credit_bonuses, number(cashback)), { decision = claim to true }, Modifier.weight(1f), enabled = !loading, height = 50.dp)
                            }
                        }
                        true -> LwStatus(stringResource(R.string.business_receipt_approved), Tone.SUCCESS, icon = Icons.Rounded.Check)
                        false -> LwStatus(stringResource(R.string.business_receipt_rejected), Tone.ERROR, icon = Icons.Rounded.Close)
                    }
                }
            }
        }
    }
    decision?.let { (claim, approve) ->
        val client = snapshot.users.find { it.id == claim.userId }?.name.orEmpty()
        LwConfirmSheet(
            title = stringResource(if (approve) R.string.business_approve_receipt else R.string.ui_reject_receipt_title),
            body = if (approve) stringResource(R.string.business_receipt_confirmation, money(claim.amount)) else stringResource(R.string.ui_reject_receipt_body, client),
            confirm = stringResource(if (approve) R.string.business_approve else R.string.business_reject),
            onConfirm = { onDecide(claim.id, approve) { decision = null } }, onDismiss = { decision = null },
            destructive = !approve, loading = loading, error = error,
            icon = if (approve) Icons.Rounded.AutoAwesome else Icons.Rounded.Close)
    }
}

private data class ReceiptPhotoState(val bitmap: Bitmap? = null, val loading: Boolean = true)

@Composable
private fun ReceiptPhoto(path: String) {
    val state by produceState(initialValue = ReceiptPhotoState(), key1 = path) {
        value = withContext(Dispatchers.IO) {
            val file = ru.lanwash.data.media.MediaFiles.localPath(path)
            ReceiptPhotoState(bitmap = file?.let { runCatching { decodeReceiptPhoto(it) }.getOrNull() }, loading = false)
        }
    }
    var expanded by rememberSaveable(path) { mutableStateOf(false) }
    when {
        state.loading -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        state.bitmap == null -> LwNote(stringResource(R.string.business_receipt_photo_missing), tone = Tone.ERROR)
        else -> {
            val bitmap = state.bitmap ?: return
            Image(bitmap.asImageBitmap(), stringResource(R.string.business_receipt_photo),
                Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(18.dp)).clickable { expanded = true }, contentScale = ContentScale.Crop)
            if (expanded) Dialog(onDismissRequest = { expanded = false }) {
                Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Image(bitmap.asImageBitmap(), stringResource(R.string.business_receipt_photo), Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 560.dp)
                            .clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Fit)
                        LwButton(stringResource(R.string.business_close), { expanded = false }, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY, height = 48.dp)
                    }
                }
            }
        }
    }
}
