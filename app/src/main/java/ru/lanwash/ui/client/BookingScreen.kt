@file:OptIn(ExperimentalLayoutApi::class)

package ru.lanwash.ui.client

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role as ControlRole
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.lanwash.R
import ru.lanwash.domain.*
import ru.lanwash.ui.components.*
import ru.lanwash.ui.theme.extendedColors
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
    repeatAppointment: Appointment? = null,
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
    val minute = now / 60_000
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
    val repeatSelection = repeatAppointment?.let { bookingRepeatSelection(it.carId, it.serviceIds, services) }
    var step by rememberSaveable(washId, repeatAppointment?.id) { mutableIntStateOf(0) }
    var carId by rememberSaveable(washId, repeatAppointment?.id) { mutableStateOf(repeatSelection?.carId ?: cars.firstOrNull()?.id.orEmpty()) }
    var serviceId by rememberSaveable(washId, repeatAppointment?.id) { mutableStateOf(repeatSelection?.serviceId ?: baseServices.firstOrNull()?.id.orEmpty()) }
    var extraIds by rememberSaveable(washId, repeatAppointment?.id) { mutableStateOf(repeatSelection?.extraIds.orEmpty()) }
    var dayEpoch by rememberSaveable(washId) { mutableLongStateOf(LocalDate.now(WashTime.zone).toEpochDay()) }
    var startAt by rememberSaveable(washId) { mutableLongStateOf(0L) }
    var useBonuses by rememberSaveable(washId) { mutableStateOf(false) }
    var bonusSpend by rememberSaveable(washId) { mutableIntStateOf(0) }
    var dayPicked by rememberSaveable(washId) { mutableStateOf(false) }
    BackHandler(enabled = step > 0 && !loading) { step-- }

    val selectedCar = cars.find { it.id == carId }
    val serviceIds = remember(serviceId, extraIds) { listOf(serviceId).filter { it.isNotBlank() } + extraIds }
    val selectedServices = remember(services, serviceIds) { services.filter { it.id in serviceIds } }
    val total = selectedServices.sumOf { it.price }
    val minutes = selectedServices.sumOf { it.durationMinutes }
    val today = LocalDate.now(WashTime.zone)
    val day = LocalDate.ofEpochDay(dayEpoch)
    val days = remember(today) { (0L..6L).map { today.plusDays(it) } }
    val slots = remember(snapshot, washId, day, serviceIds, minute) { BookingAvailability.availableSlots(snapshot, washId, day, serviceIds, now = now, zone = WashTime.zone) }
    val dayHasSlots = remember(snapshot, washId, serviceIds, minute, days) {
        days.associateWith { BookingAvailability.availableSlots(snapshot, washId, it, serviceIds, now = now, zone = WashTime.zone).isNotEmpty() }
    }
    val rules = snapshot.rulesFor(wash.ownerId)
    val available = snapshot.availableBonusBalance(user.id, wash.ownerId, now)
    val maxSpend = minOf(available, total * rules.maxSpendPercent / 100)
    val appliedBonuses = if (useBonuses) bonusSpend.coerceIn(0, maxSpend) else 0
    val money = total - appliedBonuses
    val cashback = money * rules.cashbackPercent / 100
    LaunchedEffect(cars) { if (cars.none { it.id == carId }) carId = cars.firstOrNull()?.id.orEmpty() }
    LaunchedEffect(services) {
        if (baseServices.none { it.id == serviceId }) serviceId = baseServices.firstOrNull()?.id.orEmpty()
        extraIds = extraIds.filter { id -> extras.any { it.id == id } }
    }
    // Первый день с окнами и ближайшее время подставляются сами — человек их только поправляет.
    LaunchedEffect(dayHasSlots) {
        if (!dayPicked && dayHasSlots[day] != true) days.firstOrNull { dayHasSlots[it] == true }?.let { dayEpoch = it.toEpochDay() }
    }
    LaunchedEffect(dayEpoch, serviceIds, slots) { if (startAt !in slots) startAt = slots.firstOrNull() ?: 0L }

    val missing = buildList {
        if (selectedCar == null) add(stringResource(R.string.ui_missing_car))
        if (baseServices.none { it.id == serviceId }) add(stringResource(R.string.ui_missing_service))
        if (startAt !in slots) add(stringResource(R.string.ui_missing_time))
    }
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(if (step == 0) R.string.ui_book_step_what else R.string.ui_book_step_check),
            subtitle = stringResource(R.string.ui_book_subtitle, wash.name, step + 1),
            onBack = { if (step > 0) step-- else onBack() })
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(2) { index -> Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(if (index <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)) }
        }
        AnimatedContent(step, Modifier.weight(1f), label = "step") { current ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                LwErrorText(error)
                if (current == 0) {
                    LwSectionTitle(stringResource(R.string.client_car_section))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        cars.forEach { car -> CarChoice(car, car.id == carId, !loading) { carId = car.id } }
                        Surface(onClick = onGarage, enabled = !loading, shape = RoundedCornerShape(22.dp), color = Color.Transparent,
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline), modifier = Modifier.height(112.dp).width(if (cars.isEmpty()) 220.dp else 120.dp)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(6.dp))
                                Text(stringResource(if (cars.isEmpty()) R.string.client_add_car else R.string.ui_add_car_short), style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    LwSectionTitle(stringResource(R.string.client_service_section))
                    if (baseServices.isEmpty()) LwNote(stringResource(R.string.client_no_services), tone = Tone.WARNING, icon = Icons.Rounded.Info)
                    baseServices.forEach { service -> ServiceChoice(service, service.id == serviceId, !loading) { serviceId = service.id } }
                    if (extras.isNotEmpty()) {
                        LwSectionTitle(stringResource(R.string.client_extra_section))
                        LwGroup {
                            extras.forEachIndexed { index, extra ->
                                if (index > 0) LwDivider(16.dp)
                                val checked = extra.id in extraIds
                                Row(Modifier.fillMaxWidth().toggleable(checked, enabled = !loading, role = ControlRole.Checkbox) {
                                    extraIds = if (it) extraIds + extra.id else extraIds - extra.id
                                }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text(extra.name, style = MaterialTheme.typography.titleSmall)
                                        Text("+${money(extra.price)} · +${durationText(extra.durationMinutes)}", style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Checkbox(checked, onCheckedChange = null, enabled = !loading)
                                }
                            }
                        }
                    }
                    LwSectionTitle(stringResource(R.string.ui_when))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        days.forEach { candidate ->
                            DayChip(candidate, today, candidate == day, dayHasSlots[candidate] == true) { dayEpoch = candidate.toEpochDay(); dayPicked = true }
                        }
                    }
                    if (slots.isEmpty()) LwNote(stringResource(R.string.ui_no_slots_day), tone = Tone.NEUTRAL, icon = Icons.Rounded.EventBusy)
                    else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BookingTimeGroups.group(slots, WashTime.zone).forEach { (group, groupSlots) ->
                            if (groupSlots.isNotEmpty()) {
                                LwSectionTitle(stringResource(when (group) {
                                    BookingTimeGroup.MORNING -> R.string.ui_morning
                                    BookingTimeGroup.DAY -> R.string.ui_daytime
                                    BookingTimeGroup.EVENING -> R.string.ui_evening
                                }))
                                groupSlots.chunked(4).forEach { row ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        row.forEach { slot ->
                                            val on = slot == startAt
                                            Surface(onClick = { startAt = slot }, enabled = !loading, modifier = Modifier.weight(1f).height(48.dp).semantics { this.selected = on },
                                                shape = RoundedCornerShape(16.dp), color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                                contentColor = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) {
                                                Box(contentAlignment = Alignment.Center) { Text(clientTime(slot), style = MaterialTheme.typography.titleSmall) }
                                            }
                                        }
                                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }
                    Text(stringResource(R.string.ui_post_assigned), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LwCard(spacing = 0.dp, contentPadding = PaddingValues(0.dp)) {
                        LwListRow(relativeDayTime(startAt), subtitle = stringResource(R.string.ui_duration_until, durationText(minutes), clientTime(startAt + minutes * 60_000L)),
                            icon = Icons.Rounded.Event, onClick = { step = 0 }, trailing = { Text(stringResource(R.string.ui_change), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium) })
                        LwDivider()
                        LwListRow(wash.name, subtitle = wash.address, icon = Icons.Rounded.Place)
                        if (selectedCar != null) {
                            LwDivider()
                            LwListRow(selectedCar.title, icon = Icons.Rounded.DirectionsCar, onClick = { step = 0 }, titleMaxLines = 2,
                                trailing = { RegistrationPlate(selectedCar.plate, selectedCar.region, compact = true) })
                        }
                    }
                    if (maxSpend > 0) LwCard(spacing = 10.dp) {
                        Row(Modifier.fillMaxWidth().toggleable(useBonuses, enabled = !loading, role = ControlRole.Switch) { useBonuses = it; if (it) bonusSpend = maxSpend },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            LwIconTile(Icons.Rounded.Redeem, tone = Tone.SUCCESS)
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.ui_bonus_spend_title, bonuses(maxSpend)), style = MaterialTheme.typography.titleSmall)
                                Text(stringResource(R.string.ui_bonus_spend_body, bonuses(available), rules.maxSpendPercent), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(useBonuses, onCheckedChange = null, enabled = !loading)
                        }
                        if (useBonuses) {
                            Slider(appliedBonuses.toFloat(), { bonusSpend = it.toInt() }, valueRange = 0f..maxSpend.toFloat(), enabled = !loading)
                            Text(stringResource(R.string.ui_bonus_will_spend, bonuses(appliedBonuses)), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.extendedColors.success)
                        }
                    } else LwNote(stringResource(R.string.ui_no_bonus_yet, rules.cashbackPercent), tone = Tone.NEUTRAL, icon = Icons.Rounded.Redeem)
                    LwCard(spacing = 10.dp) {
                        Text(stringResource(R.string.ui_calculation), style = MaterialTheme.typography.titleMedium)
                        selectedServices.forEach { LwKeyValue(it.name, money(it.price)) }
                        if (appliedBonuses > 0) LwKeyValue(stringResource(R.string.ui_paid_with_bonuses), "−" + number(appliedBonuses), valueColor = MaterialTheme.extendedColors.success)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        LwKeyValue(stringResource(R.string.client_pay_at_wash), money(money), emphasized = true)
                        if (cashback > 0) LwStatus(stringResource(R.string.ui_cashback_after, bonuses(cashback)), Tone.SUCCESS, icon = Icons.Rounded.AutoAwesome)
                    }
                    LwNote(stringResource(R.string.client_booking_payment_note), tone = Tone.NEUTRAL, icon = Icons.Rounded.Payments)
                    LwNote(stringResource(R.string.client_booking_reminder), tone = Tone.BRAND, icon = Icons.Rounded.NotificationsActive)
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        LwBottomBar {
            if (step == 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(money(total), style = MaterialTheme.typography.headlineSmall)
                        Text(if (startAt in slots) relativeDayTime(startAt) + " · " + durationText(minutes) else durationText(minutes),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    LwButton(stringResource(R.string.client_next), { step = 1 }, enabled = missing.isEmpty() && !loading)
                }
            } else {
                LwButton(stringResource(R.string.ui_book_confirm, clientTime(startAt), money(money)),
                    { onSubmit(wash.id, carId, serviceIds, startAt, appliedBonuses) }, Modifier.fillMaxWidth(),
                    enabled = missing.isEmpty(), loading = loading)
            }
            LwMissingHint(missing)
        }
    }
}

@Composable
private fun CarChoice(car: Car, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.width(220.dp).height(112.dp).semantics { this.selected = selected },
        shape = RoundedCornerShape(22.dp), color = if (selected) cs.primaryContainer else cs.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) cs.primary else cs.outlineVariant)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(car.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (selected) Icon(Icons.Rounded.CheckCircle, null, tint = cs.primary, modifier = Modifier.size(22.dp))
            }
            RegistrationPlate(car.plate, car.region, compact = true)
        }
    }
}

