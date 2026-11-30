@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.lanwash.ui.business

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.lanwash.R
import ru.lanwash.domain.*
import ru.lanwash.ui.auth.PhoneField
import ru.lanwash.ui.components.*
import ru.lanwash.ui.theme.extendedColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class OwnerSection { OVERVIEW, MANAGEMENT, WASHES, LOYALTY, TEAM, CLIENTS, JOURNAL, BRANDING }

private val journalFilterTypes = listOf(OperationType.PAYMENT, OperationType.CASHBACK, OperationType.SPEND, OperationType.EXPIRED)

@Composable
fun OwnerScreen(
    snapshot: AppSnapshot,
    section: OwnerSection = OwnerSection.OVERVIEW,
    onSection: (OwnerSection) -> Unit,
    onLoyaltyUpdate: (Int, Int, Int, () -> Unit) -> Unit,
    onAddEmployee: (String, String, String, String, (Employee) -> Unit) -> Unit,
    onSavePlan: (String?, String, Int, Int, Int, Int, Boolean, () -> Unit) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onEmployeeActive: (String, Boolean) -> Unit,
    onExport: () -> Unit,
    onMessage: (String) -> Unit = {},
    onBack: () -> Unit = {},
    onAddWash: () -> Unit = {},
    onAddService: (String, String, String, Int, Int, Boolean, () -> Unit) -> Unit = { _, _, _, _, _, _, _ -> },
    onActivateNetwork: (String, () -> Unit) -> Unit = { _, _ -> },
    onCreateInvoice: (NetworkPeriod, (NetworkInvoice) -> Unit) -> Unit = { _, _ -> },
    onUpdateWashProfile: (String, String, String, String?, String?, () -> Unit) -> Unit = { _, _, _, _, _, _ -> },
    onRemoveWashCover: (String) -> Unit = {},
    onUpdateServiceInfo: (String, String, String, Int, Int, Boolean, Boolean, () -> Unit) -> Unit = { _, _, _, _, _, _, _, _ -> },
    loading: Boolean = false,
    error: String? = null,
    /** Операции старше снимка (`/v1/history`); null — кнопки «Показать раньше» нет. */
    loadOlderOperations: (suspend (Long) -> HistoryPage<WalletOperation>)? = null,
) {
    val ownerId = snapshot.currentUser?.ownerId ?: snapshot.currentUser?.id.orEmpty()
    val washes = snapshot.washes.filter { it.ownerId == ownerId }
    when (section) {
        OwnerSection.OVERVIEW -> OwnerOverview(snapshot, ownerId, washes, onSection)
        OwnerSection.MANAGEMENT -> OwnerManagement(onSection)
        OwnerSection.WASHES -> OwnerWashes(snapshot, ownerId, washes, loading, error, onAddWash, onSection,
            onAddService, onActivateNetwork, onCreateInvoice, onMessage, onUpdateWashProfile, onRemoveWashCover, onUpdateServiceInfo)
        OwnerSection.LOYALTY -> OwnerLoyalty(snapshot.rulesFor(ownerId), snapshot.subscriptionPlans.filter { it.ownerId == ownerId }, loading, error, onBack,
            onSavePlan) { cashback, spend, days -> onLoyaltyUpdate(cashback, spend, days) {} }
        OwnerSection.TEAM -> OwnerTeam(snapshot, ownerId, washes, loading, error, onBack, onAddEmployee, onEmployeeActive)
        OwnerSection.CLIENTS -> OwnerClients(snapshot, ownerId, washes, onSection)
        OwnerSection.JOURNAL -> OwnerJournal(snapshot, ownerId, onBack, onExport, loadOlderOperations)
        OwnerSection.BRANDING -> OwnerBrandingScreen(onBack, onMessage)
    }
}

@Composable
private fun OwnerManagement(onSection: (OwnerSection) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.business_management), subtitle = stringResource(R.string.business_management_subtitle))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(ScreenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            NavigationRow(Icons.Rounded.LocalCarWash, stringResource(R.string.business_washes), stringResource(R.string.business_washes_description)) { onSection(OwnerSection.WASHES) }
            NavigationRow(Icons.Rounded.Groups, stringResource(R.string.business_clients), stringResource(R.string.business_clients_description)) { onSection(OwnerSection.CLIENTS) }
            NavigationRow(Icons.Rounded.Loyalty, stringResource(R.string.business_loyalty), stringResource(R.string.business_loyalty_description)) { onSection(OwnerSection.LOYALTY) }
            NavigationRow(Icons.Rounded.Badge, stringResource(R.string.business_team), stringResource(R.string.business_team_description)) { onSection(OwnerSection.TEAM) }
            NavigationRow(Icons.Rounded.Print, stringResource(R.string.business_branding), stringResource(R.string.business_branding_description)) { onSection(OwnerSection.BRANDING) }
        }
    }
}

// ---------------------------- Обзор ----------------------------

