package ru.lanwash.demo.ui.client

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as ControlRole
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.durationText
import ru.lanwash.demo.ui.components.rememberAppNow
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun BookingScreen(
    snapshot: AppSnapshot,
    washId: String,
    createdBookingId: String? = null,
    error: String? = null,
    loading: Boolean = false,
    onBack: () -> Unit,
    onSubmit: (String, String, List<String>, Long, Int) -> Unit,
    onVisits: () -> Unit,
    onMap: () -> Unit,
    onQr: (String) -> Unit,
    onGarage: () -> Unit,
) {
    val now = rememberAppNow()
    val wash = snapshot.washes.find { it.id == washId } ?: return
    val user = snapshot.currentUser ?: return
    val created = snapshot.appointments.find { it.id == createdBookingId }
    if (created != null) {
        BookingSuccess(snapshot, created, onVisits, onMap, onQr)
        return
    }
    val cars = remember(snapshot, user.id) { snapshot.cars.filter { it.userId == user.id }.sortedByDescending { it.isDefault } }
    val services = remember(snapshot, washId) { snapshot.services.filter { it.washId == washId && it.enabled } }
    val baseServices = remember(services) { services.filter { !it.extra } }
    val extras = remember(services) { services.filter { it.extra } }
    var step by rememberSaveable(washId) { mutableIntStateOf(0) }
    var carId by rememberSaveable(washId) { mutableStateOf(cars.firstOrNull()?.id.orEmpty()) }
    var serviceId by rememberSaveable(washId) { mutableStateOf(baseServices.firstOrNull()?.id.orEmpty()) }
    var extraIds by rememberSaveable(washId) { mutableStateOf(listOf<String>()) }
    var dayEpoch by rememberSaveable(washId) { mutableLongStateOf(LocalDate.now(WashTime.zone).toEpochDay()) }
    var startAt by rememberSaveable(washId) { mutableLongStateOf(0L) }
    var useBonuses by rememberSaveable(washId) { mutableStateOf(false) }
    var bonusSpend by rememberSaveable(washId) { mutableIntStateOf(0) }
    val selectedCar = cars.find { it.id == carId }
    val serviceIds = remember(serviceId, extraIds) { listOf(serviceId).filter { it.isNotBlank() } + extraIds }
    val selectedServices = remember(services, serviceIds) { services.filter { it.id in serviceIds } }
    val total = selectedServices.sumOf { it.price }
    val day = LocalDate.ofEpochDay(dayEpoch)
    val slots = remember(snapshot, washId, day, serviceIds, now) { BookingAvailability.availableSlots(snapshot, washId, day, serviceIds, now = now, zone = WashTime.zone) }
    val zone = WashTime.zone
    val rules = snapshot.rulesFor(wash.ownerId)
    val maxSpend = remember(snapshot, user.id, wash.ownerId, now, total, rules) {
        minOf(snapshot.availableBonusBalance(user.id, wash.ownerId, now), total * rules.maxSpendPercent / 100)
    }
    val appliedBonuses = if (useBonuses) bonusSpend.coerceIn(0, maxSpend) else 0
    val money = total - appliedBonuses
    val cashback = money * rules.cashbackPercent / 100
    LaunchedEffect(cars) { if (cars.none { it.id == carId }) carId = cars.firstOrNull()?.id.orEmpty() }
    LaunchedEffect(services) { if (baseServices.none { it.id == serviceId }) serviceId = baseServices.firstOrNull()?.id.orEmpty(); extraIds = extraIds.filter { id -> extras.any { it.id == id } } }
    LaunchedEffect(dayEpoch, serviceIds, slots) { if (startAt !in slots) startAt = 0L }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (step > 0) step-- else onBack() }, enabled = !loading) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.client_back)) }
            Column {
                Text(stringResource(R.string.client_book_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                val stepName = stringResource(when (step) { 0 -> R.string.client_step_service; 1 -> R.string.client_step_time; else -> R.string.client_step_confirmation })
                Text(stringResource(R.string.client_book_step, step + 1, stepName), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { index -> Box(Modifier.weight(1f).height(4.dp).background(if (index <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(wash.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            when (step) {
                0 -> {
                    Text(stringResource(R.string.client_car_section), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (cars.isEmpty()) {
                        Text(stringResource(R.string.client_no_cars), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = onGarage, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.client_add_car)) }
                    }
                    cars.forEach { car ->
                        SelectCard(selected = car.id == carId, onClick = { carId = car.id }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = car.id == carId, onClick = { carId = car.id })
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(car.title, style = MaterialTheme.typography.titleSmall)
                                    RegistrationPlate(car.plate, car.region, Modifier.widthIn(max = 220.dp), compact = true)
                                }
                                if (car.isDefault) Text(stringResource(R.string.client_primary), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    Text(stringResource(R.string.client_service_section), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (baseServices.isEmpty()) Text(stringResource(R.string.client_no_services), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    baseServices.forEach { service ->
                        SelectCard(selected = service.id == serviceId, onClick = { serviceId = service.id }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = service.id == serviceId, onClick = { serviceId = service.id })
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(service.name, style = MaterialTheme.typography.titleSmall)
                                    Text(durationText(service.durationMinutes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (service.description.isNotBlank()) Text(service.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(stringResource(R.string.client_money, clientMoney(service.price)), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                    if (extras.isNotEmpty()) {
                        Text(stringResource(R.string.client_extra_section), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedCard(shape = RoundedCornerShape(14.dp)) {
                            Column {
                                extras.forEachIndexed { index, extra ->
                                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(
                                        value = extra.id in extraIds,
                                        enabled = !loading,
                                        role = ControlRole.Checkbox,
                                        onValueChange = { checked -> extraIds = if (checked) extraIds + extra.id else extraIds - extra.id },
                                    ).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(checked = extra.id in extraIds, onCheckedChange = null, enabled = !loading, modifier = Modifier.size(48.dp))
                                        Text(extra.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                        Text(stringResource(R.string.client_money, clientMoney(extra.price)), style = MaterialTheme.typography.labelLarge)
                                    }
                                    if (index < extras.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                    ValueSummary(stringResource(R.string.client_total), stringResource(R.string.client_money, clientMoney(total)))
                }
                1 -> {
                    Text(stringResource(R.string.client_date_section), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(7) { index ->
                            val candidate = LocalDate.now(WashTime.zone).plusDays(index.toLong())
                            val selected = candidate == day
                            OutlinedCard(onClick = { dayEpoch = candidate.toEpochDay(); startAt = 0L }, modifier = Modifier.width(62.dp),
                                shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                                colors = CardDefaults.outlinedCardColors(containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)) {
                                Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(candidate.format(DateTimeFormatter.ofPattern("EE", Locale("ru"))).uppercase(), style = MaterialTheme.typography.labelSmall)
                                    Text(candidate.dayOfMonth.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    Text(stringResource(R.string.client_time_section), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (slots.isEmpty()) Text(stringResource(R.string.client_no_slots), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    (8 until 22).toList().chunked(3).forEach { rowHours ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowHours.forEach { hour ->
                                val candidate = day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
                                val available = candidate in slots
                                val selected = candidate == startAt
                                OutlinedButton(onClick = { startAt = candidate }, enabled = available, modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface),
                                    border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) { Text("%02d:00".format(hour), style = MaterialTheme.typography.labelLarge) }
                            }
                            repeat(3 - rowHours.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    BookingSelection(selectedCar, selectedServices, total)
                    Text(stringResource(R.string.client_booking_reminder), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> {
                    OutlinedCard(shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SummaryLine(stringResource(R.string.client_when), "${clientDate(startAt)} · ${clientTime(startAt)}")
                            SummaryLine(stringResource(R.string.client_car), selectedCar?.title.orEmpty())
                            selectedCar?.let { RegistrationPlate(it.plate, it.region, Modifier.fillMaxWidth(), compact = true) }
                            HorizontalDivider()
                            selectedServices.forEach { service -> SummaryLine(service.name, stringResource(R.string.client_money, clientMoney(service.price))) }
                        }
                    }
                    OutlinedCard(shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                                value = useBonuses,
                                enabled = maxSpend > 0 && !loading,
                                role = ControlRole.Switch,
                                onValueChange = { useBonuses = it; if (it) bonusSpend = maxSpend },
                            ), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(stringResource(R.string.client_bonus_use), style = MaterialTheme.typography.titleSmall)
                                    Text(stringResource(R.string.client_bonus_available, clientMoney(maxSpend), rules.maxSpendPercent), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = useBonuses, onCheckedChange = null, enabled = maxSpend > 0 && !loading)
                            }
                            if (useBonuses && maxSpend > 0) {
                                Slider(value = appliedBonuses.toFloat(), onValueChange = { bonusSpend = it.toInt() }, valueRange = 0f..maxSpend.toFloat())
                                SummaryLine(stringResource(R.string.client_bonus_applied), stringResource(R.string.client_money, clientMoney(appliedBonuses)))
                            }
                        }
                    }
                    ValueSummary(stringResource(R.string.client_pay_at_wash), stringResource(R.string.client_money, clientMoney(money)))
                    Text(stringResource(R.string.client_cashback, clientMoney(cashback)), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.client_booking_payment_note), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Surface(shadowElevation = 1.dp) {
            Button(onClick = { if (step < 2) step++ else onSubmit(wash.id, carId, serviceIds, startAt, appliedBonuses) },
                enabled = !loading && selectedCar != null && baseServices.any { it.id == serviceId } && (step == 0 || startAt in slots),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp).height(52.dp), shape = RoundedCornerShape(14.dp)) {
                if (loading) { CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
                Text(stringResource(if (loading) R.string.client_loading else if (step == 2) R.string.client_confirm_booking else R.string.client_next))
            }
        }
    }
}

@Composable
private fun SelectCard(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    OutlinedCard(onClick = onClick, shape = RoundedCornerShape(14.dp), border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.outlinedCardColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = .3f) else MaterialTheme.colorScheme.surface)) {
        Box(Modifier.fillMaxWidth().padding(10.dp)) { content() }
    }
}

@Composable
private fun BookingSelection(car: Car?, services: List<Service>, total: Int) {
    OutlinedCard(shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(car?.title.orEmpty(), style = MaterialTheme.typography.titleSmall)
            if (car != null) RegistrationPlate(car.plate, car.region, Modifier.widthIn(max = 240.dp), compact = true)
            Text(services.joinToString(" + ") { it.name }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.client_money, clientMoney(total)), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ValueSummary(label: String, value: String) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .5f)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun SummaryLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1.25f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
    }
}

@Composable
private fun BookingSuccess(snapshot: AppSnapshot, appointment: Appointment, onVisits: () -> Unit, onMap: () -> Unit, onQr: (String) -> Unit) {
    val wash = snapshot.washes.find { it.id == appointment.washId }
    val quote = if (appointment.status == AppointmentStatus.EXPECTED) snapshot.paymentQuote(appointment, rememberAppNow()) else null
    val car = snapshot.cars.find { it.id == appointment.carId }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Spacer(Modifier.height(28.dp))
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(22.dp), modifier = Modifier.size(76.dp).align(Alignment.CenterHorizontally)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Check, null, Modifier.size(38.dp), tint = MaterialTheme.colorScheme.primary) }
            }
            Text(stringResource(R.string.client_booking_success), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.client_booking_success_subtitle), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedCard(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SummaryLine(stringResource(R.string.client_wash), wash?.name.orEmpty())
                    HorizontalDivider()
                    SummaryLine(stringResource(R.string.client_when), "${clientDate(appointment.startAt)} · ${clientTime(appointment.startAt)}")
                    HorizontalDivider()
                    SummaryLine(stringResource(R.string.client_car), appointment.carTitle.ifBlank { car?.title.orEmpty() })
                    HorizontalDivider()
                    if (appointment.subscriptionId != null) SummaryLine(stringResource(R.string.client_subscription_payment), stringResource(R.string.client_subscription_paid))
                    else SummaryLine(stringResource(R.string.client_pay_at_wash), stringResource(R.string.client_money, clientMoney(quote?.moneyPaid ?: appointment.moneyPaid)))
                }
            }
            OutlinedButton(onClick = { onQr(appointment.id) }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.QrCode, null); Spacer(Modifier.width(10.dp)); Text(stringResource(R.string.client_show_qr))
            }
            Text(stringResource(R.string.client_booking_reminder), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onVisits, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) { Text(stringResource(R.string.client_my_bookings)) }
            TextButton(onClick = onMap, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.client_to_map)) }
        }
    }
}

internal fun clientMoney(amount: Int): String = NumberFormat.getIntegerInstance(Locale("ru")).format(amount)
internal fun clientDate(time: Long): String = Instant.ofEpochMilli(time).atZone(WashTime.zone).format(DateTimeFormatter.ofPattern("d MMMM", Locale("ru")))
internal fun clientTime(time: Long): String = Instant.ofEpochMilli(time).atZone(WashTime.zone).format(DateTimeFormatter.ofPattern("HH:mm", Locale("ru")))