@Composable
private fun ServiceChoice(service: Service, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().semantics { this.selected = selected }, shape = RoundedCornerShape(22.dp),
        color = if (selected) cs.primaryContainer else cs.surface, border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) cs.primary else cs.outlineVariant)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            RadioButton(selected, onClick = null, enabled = enabled)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(service.name, style = MaterialTheme.typography.titleMedium)
                Text(listOf(durationText(service.durationMinutes), service.description).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            Text(money(service.price), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun DayChip(date: LocalDate, today: LocalDate, selected: Boolean, hasSlots: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val label = when (date) {
        today -> stringResource(R.string.ui_today_short)
        today.plusDays(1) -> stringResource(R.string.ui_tomorrow_short)
        else -> date.format(DateTimeFormatter.ofPattern("EE", Locale.forLanguageTag("ru-RU")))
    }
    Surface(onClick = onClick, modifier = Modifier.width(68.dp).semantics { this.selected = selected }, shape = RoundedCornerShape(20.dp),
        color = if (selected) cs.primary else cs.surface, contentColor = if (selected) cs.onPrimary else if (hasSlots) cs.onSurface else cs.onSurfaceVariant) {
        Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.headlineSmall)
            Box(Modifier.size(6.dp).clip(CircleShape).background(when {
                selected -> cs.onPrimary
                hasSlots -> MaterialTheme.extendedColors.success
                else -> Color.Transparent
            }))
        }
    }
}

