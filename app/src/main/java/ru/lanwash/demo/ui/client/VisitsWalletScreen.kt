package ru.lanwash.demo.ui.client

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.rememberAppNow
import ru.lanwash.demo.ui.theme.extendedColors

@Composable
fun VisitsWalletScreen(
    snapshot: AppSnapshot,
    onCancelBooking: (String, () -> Unit) -> Unit,
    onQr: (String) -> Unit,
    onMap: () -> Unit,
    onPurchaseSubscription: (String) -> Unit,
    onSubmitReceipt: (String, Int, String?, () -> Unit) -> Unit,
    onSession: (String) -> Unit = { onMap() },
    onUseSubscription: (String, String, () -> Unit) -> Unit = { _, _, _ -> },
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
    var history by rememberSaveable { mutableStateOf(false) }
    var cancelId by rememberSaveable { mutableStateOf<String?>(null) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var operationsDialog by rememberSaveable { mutableStateOf(false) }
    var subscriptionsDialog by rememberSaveable { mutableStateOf(false) }
    var receiptDialog by rememberSaveable { mutableStateOf(false) }
    var subscriptionAppointmentId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(owners) { if (selectedOwner !in owners) selectedOwner = owners.firstOrNull().orEmpty() }
    val rules = snapshot.rulesFor(selectedOwner)
    val balance = snapshot.walletBalance(user.id, selectedOwner, now)
    val expiryLot = snapshot.bonusLots.filter { it.userId == user.id && it.ownerId == selectedOwner && it.remaining > 0 && it.expiresAt > now }.minByOrNull { it.expiresAt }
    val receiptVisits = snapshot.completedVisits().filter { history && it.userId == user.id && it.kind == VisitKind.RECEIPT }.sortedByDescending { it.completedAt }
    val appointments = snapshot.appointments.filter { it.userId == user.id && (if (history) it.status != AppointmentStatus.EXPECTED else it.status == AppointmentStatus.EXPECTED) }
        .let { if (history) it.sortedByDescending(Appointment::startAt) else it.sortedBy(Appointment::startAt) }
    val sessions = snapshot.sessions.filter { it.userId == user.id && (if (history) it.status == SessionStatus.FINISHED else it.status == SessionStatus.ACTIVE) }.sortedByDescending(Session::startedAt)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.client_wallet_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.client_wallet_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (owners.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            owners.forEach { owner -> FilterChip(selected = owner == selectedOwner, onClick = { selectedOwner = owner }, label = { Text(networkName(snapshot, owner)) }) }
        }
        Surface(color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.client_wallet_network, networkName(snapshot, selectedOwner)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = .82f))
                Text(stringResource(R.string.client_money, clientMoney(balance)), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.client_wallet_limit, rules.maxSpendPercent), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = .88f))
                if (expiryLot != null) Text(stringResource(R.string.client_wallet_expiry, clientMoney(expiryLot.remaining), clientDate(expiryLot.expiresAt)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = .88f))
                if (balance == 0) Text(stringResource(R.string.client_wallet_no_balance), style = MaterialTheme.typography.bodySmall)
                FilledTonalButton(onClick = { operationsDialog = true }, shape = RoundedCornerShape(10.dp), colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.onPrimary, contentColor = MaterialTheme.colorScheme.primary)) {
                    Icon(Icons.AutoMirrored.Filled.ReceiptLong, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.client_wallet_history))
                }
            }
        }
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f), RoundedCornerShape(12.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TabButton(!history, stringResource(R.string.client_active), Modifier.weight(1f)) { history = false }
            TabButton(history, stringResource(R.string.client_history), Modifier.weight(1f)) { history = true }
        }
        if (appointments.isEmpty() && sessions.isEmpty() && receiptVisits.isEmpty()) {
            OutlinedCard(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(if (history) Icons.Default.History else Icons.Default.EventAvailable, null, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(if (history) R.string.client_empty_history else R.string.client_empty_active), style = MaterialTheme.typography.titleMedium)
                    if (!history) {
                        Text(stringResource(R.string.client_empty_active_body), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onMap) { Text(stringResource(R.string.client_to_map)) }
                    }
                }
            }
        }
        appointments.forEach { appointment ->
            val quote = if (appointment.status == AppointmentStatus.EXPECTED) snapshot.paymentQuote(appointment, now) else null
            val wash = snapshot.washes.find { it.id == appointment.washId }
            val car = snapshot.cars.find { it.id == appointment.carId }
            val services = bookedServices(snapshot, appointment)
            val carTitle = appointment.carTitle.ifBlank { car?.title.orEmpty() }
            val carPlate = appointment.carPlate.ifBlank { car?.plate.orEmpty() }
            val carRegion = appointment.carRegion.ifBlank { car?.region.orEmpty() }
            OutlinedCard(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(wash?.name.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        AppointmentBadge(appointment.status)
                    }
                    Text("${clientDate(appointment.startAt)} · ${clientTime(appointment.startAt)}", style = MaterialTheme.typography.bodyMedium)
                    Text(services.joinToString(" + ") { it.name }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (carTitle.isNotBlank()) {
                        Text(carTitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        RegistrationPlate(carPlate, carRegion, Modifier.widthIn(max = 260.dp), compact = true)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (appointment.subscriptionId != null) stringResource(R.string.client_subscription_paid) else stringResource(R.string.client_money, clientMoney(quote?.moneyPaid ?: appointment.moneyPaid)), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (appointment.status == AppointmentStatus.EXPECTED) TextButton(onClick = { cancelId = appointment.id }) { Text(stringResource(R.string.client_cancel), color = MaterialTheme.colorScheme.error) }
                        TextButton(onClick = { detailId = appointment.id }) { Text(stringResource(R.string.client_details)) }
                    }
                }
            }
        }
        sessions.forEach { session ->
            val wash = snapshot.washes.find { it.id == session.washId }
            OutlinedCard(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocalCarWash, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(wash?.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(if (session.status == SessionStatus.ACTIVE) R.string.client_session_active else R.string.client_session_finished), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(stringResource(R.string.client_session_post, session.post, "${clientDate(session.startedAt)} · ${clientTime(session.startedAt)}"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (session.status == SessionStatus.ACTIVE) {
                        Text(stringResource(R.string.client_session_balance, clientMoney(session.balance)), style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = { onSession(session.id) }) { Text(stringResource(R.string.client_session_resume)) }
                    }
                    if (session.status == SessionStatus.FINISHED) {
                        SummaryLine(stringResource(R.string.client_pay_at_wash), stringResource(R.string.client_money, clientMoney(session.balance - session.bonusSpend)))
                        Text(stringResource(R.string.client_visit_cashback, clientMoney(session.cashback)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        receiptVisits.forEach { visit ->
            OutlinedCard(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(snapshot.washes.find { it.id == visit.washId }?.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.client_receipt_visit), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${clientDate(visit.completedAt)} · ${clientTime(visit.completedAt)}", style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.client_money, clientMoney(visit.moneyPaid)), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.client_visit_cashback, clientMoney(visit.cashback)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        OutlinedCard(onClick = { subscriptionsDialog = true }, shape = RoundedCornerShape(14.dp)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CardMembership, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.client_subscriptions), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.client_subscriptions_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        OutlinedCard(onClick = { receiptDialog = true }, shape = RoundedCornerShape(14.dp)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ReceiptLong, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.client_receipt_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.client_receipt_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
    if (cancelId != null) AlertDialog(onDismissRequest = { if (!loading) cancelId = null }, title = { Text(stringResource(R.string.client_cancel_booking_title)) }, text = { Text(stringResource(R.string.client_cancel_booking_body)) },
        confirmButton = { TextButton(onClick = { cancelId?.let { id -> onCancelBooking(id) { cancelId = null } } }, enabled = !loading) { Text(stringResource(R.string.client_cancel_booking), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { cancelId = null }, enabled = !loading) { Text(stringResource(R.string.client_keep_booking)) } })
    snapshot.appointments.find { it.id == detailId }?.let { appointment ->
        val quote = if (appointment.status == AppointmentStatus.EXPECTED) snapshot.paymentQuote(appointment, now) else null
        val car = snapshot.cars.find { it.id == appointment.carId }
        val carTitle = appointment.carTitle.ifBlank { car?.title.orEmpty() }
        val carPlate = appointment.carPlate.ifBlank { car?.plate.orEmpty() }
        val carRegion = appointment.carRegion.ifBlank { car?.region.orEmpty() }
        val wash = snapshot.washes.find { it.id == appointment.washId }
        val base = snapshot.services.find { it.id == appointment.serviceIds.singleOrNull() }
        val eligible = appointment.status == AppointmentStatus.EXPECTED && appointment.total in 1..800 && base?.extra == false
        val canUseSubscription = eligible && snapshot.subscriptions.any { it.userId == user.id && it.ownerId == wash?.ownerId && availableSubscriptionVisits(snapshot, it) > 0 && it.expiresAt > maxOf(now, appointment.startAt) }
        AlertDialog(onDismissRequest = { detailId = null }, title = { Text(snapshot.washes.find { it.id == appointment.washId }?.name.orEmpty()) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                AppointmentBadge(appointment.status)
                SummaryLine(stringResource(R.string.client_when), "${clientDate(appointment.startAt)} · ${clientTime(appointment.startAt)}")
                if (carTitle.isNotBlank()) { Text(carTitle, style = MaterialTheme.typography.titleSmall); RegistrationPlate(carPlate, carRegion, Modifier.fillMaxWidth(), compact = true) }
                HorizontalDivider()
                bookedServices(snapshot, appointment).forEach { service -> SummaryLine(service.name, stringResource(R.string.client_money, clientMoney(service.price))) }
                SummaryLine(stringResource(R.string.client_bonus_applied), stringResource(R.string.client_money, clientMoney(quote?.bonusSpend ?: appointment.bonusSpend)))
                if (appointment.subscriptionId != null) {
                    SummaryLine(stringResource(R.string.client_subscription_payment), stringResource(R.string.client_subscription_paid))
                    if (appointment.status == AppointmentStatus.EXPECTED) TextButton(onClick = { onUseSubscription(appointment.id, "") { detailId = null } }, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.client_subscription_pay_at_wash)) }
                } else {
                    SummaryLine(stringResource(R.string.client_pay_at_wash), stringResource(R.string.client_money, clientMoney(quote?.moneyPaid ?: appointment.moneyPaid)))
                    if (canUseSubscription) OutlinedButton(onClick = { detailId = null; subscriptionAppointmentId = appointment.id }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.CardMembership, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.client_subscription_pay))
                    }
                }
                if (appointment.status == AppointmentStatus.EXPECTED) OutlinedButton(onClick = { detailId = null; onQr(appointment.id) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.QrCode, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.client_show_qr)) }
            }
        }, confirmButton = { TextButton(onClick = { detailId = null }) { Text(stringResource(R.string.client_close)) } })
    }
    if (operationsDialog) {
        val operations = snapshot.operations.filter { it.userId == user.id && it.ownerId == selectedOwner }.sortedByDescending(WalletOperation::createdAt)
        AlertDialog(onDismissRequest = { operationsDialog = false }, title = { Text(stringResource(R.string.client_wallet_history)) }, text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (operations.isEmpty()) Text(stringResource(R.string.client_empty_operations), color = MaterialTheme.colorScheme.onSurfaceVariant)
                operations.forEach { operation ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(when (operation.type) {
                                OperationType.CASHBACK -> R.string.client_cashback_operation; OperationType.SPEND -> R.string.client_spend_operation;
                                OperationType.EXPIRED -> R.string.client_expired_operation; OperationType.PAYMENT -> R.string.client_payment_operation; OperationType.TOP_UP -> R.string.client_topup_operation
                            }), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            val sign = if (operation.type == OperationType.CASHBACK) "+" else if (operation.type == OperationType.SPEND || operation.type == OperationType.EXPIRED) "−" else ""
                            Text("$sign${clientMoney(operation.amount)} ₽", style = MaterialTheme.typography.labelLarge, color = if (operation.type == OperationType.CASHBACK) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.onSurface)
                        }
                        Text(operation.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${clientDate(operation.createdAt)} · ${clientTime(operation.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider(Modifier.padding(top = 8.dp))
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { operationsDialog = false }) { Text(stringResource(R.string.client_close)) } })
    }
    if (subscriptionsDialog) {
        val subscriptions = snapshot.subscriptions.filter { it.userId == user.id }
        AlertDialog(onDismissRequest = { subscriptionsDialog = false }, title = { Text(stringResource(R.string.client_subscriptions)) }, text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (subscriptions.isEmpty()) Text(stringResource(R.string.client_subscriptions_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                subscriptions.forEach { subscription ->
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(subscription.title, style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.client_subscription_remaining, subscription.remainingVisits, clientDate(subscription.expiresAt)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider(Modifier.padding(top = 6.dp))
                    }
                }
                Text(networkName(snapshot, selectedOwner), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.client_subscription_offer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.client_subscription_conditions), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { onPurchaseSubscription(selectedOwner) }, modifier = Modifier.fillMaxWidth(), enabled = !loading && selectedOwner.isNotEmpty()) { Text(stringResource(R.string.client_subscription_buy)) }
            }
        }, confirmButton = { TextButton(onClick = { subscriptionsDialog = false }) { Text(stringResource(R.string.client_close)) } })
    }
    if (receiptDialog) {
        val washes = snapshot.washes.filter { it.published }
        val ownClaims = snapshot.receiptClaims.filter { it.userId == user.id }.sortedByDescending(ReceiptClaim::createdAt)
        var washId by rememberSaveable { mutableStateOf(washes.firstOrNull()?.id.orEmpty()) }
        var amountText by rememberSaveable { mutableStateOf("") }
        var washMenu by remember { mutableStateOf(false) }
        var photoUri by rememberSaveable { mutableStateOf<String?>(null) }
        val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) photoUri = uri.toString() }
        val amount = amountText.toIntOrNull()
        AlertDialog(onDismissRequest = { if (!loading) receiptDialog = false }, title = { Text(stringResource(R.string.client_receipt_title)) }, text = {
            Column(Modifier.heightIn(max = 450.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.client_receipt_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box {
                    OutlinedButton(onClick = { washMenu = true }, enabled = !loading, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Text(washes.find { it.id == washId }?.name.orEmpty(), Modifier.weight(1f)); Icon(Icons.Default.ExpandMore, null)
                    }
                    DropdownMenu(expanded = washMenu, onDismissRequest = { washMenu = false }) {
                        washes.forEach { wash -> DropdownMenuItem(text = { Text(wash.name) }, onClick = { washId = wash.id; washMenu = false }) }
                    }
                }
                OutlinedTextField(amountText, { amountText = it.filter(Char::isDigit).take(6) }, enabled = !loading, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.client_receipt_amount)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(14.dp))
                Text(stringResource(R.string.client_receipt_photo), style = MaterialTheme.typography.labelLarge)
                if (photoUri != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.extendedColors.success, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.client_receipt_photo_attached), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    IconButton(onClick = { photoUri = null }, enabled = !loading) { Icon(Icons.Default.Close, stringResource(R.string.client_receipt_photo_remove)) }
                }
                OutlinedButton(onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.AddPhotoAlternate, null); Spacer(Modifier.width(8.dp)); Text(stringResource(if (photoUri == null) R.string.client_receipt_photo_add else R.string.client_receipt_photo_change))
                }
                if (ownClaims.isNotEmpty()) {
                    HorizontalDivider()
                    Text(stringResource(R.string.client_receipt_requests), style = MaterialTheme.typography.labelLarge)
                    ownClaims.forEach { claim ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(snapshot.washes.find { it.id == claim.washId }?.name.orEmpty(), style = MaterialTheme.typography.titleSmall)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stringResource(R.string.client_money, clientMoney(claim.amount)), style = MaterialTheme.typography.bodySmall)
                                Text(stringResource(when (claim.approved) { true -> R.string.client_receipt_approved; false -> R.string.client_receipt_rejected; null -> R.string.client_receipt_pending }),
                                    style = MaterialTheme.typography.labelSmall, color = when (claim.approved) { true -> MaterialTheme.extendedColors.success; false -> MaterialTheme.colorScheme.error; null -> MaterialTheme.colorScheme.onSurfaceVariant })
                            }
                            if (!claim.photoPath.isNullOrBlank()) Text(stringResource(R.string.client_receipt_photo_attached), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            HorizontalDivider(Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { amount?.let { onSubmitReceipt(washId, it, photoUri) { receiptDialog = false } } }, enabled = !loading && washId.isNotEmpty() && amount != null && amount in 1..100_000) { Text(stringResource(if (loading) R.string.client_loading else R.string.client_receipt_send)) } },
            dismissButton = { TextButton(onClick = { receiptDialog = false }, enabled = !loading) { Text(stringResource(R.string.client_cancel)) } })
    }
    snapshot.appointments.find { it.id == subscriptionAppointmentId }?.let { appointment ->
        val wash = snapshot.washes.find { it.id == appointment.washId }
        val options = snapshot.subscriptions.filter { it.userId == user.id && it.ownerId == wash?.ownerId && availableSubscriptionVisits(snapshot, it) > 0 && it.expiresAt > maxOf(now, appointment.startAt) }.sortedBy(Subscription::expiresAt)
        AlertDialog(onDismissRequest = { if (!loading) subscriptionAppointmentId = null }, title = { Text(stringResource(R.string.client_subscription_pay_title)) }, text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.client_subscription_conditions), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                options.forEach { subscription ->
                    OutlinedCard(onClick = { onUseSubscription(appointment.id, subscription.id) { subscriptionAppointmentId = null } }, enabled = !loading, shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(subscription.title, style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.client_subscription_remaining, availableSubscriptionVisits(snapshot, subscription), clientDate(subscription.expiresAt)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (options.isEmpty()) Text(stringResource(R.string.client_subscriptions_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }, confirmButton = { TextButton(onClick = { subscriptionAppointmentId = null }, enabled = !loading) { Text(stringResource(R.string.client_cancel)) } })
    }
}

@Composable
private fun TabButton(selected: Boolean, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(9.dp), color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent, contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) {
        Box(Modifier.height(42.dp), contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.labelLarge) }
    }
}

@Composable
internal fun AppointmentBadge(status: AppointmentStatus) {
    val color = when (status) { AppointmentStatus.EXPECTED -> MaterialTheme.extendedColors.warning; AppointmentStatus.COMPLETED -> MaterialTheme.extendedColors.success; AppointmentStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant }
    Surface(shape = RoundedCornerShape(8.dp), color = color.copy(alpha = .1f), contentColor = color) {
        Text(stringResource(when (status) { AppointmentStatus.EXPECTED -> R.string.client_status_expected; AppointmentStatus.COMPLETED -> R.string.client_status_done; AppointmentStatus.CANCELLED -> R.string.client_status_canceled }), Modifier.padding(horizontal = 8.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall)
    }
}

private fun networkName(snapshot: AppSnapshot, ownerId: String): String = snapshot.washes.find { it.ownerId == ownerId }?.name?.substringBefore('·')?.trim().orEmpty()

private fun bookedServices(snapshot: AppSnapshot, appointment: Appointment): List<BookedService> = appointment.serviceQuotes.ifEmpty {
    snapshot.services.filter { it.id in appointment.serviceIds }.map { BookedService(it.id, it.name, it.price) }
}

private fun availableSubscriptionVisits(snapshot: AppSnapshot, subscription: Subscription): Int =
    (subscription.remainingVisits - snapshot.appointments.count { it.subscriptionId == subscription.id && it.status == AppointmentStatus.EXPECTED }).coerceAtLeast(0)
