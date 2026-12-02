package ru.lanwash.ui.business

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import ru.lanwash.domain.*
import ru.lanwash.ui.components.*
import ru.lanwash.ui.theme.extendedColors
import java.time.LocalDate

@Composable
fun OwnerOverviewScreen(
    snapshot: AppSnapshot,
    ownerId: String,
    washes: List<Wash>,
    repository: LanWashRepository,
    onSection: (OwnerSection) -> Unit,
    onOpenSchedule: (String, LocalDate, Boolean) -> Unit,
) {
    val now = rememberAppNow()
    val minute = now / 60_000
    val today = LocalDate.now(WashTime.zone)
    var period by rememberSaveable { mutableIntStateOf(7) }
    val washDays = remember(snapshot, minute) { washes.map { wash -> wash to ownerWashDay(snapshot, wash.id, now) } }
    val upcoming = remember(washDays) { washDays.flatMap { (wash, day) -> day.upcoming.map { Triple(wash, it, snapshot.users.find { user -> user.id == it.userId }?.name?.trim().orEmpty()) } }.sortedBy { it.second.startAt } }
    val revenue = remember(snapshot, ownerId, minute, period) { ownerRevenue(snapshot, ownerId, now, period) }
    val revenueSeries = remember(snapshot, ownerId, minute, period) { ownerRevenueSeries(snapshot, ownerId, now, period) }
    val network = snapshot.networks.find { it.ownerId == ownerId && it.isActiveAt(now) }
    val topServices = remember(snapshot, washes) {
        val washIds = washes.map { it.id }.toSet()
        snapshot.appointments.filter { it.status == AppointmentStatus.COMPLETED && it.washId in washIds }
            .flatMap { booking -> booking.serviceQuotes.ifEmpty { booking.serviceIds.map { BookedService(it, it, 0) } } }
            .groupingBy { it.name }.eachCount().entries.sortedByDescending { it.value }.take(4)
    }
    val totalPosts = washDays.sumOf { it.second.posts.size }
    val freePosts = washDays.sumOf { it.second.freePosts }
    val inBoxes = washDays.sumOf { item -> item.second.posts.count { it.status == PostStatus.IN_BOX } }
    val operations = snapshot.operations.filter { it.ownerId == ownerId }.sortedByDescending { it.createdAt }.take(5)

    Column(Modifier.fillMaxSize()) {
        LwHeader("Обзор дня",
            subtitle = "${network?.let { "Сеть «${it.name}»" } ?: "${washes.size} ${plural(washes.size, "мойка", "мойки", "моек")}"} · ${dateText(now)}")
        LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                LwCard(color = MaterialTheme.colorScheme.primaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("СЕГОДНЯ", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { washes.firstOrNull()?.let { onOpenSchedule(it.id, today, false) } ?: onSection(OwnerSection.WASHES) }) {
                            Text(if (washes.isEmpty()) "Мойки" else "Расписание")
                            Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp))
                        }
                    }
                    Text(if (totalPosts == 0) "Добавьте первую мойку" else if (freePosts > 0) "Свободно $freePosts из $totalPosts" else "Все посты заняты",
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(if (upcoming.isEmpty()) "Больше записей на сегодня нет" else "${upcoming.size} ${plural(upcoming.size, "запись", "записи", "записей")} ещё ожидается сегодня",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        OverviewStat((totalPosts - freePosts).toString(), "занято сейчас", Modifier.weight(1f))
                        OverviewStat(upcoming.size.toString(), "ожидается", Modifier.weight(1f))
                        OverviewStat(inBoxes.toString(), "в боксах", Modifier.weight(1f))
                    }
                }
            }
            item {
                LwCard {
                    Text("Выручка", style = MaterialTheme.typography.titleMedium)
                    LwSegmented(listOf(7 to "7 дней", 30 to "30 дней"), period, { period = it })
                    Text(money(revenue.revenue), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(when {
                        revenue.trend != null -> "${if (revenue.trend >= 0) "+" else "−"}${kotlin.math.abs(revenue.trend)}% к предыдущим $period дням"
                        revenue.revenue > 0 -> "Первая выручка за этот период"
                        else -> "Оплат за этот период пока нет"
                    }, style = MaterialTheme.typography.bodySmall,
                        color = if (revenue.trend != null && revenue.trend < 0) MaterialTheme.extendedColors.warning else MaterialTheme.extendedColors.success)
                    RevenueChart(revenueSeries)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                        OverviewSmallStat(revenue.visits.toString(), plural(revenue.visits, "визит", "визита", "визитов"), Modifier.weight(1f))
                        OverviewSmallStat(money(revenue.averageCheck), "средний чек", Modifier.weight(1.3f))
                        OverviewSmallStat(revenue.clients.toString(), plural(revenue.clients, "клиент", "клиента", "клиентов"), Modifier.weight(1f))
                    }
                }
            }
            ownerAttention(snapshot, ownerId, washes, now)?.let { (title, detail, target) ->
                item {
                    LwCard(color = MaterialTheme.extendedColors.warningContainer) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Rounded.WarningAmber, null, tint = MaterialTheme.extendedColors.warning)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(title, style = MaterialTheme.typography.titleSmall)
                                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        TextButton(onClick = { onSection(target) }) { Text(if (target == OwnerSection.CLIENTS) "Открыть клиентов" else "Открыть мойки") }
                    }
                }
            }
            item { LwSectionTitle("Посты сейчас") }
            if (washDays.isEmpty()) item { LwEmptyState(Icons.Rounded.LocalCarWash, "Пока нет моек", body = "Добавьте мойку, чтобы видеть загрузку постов и записи.", action = "Открыть мойки", onAction = { onSection(OwnerSection.WASHES) }) }
            items(washDays, key = { it.first.id }) { (wash, day) ->
                OwnerLiveWashCard(snapshot, wash, day, now, repository, onOpenSchedule)
            }
            item {
                LwCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Ближайшие записи", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (upcoming.isNotEmpty()) LwStatus(upcoming.size.toString(), Tone.BRAND)
                    }
                    if (upcoming.isEmpty()) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.CheckCircle, null, Modifier.size(30.dp), tint = MaterialTheme.extendedColors.success)
                            Text("Очередь свободна", style = MaterialTheme.typography.titleSmall)
                            Text("Новые записи появятся здесь автоматически.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    upcoming.take(5).forEach { (wash, appointment, name) ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpenSchedule(wash.id, localDate(appointment.startAt), false) }.padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(timeText(appointment.startAt), Modifier.width(50.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(name.ifBlank { "Клиент" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${appointment.carTitle} ${appointment.carPlate}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${wash.name} · пост ${appointment.post}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(if (appointment.startAt <= now) "Сейчас" else untilText(appointment.startAt, now), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (washes.isNotEmpty()) TextButton(onClick = { onOpenSchedule(washes.first().id, today, false) }, Modifier.align(Alignment.CenterHorizontally)) {
                        Text("Всё расписание")
                        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp))
                    }
                }
            }
            if (topServices.isNotEmpty()) item {
                LwCard(spacing = 14.dp) {
                    Text("Популярные услуги", style = MaterialTheme.typography.titleMedium)
                    topServices.forEachIndexed { index, entry ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("%02d".format(index + 1), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(entry.key, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${entry.value} ${plural(entry.value, "визит", "визита", "визитов")}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            item { LwSectionTitle("Последние операции", action = if (operations.isNotEmpty()) "Журнал" else null, onAction = { onSection(OwnerSection.JOURNAL) }) }
            item {
                LwCard {
                    if (operations.isEmpty()) Text("Операций пока нет", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    operations.forEach { operation ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                val client = snapshot.users.find { it.id == operation.userId }?.name?.trim().orEmpty()
                                Text("${operationTypeText(operation.type)}${if (client.isNotBlank()) " · $client" else ""}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${dateTimeText(operation.createdAt)} · ${operation.description}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Text(when (operation.type) {
                                OperationType.CASHBACK -> "+${number(operation.amount)}"
                                OperationType.SPEND, OperationType.EXPIRED -> "−${number(operation.amount)}"
                                else -> money(operation.amount)
                            }, style = MaterialTheme.typography.titleSmall, color = if (operation.type == OperationType.CASHBACK) MaterialTheme.extendedColors.success else Color.Unspecified)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RevenueChart(points: List<OwnerRevenuePoint>) {
    if (points.isEmpty()) return
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val description = "Выручка по дням: " + points.joinToString { "${it.day.dayOfMonth}.${it.day.monthValue} — ${money(it.revenue)}" }
    Canvas(Modifier.fillMaxWidth().height(142.dp).semantics { contentDescription = description }) {
        val left = 4.dp.toPx()
        val right = size.width - 4.dp.toPx()
        val top = 10.dp.toPx()
        val bottom = size.height - 12.dp.toPx()
        repeat(3) { index ->
            val y = top + (bottom - top) * index / 2
            drawLine(gridColor, androidx.compose.ui.geometry.Offset(left, y), androidx.compose.ui.geometry.Offset(right, y), 1.dp.toPx())
        }
        val maximum = points.maxOf { it.revenue }.coerceAtLeast(1)
        val coordinates = points.mapIndexed { index, point ->
            val x = if (points.size == 1) (left + right) / 2 else left + (right - left) * index / (points.size - 1)
            val y = bottom - (bottom - top) * point.revenue / maximum
            androidx.compose.ui.geometry.Offset(x, y)
        }
        val line = Path().apply {
            coordinates.forEachIndexed { index, point -> if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y) }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(coordinates.last().x, bottom)
            lineTo(coordinates.first().x, bottom)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(lineColor.copy(alpha = .22f), lineColor.copy(alpha = 0f)), startY = top, endY = bottom))
        drawPath(line, lineColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        coordinates.forEach { point -> drawCircle(lineColor, radius = 3.dp.toPx(), center = point) }
    }
    val labelIndices = if (points.size <= 7) points.indices.toSet() else setOf(0, points.lastIndex / 2, points.lastIndex)
    Row(Modifier.fillMaxWidth()) {
        points.forEachIndexed { index, point ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (index in labelIndices) Text(point.day.format(java.time.format.DateTimeFormatter.ofPattern(if (points.size <= 7) "EE dd" else "dd.MM", russian)),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun OverviewStat(value: String, label: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

@Composable
private fun OverviewSmallStat(value: String, label: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

@Composable
private fun OwnerLiveWashCard(snapshot: AppSnapshot, wash: Wash, day: WashDayOverview, now: Long, repository: LanWashRepository,
    onOpenSchedule: (String, LocalDate, Boolean) -> Unit) {
    LwCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(wash.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${day.freePosts} из ${day.posts.size} свободно", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PublicationBadge(wash.published)
        }
        day.posts.forEach { post -> OwnerPostCard(snapshot, wash, post, now, onOpenSchedule) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        OwnerTeamToday(wash, now, repository, onOpenSchedule)
    }
}

@Composable
private fun OwnerPostCard(snapshot: AppSnapshot, wash: Wash, post: OwnerPost, now: Long, onOpenSchedule: (String, LocalDate, Boolean) -> Unit) {
    val tone = when (post.status) { PostStatus.IN_BOX -> Tone.BRAND; PostStatus.BOOKED -> Tone.WARNING; PostStatus.FREE -> Tone.SUCCESS }
    val client = post.current?.let { snapshot.users.find { user -> user.id == it.userId }?.name?.trim().orEmpty().ifBlank { "Клиент" } }
    val nextClient = post.next?.let { snapshot.users.find { user -> user.id == it.userId }?.name?.trim().orEmpty().ifBlank { "Клиент" } }
    Surface(onClick = { onOpenSchedule(wash.id, localDate(post.current?.startAt ?: post.next?.startAt ?: now), false) },
        color = toneContainer(tone).copy(alpha = .55f), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, toneContent(tone).copy(alpha = .25f))) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Пост ${post.post}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Box(Modifier.size(7.dp).background(toneContent(tone), CircleShape))
                Spacer(Modifier.width(5.dp))
                Text(when (post.status) { PostStatus.IN_BOX -> "В боксе"; PostStatus.BOOKED -> "По записи"; PostStatus.FREE -> "Свободен" },
                    style = MaterialTheme.typography.labelSmall, color = toneContent(tone), fontWeight = FontWeight.Bold)
            }
            Text(client ?: nextClient?.let { "Следующий: $it" } ?: "Можно записать клиента", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(when {
                post.current?.arrivedAt != null -> {
                    val end = post.current.startAt + post.current.durationMinutes * 60_000L
                    "${post.current.carTitle} · ${if (end > now) "до ${timeText(end)}" else "можно завершить визит"}"
                }
                post.current != null -> "Ожидается до ${timeText(post.current.noShowAt)} · ${post.current.carTitle}"
                post.next != null -> "${relativeDay(post.next.startAt)}, ${timeText(post.next.startAt)} · ${post.next.carTitle}"
                else -> "Открыть расписание"
            }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun OwnerTeamToday(wash: Wash, now: Long, repository: LanWashRepository, onOpenSchedule: (String, LocalDate, Boolean) -> Unit) {
    val today = LocalDate.now(WashTime.zone)
    var schedule by remember(wash.id) { mutableStateOf<ScheduleResponse?>(null) }
    var loading by remember(wash.id) { mutableStateOf(true) }
    var failed by remember(wash.id) { mutableStateOf(false) }
    var attempt by remember(wash.id) { mutableIntStateOf(0) }
    LaunchedEffect(wash.id, today, attempt) {
        loading = true
        failed = false
        try {
            schedule = repository.schedule(wash.id, today.toString(), today.toString())
        } catch (cause: CancellationException) {
            throw cause
        } catch (_: Exception) {
            failed = true
            schedule = null
        } finally {
            loading = false
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Rounded.Groups, null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (loading) {
                Text("Загружаем смены…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(Modifier.fillMaxWidth(.65f).height(3.dp))
            } else if (failed) {
                Text("Смены не загружены", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { attempt++ }, contentPadding = PaddingValues(0.dp)) { Text("Повторить", style = MaterialTheme.typography.labelSmall) }
            } else {
                val summary = staffShiftSummary(schedule?.employees.orEmpty(), schedule?.availability.orEmpty(), now)
                when {
                    summary.working.isNotEmpty() -> {
                        Text("На смене: ${summary.working.joinToString { it.name }}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text(if (summary.later.isNotEmpty()) "Позже: ${summary.later.joinToString { it.name }}" else "График на сегодня заполнен", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    summary.later.isNotEmpty() -> {
                        Text("Позже: ${summary.later.joinToString { it.name }}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text("Сейчас смена не назначена", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    schedule?.employees?.isEmpty() == true -> {
                        Text("Команда не назначена", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text("Добавьте сотрудников в карточке мойки", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> {
                        Text("Сегодня смен не назначено", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text("Проверьте график команды", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        TextButton(onClick = { onOpenSchedule(wash.id, today, true) }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("График", style = MaterialTheme.typography.labelSmall) }
    }
}

private fun ownerAttention(snapshot: AppSnapshot, ownerId: String, washes: List<Wash>, now: Long): Triple<String, String, OwnerSection>? {
    washes.forEach { wash ->
        if (!wash.published) return Triple("«${wash.name}» не опубликована", "Проверьте статус модерации — клиенты пока не видят мойку.", OwnerSection.WASHES)
        if (snapshot.services.none { it.washId == wash.id && !it.extra && it.enabled }) return Triple("Добавьте основную услугу в «${wash.name}»", "Без неё клиенты не смогут записаться.", OwnerSection.WASHES)
        if (snapshot.employees.none { it.washId == wash.id && it.active }) return Triple("Добавьте сотрудника в «${wash.name}»", "Сотрудник сможет принимать визиты и заявки по чекам.", OwnerSection.WASHES)
    }
    val pending = snapshot.receiptClaims.count { claim -> claim.approved == null && washes.any { it.id == claim.washId } }
    if (pending > 0) return Triple("$pending ${plural(pending, "чек ждёт", "чека ждут", "чеков ждут")} кассира", "Проверьте заявки и активных сотрудников мойки.", OwnerSection.WASHES)
    val expiring = snapshot.subscriptions.count { it.ownerId == ownerId && it.remainingVisits > 0 && it.expiresAt > now && it.expiresAt <= now + 7 * BonusEngine.DAY_MILLIS }
    if (expiring > 0) return Triple("$expiring ${plural(expiring, "абонемент истекает", "абонемента истекают", "абонементов истекают")} за 7 дней", "Посмотрите остатки посещений и активность клиентов.", OwnerSection.CLIENTS)
    return null
}
