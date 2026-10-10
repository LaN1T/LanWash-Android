@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.lanwash.demo.ui.business

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.theme.extendedColors
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class OwnerSection { OVERVIEW, WASHES, LOYALTY, TEAM, CLIENTS, JOURNAL }

private val backSections = setOf(OwnerSection.LOYALTY, OwnerSection.TEAM, OwnerSection.JOURNAL)
private val journalFilterTypes = listOf(OperationType.PAYMENT, OperationType.CASHBACK, OperationType.SPEND, OperationType.EXPIRED)

@Composable
fun OwnerScreen(
    snapshot: AppSnapshot,
    section: OwnerSection = OwnerSection.OVERVIEW,
    onSection: (OwnerSection) -> Unit,
    onServiceUpdate: (String, Int, Boolean, () -> Unit) -> Unit,
    onLoyaltyUpdate: (Int, Int, Int, () -> Unit) -> Unit,
    onAddEmployee: (String, String, String, String, String, () -> Unit) -> Unit,
    onEmployeeActive: (String, Boolean) -> Unit,
    onExport: () -> Unit,
    onCreateWash: (String, String, Int, String, () -> Unit) -> Unit = { _, _, _, _, _ -> },
    onUpdateWashProfile: (String, String, String, String?, String?, () -> Unit) -> Unit = { _, _, _, _, _, _ -> },
    onRemoveWashCover: (String) -> Unit = {},
    onUpdateServiceInfo: (String, String, String, Int, () -> Unit) -> Unit = { _, _, _, _, _ -> },
    loading: Boolean = false,
    error: String? = null,
) {
    val ownerId = snapshot.currentUser?.ownerId ?: snapshot.currentUser?.id.orEmpty()
    val washes = snapshot.washes.filter { it.ownerId == ownerId }
    val title = stringResource(when (section) {
        OwnerSection.OVERVIEW -> R.string.business_owner_overview
        OwnerSection.WASHES -> R.string.business_washes
        OwnerSection.LOYALTY -> R.string.business_loyalty
        OwnerSection.TEAM -> R.string.business_team
        OwnerSection.CLIENTS -> R.string.business_clients
        OwnerSection.JOURNAL -> R.string.business_journal
    })
    Column(Modifier.fillMaxSize()) {
        LwTopBar(title,
            onBack = if (section in backSections) ({ onSection(OwnerSection.OVERVIEW) }) else null,
            subtitle = if (section == OwnerSection.OVERVIEW) stringResource(R.string.business_owner_network) else null)
        when (section) {
            OwnerSection.OVERVIEW -> OwnerOverview(snapshot, ownerId, washes, onSection)
            OwnerSection.WASHES -> OwnerWashes(snapshot, washes, loading, error, onServiceUpdate, onCreateWash,
                onUpdateWashProfile, onRemoveWashCover, onUpdateServiceInfo)
            OwnerSection.LOYALTY -> OwnerLoyalty(snapshot.rulesFor(ownerId), loading) { cashback, spend, days -> onLoyaltyUpdate(cashback, spend, days) {} }
            OwnerSection.TEAM -> OwnerTeam(snapshot, ownerId, washes, loading, error, onAddEmployee, onEmployeeActive)
            OwnerSection.CLIENTS -> OwnerClients(snapshot, ownerId, washes)
            OwnerSection.JOURNAL -> OwnerJournal(snapshot, ownerId, onExport)
        }
    }
}