@Composable
internal fun SummaryLine(label: String, value: String) = LwKeyValue(label, value)

@Composable
private fun BookingSuccess(snapshot: AppSnapshot, appointment: Appointment, onVisits: () -> Unit, onMap: () -> Unit, onQr: (String) -> Unit) {
    val now = rememberAppNow()
    val wash = snapshot.washes.find { it.id == appointment.washId }
    val quote = if (appointment.status == AppointmentStatus.EXPECTED) snapshot.paymentQuote(appointment, now) else null
    val car = snapshot.cars.find { it.id == appointment.carId }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(36.dp))
            Box(Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.extendedColors.successContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, null, Modifier.size(52.dp), tint = MaterialTheme.extendedColors.success)
            }
            Text(stringResource(R.string.client_booking_success), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
            Text(relativeDayTime(appointment.startAt) + " · " + untilText(appointment.startAt, now), style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            LwCard(Modifier.fillMaxWidth(), spacing = 0.dp, contentPadding = PaddingValues(0.dp)) {
                LwListRow(wash?.name.orEmpty(), subtitle = wash?.address, icon = Icons.Rounded.Place)
                LwDivider()
                LwListRow(appointment.carTitle.ifBlank { car?.title.orEmpty() }, icon = Icons.Rounded.DirectionsCar, titleMaxLines = 2,
                    trailing = { RegistrationPlate(appointment.carPlate.ifBlank { car?.plate.orEmpty() }, appointment.carRegion.ifBlank { car?.region.orEmpty() }, compact = true) })
                LwDivider()
                LwListRow(appointment.serviceQuotes.joinToString(" + ") { it.name }.ifBlank { stringResource(R.string.client_service_section) },
                    subtitle = durationText(appointment.durationMinutes), icon = Icons.Rounded.WaterDrop)
                LwDivider()
                if (appointment.subscriptionId != null) LwListRow(stringResource(R.string.client_subscription_paid), icon = Icons.Rounded.CardMembership, tone = Tone.SUCCESS)
                else LwListRow(stringResource(R.string.client_pay_at_wash), icon = Icons.Rounded.Payments,
                    subtitle = (quote?.bonusSpend ?: appointment.bonusSpend).takeIf { it > 0 }?.let { stringResource(R.string.ui_bonus_reserved, bonuses(it)) },
                    trailing = { Text(money(quote?.moneyPaid ?: appointment.moneyPaid), style = MaterialTheme.typography.titleMedium) })
            }
            LwNote(stringResource(R.string.client_booking_reminder), tone = Tone.BRAND, icon = Icons.Rounded.NotificationsActive)
        }
        LwBottomBar {
            LwButton(stringResource(R.string.client_show_qr), { onQr(appointment.id) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.QrCode2)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LwButton(stringResource(R.string.client_my_bookings), onVisits, Modifier.weight(1f), LwButtonStyle.SECONDARY)
                LwButton(stringResource(R.string.client_to_map), onMap, Modifier.weight(1f), LwButtonStyle.GHOST)
            }
        }
    }
}

internal fun clientMoney(amount: Int): String = NumberFormat.getIntegerInstance(Locale("ru")).format(amount)
internal fun clientDate(time: Long): String = Instant.ofEpochMilli(time).atZone(WashTime.zone).format(DateTimeFormatter.ofPattern("d MMMM", Locale("ru")))
internal fun clientTime(time: Long): String = Instant.ofEpochMilli(time).atZone(WashTime.zone).format(DateTimeFormatter.ofPattern("HH:mm", Locale("ru")))
