package ru.lanwash.ui.business

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.lanwash.R
import ru.lanwash.domain.*
import ru.lanwash.ui.components.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun BusinessScheduleScreen(snapshot: AppSnapshot, repository: LanWashRepository, onMessage: (String) -> Unit,
    initialWashId: String? = null, initialDay: String? = null, initialStaff: Boolean = false, onBack: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val user = snapshot.currentUser ?: return
    val washes = snapshot.washes.filter { user.role != Role.EMPLOYEE || it.id == user.washId }
    val initialDate = remember(initialDay) { runCatching { LocalDate.parse(initialDay) }.getOrNull() ?: LocalDate.now(WashTime.zone) }
    var washId by remember { mutableStateOf(initialWashId?.takeIf { id -> washes.any { it.id == id } } ?: user.washId ?: washes.firstOrNull()?.id.orEmpty()) }
    var section by remember { mutableStateOf(if (initialStaff) ScheduleSection.STAFF else ScheduleSection.CLIENTS) }
    var anchor by remember { mutableStateOf(initialDate) }
    var weekAnchor by remember { mutableStateOf(initialDate.minusDays((initialDate.dayOfWeek.value - 1).toLong())) }
    var selectedDay by remember { mutableStateOf(initialDate) }
    var schedule by remember { mutableStateOf<ScheduleResponse?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showCancelled by remember { mutableStateOf(true) }
    var editor by remember { mutableStateOf<Appointment?>(null) }
    var creating by remember { mutableStateOf(false) }
    var shiftEditor by remember { mutableStateOf<Pair<Employee, LocalDate>?>(null) }

    fun reload() {
        if (washId.isBlank()) return
        scope.launch {
            loading = true
            error = null
            try {
                val from = if (section == ScheduleSection.CLIENTS) anchor else weekAnchor
                val to = if (section == ScheduleSection.CLIENTS) anchor.plusDays(13) else weekAnchor.plusDays(6)
                schedule = repository.schedule(washId, from.toString(), to.toString())
            } catch (cause: Exception) {
                error = cause.message
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(washId, section, anchor, weekAnchor) { reload() }

    val days = List(14) { anchor.plusDays(it.toLong()) }
    val dayAppointments = schedule?.appointments.orEmpty().filter { localDate(it.startAt) == selectedDay && (showCancelled || it.status != AppointmentStatus.CANCELLED) }
    val cancelled = if (showCancelled) dayAppointments.filter { it.status == AppointmentStatus.CANCELLED } else emptyList()
    val active = dayAppointments.filter { it.status != AppointmentStatus.CANCELLED }

    Column(Modifier.fillMaxSize()) {
        LwHeader(if (section == ScheduleSection.CLIENTS) "Расписание" else "График команды",
            subtitle = if (section == ScheduleSection.CLIENTS) "Записи клиентов и загрузка постов" else "Кто и когда работает на этой неделе", onBack = onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                LwSegmented(listOf(ScheduleSection.CLIENTS to "Расписание", ScheduleSection.STAFF to "График"), section, { section = it })
            }
            if (washes.size > 1) item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(washes, key = { it.id }) { wash -> LwChip(wash.name, wash.id == washId, { washId = wash.id }) }
                }
            }
            if (section == ScheduleSection.CLIENTS) {
                item {
                    PeriodBar(anchor.minusDays(14), anchor.plusDays(27), "${shortDay(anchor)}–${shortDay(anchor.plusDays(13))}",
                        { anchor = anchor.minusDays(14); selectedDay = anchor }, { anchor = anchor.plusDays(14); selectedDay = anchor },
                        { anchor = LocalDate.now(WashTime.zone); selectedDay = anchor })
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(days, key = { it.toString() }) { day ->
                            val count = schedule?.appointments.orEmpty().count { localDate(it.startAt) == day }
                            DayButton(day, count, day == selectedDay) { selectedDay = day }
                        }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(relativeDay(selectedDay), style = MaterialTheme.typography.titleLarge)
                            Text("${dayAppointments.size} ${plural(dayAppointments.size, "запись", "записи", "записей")} · ${schedule?.wash?.posts ?: 0} ${plural(schedule?.wash?.posts ?: 0, "пост", "поста", "постов")}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LwIconButton(Icons.Rounded.ChevronLeft, "Предыдущий день", { selectedDay = selectedDay.minusDays(1) })
                        LwIconButton(Icons.Rounded.ChevronRight, "Следующий день", { selectedDay = selectedDay.plusDays(1) })
                    }
                }
                item { LwSwitchRow("Показать отменённые", showCancelled, { showCancelled = it }) }
                item { LwErrorText(error) }
                if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (cancelled.isNotEmpty()) {
                    item { LwSectionTitle("Отменённые и неявки") }
                    items(cancelled, key = { it.id }) { appointment -> AppointmentRow(schedule!!, appointment) { editor = appointment } }
                }
                if (active.isEmpty() && !loading) item { LwEmptyState(Icons.Rounded.EventAvailable, "На этот день записей нет", body = "Нажмите «Записать клиента», чтобы добавить запись.") }
                items(active, key = { it.id }) { appointment -> AppointmentRow(schedule!!, appointment) { editor = appointment } }
            } else {
                item {
                    PeriodBar(weekAnchor.minusWeeks(1), weekAnchor.plusWeeks(1), "${shortDay(weekAnchor)}–${shortDay(weekAnchor.plusDays(6))}",
                        { weekAnchor = weekAnchor.minusWeeks(1) }, { weekAnchor = weekAnchor.plusWeeks(1) }, { weekAnchor = LocalDate.now(WashTime.zone).minusDays((LocalDate.now(WashTime.zone).dayOfWeek.value - 1).toLong()) }, span = 6)
                }
                item {
                    val employees = schedule?.employees.orEmpty()
                    val shifts = schedule?.availability.orEmpty().count { it.status == AvailabilityStatus.AVAILABLE }
                    Text("${employees.size} ${plural(employees.size, "сотрудник", "сотрудника", "сотрудников")} · $shifts ${plural(shifts, "смена", "смены", "смен")}",
                        style = MaterialTheme.typography.titleSmall)
                }
                item { LwErrorText(error) }
                if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (schedule?.employees?.isEmpty() == true) item { LwEmptyState(Icons.Rounded.Groups, "В команде пока никого нет", body = "Добавьте сотрудников в карточке мойки, чтобы составить недельный график.") }
                items(schedule?.employees.orEmpty(), key = { it.id }) { employee ->
                    StaffWeek(employee, weekAnchor, schedule?.availability.orEmpty(), user.role != Role.EMPLOYEE || employee.userId == user.id) { day ->
                        shiftEditor = employee to day
                    }
                }
            }
        }
        if (section == ScheduleSection.CLIENTS) LwBottomBar {
            LwButton("Записать клиента", { creating = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add, height = 58.dp, enabled = schedule != null && !loading)
        }
    }
    if (creating && schedule != null) {
        AppointmentEditor(schedule!!, null, selectedDay, repository, { creating = false }, {
            creating = false
            scope.launch { repository.refresh(); reload(); onMessage("Запись создана") }
        })
    }
    editor?.let { appointment ->
        AppointmentEditor(schedule!!, appointment, localDate(appointment.startAt), repository, { editor = null }, {
            editor = null
            scope.launch { repository.refresh(); reload(); onMessage("Запись обновлена") }
        })
    }
    shiftEditor?.let { (employee, day) ->
        ShiftEditor(employee, day, schedule?.availability.orEmpty().find { it.employeeId == employee.id && localDate(it.day) == day }, repository, { shiftEditor = null }, { message ->
            shiftEditor = null
            scope.launch { repository.refresh(); reload(); onMessage(message) }
        })
    }
}

private enum class ScheduleSection { CLIENTS, STAFF }

@Composable
private fun PeriodBar(previous: LocalDate, next: LocalDate, current: String, onPrevious: () -> Unit, onNext: () -> Unit, onCurrent: () -> Unit, span: Int = 13) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("${shortDay(previous)}–${shortDay(previous.plusDays(span.toLong()))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LwIconButton(Icons.Rounded.ChevronLeft, "Предыдущий период", onPrevious)
        TextButton(onCurrent) { Text(current, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge) }
        LwIconButton(Icons.Rounded.ChevronRight, "Следующий период", onNext)
        Text("${shortDay(next)}–${shortDay(next.plusDays(span.toLong()))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DayButton(day: LocalDate, count: Int, selected: Boolean, onClick: () -> Unit) {
    LwCard(onClick = onClick, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (day == LocalDate.now(WashTime.zone)) "Сегодня" else day.format(DateTimeFormatter.ofPattern("EE", russian)),
                style = MaterialTheme.typography.labelSmall, color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(day.dayOfMonth.toString().padStart(2, '0'), style = MaterialTheme.typography.titleLarge, color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
            Text("$count ${plural(count, "запись", "записи", "записей")}", style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AppointmentRow(schedule: ScheduleResponse, appointment: Appointment, onClick: () -> Unit) {
    val user = schedule.users.find { it.id == appointment.userId }
    LwCard(Modifier.fillMaxWidth().clickable(onClick = onClick), contentPadding = PaddingValues(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(62.dp)) {
                Text(timeText(appointment.startAt), style = MaterialTheme.typography.titleMedium)
                Text("${appointment.durationMinutes} мин", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(user?.name ?: "Клиент", style = MaterialTheme.typography.titleSmall)
                Text("${appointment.carTitle} ${appointment.carPlate} · пост ${appointment.post}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(appointment.serviceQuotes.joinToString { it.name }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (appointment.status == AppointmentStatus.CANCELLED && appointment.cancelReason == CancelReason.NO_SHOW) LwStatus("Неявка", Tone.ERROR)
                else AppointmentBadge(appointment.status)
            }
            Text(money(appointment.total), style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun StaffWeek(employee: Employee, monday: LocalDate, availability: List<EmployeeAvailability>, editable: Boolean, onEdit: (LocalDate) -> Unit) {
    LwCard(contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(employee.name, style = MaterialTheme.typography.titleSmall)
            Text(employee.position, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (editable) Text("Можно редактировать", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            repeat(7) { index ->
                val day = monday.plusDays(index.toLong())
                val current = availability.find { it.employeeId == employee.id && localDate(it.day) == day }
                val text = when {
                    current == null -> "Не задано"
                    current.status == AvailabilityStatus.UNAVAILABLE -> "Выходной"
                    current.startMinute == null || current.endMinute == null -> "Весь день"
                    else -> "${minutesText(current.startMinute)}–${minutesText(current.endMinute)}"
                }
                LwCard(onClick = { if (editable) onEdit(day) }, enabled = editable,
                    color = if (current?.status == AvailabilityStatus.AVAILABLE) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                    Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(day.format(DateTimeFormatter.ofPattern("EE dd", russian)), style = MaterialTheme.typography.labelSmall)
                        Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        if (current?.note?.isNotBlank() == true) Text(current.note, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppointmentEditor(schedule: ScheduleResponse, appointment: Appointment?, day: LocalDate, repository: LanWashRepository, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var phone by remember { mutableStateOf("") }
    var lookup by remember { mutableStateOf<ScheduleClientResponse?>(null) }
    var carId by remember(appointment?.id) { mutableStateOf(appointment?.carId.orEmpty()) }
    var baseId by remember(appointment?.id) { mutableStateOf(appointment?.serviceIds?.firstOrNull() ?: schedule.services.firstOrNull { !it.extra }?.id.orEmpty()) }
    var extras by remember(appointment?.id) { mutableStateOf(appointment?.serviceIds?.drop(1)?.toSet() ?: emptySet()) }
    var hour by remember(appointment?.id) { mutableStateOf(if (appointment == null) 12 else java.time.Instant.ofEpochMilli(appointment.startAt).atZone(WashTime.zone).hour) }
    var minute by remember(appointment?.id) { mutableStateOf(if (appointment == null) 0 else java.time.Instant.ofEpochMilli(appointment.startAt).atZone(WashTime.zone).minute) }
    var post by remember(appointment?.id) { mutableStateOf(appointment?.post ?: 1) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var cancel by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    val client = lookup?.user
    val readOnly = appointment != null && appointment.status != AppointmentStatus.EXPECTED

    LwSheet(onDismiss, locked = busy) {
        LwSheetTitle(if (appointment == null) "Запись на мойку" else "Изменить запись", day.format(DateTimeFormatter.ofPattern("d MMMM", russian)))
        if (appointment != null) {
            val user = schedule.users.find { it.id == appointment.userId }
            LwCard(color = MaterialTheme.colorScheme.primaryContainer, spacing = 4.dp) {
                Text(user?.name ?: "Клиент", style = MaterialTheme.typography.titleSmall)
                Text("${appointment.carTitle} ${appointment.carPlate}", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (readOnly) {
            if (appointment.cancelReason == CancelReason.NO_SHOW) LwNote("Отменена: клиент не заехал в течение 20 минут после начала записи.", tone = Tone.ERROR)
            LwButton("Закрыть", onDismiss, Modifier.fillMaxWidth())
            return@LwSheet
        }
        if (appointment == null) {
            LwTextField(phone, { phone = it.filter { char -> char.isDigit() || char == '+' }.take(16) }, "Телефон клиента", keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Phone))
            LwButton("Найти клиента", {
                scope.launch {
                    busy = true; error = null
                    try {
                        val result = repository.scheduleClient(schedule.wash.id, phone)
                        if (result.user == null) error = "Клиент с таким номером не зарегистрирован" else {
                            lookup = result
                            carId = result.cars.firstOrNull()?.id.orEmpty()
                        }
                    } catch (cause: Exception) { error = cause.message } finally { busy = false }
                }
            }, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY, enabled = phone.length >= 10 && !busy, loading = busy)
            if (client != null) {
                LwCard(color = MaterialTheme.colorScheme.primaryContainer, spacing = 4.dp) {
                    Text(client.name, style = MaterialTheme.typography.titleSmall)
                    Text(client.phone, style = MaterialTheme.typography.bodySmall)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(lookup?.cars.orEmpty(), key = { it.id }) { car -> LwChip(carTitle(car), car.id == carId, { carId = car.id }) }
                }
            }
        }
        LwSectionTitle("Основная услуга")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(schedule.services.filter { !it.extra }, key = { it.id }) { service -> LwChip("${service.name} · ${money(service.price)}", service.id == baseId, { baseId = service.id }) }
        }
        schedule.services.filter { it.extra }.forEach { service ->
            LwSwitchRow("+ ${service.name} · ${money(service.price)}", service.id in extras, { checked -> extras = if (checked) extras + service.id else extras - service.id })
        }
        LwSectionTitle("Дата и время")
        Surface(onClick = { showTimePicker = true }, shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LwIconTile(Icons.Rounded.Schedule, size = 44.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(day.format(DateTimeFormatter.ofPattern("d MMMM, EEEE", russian)), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("%02d:%02d".format(hour, minute), style = MaterialTheme.typography.headlineSmall)
                }
                Text("Изменить", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
        LwSectionTitle("Пост")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items((1..schedule.wash.posts).toList(), key = { it }) { value -> LwChip("Пост $value", value == post, { post = value }) }
        }
        LwErrorText(error)
        LwButton(if (appointment == null) "Создать запись" else "Перенести запись", {
            scope.launch {
                busy = true; error = null
                try {
                    val startAt = day.atTime(hour, minute).atZone(WashTime.zone).toInstant().toEpochMilli()
                    if (appointment == null) repository.createManagedAppointment(schedule.wash.id, client!!.id, carId, listOf(baseId) + extras, startAt, post)
                    else repository.rescheduleAppointment(appointment.id, startAt, post)
                    onSaved()
                } catch (cause: Exception) { error = cause.message } finally { busy = false }
            }
        }, Modifier.fillMaxWidth(), enabled = !busy && baseId.isNotBlank() && (appointment != null || (client != null && carId.isNotBlank())), loading = busy)
        if (appointment != null) LwButton("Отменить запись", { cancel = true }, Modifier.fillMaxWidth(), LwButtonStyle.DANGER, enabled = !busy)
    }
    if (showTimePicker) {
        val timeState = rememberTimePickerState(initialHour = hour, initialMinute = minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Время записи") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(day.format(DateTimeFormatter.ofPattern("d MMMM yyyy", russian)), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TimePicker(timeState, modifier = Modifier.padding(top = 12.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    hour = timeState.hour
                    minute = timeState.minute
                    showTimePicker = false
                }) { Text("Готово") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Отмена") } },
        )
    }
    if (cancel && appointment != null) {
        LwConfirmSheet("Отменить запись?", "Запись останется в отдельном списке отменённых.", "Отменить запись", {
            scope.launch {
                busy = true
                try { repository.cancelAppointment(appointment.id); onSaved() } catch (cause: Exception) { error = cause.message } finally { busy = false }
            }
        }, { cancel = false }, destructive = true, loading = busy, error = error)
    }
}

@Composable
private fun ShiftEditor(employee: Employee, day: LocalDate, current: EmployeeAvailability?, repository: LanWashRepository, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(current?.status != AvailabilityStatus.UNAVAILABLE) }
    var start by remember { mutableStateOf(current?.startMinute?.let(::minutesText) ?: "09:00") }
    var end by remember { mutableStateOf(current?.endMinute?.let(::minutesText) ?: "18:00") }
    var note by remember { mutableStateOf(current?.note.orEmpty()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LwSheet(onDismiss, locked = busy) {
        LwSheetTitle(employee.name, day.format(DateTimeFormatter.ofPattern("d MMMM yyyy", russian)))
        LwSegmented(listOf(true to "Работает", false to "Выходной"), working, { working = it })
        if (working) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LwTextField(start, { start = it.take(5) }, "Начало", Modifier.weight(1f), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number))
                LwTextField(end, { end = it.take(5) }, "Конец", Modifier.weight(1f), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        }
        LwTextField(note, { note = it.take(200) }, "Комментарий")
        LwErrorText(error)
        LwButton("Сохранить день", {
            val startMinutes = parseMinutes(start)
            val endMinutes = parseMinutes(end)
            if (working && (startMinutes == null || endMinutes == null || startMinutes >= endMinutes)) {
                error = "Начало смены должно быть раньше конца"
                return@LwButton
            }
            scope.launch {
                busy = true; error = null
                try {
                    repository.setAvailability(employee.id, day.toString(), if (working) AvailabilityStatus.AVAILABLE else AvailabilityStatus.UNAVAILABLE,
                        if (working) startMinutes else null, if (working) endMinutes else null, note)
                    onSaved(if (working) "Смена сохранена" else "Выходной сохранён")
                } catch (cause: Exception) { error = cause.message } finally { busy = false }
            }
        }, Modifier.fillMaxWidth(), enabled = !busy, loading = busy)
        if (current != null) LwButton("Сбросить настройку", {
            scope.launch {
                busy = true
                try { repository.deleteAvailability(employee.id, day.toString()); onSaved("Настройка дня сброшена") }
                catch (cause: Exception) { error = cause.message } finally { busy = false }
            }
        }, Modifier.fillMaxWidth(), LwButtonStyle.GHOST, enabled = !busy)
    }
}

private fun minutesText(minutes: Int) = "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"
private fun parseMinutes(value: String): Int? = runCatching {
    val parts = value.split(':')
    if (parts.size != 2) return null
    val hours = parts[0].toInt(); val minutes = parts[1].toInt()
    if (hours !in 0..24 || minutes !in 0..59 || (hours == 24 && minutes != 0)) return null
    hours * 60 + minutes
}.getOrNull()

private fun shortDay(day: LocalDate) = day.format(DateTimeFormatter.ofPattern("dd.MM", russian))
private fun relativeDay(day: LocalDate) = when (day) {
    LocalDate.now(WashTime.zone) -> "Сегодня"
    LocalDate.now(WashTime.zone).plusDays(1) -> "Завтра"
    LocalDate.now(WashTime.zone).minusDays(1) -> "Вчера"
    else -> day.format(DateTimeFormatter.ofPattern("EE, d MMMM", russian))
}
private fun carTitle(car: Car) = "${car.brand} ${car.model} · ${car.plate}"