@Composable
private fun OwnerOverview(snapshot: AppSnapshot, ownerId: String, washes: List<Wash>, onSection: (OwnerSection) -> Unit) {
    val now = rememberAppNow()
    val weekCutoff = now - 7 * BonusEngine.DAY_MILLIS
    val cutoff = now - 30 * BonusEngine.DAY_MILLIS
    val washIds = washes.map { it.id }.toSet()
    val completed = snapshot.completedVisits().filter { it.ownerId == ownerId && it.completedAt in cutoff..now }
    val weekVisits = completed.filter { it.completedAt >= weekCutoff }
    val weekRevenue = snapshot.operations.filter { it.ownerId == ownerId && it.type == OperationType.PAYMENT && it.createdAt >= weekCutoff }.sumOf { it.amount }
    val clientIds = completed.map { it.userId }.toSet()
    val pendingBookings = snapshot.appointments.count { it.washId in washIds && it.isReservationActive(now) }
    val completedBookings = snapshot.appointments.filter { it.status == AppointmentStatus.COMPLETED && it.washId in washIds }
    val topServices = completedBookings.flatMap { booking -> booking.serviceQuotes.ifEmpty { booking.serviceIds.map { BookedService(it, it, 0) } } }
        .groupingBy { it.name }.eachCount().entries.sortedByDescending { it.value }.take(3)
    LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(Icons.Outlined.Payments, money(weekRevenue), stringResource(R.string.business_revenue_7d), Modifier.weight(1f))
                MetricCard(Icons.Outlined.LocalCarWash, weekVisits.size.toString(), stringResource(R.string.business_visits_7d), Modifier.weight(1f))
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(Icons.Outlined.ReceiptLong, money(if (weekVisits.isNotEmpty()) weekRevenue / weekVisits.size else 0), stringResource(R.string.business_average_check), Modifier.weight(1f))
                MetricCard(Icons.Outlined.EventAvailable, stringResource(R.string.business_posts_count, washes.sumOf { snapshot.freePosts(it, now) }, washes.sumOf { it.posts }),
                    stringResource(R.string.business_free_posts), Modifier.weight(1f))
            }
        }
        item {
            LwPanel(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.business_week_chart), style = MaterialTheme.typography.titleMedium)
                val today = LocalDate.now(WashTime.zone)
                val dates = (6 downTo 0).map { today.minusDays(it.toLong()) }
                val times = completed.map { it.completedAt }
                val counts = dates.map { date -> times.count { localDate(it) == date } }
                WeekChart(counts, dates.map { it.format(DateTimeFormatter.ofPattern("EE", russian)) })
            }
        }
        if (topServices.isNotEmpty()) item {
            LwPanel(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.business_top_services), style = MaterialTheme.typography.titleMedium)
                val total = topServices.sumOf { it.value }.coerceAtLeast(1)
                val max = topServices.maxOf { it.value }.coerceAtLeast(1)
                topServices.forEach { (name, count) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text(stringResource(R.string.business_top_service_value, count, count * 100 / total), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) {
                            Box(Modifier.fillMaxWidth(count.toFloat() / max).fillMaxHeight().background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)))
                        }
                    }
                }
            }
        }
        item {
            LwPanel(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.business_revenue), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LwBadge(stringResource(R.string.business_last_30_days))
                }
                Text(money(snapshot.operations.filter { it.ownerId == ownerId && it.type == OperationType.PAYMENT && it.createdAt >= cutoff }.sumOf { it.amount }),
                    style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Metric(clientIds.size.toString(), stringResource(R.string.business_clients), Modifier.weight(1f))
                    Metric(washes.size.toString(), stringResource(R.string.business_washes), Modifier.weight(1f))
                    Metric(pendingBookings.toString(), stringResource(R.string.business_expected_bookings), Modifier.weight(1f))
                }
            }
        }
        item { LwSectionTitle(stringResource(R.string.business_management)) }
        item { NavigationRow(Icons.Outlined.Loyalty, stringResource(R.string.business_loyalty), stringResource(R.string.business_loyalty_description)) { onSection(OwnerSection.LOYALTY) } }
        item { NavigationRow(Icons.Outlined.Groups, stringResource(R.string.business_team), stringResource(R.string.business_team_description)) { onSection(OwnerSection.TEAM) } }
        item { NavigationRow(Icons.AutoMirrored.Outlined.ListAlt, stringResource(R.string.business_journal), stringResource(R.string.business_journal_description)) { onSection(OwnerSection.JOURNAL) } }
    }
}

