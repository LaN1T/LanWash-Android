package ru.lanwash.demo.ui.business

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.theme.extendedColors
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
    loading: Boolean = false,
    error: String? = null,
) {
    val user = snapshot.currentUser
    val washId = user?.washId.orEmpty()
    val wash = snapshot.washes.find { it.id == washId }
    val employee = snapshot.employees.find { it.userId == user?.id }
    Column(Modifier.fillMaxSize()) {
        LwTopBar(stringResource(if (section == EmployeeSection.BOOKINGS) R.string.business_employee_today else R.string.business_receipts),
            onBack = if (section == EmployeeSection.RECEIPTS) ({ onSection(EmployeeSection.BOOKINGS) }) else null,
            subtitle = if (section == EmployeeSection.BOOKINGS) stringResource(R.string.business_employee_subtitle, wash?.name.orEmpty(), user?.name.orEmpty(), employee?.position.orEmpty()) else null)
        if (section == EmployeeSection.BOOKINGS) EmployeeBookings(snapshot, washId, loading, error, onScan, onComplete) { onSection(EmployeeSection.RECEIPTS) }
        else EmployeeReceipts(snapshot, washId, loading, error, onDecideReceipt)
    }
}

@Composable
private fun EmployeeBookings(snapshot: AppSnapshot, washId: String, loading: Boolean, error: String?, onScan: () -> Unit, onComplete: (String, AppointmentPaymentQuote, () -> Unit) -> Unit, onReceipts: () -> Unit) {
    var selectedPaymentId by rememberSaveable { mutableStateOf<String?>(null) }
    val now = rememberAppNow()
    val today = LocalDate.now(WashTime.zone)
    val bookings = snapshot.appointments.filter { it.washId == washId && localDate(it.startAt) == today }.sortedBy { it.startAt }
    val receiptCount = snapshot.receiptClaims.count { it.washId == washId && it.approved == null }
    LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            LwPanel(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Metric(bookings.size.toString(), stringResource(R.string.business_total_bookings), Modifier.weight(1f))
                    Metric(bookings.count { it.status == AppointmentStatus.EXPECTED }.toString(), stringResource(R.string.business_waiting), Modifier.weight(1f))
                    Metric(bookings.count { it.status == AppointmentStatus.COMPLETED }.toString(), stringResource(R.string.business_done), Modifier.weight(1f))
                }
            }
        }
        item { LwPrimaryButton(stringResource(R.string.business_scan_customer), onScan, Modifier.fillMaxWidth(), icon = Icons.Outlined.QrCodeScanner) }
        item { Text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", russian)).replaceFirstChar { it.titlecase(russian) }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (bookings.isEmpty()) item { LwEmpty(stringResource(R.string.business_no_today_bookings)) }
        items(bookings, key = { it.id }) { appointment ->
            val carTitle = bookedCarTitle(snapshot, appointment)
            val carPlate = bookedCarPlate(snapshot, appointment)
            val services = snapshot.services.filter { it.id in appointment.serviceIds }.joinToString { it.name }
            LwPanel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.business_booking_title, timeText(appointment.startAt), carTitle), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.business_booking_post, appointment.post, carPlate), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AppointmentBadge(appointment.status)
                }
                Text(services, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (appointment.subscriptionId != null) stringResource(R.string.business_subscription_payment) else money(if (appointment.status == AppointmentStatus.EXPECTED) snapshot.paymentQuote(appointment, now).moneyPaid else appointment.moneyPaid), style = MaterialTheme.typography.titleSmall)
                    if (appointment.status == AppointmentStatus.EXPECTED) {
                        Button(onClick = { selectedPaymentId = appointment.id }, enabled = !loading, shape = RoundedCornerShape(10.dp)) {
                            Text(stringResource(if (appointment.subscriptionId != null) R.string.business_subscription_finish else R.string.business_confirm_payment))
                        }
                    } else if (appointment.status == AppointmentStatus.COMPLETED) {
                        Text(if (appointment.subscriptionId != null) stringResource(R.string.business_subscription_used) else stringResource(R.string.business_cashback_credited, appointment.cashback), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extendedColors.success)
                    }
                }
            }
        }
        item { NavigationRow(Icons.AutoMirrored.Outlined.ReceiptLong, stringResource(R.string.business_receipts), stringResource(R.string.business_receipts_pending, receiptCount), onReceipts) }
    }
    snapshot.appointments.find { it.id == selectedPaymentId }?.let { appointment ->
        PaymentConfirmation(snapshot, appointment, { selectedPaymentId = null }, loading, error) { quote ->
            onComplete(appointment.id, quote) { selectedPaymentId = null }
        }
    }
}