@Composable
private fun OwnerOverview(snapshot: AppSnapshot, ownerId: String, washes: List<Wash>, onSection: (OwnerSection) -> Unit) {
    val now = rememberAppNow()
    val minute = now / 60_000
    val user = snapshot.currentUser
    val data = remember(snapshot, ownerId, minute) {
        val weekCutoff = now - 7 * BonusEngine.DAY_MILLIS
        val cutoff = now - 30 * BonusEngine.DAY_MILLIS
        val completed = snapshot.completedVisits().filter { it.ownerId == ownerId && it.completedAt in cutoff..now }
        val weekVisits = completed.filter { it.completedAt >= weekCutoff }
        val payments = snapshot.operations.filter { it.ownerId == ownerId && it.type == OperationType.PAYMENT }
        val weekRevenue = payments.filter { it.createdAt >= weekCutoff }.sumOf { it.amount }
        val monthRevenue = payments.filter { it.createdAt >= cutoff }.sumOf { it.amount }
        val washIds = washes.map { it.id }.toSet()
        val today = LocalDate.now(WashTime.zone)
        val dates = (6 downTo 0).map { today.minusDays(it.toLong()) }
        val counts = dates.map { date -> completed.count { localDate(it.completedAt) == date } }
        val topServices = snapshot.appointments.filter { it.status == AppointmentStatus.COMPLETED && it.washId in washIds }
            .flatMap { booking -> booking.serviceQuotes.ifEmpty { booking.serviceIds.map { BookedService(it, it, 0) } } }
            .groupingBy { it.name }.eachCount().entries.sortedByDescending { it.value }.take(4)
        OverviewData(weekRevenue, weekVisits.size, monthRevenue, completed.map { it.userId }.toSet().size, dates, counts, topServices.map { it.key to it.value },
            snapshot.appointments.count { it.washId in washIds && it.isReservationActive(now) })
    }
    val network = snapshot.networks.find { it.ownerId == ownerId && it.isActiveAt(System.currentTimeMillis()) }
    Column(Modifier.fillMaxSize()) {
    LwHeader(stringResource(R.string.ui_hello, user?.name?.substringBefore(' ').orEmpty()),
        subtitle = network?.let { stringResource(R.string.business_network_active_subtitle, it.name) }
            ?: stringResource(R.string.ui_owner_washes_count, washes.size, plural(washes.size, "мойка", "мойки", "моек")))
    LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            LwHeroCard {
                Text(stringResource(R.string.business_revenue_7d), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = .86f))
                Text(money(data.weekRevenue), style = MaterialTheme.typography.displayMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroChip(stringResource(R.string.ui_visits_count, data.weekVisits, plural(data.weekVisits, "визит", "визита", "визитов")), icon = Icons.Rounded.LocalCarWash)
                    HeroChip(stringResource(R.string.ui_average_check, money(if (data.weekVisits > 0) data.weekRevenue / data.weekVisits else 0)), icon = Icons.Rounded.Receipt)
                }
            }
        }
        item { LwSectionTitle(stringResource(R.string.ui_now)) }
        item {
            LwGroup {
                if (washes.isEmpty()) Text(stringResource(R.string.business_no_washes), Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                washes.forEachIndexed { index, wash ->
                    if (index > 0) LwDivider(16.dp)
                    val free = snapshot.freePosts(wash, now)
                    val inBoxes = snapshot.carsInBoxes(wash.id).map { it.post }.toSet()
                    val booked = snapshot.appointments.filter { it.washId == wash.id && it.status == AppointmentStatus.EXPECTED && it.arrivedAt == null &&
                        now >= it.startAt && now < it.startAt + it.durationMinutes * 60_000L }.map { it.post }.toSet()
                    val todayLeft = snapshot.appointments.count { it.washId == wash.id && it.isReservationActive(now) && localDate(it.startAt) == LocalDate.now(WashTime.zone) }
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(wash.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            PublicationBadge(wash.published)
                        }
                        PostStrip(wash.posts, inBoxes, booked, legend = index == washes.lastIndex)
                        Text(stringResource(R.string.overview_wash_now, free, wash.posts, inBoxes.size, todayLeft), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            LwCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.business_week_chart), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    LwStatus(stringResource(R.string.ui_visits_total, data.counts.sum()), Tone.BRAND)
                }
                WeekChart(data.counts, data.dates.map { it.format(DateTimeFormatter.ofPattern("EE", russian)) })
            }
        }
        if (data.topServices.isNotEmpty()) item {
            LwCard(spacing = 14.dp) {
                Text(stringResource(R.string.business_top_services), style = MaterialTheme.typography.titleMedium)
                val total = data.topServices.sumOf { it.second }.coerceAtLeast(1)
                val max = data.topServices.maxOf { it.second }.coerceAtLeast(1)
                data.topServices.forEach { (name, count) ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text(stringResource(R.string.business_top_service_value, count, count * 100 / total), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                            Box(Modifier.fillMaxWidth(count.toFloat() / max).fillMaxHeight().clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        }
                    }
                }
            }
        }
        item {
            // Одинаковая высота плашек; крупная выручка уменьшается, а не обрезается.
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LwMetric(compactMoney(data.monthRevenue), stringResource(R.string.ui_revenue_30d), Modifier.weight(1f).fillMaxHeight())
                LwMetric(data.clients.toString(), stringResource(R.string.business_clients), Modifier.weight(1f).fillMaxHeight())
                LwMetric(data.pending.toString(), stringResource(R.string.business_expected_bookings), Modifier.weight(1f).fillMaxHeight())
            }
        }
        item { LwSectionTitle(stringResource(R.string.business_management)) }
        item {
            LwGroup {
                ManageRow(stringResource(R.string.business_management), stringResource(R.string.business_management_subtitle), Icons.Rounded.Settings) { onSection(OwnerSection.MANAGEMENT) }
                LwDivider()
                ManageRow(stringResource(R.string.business_journal), stringResource(R.string.business_journal_description), Icons.AutoMirrored.Rounded.ListAlt) { onSection(OwnerSection.JOURNAL) }
            }
        }
    }
    }
}

private data class OverviewData(
    val weekRevenue: Int, val weekVisits: Int, val monthRevenue: Int, val clients: Int,
    val dates: List<LocalDate>, val counts: List<Int>, val topServices: List<Pair<String, Int>>, val pending: Int,
)

@Composable
private fun ManageRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) =
    LwListRow(title, subtitle = subtitle, icon = icon, onClick = onClick)

