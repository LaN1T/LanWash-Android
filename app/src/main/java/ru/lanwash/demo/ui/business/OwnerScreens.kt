@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.lanwash.demo.ui.business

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
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.auth.PhoneField
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.theme.extendedColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class OwnerSection { OVERVIEW, WASHES, LOYALTY, TEAM, CLIENTS, JOURNAL }

private val journalFilterTypes = listOf(OperationType.PAYMENT, OperationType.CASHBACK, OperationType.SPEND, OperationType.EXPIRED)

@Composable
fun OwnerScreen(
    snapshot: AppSnapshot,
    section: OwnerSection = OwnerSection.OVERVIEW,
    onSection: (OwnerSection) -> Unit,
    onLoyaltyUpdate: (Int, Int, Int, Int, () -> Unit) -> Unit,
    onAddEmployee: (String, String, String, String, String, () -> Unit) -> Unit,
    onEmployeeActive: (String, Boolean) -> Unit,
    onExport: () -> Unit,
    onBack: () -> Unit = {},
    onAddWash: () -> Unit = {},
    onAddService: (String, String, String, Int, Int, Boolean, () -> Unit) -> Unit = { _, _, _, _, _, _, _ -> },
    onActivateNetwork: (String, () -> Unit) -> Unit = { _, _ -> },
    onUpdateWashProfile: (String, String, String, String?, String?, () -> Unit) -> Unit = { _, _, _, _, _, _ -> },
    onRemoveWashCover: (String) -> Unit = {},
    onUpdateServiceInfo: (String, String, String, Int, Int, Boolean, Boolean, () -> Unit) -> Unit = { _, _, _, _, _, _, _, _ -> },
    loading: Boolean = false,
    error: String? = null,
) {
    val ownerId = snapshot.currentUser?.ownerId ?: snapshot.currentUser?.id.orEmpty()
    val washes = snapshot.washes.filter { it.ownerId == ownerId }
    when (section) {
        OwnerSection.OVERVIEW -> OwnerOverview(snapshot, ownerId, washes, onSection)
        OwnerSection.WASHES -> OwnerWashes(snapshot, ownerId, washes, loading, error, onAddWash, onSection,
            onAddService, onActivateNetwork, onUpdateWashProfile, onRemoveWashCover, onUpdateServiceInfo)
        OwnerSection.LOYALTY -> OwnerLoyalty(snapshot.rulesFor(ownerId), loading, onBack) { cashback, spend, days, price -> onLoyaltyUpdate(cashback, spend, days, price) {} }
        OwnerSection.TEAM -> OwnerTeam(snapshot, ownerId, washes, loading, error, onBack, onAddEmployee, onEmployeeActive)
        OwnerSection.CLIENTS -> OwnerClients(snapshot, ownerId, washes, onSection)
        OwnerSection.JOURNAL -> OwnerJournal(snapshot, ownerId, onBack, onExport)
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
    val network = snapshot.networks.find { it.ownerId == ownerId && it.active }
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
                    val todayLeft = snapshot.appointments.count { it.washId == wash.id && it.isReservationActive(now) && localDate(it.startAt) == LocalDate.now(WashTime.zone) }
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(wash.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            PublicationBadge(wash.published)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            repeat(wash.posts) { post ->
                                val busy = post >= free
                                Box(Modifier.size(24.dp).clip(RoundedCornerShape(8.dp))
                                    .background(if (busy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                                    .border(1.5.dp, if (busy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)))
                            }
                        }
                        Text(stringResource(R.string.ui_wash_now, free, wash.posts, todayLeft), style = MaterialTheme.typography.bodySmall,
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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LwMetric(money(data.monthRevenue), stringResource(R.string.ui_revenue_30d), Modifier.weight(1f))
                LwMetric(data.clients.toString(), stringResource(R.string.business_clients), Modifier.weight(1f))
                LwMetric(data.pending.toString(), stringResource(R.string.business_expected_bookings), Modifier.weight(1f))
            }
        }
        item { LwSectionTitle(stringResource(R.string.business_management)) }
        item {
            LwGroup {
                ManageRow(stringResource(R.string.business_loyalty), stringResource(R.string.business_loyalty_description), Icons.Rounded.Loyalty) { onSection(OwnerSection.LOYALTY) }
                LwDivider()
                ManageRow(stringResource(R.string.business_team), stringResource(R.string.business_team_description), Icons.Rounded.Groups) { onSection(OwnerSection.TEAM) }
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

@Composable
private fun WeekChart(counts: List<Int>, labels: List<String>) {
    val max = (counts.maxOrNull() ?: 0).coerceAtLeast(1)
    val description = stringResource(R.string.business_chart_accessibility, counts.sum(), counts.maxOrNull() ?: 0)
    Column(Modifier.semantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(140.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            counts.forEachIndexed { index, count ->
                val last = index == counts.lastIndex
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (count > 0) count.toString() else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight(if (count == 0) 0.04f else (count.toFloat() / max).coerceAtLeast(0.08f))
                            .clip(RoundedCornerShape(10.dp)).background(if (last) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            labels.forEach { label ->
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, maxLines = 1)
            }
        }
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
    onUpdateWashProfile: (String, String, String, String?, String?, () -> Unit) -> Unit,
    onRemoveWashCover: (String) -> Unit,
    onUpdateServiceInfo: (String, String, String, Int, Int, Boolean, Boolean, () -> Unit) -> Unit,
) {
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var addingServiceTo by rememberSaveable { mutableStateOf<String?>(null) }
    var networkSheet by rememberSaveable { mutableStateOf(false) }
    var editingProfileId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCoverRemoval by rememberSaveable { mutableStateOf<String?>(null) }
    // Удаление обложки — отдельное действие; запускаем его после того, как сохранение профиля завершилось.
    LaunchedEffect(loading, pendingCoverRemoval) {
        val id = pendingCoverRemoval
        if (!loading && id != null) { pendingCoverRemoval = null; onRemoveWashCover(id) }
    }
    val applications = snapshot.washApplications.filter { it.existingOwnerId == ownerId }.sortedByDescending { it.createdAt }
    val network = snapshot.networks.find { it.ownerId == ownerId && it.active }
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
                    if (network == null && publishedCount >= 2) {
                        val total = 1999 + 999 * (publishedCount - 1)
                        Text(stringResource(R.string.business_network_calc_value, publishedCount, publishedCount - 1, money(total)), style = MaterialTheme.typography.bodyMedium)
                        LwButton(stringResource(R.string.business_network_activate, money(total)), { networkSheet = true }, Modifier.fillMaxWidth(), enabled = !loading, height = 48.dp)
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
            LwSheetTitle(stringResource(R.string.business_network_confirm), stringResource(R.string.business_network_demo_note), Icons.Rounded.Hub)
            LwTextField(name, { name = it.take(60) }, stringResource(R.string.business_network_name), enabled = !loading)
            LwErrorText(error)
            LwButton(stringResource(R.string.business_network_confirm), { onActivateNetwork(name.trim()) { networkSheet = false } }, Modifier.fillMaxWidth(),
                enabled = name.trim().length >= 2, loading = loading)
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
private fun OwnerLoyalty(rules: LoyaltyRules, loading: Boolean, onBack: () -> Unit, onUpdate: (Int, Int, Int, Int) -> Unit) {
    var cashback by rememberSaveable(rules) { mutableIntStateOf(rules.cashbackPercent) }
    var spend by rememberSaveable(rules) { mutableIntStateOf(rules.maxSpendPercent) }
    var expiry by rememberSaveable(rules) { mutableIntStateOf(rules.validityDays) }
    var price by rememberSaveable(rules) { mutableStateOf(rules.subscriptionPrice.toString()) }
    val priceValue = price.toIntOrNull()
    val priceValid = priceValue != null && (priceValue == 0 || priceValue in 100..100_000)
    val changed = cashback != rules.cashbackPercent || spend != rules.maxSpendPercent || expiry != rules.validityDays || priceValue != rules.subscriptionPrice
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
            LwCard(spacing = 10.dp) {
                Text(stringResource(R.string.business_subscription_price), style = MaterialTheme.typography.titleSmall)
                NumberField(price, { price = it }, stringResource(R.string.ui_price), stringResource(R.string.business_subscription_price_hint), !loading, "₽",
                    isError = !priceValid)
            }
            LwNote(stringResource(R.string.business_loyalty_rule_note), tone = Tone.NEUTRAL, icon = Icons.Rounded.Info)
        }
        LwBottomBar {
            LwButton(stringResource(R.string.business_save_rules), { onUpdate(cashback, spend, expiry, priceValue ?: 0) }, Modifier.fillMaxWidth(),
                enabled = changed && priceValid, loading = loading)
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
    onAdd: (String, String, String, String, String, () -> Unit) -> Unit, onActive: (String, Boolean) -> Unit) {
    var add by rememberSaveable { mutableStateOf(false) }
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
    if (add) EmployeeSheet(washes, loading, error, onDismiss = { add = false }) { washId, name, position, phone, password -> onAdd(washId, name, position, phone, password) { add = false } }
}

@Composable
private fun EmployeeSheet(washes: List<Wash>, loading: Boolean, error: String?, onDismiss: () -> Unit, onAdd: (String, String, String, String, String) -> Unit) {
    var washId by rememberSaveable { mutableStateOf(washes.firstOrNull()?.id.orEmpty()) }
    var name by rememberSaveable { mutableStateOf("") }
    var position by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val missing = buildList {
        if (washId.isBlank()) add(stringResource(R.string.ui_missing_wash))
        if (name.trim().length < 2) add(stringResource(R.string.ui_missing_name))
        if (position.trim().isEmpty()) add(stringResource(R.string.ui_missing_position))
        if (phone.length != 10) add(stringResource(R.string.ui_missing_phone))
        if (!isValidPassword(password)) add(stringResource(R.string.ui_missing_strong_password))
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
        LwTextField(password, { password = it }, stringResource(R.string.business_temporary_password), enabled = !loading, leadingIcon = Icons.Rounded.Lock,
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            supporting = stringResource(R.string.business_temporary_password_hint))
        LwErrorText(error)
        LwButton(stringResource(R.string.business_create_account), { onAdd(washId, name.trim(), position.trim(), "+7$phone", password) }, Modifier.fillMaxWidth(),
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
private fun OwnerJournal(snapshot: AppSnapshot, ownerId: String, onBack: () -> Unit, onExport: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf<OperationType?>(null) }
    val operations = snapshot.operations.filter { it.ownerId == ownerId && (filter == null || it.type == filter) }.sortedByDescending { it.createdAt }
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