@Composable
private fun MetricCard(icon: androidx.compose.ui.graphics.vector.ImageVector, value: String, label: String, modifier: Modifier = Modifier) {
    LwPanel(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun WeekChart(counts: List<Int>, labels: List<String>) {
    val blue = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.outlineVariant
    val max = (counts.maxOrNull() ?: 0).coerceAtLeast(1)
    val description = stringResource(R.string.business_chart_accessibility, counts.sum(), counts.maxOrNull() ?: 0)
    Column(Modifier.semantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().height(128.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            counts.forEach { count ->
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (count > 0) count.toString() else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight(if (count == 0) 0.03f else (count.toFloat() / max).coerceAtLeast(0.06f))
                            .background(if (count == 0) empty else blue, RoundedCornerShape(6.dp)))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEach { label ->
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
            }
        }
    }
}

@Composable
private fun OwnerWashes(
    snapshot: AppSnapshot,
    washes: List<Wash>,
    loading: Boolean,
    error: String?,
    onUpdate: (String, Int, Boolean, () -> Unit) -> Unit,
    onCreateWash: (String, String, Int, String, () -> Unit) -> Unit,
    onUpdateWashProfile: (String, String, String, String?, String?, () -> Unit) -> Unit,
    onRemoveWashCover: (String) -> Unit,
    onUpdateServiceInfo: (String, String, String, Int, () -> Unit) -> Unit,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Service?>(null) }
    var editingProfile by remember { mutableStateOf<Wash?>(null) }
    LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { LwPrimaryButton(stringResource(R.string.business_add_wash), { adding = true }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Add) }
        item { Text(stringResource(R.string.business_washes_description), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (washes.isEmpty()) item { LwEmpty(stringResource(R.string.business_no_washes)) }
        items(washes, key = { it.id }) { wash ->
            LwPanel(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(wash.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(wash.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    PublicationBadge(wash.published)
                }
                Text(stringResource(R.string.business_wash_details, wash.posts, wash.hours), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                snapshot.applications.find { it.washId == wash.id }?.let { application ->
                    if (application.status == ApplicationStatus.PENDING) LwBadge(stringResource(R.string.business_application_pending), MaterialTheme.extendedColors.warning)
                    else if (application.status == ApplicationStatus.REJECTED) Text(stringResource(R.string.business_rejection_reason_value, application.rejectionReason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                OutlinedButton(onClick = { editingProfile = wash }, enabled = !loading, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.business_edit_profile))
                }
                HorizontalDivider()
                snapshot.services.filter { it.washId == wash.id }.forEach { service ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(service.name, style = MaterialTheme.typography.bodyMedium, color = if (service.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(if (service.durationMinutes > 0) stringResource(R.string.business_service_duration, service.durationMinutes) else stringResource(R.string.business_service_by_post), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(money(service.price), style = MaterialTheme.typography.labelLarge)
                        IconButton(onClick = { editing = service }) { Icon(Icons.Outlined.Edit, stringResource(R.string.business_edit_price)) }
                    }
                }
            }
        }
    }
    if (adding) AddWashDialog(loading, error, { adding = false }) { name, address, posts, taxId ->
        onCreateWash(name, address, posts, taxId) { adding = false }
    }
    editingProfile?.let { wash ->
        EditWashProfileDialog(wash, snapshot.services.filter { it.washId == wash.id }, loading, error,
            onDismiss = { editingProfile = null },
            onSave = { description, hours, coverPath, coverRemoved, logoPath, serviceEdits ->
                onUpdateWashProfile(wash.id, description, hours, coverPath, logoPath) {
                    if (coverRemoved) onRemoveWashCover(wash.id)
                    val changed = serviceEdits.entries.toList()
                    fun next(index: Int) {
                        if (index >= changed.size) { editingProfile = null; return }
                        val (id, edit) = changed[index]
                        onUpdateServiceInfo(id, edit.first, edit.second, edit.third) { next(index + 1) }
                    }
                    next(0)
                }
            })
    }
    editing?.let { service ->
        var price by rememberSaveable(service.id) { mutableStateOf(service.price.toString()) }
        var enabled by rememberSaveable(service.id) { mutableStateOf(service.enabled) }
        AlertDialog(onDismissRequest = { if (!loading) editing = null },
            title = { Text(service.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                    NumberField(price, { price = it }, stringResource(R.string.business_price_rubles), enabled = !loading)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.business_service_available), Modifier.weight(1f))
                        Switch(enabled, { enabled = it }, enabled = !loading)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { onUpdate(service.id, price.toInt(), enabled) { editing = null } }, enabled = !loading && price.toIntOrNull()?.let { it in 1..100_000 } == true) { Text(stringResource(R.string.business_save)) } },
            dismissButton = { TextButton(onClick = { editing = null }, enabled = !loading) { Text(stringResource(R.string.business_cancel)) } })
    }
}

@Composable
private fun AddWashDialog(loading: Boolean, error: String?, onDismiss: () -> Unit, onCreate: (String, String, Int, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var taxId by rememberSaveable { mutableStateOf("") }
    var posts by rememberSaveable { mutableStateOf("") }
    val valid = name.trim().length in 2..80 && address.trim().length in 5..160 && isValidTaxId(taxId) && posts.toIntOrNull()?.let { it in 1..20 } == true
    AlertDialog(onDismissRequest = { if (!loading) onDismiss() },
        title = { Text(stringResource(R.string.business_add_wash)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!error.isNullOrBlank()) item { Text(error, color = MaterialTheme.colorScheme.error) }
                item { OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), enabled = !loading, label = { Text(stringResource(R.string.business_wash_name)) }, singleLine = true) }
                item { OutlinedTextField(address, { address = it.take(160) }, Modifier.fillMaxWidth(), enabled = !loading, label = { Text(stringResource(R.string.business_wash_address)) }, minLines = 2, maxLines = 3) }
                item {
                    OutlinedTextField(taxId, { taxId = it.filter(Char::isDigit).take(12) }, Modifier.fillMaxWidth(), enabled = !loading,
                        label = { Text(stringResource(R.string.business_wash_tax_id)) }, singleLine = true,
                        isError = taxId.length >= 10 && !isValidTaxId(taxId),
                        supportingText = { Text(stringResource(R.string.business_wash_tax_id_hint)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                item { NumberField(posts, { posts = it.take(2) }, stringResource(R.string.business_wash_post_count), stringResource(R.string.business_wash_post_hint), enabled = !loading) }
                item { Text(stringResource(R.string.business_new_wash_moderation), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name.trim(), address.trim(), posts.toInt(), taxId) }, enabled = valid && !loading) { Text(stringResource(if (loading) R.string.client_loading else R.string.business_send_application)) } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !loading) { Text(stringResource(R.string.business_cancel)) } })
}

@Composable
private fun OwnerLoyalty(rules: LoyaltyRules, loading: Boolean, onUpdate: (Int, Int, Int) -> Unit) {
    var cashback by rememberSaveable(rules) { mutableStateOf(rules.cashbackPercent.toString()) }
    var spend by rememberSaveable(rules) { mutableStateOf(rules.maxSpendPercent.toString()) }
    var expiry by rememberSaveable(rules) { mutableStateOf(rules.validityDays.toString()) }
    val valid = cashback.toIntOrNull()?.let { it in 0..50 } == true && spend.toIntOrNull()?.let { it in 0..100 } == true && expiry.toIntOrNull()?.let { it in 1..365 } == true
    LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(stringResource(R.string.business_loyalty_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item {
            LwPanel(Modifier.fillMaxWidth()) {
                NumberField(cashback, { cashback = it }, stringResource(R.string.business_cashback_percent), stringResource(R.string.business_cashback_hint), enabled = !loading)
                NumberField(spend, { spend = it }, stringResource(R.string.business_spend_percent), stringResource(R.string.business_spend_hint), enabled = !loading)
                NumberField(expiry, { expiry = it }, stringResource(R.string.business_bonus_days), stringResource(R.string.business_expiry_hint), enabled = !loading)
            }
        }
        item {
            LwPanel(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.business_loyalty_rule_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { LwPrimaryButton(stringResource(R.string.business_save_rules), { onUpdate(cashback.toInt(), spend.toInt(), expiry.toInt()) }, Modifier.fillMaxWidth(), valid && !loading) }
    }
}

@Composable
private fun OwnerTeam(snapshot: AppSnapshot, ownerId: String, washes: List<Wash>, loading: Boolean, error: String?, onAdd: (String, String, String, String, String, () -> Unit) -> Unit, onActive: (String, Boolean) -> Unit) {
    var add by rememberSaveable { mutableStateOf(false) }
    val employees = snapshot.employees.filter { it.ownerId == ownerId }
    LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            LwPrimaryButton(stringResource(R.string.business_add_employee), { add = true }, Modifier.fillMaxWidth(), washes.isNotEmpty() && !loading, Icons.Outlined.PersonAdd)
        }
        item { Text(stringResource(R.string.business_employee_access_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (employees.isEmpty()) item { LwEmpty(stringResource(R.string.business_no_employees)) }
        items(employees, key = { it.id }) { employee ->
            LwPanel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.Badge, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(employee.name, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.business_employee_details, employee.position, washes.find { it.id == employee.washId }?.name.orEmpty()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (employee.phone.isNotBlank()) Text(employee.phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (employee.active) R.string.business_access_active else R.string.business_access_disabled), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(employee.active, { onActive(employee.id, it) }, enabled = !loading)
                }
            }
        }
    }
    if (add) EmployeeDialog(washes, loading, error, onDismiss = { add = false }) { washId, name, position, phone, password ->
        onAdd(washId, name, position, phone, password) { add = false }
    }
}

@Composable
private fun EmployeeDialog(washes: List<Wash>, loading: Boolean, error: String?, onDismiss: () -> Unit, onAdd: (String, String, String, String, String) -> Unit) {
    var washId by rememberSaveable { mutableStateOf(washes.firstOrNull()?.id.orEmpty()) }
    var name by rememberSaveable { mutableStateOf("") }
    var position by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val valid = washId.isNotBlank() && name.trim().length >= 2 && position.trim().isNotEmpty() && isValidPhone(phone) && isValidPassword(password)
    AlertDialog(onDismissRequest = { if (!loading) onDismiss() },
        title = { Text(stringResource(R.string.business_add_employee)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!error.isNullOrBlank()) item { Text(error, color = MaterialTheme.colorScheme.error) }
                item {
                    Text(stringResource(R.string.business_employee_wash), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        washes.forEach { wash -> FilterChip(wash.id == washId, { washId = wash.id }, enabled = !loading, label = { Text(wash.name) }) }
                    }
                }
                item { OutlinedTextField(name, { name = it }, enabled = !loading, label = { Text(stringResource(R.string.business_employee_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(position, { position = it }, enabled = !loading, label = { Text(stringResource(R.string.business_employee_position)) }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(phone, { phone = it.filter { ch -> ch.isDigit() || ch == '+' }.take(12) }, enabled = !loading, label = { Text(stringResource(R.string.business_employee_phone)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(password, { password = it }, enabled = !loading, label = { Text(stringResource(R.string.business_temporary_password)) }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth()) }
                item { Text(stringResource(R.string.business_temporary_password_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(washId, name.trim(), position.trim(), phone, password) }, enabled = valid && !loading) { Text(stringResource(if (loading) R.string.client_loading else R.string.business_create_account)) } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !loading) { Text(stringResource(R.string.business_cancel)) } })
}

@Composable
private fun OwnerClients(snapshot: AppSnapshot, ownerId: String, washes: List<Wash>) {
    var query by rememberSaveable { mutableStateOf("") }
    val now = rememberAppNow()
    val washIds = washes.map { it.id }.toSet()
    val clients = snapshot.users.filter { user ->
        user.role == Role.CLIENT && (snapshot.appointments.any { it.userId == user.id && it.washId in washIds } || snapshot.operations.any { it.userId == user.id && it.ownerId == ownerId })
    }
    val visible = clients.filter { query.isBlank() || it.name.contains(query, true) || it.phone.contains(query) }
    LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.business_client_search)) }, leadingIcon = { Icon(Icons.Outlined.Search, null) }, shape = RoundedCornerShape(14.dp))
        }
        item { Text(stringResource(R.string.business_clients_count, clients.size), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (visible.isEmpty()) item { LwEmpty(stringResource(R.string.business_no_clients)) }
        items(visible, key = { it.id }) { client ->
            val visits = snapshot.completedVisits().filter { it.userId == client.id && it.ownerId == ownerId }
            val paid = visits.sumOf { it.moneyPaid }
            val lastVisit = visits.maxOfOrNull { it.completedAt }
            LwPanel(Modifier.fillMaxWidth()) {
                Text(client.name, style = MaterialTheme.typography.titleMedium)
                Text(client.phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Metric(visits.size.toString(), stringResource(R.string.business_visits), Modifier.weight(1f))
                    Metric(money(paid), stringResource(R.string.business_client_paid), Modifier.weight(1f))
                    Metric(money(snapshot.walletBalance(client.id, ownerId, now)), stringResource(R.string.business_client_bonus), Modifier.weight(1f))
                }
                Text(if (lastVisit != null) stringResource(R.string.business_last_visit, dateText(lastVisit)) else stringResource(R.string.business_no_completed_visits), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun OwnerJournal(snapshot: AppSnapshot, ownerId: String, onExport: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf<OperationType?>(null) }
    val operations = snapshot.operations.filter { it.ownerId == ownerId && (filter == null || it.type == filter) }.sortedByDescending { it.createdAt }
    LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            OutlinedButton(onExport, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Outlined.FileDownload, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.business_export_csv))
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(filter == null, { filter = null }, label = { Text(stringResource(R.string.business_all_operations)) })
                journalFilterTypes.forEach { type ->
                    FilterChip(filter == type, { filter = type }, label = { Text(operationTypeText(type)) })
                }
            }
        }
        if (operations.isEmpty()) item { LwEmpty(stringResource(R.string.business_no_operations)) }
        items(operations, key = { it.id }) { operation ->
            LwPanel(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(operationTypeText(operation.type), style = MaterialTheme.typography.titleSmall)
                        Text(operation.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(snapshot.users.find { it.id == operation.userId }?.name.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(money(operation.amount), style = MaterialTheme.typography.titleSmall, color = if (operation.type == OperationType.CASHBACK) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.onSurface)
                }
                Text(dateTimeText(operation.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val actor = snapshot.users.find { it.id == operation.actorUserId }?.name?.takeIf { it.isNotBlank() }
                    ?: operation.actorUserId?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.business_audit_not_specified)
                Text(stringResource(R.string.business_audit_actor, actor), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.business_audit_channel, operation.paymentChannel.title), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun EditWashProfileDialog(
    wash: Wash,
    services: List<Service>,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (String, String, String?, Boolean, String?, Map<String, Triple<String, String, Int>>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var description by rememberSaveable(wash.id) { mutableStateOf(wash.description) }
    var logoPath by remember(wash.id) { mutableStateOf(wash.logoPath) }
    var coverPath by remember(wash.id) { mutableStateOf(wash.coverPath) }
    var coverRemoved by rememberSaveable(wash.id) { mutableStateOf(false) }
    var cropSource by remember { mutableStateOf<android.net.Uri?>(null) }
    var roundClock by rememberSaveable(wash.id) { mutableStateOf(wash.hours == "Круглосуточно") }
    val hoursParts = wash.hours.split("–")
    var hoursFrom by rememberSaveable(wash.id) { mutableStateOf(hoursParts.getOrNull(0).orEmpty().ifBlank { "08:00" }) }
    var hoursTo by rememberSaveable(wash.id) { mutableStateOf(hoursParts.getOrNull(1).orEmpty().ifBlank { "22:00" }) }
    val serviceEdits = remember(wash.id) { services.associate { it.id to mutableStateOf(Triple(it.name, it.description, it.durationMinutes.toString())) } }
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) cropSource = uri
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            runCatching { coverPath = copyImageToAppStorage(context, "wash_covers", uri); coverRemoved = false }
        }
    }
    val logoChanged = logoPath != wash.logoPath
    val coverChanged = coverPath != wash.coverPath && !coverRemoved
    val coverWasRemoved = coverRemoved && wash.coverPath != null
    val hours = if (roundClock) "Круглосуточно" else "${hoursFrom.trim()}–${hoursTo.trim()}"
    val hoursValid = isValidWashHours(hours)
    val changedServices = serviceEdits.filter { (id, edit) ->
        val service = services.first { it.id == id }
        edit.value.first.trim() != service.name || edit.value.second.trim() != service.description ||
            edit.value.third.toIntOrNull() != service.durationMinutes
    }
    val servicesValid = serviceEdits.all { (_, edit) -> edit.value.first.trim().length in 2..60 && edit.value.second.trim().length <= 200 &&
        edit.value.third.toIntOrNull()?.let { it in 5..480 } == true }
    val changed = description.trim() != wash.description || hours != wash.hours || logoChanged || coverChanged || coverWasRemoved || changedServices.isNotEmpty()
    AlertDialog(onDismissRequest = { if (!loading) onDismiss() },
        title = { Text(stringResource(R.string.business_edit_profile)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!error.isNullOrBlank()) item { Text(error, color = MaterialTheme.colorScheme.error) }
                item {
                    OutlinedTextField(description, { description = it.take(500) }, Modifier.fillMaxWidth(), enabled = !loading,
                        label = { Text(stringResource(R.string.business_apply_description)) }, minLines = 2, maxLines = 5)
                }
                item {
                    Text(stringResource(R.string.business_hours_title), style = MaterialTheme.typography.labelLarge)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.business_hours_round_clock), Modifier.weight(1f))
                        Switch(roundClock, { roundClock = it }, enabled = !loading)
                    }
                    if (!roundClock) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(hoursFrom, { hoursFrom = it.filter { ch -> ch.isDigit() || ch == ':' }.take(5) }, Modifier.weight(1f),
                                enabled = !loading, singleLine = true, label = { Text(stringResource(R.string.business_hours_from)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            OutlinedTextField(hoursTo, { hoursTo = it.filter { ch -> ch.isDigit() || ch == ':' }.take(5) }, Modifier.weight(1f),
                                enabled = !loading, singleLine = true, label = { Text(stringResource(R.string.business_hours_to)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        }
                        if (!hoursValid) Text(stringResource(R.string.business_hours_invalid), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                item {
                    Text(stringResource(R.string.business_apply_logo), style = MaterialTheme.typography.labelLarge)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val logo = rememberWashLogo(logoPath)
                        Surface(color = androidx.compose.ui.graphics.Color.White, shape = RoundedCornerShape(12.dp)) {
                            if (logo != null) Image(logo.asImageBitmap(), null, Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                            else Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.WaterDrop, null, tint = MaterialTheme.colorScheme.primary) }
                        }
                        OutlinedButton({ logoPicker.launch("image/*") }, enabled = !loading, shape = RoundedCornerShape(12.dp)) {
                            Text(stringResource(if (logoPath == null) R.string.business_apply_logo_add else R.string.business_apply_logo_change))
                        }
                    }
                }
                item {
                    Text(stringResource(R.string.business_apply_cover), style = MaterialTheme.typography.labelLarge)
                    val cover = rememberWashLogo(coverPath)
                    if (cover != null && !coverRemoved) Image(cover.asImageBitmap(), null,
                        Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ coverPicker.launch("image/*") }, enabled = !loading, shape = RoundedCornerShape(12.dp)) {
                            Text(stringResource(if (coverPath == null || coverRemoved) R.string.business_apply_cover_add else R.string.business_apply_cover_change))
                        }
                        if (coverPath != null && !coverRemoved) TextButton(onClick = { coverRemoved = true }, enabled = !loading) {
                            Text(stringResource(R.string.business_apply_photo_remove), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                item { Text(stringResource(R.string.business_apply_services), style = MaterialTheme.typography.labelLarge) }
                services.forEach { service ->
                    item {
                        val edit = serviceEdits.getValue(service.id)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(edit.value.first, { edit.value = edit.value.copy(first = it.take(60)) }, Modifier.fillMaxWidth(),
                                enabled = !loading, singleLine = true, label = { Text(stringResource(R.string.business_apply_service_name)) })
                            OutlinedTextField(edit.value.second, { edit.value = edit.value.copy(second = it.take(200)) }, Modifier.fillMaxWidth(),
                                enabled = !loading, singleLine = true, label = { Text(stringResource(R.string.business_apply_service_description)) })
                            OutlinedTextField(edit.value.third, { edit.value = edit.value.copy(third = it.filter(Char::isDigit).take(3)) }, Modifier.fillMaxWidth(),
                                enabled = !loading, singleLine = true, label = { Text(stringResource(R.string.business_service_minutes)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(description.trim(), hours, if (coverChanged) coverPath else null, coverWasRemoved, if (logoChanged) logoPath else null,
                    changedServices.mapValues { Triple(it.value.value.first.trim(), it.value.value.second.trim(), it.value.value.third.toInt()) })
            }, enabled = !loading && changed && servicesValid && hoursValid) { Text(stringResource(if (loading) R.string.client_loading else R.string.business_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !loading) { Text(stringResource(R.string.business_cancel)) } })
    cropSource?.let { uri ->
        LogoCropDialog(uri, onDismiss = { cropSource = null }, onDone = { path -> logoPath = path; cropSource = null })
    }
}