/** Посты мойки: машина в боксе, занят по записи, свободен — с подписью под полосой. */
@Composable
private fun PostStrip(posts: Int, inBoxes: Set<Int>, booked: Set<Int>, legend: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..posts).forEach { post ->
                val inBox = post in inBoxes
                val reserved = !inBox && post in booked
                Box(Modifier.size(width = 34.dp, height = 28.dp).clip(RoundedCornerShape(9.dp))
                    .background(when { inBox -> cs.primary; reserved -> cs.primaryContainer; else -> cs.surface })
                    .border(1.5.dp, if (inBox || reserved) cs.primary else cs.outlineVariant, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
                    if (inBox) Icon(Icons.Rounded.DirectionsCar, null, Modifier.size(16.dp), tint = cs.onPrimary)
                    else Text(post.toString(), style = MaterialTheme.typography.labelSmall, color = if (reserved) cs.primary else cs.onSurfaceVariant)
                }
            }
        }
        // Легенда одна на весь блок «Сейчас» — под последней мойкой.
        if (legend) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PostLegend(cs.primary, cs.primary, stringResource(R.string.overview_post_in_box))
            PostLegend(cs.primaryContainer, cs.primary, stringResource(R.string.overview_post_booked))
            PostLegend(cs.surface, cs.outlineVariant, stringResource(R.string.overview_post_free))
        }
    }
}