@Composable
fun PaymentConfirmation(snapshot: AppSnapshot, appointment: Appointment, onDismiss: () -> Unit, loading: Boolean = false, error: String? = null, onConfirm: (AppointmentPaymentQuote) -> Unit) {
    val carTitle = bookedCarTitle(snapshot, appointment)
    val quote = snapshot.paymentQuote(appointment, rememberAppNow())
    val subscription = quote.subscription
    AlertDialog(onDismissRequest = { if (!loading) onDismiss() },
        icon = { Icon(if (subscription) Icons.Outlined.CardMembership else Icons.Outlined.Payments, null) },
        title = { Text(stringResource(if (subscription) R.string.business_subscription_confirmation else R.string.business_payment_confirmation)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                if (quote.bonusSpend != appointment.bonusSpend) Text(stringResource(R.string.business_payment_requoted), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (subscription) Text(stringResource(R.string.business_subscription_confirmation_body, carTitle))
                else {
                    Text(stringResource(R.string.business_payment_confirmation_body, carTitle, money(quote.moneyPaid)))
                    if (quote.bonusSpend > 0) Text(stringResource(R.string.business_payment_bonus_spend, quote.bonusSpend), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.business_payment_confirmation_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton({ onConfirm(quote) }, enabled = !loading && appointment.status == AppointmentStatus.EXPECTED) { Text(stringResource(if (subscription) R.string.business_subscription_confirm else R.string.business_payment_received)) } },
        dismissButton = { TextButton(onDismiss, enabled = !loading) { Text(stringResource(R.string.business_cancel)) } })
}

private fun bookedCarTitle(snapshot: AppSnapshot, appointment: Appointment): String =
    appointment.carTitle.ifBlank { snapshot.cars.find { it.id == appointment.carId }?.title.orEmpty() }

private fun bookedCarPlate(snapshot: AppSnapshot, appointment: Appointment): String =
    if (appointment.carPlate.isNotBlank()) listOf(appointment.carPlate, appointment.carRegion).filter { it.isNotBlank() }.joinToString(" ")
    else snapshot.cars.find { it.id == appointment.carId }?.fullPlate.orEmpty()

@Composable
private fun EmployeeReceipts(snapshot: AppSnapshot, washId: String, loading: Boolean, error: String?, onDecide: (String, Boolean, () -> Unit) -> Unit) {
    val receipts = snapshot.receiptClaims.filter { it.washId == washId }.sortedWith(compareBy<ReceiptClaim> { it.approved != null }.thenByDescending { it.createdAt })
    var approvedReceipt by remember { mutableStateOf<ReceiptClaim?>(null) }
    LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(stringResource(R.string.business_receipt_review_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (receipts.isEmpty()) item { LwEmpty(stringResource(R.string.business_no_receipts)) }
        items(receipts, key = { it.id }) { claim ->
            LwPanel(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(snapshot.users.find { it.id == claim.userId }?.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                        Text(dateTimeText(claim.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(money(claim.amount), style = MaterialTheme.typography.titleMedium)
                }
                claim.photoPath?.let { ReceiptPhoto(it) }
                if (claim.approved == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { approvedReceipt = claim }, enabled = !loading, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text(stringResource(R.string.business_approve_receipt)) }
                        OutlinedButton(onClick = { onDecide(claim.id, false) {} }, enabled = !loading, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text(stringResource(R.string.business_reject)) }
                    }
                } else LwBadge(stringResource(if (claim.approved) R.string.business_receipt_approved else R.string.business_receipt_rejected), if (claim.approved) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.error)
            }
        }
    }
    approvedReceipt?.let { claim ->
        AlertDialog(onDismissRequest = { if (!loading) approvedReceipt = null }, title = { Text(stringResource(R.string.business_approve_receipt)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.business_receipt_confirmation, money(claim.amount)))
                if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            } },
            confirmButton = { TextButton(onClick = { onDecide(claim.id, true) { approvedReceipt = null } }, enabled = !loading) { Text(stringResource(R.string.business_approve)) } },
            dismissButton = { TextButton(onClick = { approvedReceipt = null }, enabled = !loading) { Text(stringResource(R.string.business_cancel)) } })
    }
}

private data class ReceiptPhotoState(val bitmap: Bitmap? = null, val loading: Boolean = true)

@Composable
private fun ReceiptPhoto(path: String) {
    val state by produceState(initialValue = ReceiptPhotoState(), key1 = path) {
        value = withContext(Dispatchers.IO) {
            ReceiptPhotoState(bitmap = runCatching {
                decodeReceiptPhoto(path)
            }.getOrNull(), loading = false)
        }
    }
    var expanded by rememberSaveable(path) { mutableStateOf(false) }
    when {
        state.loading -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        state.bitmap == null -> Text(stringResource(R.string.business_receipt_photo_missing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        else -> {
            val bitmap = state.bitmap ?: return
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Image(bitmap.asImageBitmap(), stringResource(R.string.business_receipt_photo),
                    Modifier.fillMaxWidth().height(220.dp).clickable { expanded = true }, contentScale = ContentScale.Fit)
                TextButton({ expanded = true }, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.business_receipt_photo_expand)) }
            }
            if (expanded) Dialog(onDismissRequest = { expanded = false }) {
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Image(bitmap.asImageBitmap(), stringResource(R.string.business_receipt_photo), Modifier.fillMaxWidth().heightIn(min = 220.dp, max = 520.dp), contentScale = ContentScale.Fit)
                        TextButton({ expanded = false }, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.business_close)) }
                    }
                }
            }
        }
    }
}