@Composable
private fun PostLegend(fill: Color, stroke: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(fill).border(1.dp, stroke, RoundedCornerShape(3.dp)))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Визиты за 7 дней: столбики с подписью значения, сегодня — ярким цветом, пустая неделя — с подсказкой. */
@Composable
private fun WeekChart(counts: List<Int>, labels: List<String>) {
    val max = (counts.maxOrNull() ?: 0).coerceAtLeast(1)
    val description = stringResource(R.string.business_chart_accessibility, counts.sum(), counts.maxOrNull() ?: 0)
    val cs = MaterialTheme.colorScheme
    Column(Modifier.semantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(150.dp)) {
            // Направляющие: верх, середина и основание шкалы.
            Column(Modifier.fillMaxSize().padding(top = 18.dp), verticalArrangement = Arrangement.SpaceBetween) {
                repeat(3) { index ->
                    HorizontalDivider(color = if (index == 2) cs.outlineVariant else cs.outlineVariant.copy(alpha = .45f))
                }
            }
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                counts.forEachIndexed { index, count ->
                    val today = index == counts.lastIndex
                    val share by androidx.compose.animation.core.animateFloatAsState(if (count == 0) 0f else (count.toFloat() / max).coerceAtLeast(0.1f),
                        label = "bar")
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (count > 0) count.toString() else "", Modifier.height(18.dp), style = MaterialTheme.typography.labelMedium,
                            color = if (today) cs.primary else cs.onSurfaceVariant)
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                            if (count == 0) Box(Modifier.padding(bottom = 1.dp).size(6.dp).clip(CircleShape).background(cs.outlineVariant))
                            else Box(Modifier.fillMaxWidth(.62f).fillMaxHeight(share)
                                .clip(RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp, bottomStart = 3.dp, bottomEnd = 3.dp))
                                .background(androidx.compose.ui.graphics.Brush.verticalGradient(
                                    if (today) listOf(cs.primary, cs.primary.copy(alpha = .78f)) else listOf(cs.primary.copy(alpha = .42f), cs.primary.copy(alpha = .24f)))))
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEachIndexed { index, label ->
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = if (index == labels.lastIndex) cs.primary else cs.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
        if (counts.sum() == 0) Text(stringResource(R.string.overview_chart_empty), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
    }
}

// ---------------------------- Мойки ----------------------------

@Composable
private fun OwnerWashes(
    snapshot: AppSnapshot,
    ownerId: String,
    washes: List<Wash>,
    loading: Boolean,
    error: String?,
    onAddWash: () -> Unit,
    onSection: (OwnerSection) -> Unit,
    onAddService: (String, String, String, Int, Int, Boolean, () -> Unit) -> Unit,
    onActivateNetwork: (String, () -> Unit) -> Unit,
    onCreateInvoice: (NetworkPeriod, (NetworkInvoice) -> Unit) -> Unit,
    onMessage: (String) -> Unit,
    onUpdateWashProfile: (String, String, String, String?, String?, () -> Unit) -> Unit,
    onRemoveWashCover: (String) -> Unit,
    onUpdateServiceInfo: (String, String, String, Int, Int, Boolean, Boolean, () -> Unit) -> Unit,
) {
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var addingServiceTo by rememberSaveable { mutableStateOf<String?>(null) }
    var networkSheet by rememberSaveable { mutableStateOf(false) }
    var editingProfileId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCoverRemoval by rememberSaveable { mutableStateOf<String?>(null) }
    var invoice by remember { mutableStateOf<NetworkInvoice?>(null) }
    var invoicePeriod by rememberSaveable { mutableStateOf(NetworkPeriod.MONTH) }
    val context = LocalContext.current
    // Удаление обложки — отдельное действие; запускаем его после того, как сохранение профиля завершилось.
    LaunchedEffect(loading, pendingCoverRemoval) {
        val id = pendingCoverRemoval
        if (!loading && id != null) { pendingCoverRemoval = null; onRemoveWashCover(id) }
    }
    val applications = snapshot.washApplications.filter { it.existingOwnerId == ownerId }.sortedByDescending { it.createdAt }
    val network = snapshot.networks.find { it.ownerId == ownerId && it.isActiveAt(System.currentTimeMillis()) }
    val publishedCount = washes.count { it.published }
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.business_washes), subtitle = stringResource(R.string.business_washes_description),
            actions = { LwIconButton(Icons.Rounded.Add, stringResource(R.string.business_add_wash), onAddWash, container = MaterialTheme.colorScheme.primary, tint = MaterialTheme.colorScheme.onPrimary) })
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (washes.isEmpty()) item { LwEmptyState(Icons.Rounded.LocalCarWash, stringResource(R.string.business_no_washes), action = stringResource(R.string.business_add_wash), onAction = onAddWash) }
            items(washes, key = { it.id }) { wash ->
                val services = snapshot.services.filter { it.washId == wash.id }
                LwCard(spacing = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OwnerWashLogo(wash)
                        Column(Modifier.weight(1f)) {
                            Text(wash.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(wash.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PublicationBadge(wash.published)
                        LwStatus(stringResource(R.string.ui_posts_short, wash.posts), Tone.NEUTRAL, icon = Icons.Rounded.LocalCarWash)
                        LwStatus(wash.hours, Tone.NEUTRAL, icon = Icons.Rounded.Schedule)
                    }
                    LwButton(stringResource(R.string.business_edit_profile), { editingProfileId = wash.id }, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY,
                        icon = Icons.Rounded.Edit, height = 46.dp, enabled = !loading)
                    Text(stringResource(R.string.wash_services), style = MaterialTheme.typography.titleSmall)
                    Column(Modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
                        services.forEachIndexed { index, service ->
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().clickableRow(!loading) { editingId = service.id }.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(service.name, style = MaterialTheme.typography.titleSmall,
                                            color = if (service.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (service.extra) LwStatus(stringResource(R.string.business_service_extra_badge), Tone.NEUTRAL)
                                    }
                                    Text(if (service.enabled) durationText(service.durationMinutes) else stringResource(R.string.ui_service_hidden),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(money(service.price), style = MaterialTheme.typography.titleSmall)
                                Icon(Icons.Rounded.Edit, stringResource(R.string.business_edit_price), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        TextButton({ addingServiceTo = wash.id }, Modifier.fillMaxWidth().padding(4.dp), enabled = !loading) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.business_add_service))
                        }
                    }
                }
            }
            item {
                LwCard(spacing = 10.dp, color = if (network != null) MaterialTheme.extendedColors.successContainer else MaterialTheme.colorScheme.surface) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LwIconTile(Icons.Rounded.Hub, tone = if (network != null) Tone.SUCCESS else Tone.BRAND)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.business_network_title), style = MaterialTheme.typography.titleMedium)
                            Text(if (network != null) stringResource(R.string.business_network_active, network.name, network.washCount) else stringResource(R.string.business_network_calculator),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (network != null) {
                        val total = networkInvoicePrice(publishedCount, invoicePeriod)
                        LwSegmented(listOf(NetworkPeriod.MONTH to stringResource(R.string.business_network_invoice_month, money(networkMonthlyPrice(publishedCount))),
                            NetworkPeriod.YEAR to stringResource(R.string.business_network_invoice_year, money(networkMonthlyPrice(publishedCount) * 10))), invoicePeriod, { invoicePeriod = it })
                        Text(if (publishedCount == 1) stringResource(R.string.business_network_calc_single) else stringResource(R.string.business_network_calc_value, publishedCount, publishedCount - 1, money(total)), style = MaterialTheme.typography.bodyMedium)
                        LwButton(stringResource(R.string.business_network_invoice_create), { onCreateInvoice(invoicePeriod) { invoice = it } }, Modifier.fillMaxWidth(), enabled = !loading, height = 48.dp)
                    } else if (publishedCount >= 1) {
                        val total = networkMonthlyPrice(publishedCount)
                        Text(if (publishedCount == 1) stringResource(R.string.business_network_calc_single) else stringResource(R.string.business_network_calc_value, publishedCount, publishedCount - 1, money(total)), style = MaterialTheme.typography.bodyMedium)
                        LwButton(stringResource(R.string.business_network_trial_activate), { networkSheet = true }, Modifier.fillMaxWidth(), enabled = !loading, height = 48.dp)
                    }
                }
            }
            item { NavigationRow(Icons.Rounded.Groups, stringResource(R.string.business_team), stringResource(R.string.business_team_description)) { onSection(OwnerSection.TEAM) } }
            if (applications.isNotEmpty()) {
                item { LwSectionTitle(stringResource(R.string.business_my_applications)) }
                items(applications, key = { it.id }) { application ->
                    LwCard(spacing = 8.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(application.washName, style = MaterialTheme.typography.titleMedium)
                                Text(application.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            ApplicationStatusBadge(application.status)
                        }
                        if (application.rejectionReason.isNotBlank()) LwNote(stringResource(R.string.business_rejection_reason_value, application.rejectionReason), tone = Tone.ERROR)
                    }
                }
            }
        }
    }
    washes.find { it.id == editingProfileId }?.let { wash ->
        EditWashProfileSheet(wash, loading, error, onDismiss = { editingProfileId = null },
            onSave = { description, hours, coverPath, coverRemoved, logoPath ->
                onUpdateWashProfile(wash.id, description, hours, coverPath, logoPath) {
                    if (coverRemoved) pendingCoverRemoval = wash.id
                    editingProfileId = null
                }
            })
    }
    snapshot.services.find { it.id == editingId }?.let { service ->
        ServiceSheet(service, loading, error, onDismiss = { editingId = null },
            onSave = { name, description, price, duration, extra, enabled -> onUpdateServiceInfo(service.id, name, description, price, duration, extra, enabled) { editingId = null } })
    }
    addingServiceTo?.let { washId ->
        ServiceSheet(null, loading, error, onDismiss = { addingServiceTo = null },
            onSave = { name, description, price, duration, extra, _ -> onAddService(washId, name, description, price, duration, extra) { addingServiceTo = null } })
    }
    if (networkSheet) {
        var name by rememberSaveable { mutableStateOf("") }
        LwSheet({ networkSheet = false }, locked = loading) {
            LwSheetTitle(stringResource(R.string.business_network_confirm), stringResource(R.string.business_network_payment_note), Icons.Rounded.Hub)
            LwTextField(name, { name = it.take(60) }, stringResource(R.string.business_network_name), enabled = !loading)
            LwErrorText(error)
            LwButton(stringResource(R.string.business_network_confirm), { onActivateNetwork(name.trim()) { networkSheet = false } }, Modifier.fillMaxWidth(),
                enabled = name.trim().length >= 2, loading = loading)
        }
    }
    invoice?.let { current ->
        LwSheet({ invoice = null }) {
            LwSheetTitle(stringResource(R.string.business_network_invoice_title), stringResource(R.string.business_network_invoice_body, current.id, money(current.amount)), Icons.Rounded.Receipt)
            Text(stringResource(R.string.business_network_invoice_email_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LwButton(stringResource(R.string.business_network_invoice_email), {
                val subject = android.net.Uri.encode("Заявка на счёт ${current.id} · LanWash")
                val body = android.net.Uri.encode("Здравствуйте! Прошу реквизиты для оплаты тарифа «Сеть».\n\nСеть: ${network?.name.orEmpty()}\nЗаявка: ${current.id}\nСумма: ${current.amount} ₽\nМоек: ${current.washCount}")
                runCatching {
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:support@lanwash.ru?subject=$subject&body=$body")))
                }.onFailure { onMessage(context.getString(R.string.business_network_invoice_email_error)) }
            }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Mail)
        }
    }
}

private fun Modifier.clickableRow(enabled: Boolean, onClick: () -> Unit): Modifier = this.clickable(enabled = enabled, onClick = onClick)

@Composable
private fun OwnerWashLogo(wash: Wash) {
    val logo = rememberWashLogo(wash.logoPath)
    Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        if (logo != null) Image(logo.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(wash.name.take(1).uppercase(), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun ServiceSheet(service: Service?, loading: Boolean, error: String?, onDismiss: () -> Unit, onSave: (String, String, Int, Int, Boolean, Boolean) -> Unit) {
    var name by rememberSaveable(service?.id) { mutableStateOf(service?.name.orEmpty()) }
    var description by rememberSaveable(service?.id) { mutableStateOf(service?.description.orEmpty()) }
    var price by rememberSaveable(service?.id) { mutableStateOf(service?.price?.toString().orEmpty()) }
    var duration by rememberSaveable(service?.id) { mutableStateOf(service?.durationMinutes?.toString() ?: "40") }
    var extra by rememberSaveable(service?.id) { mutableStateOf(service?.extra ?: false) }
    var enabled by rememberSaveable(service?.id) { mutableStateOf(service?.enabled ?: true) }
    val missing = buildList {
        if (name.trim().length !in 2..60) add(stringResource(R.string.ui_missing_service_name))
        if (price.toIntOrNull()?.let { it in 1..100_000 } != true) add(stringResource(R.string.ui_missing_price))
        if (duration.toIntOrNull()?.let { it in 5..480 } != true) add(stringResource(R.string.ui_missing_duration))
    }
    LwSheet(onDismiss, locked = loading) {
        LwSheetTitle(service?.name ?: stringResource(R.string.business_add_service), icon = Icons.Rounded.WaterDrop)
        LwSegmented(listOf(false to stringResource(R.string.ui_service_main), true to stringResource(R.string.ui_service_extra)), extra, { extra = it })
        LwTextField(name, { name = it.take(60) }, stringResource(R.string.business_apply_service_name), enabled = !loading)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { NumberField(price, { price = it }, stringResource(R.string.ui_price), enabled = !loading, suffix = "₽", supporting = stringResource(R.string.ui_price_range)) }
            Box(Modifier.weight(1f)) { NumberField(duration, { duration = it.take(3) }, stringResource(R.string.ui_duration), enabled = !loading, suffix = "мин", supporting = stringResource(R.string.ui_duration_range)) }
        }
        LwTextField(description, { description = it.take(200) }, stringResource(R.string.business_apply_service_description), singleLine = false, minLines = 2, enabled = !loading,
            supporting = "${description.length}/200")
        if (service != null) LwCard(color = MaterialTheme.colorScheme.surfaceContainer, contentPadding = PaddingValues(0.dp)) {
            LwSwitchRow(stringResource(R.string.business_service_available), enabled, { enabled = it }, subtitle = stringResource(R.string.ui_service_visible_hint), enabled = !loading)
        }
        LwNote(stringResource(R.string.ui_price_change_note), tone = Tone.NEUTRAL, icon = Icons.Rounded.Info)
        LwErrorText(error)
        LwButton(stringResource(R.string.business_save), { onSave(name.trim(), description.trim(), price.toInt(), duration.toInt(), extra, enabled) }, Modifier.fillMaxWidth(),
            enabled = missing.isEmpty(), loading = loading)
        LwMissingHint(missing)
    }
}

@Composable
private fun EditWashProfileSheet(wash: Wash, loading: Boolean, error: String?, onDismiss: () -> Unit, onSave: (String, String, String?, Boolean, String?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var description by rememberSaveable(wash.id) { mutableStateOf(wash.description) }
    var logoPath by rememberSaveable(wash.id) { mutableStateOf(wash.logoPath) }
    var coverPath by rememberSaveable(wash.id) { mutableStateOf(wash.coverPath) }
    var coverRemoved by rememberSaveable(wash.id) { mutableStateOf(false) }
    var cropSource by remember { mutableStateOf<android.net.Uri?>(null) }
    var roundClock by rememberSaveable(wash.id) { mutableStateOf(wash.hours == "Круглосуточно") }
    val hoursParts = wash.hours.split("–")
    var hoursFrom by rememberSaveable(wash.id) { mutableStateOf(hoursParts.getOrNull(0).orEmpty().ifBlank { "08:00" }) }
    var hoursTo by rememberSaveable(wash.id) { mutableStateOf(hoursParts.getOrNull(1).orEmpty().ifBlank { "22:00" }) }
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) cropSource = uri }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch { runCatching { coverPath = copyImageToAppStorage(context, "wash_covers", uri); coverRemoved = false } }
    }
    val logoChanged = logoPath != wash.logoPath
    val coverChanged = coverPath != wash.coverPath && !coverRemoved
    val coverWasRemoved = coverRemoved && wash.coverPath != null
    val hours = if (roundClock) "Круглосуточно" else "${hoursFrom.trim()}–${hoursTo.trim()}"
    val hoursValid = isValidWashHours(hours)
    val changed = description.trim() != wash.description || hours != wash.hours || logoChanged || coverChanged || coverWasRemoved
    LwSheet(onDismiss, locked = loading) {
        LwSheetTitle(stringResource(R.string.business_edit_profile), wash.name, Icons.Rounded.Storefront)
        Text(stringResource(R.string.business_apply_cover), style = MaterialTheme.typography.titleSmall)
        val cover = rememberWashLogo(coverPath)
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            if (cover != null && !coverRemoved) Image(cover.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Icon(Icons.Rounded.Image, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LwButton(stringResource(if (coverPath == null || coverRemoved) R.string.business_apply_cover_add else R.string.business_apply_cover_change), { coverPicker.launch("image/*") },
                Modifier.weight(1f), LwButtonStyle.SECONDARY, height = 46.dp, enabled = !loading, icon = Icons.Rounded.AddPhotoAlternate)
            if (coverPath != null && !coverRemoved) LwButton(stringResource(R.string.business_apply_photo_remove), { coverRemoved = true }, style = LwButtonStyle.DANGER,
                height = 46.dp, enabled = !loading)
        }
        Text(stringResource(R.string.business_apply_logo), style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val logo = rememberWashLogo(logoPath)
            Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                if (logo != null) Image(logo.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(Icons.Rounded.WaterDrop, null, tint = MaterialTheme.colorScheme.primary)
            }
            LwButton(stringResource(if (logoPath == null) R.string.business_apply_logo_add else R.string.business_apply_logo_change), { logoPicker.launch("image/*") },
                style = LwButtonStyle.SECONDARY, height = 46.dp, enabled = !loading)
        }
        Text(stringResource(R.string.business_hours_title), style = MaterialTheme.typography.titleSmall)
        LwCard(color = MaterialTheme.colorScheme.surfaceContainer, contentPadding = PaddingValues(0.dp)) {
            LwSwitchRow(stringResource(R.string.business_hours_round_clock), roundClock, { roundClock = it }, enabled = !loading)
        }
        if (!roundClock) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LwTextField(hoursFrom, { hoursFrom = it.filter { ch -> ch.isDigit() || ch == ':' }.take(5) }, stringResource(R.string.business_hours_from), Modifier.weight(1f),
                    enabled = !loading, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                LwTextField(hoursTo, { hoursTo = it.filter { ch -> ch.isDigit() || ch == ':' }.take(5) }, stringResource(R.string.business_hours_to), Modifier.weight(1f),
                    enabled = !loading, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            if (!hoursValid) LwNote(stringResource(R.string.business_hours_invalid), tone = Tone.ERROR)
        }
        LwTextField(description, { description = it.take(500) }, stringResource(R.string.business_apply_description), singleLine = false, minLines = 3, enabled = !loading,
            supporting = "${description.length}/500")
        LwErrorText(error)
        LwButton(stringResource(R.string.business_save), { onSave(description.trim(), hours, if (coverChanged) coverPath else null, coverWasRemoved, if (logoChanged) logoPath else null) },
            Modifier.fillMaxWidth(), enabled = changed && hoursValid, loading = loading)
    }
    cropSource?.let { uri -> LogoCropDialog(uri, onDismiss = { cropSource = null }, onDone = { path -> logoPath = path; cropSource = null }) }
}

// ---------------------------- Лояльность ----------------------------

@Composable
private fun OwnerLoyalty(rules: LoyaltyRules, plans: List<SubscriptionPlan>, loading: Boolean, error: String?, onBack: () -> Unit,
    onSavePlan: (String?, String, Int, Int, Int, Int, Boolean, () -> Unit) -> Unit, onUpdate: (Int, Int, Int) -> Unit) {
    var cashback by rememberSaveable(rules) { mutableIntStateOf(rules.cashbackPercent) }
    var spend by rememberSaveable(rules) { mutableIntStateOf(rules.maxSpendPercent) }
    var expiry by rememberSaveable(rules) { mutableIntStateOf(rules.validityDays) }
    // null — лист закрыт, "" — новый абонемент, иначе id изменяемого.
    var planSheet by rememberSaveable { mutableStateOf<String?>(null) }
    val changed = cashback != rules.cashbackPercent || spend != rules.maxSpendPercent || expiry != rules.validityDays
    val expiryDate = LocalDate.now(WashTime.zone).plusDays(expiry.toLong()).format(DateTimeFormatter.ofPattern("d MMMM yyyy", russian))
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.business_loyalty), subtitle = stringResource(R.string.business_loyalty_intro), onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(ScreenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LwHeroCard {
                Text(stringResource(R.string.ui_loyalty_example_title), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = .86f))
                Text(stringResource(R.string.ui_loyalty_example_gets, bonuses(1000 * cashback / 100)), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.ui_loyalty_example_body, money(1000 * spend / 100), expiryDate), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .9f))
            }
            RuleSlider(stringResource(R.string.business_cashback_percent), "$cashback%", stringResource(R.string.business_cashback_hint), cashback, 0..50, !loading) { cashback = it }
            RuleSlider(stringResource(R.string.business_spend_percent), "$spend%", stringResource(R.string.business_spend_hint), spend, 0..100, !loading) { spend = it }
            RuleSlider(stringResource(R.string.business_bonus_days), "$expiry ${plural(expiry, "день", "дня", "дней")}", stringResource(R.string.business_expiry_hint), expiry, 1..365, !loading) { expiry = it }
            PlansSection(plans, loading) { planSheet = it?.id ?: "" }
            LwNote(stringResource(R.string.business_loyalty_rule_note), tone = Tone.NEUTRAL, icon = Icons.Rounded.Info)
        }
        LwBottomBar {
            LwButton(stringResource(R.string.business_save_rules), { onUpdate(cashback, spend, expiry) }, Modifier.fillMaxWidth(),
                enabled = changed, loading = loading)
        }
    }
    planSheet?.let { id ->
        val plan = plans.find { it.id == id }
        key(id) {
            PlanSheet(plan, loading, error, onDismiss = { planSheet = null }) { title, visits, price, days, cap, active ->
                onSavePlan(plan?.id, title, visits, price, days, cap, active) { planSheet = null }
            }
        }
    }
}

@Composable
private fun RuleSlider(title: String, value: String, hint: String, current: Int, range: IntRange, enabled: Boolean, onChange: (Int) -> Unit) {
    LwCard(spacing = 6.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        }
        Slider(current.toFloat(), { onChange(it.toInt()) }, valueRange = range.first.toFloat()..range.last.toFloat(), enabled = enabled)
        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------- Команда ----------------------------

@Composable
private fun OwnerTeam(snapshot: AppSnapshot, ownerId: String, washes: List<Wash>, loading: Boolean, error: String?, onBack: () -> Unit,
    onAdd: (String, String, String, String, (Employee) -> Unit) -> Unit, onActive: (String, Boolean) -> Unit) {
    var add by rememberSaveable { mutableStateOf(false) }
    var created by rememberSaveable { mutableStateOf<String?>(null) }
    val employees = snapshot.employees.filter { it.ownerId == ownerId }
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.business_team), subtitle = stringResource(R.string.business_employee_access_note), onBack = onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (employees.isEmpty()) item { LwEmptyState(Icons.Rounded.Groups, stringResource(R.string.business_no_employees)) }
            items(employees, key = { it.id }) { employee ->
                LwCard(spacing = 0.dp, contentPadding = PaddingValues(vertical = 4.dp)) {
                    LwListRow(employee.name,
                        subtitle = listOfNotNull(stringResource(R.string.business_employee_details, employee.position, washes.find { it.id == employee.washId }?.name.orEmpty()),
                            employee.phone.takeIf { it.isNotBlank() }).joinToString("\n"),
                        leading = { LwAvatar(employee.name, size = 44.dp) })
                    if (employee.temporaryPassword.isNotBlank()) Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        CredentialCard(stringResource(R.string.employee_login), employee.phone, employee.temporaryPassword)
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    LwSwitchRow(stringResource(if (employee.active) R.string.business_access_active else R.string.business_access_disabled), employee.active,
                        { onActive(employee.id, it) }, enabled = !loading)
                }
            }
        }
        LwBottomBar {
            LwButton(stringResource(R.string.business_add_employee), { add = true }, Modifier.fillMaxWidth(), enabled = washes.isNotEmpty() && !loading, icon = Icons.Rounded.PersonAdd)
        }
    }
    if (add) EmployeeSheet(washes, loading, error, onDismiss = { add = false }) { washId, name, position, phone ->
        onAdd(washId, name, position, phone) { employee -> add = false; created = employee.id }
    }
    employees.find { it.id == created }?.let { employee ->
        LwSheet({ created = null }) {
            LwSheetTitle(stringResource(R.string.employee_created_title), stringResource(R.string.employee_created_body), Icons.Rounded.Key, Tone.SUCCESS)
            if (employee.temporaryPassword.isNotBlank()) CredentialCard(stringResource(R.string.employee_login), employee.phone, employee.temporaryPassword)
            else LwNote(stringResource(R.string.employee_password_hidden), tone = Tone.NEUTRAL)
            LwButton(stringResource(R.string.ui_done), { created = null }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun EmployeeSheet(washes: List<Wash>, loading: Boolean, error: String?, onDismiss: () -> Unit, onAdd: (String, String, String, String) -> Unit) {
    var washId by rememberSaveable { mutableStateOf(washes.firstOrNull()?.id.orEmpty()) }
    var name by rememberSaveable { mutableStateOf("") }
    var position by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    val missing = buildList {
        if (washId.isBlank()) add(stringResource(R.string.ui_missing_wash))
        if (name.trim().length < 2) add(stringResource(R.string.ui_missing_name))
        if (position.trim().isEmpty()) add(stringResource(R.string.ui_missing_position))
        if (phone.length != 10) add(stringResource(R.string.ui_missing_phone))
    }
    LwSheet(onDismiss, locked = loading) {
        LwSheetTitle(stringResource(R.string.business_add_employee), stringResource(R.string.business_employee_access_note), Icons.Rounded.PersonAdd)
        Text(stringResource(R.string.business_employee_wash), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            washes.forEach { wash -> LwChip(wash.name, wash.id == washId, { washId = wash.id }, enabled = !loading) }
        }
        LwTextField(name, { name = it.take(60) }, stringResource(R.string.business_employee_name), enabled = !loading, leadingIcon = Icons.Rounded.Badge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(stringResource(R.string.ui_position_cashier), stringResource(R.string.ui_position_operator), stringResource(R.string.ui_position_manager)).forEach { option ->
                LwChip(option, position == option, { position = option }, enabled = !loading)
            }
        }
        LwTextField(position, { position = it.take(40) }, stringResource(R.string.business_employee_position), enabled = !loading)
        PhoneField(phone, { phone = it }, enabled = !loading)
        LwNote(stringResource(R.string.employee_password_generated), tone = Tone.NEUTRAL, icon = Icons.Rounded.Key)
        LwErrorText(error)
        LwButton(stringResource(R.string.business_create_account), { onAdd(washId, name.trim(), position.trim(), "+7$phone") }, Modifier.fillMaxWidth(),
            enabled = missing.isEmpty(), loading = loading)
        LwMissingHint(missing)
    }
}

// ---------------------------- Клиенты ----------------------------

@Composable
private fun OwnerClients(snapshot: AppSnapshot, ownerId: String, washes: List<Wash>, onSection: (OwnerSection) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val now = rememberAppNow()
    val minute = now / 60_000
    val rules = snapshot.rulesFor(ownerId)
    val rows = remember(snapshot, ownerId, minute) {
        val washIds = washes.map { it.id }.toSet()
        val visits = snapshot.completedVisits().filter { it.ownerId == ownerId }.groupBy { it.userId }
        snapshot.users.filter { user ->
            user.role == Role.CLIENT && (snapshot.appointments.any { it.userId == user.id && it.washId in washIds } || snapshot.operations.any { it.userId == user.id && it.ownerId == ownerId })
        }.map { client ->
            val own = visits[client.id].orEmpty()
            ClientRow(client, own.size, own.sumOf { it.moneyPaid }, snapshot.walletBalance(client.id, ownerId, now), own.maxOfOrNull { it.completedAt })
        }.sortedByDescending { it.paid }
    }
    val visible = rows.filter { query.isBlank() || it.user.name.contains(query, true) || it.user.phone.contains(query.filter(Char::isDigit).ifBlank { query }) }
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.business_clients), subtitle = stringResource(R.string.business_clients_count, rows.size))
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                LwCard(onClick = { onSection(OwnerSection.LOYALTY) }, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.business_loyalty), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.ui_change), style = MaterialTheme.typography.labelMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Metric("${rules.cashbackPercent}%", stringResource(R.string.ui_rule_cashback), Modifier.weight(1f))
                        Metric("${rules.maxSpendPercent}%", stringResource(R.string.ui_rule_spend), Modifier.weight(1f))
                        Metric("${rules.validityDays}", stringResource(R.string.ui_rule_days), Modifier.weight(1f))
                    }
                }
            }
            item { LwTextField(query, { query = it }, stringResource(R.string.business_client_search), leadingIcon = Icons.Rounded.Search) }
            if (visible.isEmpty()) item { LwEmptyState(Icons.Rounded.Groups, stringResource(R.string.business_no_clients)) }
            items(visible, key = { it.user.id }) { row ->
                LwCard(spacing = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LwAvatar(row.user.name, size = 44.dp)
                        Column(Modifier.weight(1f)) {
                            Text(row.user.name, style = MaterialTheme.typography.titleMedium)
                            Text(row.last?.let { stringResource(R.string.business_last_visit, dateText(it)) } ?: stringResource(R.string.business_no_completed_visits),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Metric(row.visits.toString(), stringResource(R.string.business_visits), Modifier.weight(1f))
                        Metric(money(row.paid), stringResource(R.string.business_client_paid), Modifier.weight(1f))
                        Metric(number(row.bonus), stringResource(R.string.business_client_bonus), Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private data class ClientRow(val user: User, val visits: Int, val paid: Int, val bonus: Int, val last: Long?)

// ---------------------------- Журнал ----------------------------

@Composable
private fun OwnerJournal(snapshot: AppSnapshot, ownerId: String, onBack: () -> Unit, onExport: () -> Unit,
    loadOlder: (suspend (Long) -> HistoryPage<WalletOperation>)?) {
    var filter by rememberSaveable { mutableStateOf<OperationType?>(null) }
    val older = remember(ownerId) { loadOlder?.let { OlderHistory(it) } }
    val scope = rememberCoroutineScope()
    val own = snapshot.operations.filter { it.ownerId == ownerId }
    val operations = (own + older?.items.orEmpty().filter { it.ownerId == ownerId }).distinctBy { it.id }
        .filter { filter == null || it.type == filter }.sortedByDescending { it.createdAt }
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.business_journal), subtitle = stringResource(R.string.business_journal_description), onBack = onBack,
            actions = { LwIconButton(Icons.Rounded.FileDownload, stringResource(R.string.business_export_csv), onExport, tint = MaterialTheme.colorScheme.primary) })
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LwChip(stringResource(R.string.business_all_operations), filter == null, { filter = null })
                    journalFilterTypes.forEach { type -> LwChip(operationTypeText(type), filter == type, { filter = type }) }
                }
            }
            if (operations.isEmpty()) item { LwEmptyState(Icons.AutoMirrored.Rounded.ListAlt, stringResource(R.string.business_no_operations)) }
            operations.groupBy { relativeDay(it.createdAt) }.forEach { (day, items) ->
                item(key = "day-$day") { Text(day, Modifier.padding(top = 8.dp, start = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                item(key = "ops-$day-${items.first().id}") {
                    LwGroup {
                        items.forEachIndexed { index, operation ->
                            if (index > 0) LwDivider()
                            val actor = snapshot.users.find { it.id == operation.actorUserId }?.name?.takeIf { it.isNotBlank() }
                            val client = snapshot.users.find { it.id == operation.userId }?.name.orEmpty()
                            val (icon, tone) = when (operation.type) {
                                OperationType.PAYMENT -> Icons.Rounded.Payments to Tone.BRAND
                                OperationType.CASHBACK -> Icons.Rounded.AutoAwesome to Tone.SUCCESS
                                OperationType.SPEND -> Icons.Rounded.Redeem to Tone.WARNING
                                OperationType.EXPIRED -> Icons.Rounded.HourglassBottom to Tone.NEUTRAL
                                OperationType.TOP_UP -> Icons.Rounded.AddCard to Tone.NEUTRAL
                            }
                            LwListRow(
                                operationTypeText(operation.type) + " · " + client,
                                subtitle = listOfNotNull(clockTime(operation.createdAt), operation.description.takeIf { it.isNotBlank() },
                                    actor?.let { stringResource(R.string.business_audit_actor, it) }, operation.paymentChannel.title.takeIf { operation.type == OperationType.PAYMENT })
                                    .joinToString(" · "),
                                icon = icon, tone = tone,
                                trailing = {
                                    Text(when (operation.type) {
                                        OperationType.CASHBACK -> "+" + number(operation.amount)
                                        OperationType.SPEND, OperationType.EXPIRED -> "−" + number(operation.amount)
                                        else -> money(operation.amount)
                                    }, style = MaterialTheme.typography.titleSmall,
                                        color = if (operation.type == OperationType.CASHBACK) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.onSurface)
                                })
                        }
                    }
                }
            }
            if (older != null && !older.exhausted) item(key = "older") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LwErrorText(older.error)
                    LwButton(stringResource(R.string.ui_show_earlier), {
                        scope.launch { older.loadMore((own + older.items).minOfOrNull { it.createdAt } ?: System.currentTimeMillis()) }
                    }, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY, loading = older.loading, icon = Icons.Rounded.History, height = 46.dp)
                }
            }
        }
    }
}

@Composable
fun OwnerAddWashScreen(
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onSubmit: (String, String, String, String, Int, List<WashApplicationService>, String?, List<String>, String, String?, () -> Unit) -> Unit,
) {
    WashApplicationForm(showContactFields = false, loading = loading, error = error, onBack = onBack,
        title = stringResource(R.string.business_owner_add_wash_title),
        onSubmit = { name, phone, washName, address, posts, services, logo, photos, description, cover ->
            onSubmit(name, phone, washName, address, posts, services, logo, photos, description, cover, onBack)
        })
}
