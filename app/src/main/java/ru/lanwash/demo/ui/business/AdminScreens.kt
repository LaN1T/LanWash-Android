package ru.lanwash.demo.ui.business

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.lanwash.demo.BuildConfig
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.map.MapViewport
import ru.lanwash.demo.ui.map.WashMap
import ru.lanwash.demo.ui.map.WashMapController
import ru.lanwash.demo.ui.map.WashMarker
import ru.lanwash.demo.ui.theme.extendedColors

enum class AdminSection { APPLICATIONS, WASHES, COMPLAINTS }

@Composable
fun AdminScreen(
    snapshot: AppSnapshot,
    section: AdminSection = AdminSection.APPLICATIONS,
    onDecideApplication: (String, Boolean, String, () -> Unit) -> Unit,
    onPublish: (String, Boolean) -> Unit,
    onResolve: (String) -> Unit,
    onDecideWashApplication: (String, Boolean, String, Double?, Double?, () -> Unit) -> Unit = { _, _, _, _, _, _ -> },
    loading: Boolean = false,
    error: String? = null,
) {
    Column(Modifier.fillMaxSize()) {
        LwTopBar(stringResource(when (section) {
            AdminSection.APPLICATIONS -> R.string.business_applications
            AdminSection.WASHES -> R.string.business_platform_washes
            AdminSection.COMPLAINTS -> R.string.business_complaints
        }), subtitle = stringResource(R.string.business_platform_moderation))
        when (section) {
            AdminSection.APPLICATIONS -> AdminApplications(snapshot, loading, error, onDecideApplication, onDecideWashApplication)
            AdminSection.WASHES -> AdminWashes(snapshot, loading, onPublish)
            AdminSection.COMPLAINTS -> AdminComplaints(snapshot, loading, onResolve)
        }
    }
}

@Composable
private fun StatusBadge(status: ApplicationStatus) {
    LwBadge(applicationStatusText(status), when (status) {
        ApplicationStatus.PENDING -> MaterialTheme.extendedColors.warning
        ApplicationStatus.APPROVED -> MaterialTheme.extendedColors.success
        ApplicationStatus.REJECTED -> MaterialTheme.colorScheme.error
    })
}

@Composable
private fun AdminApplications(
    snapshot: AppSnapshot,
    loading: Boolean,
    error: String?,
    onDecide: (String, Boolean, String, () -> Unit) -> Unit,
    onDecideWash: (String, Boolean, String, Double?, Double?, () -> Unit) -> Unit,
) {
    var rejecting by remember { mutableStateOf<BusinessApplication?>(null) }
    var approvingWash by remember { mutableStateOf<WashApplication?>(null) }
    var rejectingWash by remember { mutableStateOf<WashApplication?>(null) }
    val washApplications = snapshot.washApplications.sortedWith(compareBy<WashApplication> { it.status != ApplicationStatus.PENDING }.thenByDescending { it.createdAt })
    val applications = snapshot.applications.sortedBy { it.status != ApplicationStatus.PENDING }
    LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { LwSectionTitle(stringResource(R.string.business_wash_applications_section)) }
        if (washApplications.isEmpty()) item { LwEmpty(stringResource(R.string.business_no_wash_applications)) }
        items(washApplications, key = { it.id }) { application ->
            LwPanel(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val logo = application.logoPath
                    if (logo != null) AdminPhoto(logo, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(application.washName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(application.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusBadge(application.status)
                }
                Text(stringResource(R.string.business_wash_application_contact, application.contactName, application.phone),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.business_wash_application_posts, application.posts),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                application.services.forEach { service ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(service.name, style = MaterialTheme.typography.bodySmall)
                                if (service.extra) LwBadge(stringResource(R.string.business_service_extra_badge))
                            }
                            if (service.description.isNotBlank()) Text(service.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(money(service.price), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (application.photoPaths.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    application.photoPaths.take(4).forEach { path -> AdminPhoto(path, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))) }
                }
                if (application.status == ApplicationStatus.PENDING) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { approvingWash = application }, enabled = !loading, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text(stringResource(R.string.business_approve)) }
                        OutlinedButton(onClick = { rejectingWash = application }, enabled = !loading, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text(stringResource(R.string.business_reject)) }
                    }
                } else if (application.rejectionReason.isNotBlank()) {
                    Text(stringResource(R.string.business_rejection_reason_value, application.rejectionReason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (application.status == ApplicationStatus.APPROVED && application.temporaryPassword.isNotBlank()) {
                    Text(stringResource(R.string.business_temporary_password_value, application.temporaryPassword),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { LwSectionTitle(stringResource(R.string.business_owner_applications_section)) }
        item { Text(stringResource(R.string.business_pending_applications, applications.count { it.status == ApplicationStatus.PENDING }), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (applications.isEmpty()) item { LwEmpty(stringResource(R.string.business_no_applications)) }
        items(applications, key = { it.id }) { application ->
            LwPanel(Modifier.fillMaxWidth()) {
                Text(application.businessName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                StatusBadge(application.status)
                Text(application.address, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.business_application_tax, application.taxId), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.business_application_type, application.posts), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (application.status == ApplicationStatus.PENDING) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onDecide(application.id, true, "") {} }, enabled = !loading, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text(stringResource(R.string.business_approve)) }
                        OutlinedButton(onClick = { rejecting = application }, enabled = !loading, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text(stringResource(R.string.business_reject)) }
                    }
                } else if (application.rejectionReason.isNotBlank()) {
                    Text(stringResource(R.string.business_rejection_reason_value, application.rejectionReason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    rejecting?.let { application ->
        var reason by rememberSaveable(application.id) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { if (!loading) rejecting = null },
            title = { Text(stringResource(R.string.business_reject_application)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(application.businessName)
                    if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                    OutlinedTextField(reason, { reason = it }, Modifier.fillMaxWidth(), enabled = !loading, label = { Text(stringResource(R.string.business_rejection_reason)) }, minLines = 2, maxLines = 4)
                }
            },
            confirmButton = { TextButton(onClick = { onDecide(application.id, false, reason.trim()) { rejecting = null } }, enabled = !loading && reason.trim().length >= 3) { Text(stringResource(R.string.business_reject)) } },
            dismissButton = { TextButton(onClick = { rejecting = null }, enabled = !loading) { Text(stringResource(R.string.business_cancel)) } })
    }
    rejectingWash?.let { application ->
        var reason by rememberSaveable(application.id) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { if (!loading) rejectingWash = null },
            title = { Text(stringResource(R.string.business_reject_application)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(application.washName)
                    if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                    OutlinedTextField(reason, { reason = it }, Modifier.fillMaxWidth(), enabled = !loading, label = { Text(stringResource(R.string.business_rejection_reason)) }, minLines = 2, maxLines = 4)
                }
            },
            confirmButton = { TextButton(onClick = { onDecideWash(application.id, false, reason.trim(), null, null) { rejectingWash = null } }, enabled = !loading && reason.trim().length >= 3) { Text(stringResource(R.string.business_reject)) } },
            dismissButton = { TextButton(onClick = { rejectingWash = null }, enabled = !loading) { Text(stringResource(R.string.business_cancel)) } })
    }
    approvingWash?.let { application ->
        var point by remember { mutableStateOf<Pair<Double, Double>?>(null) }
        val viewport = rememberSaveable(saver = MapViewport.Saver) { MapViewport() }
        val controller = remember { WashMapController() }
        val markers = point?.let { listOf(WashMarker("selected", it.first, it.second, selected = true)) }.orEmpty()
        AlertDialog(onDismissRequest = { if (!loading) approvingWash = null },
            title = { Text(application.washName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!error.isNullOrBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                    Text(stringResource(R.string.business_pick_point_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (BuildConfig.MAPKIT_API_KEY.isBlank()) Text(stringResource(R.string.map_unavailable_title), style = MaterialTheme.typography.bodyMedium)
                    else Box(Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(14.dp))) {
                        WashMap(markers = markers, viewport = viewport, controller = controller, nightMode = false,
                            showUserLocation = false, onMarkerClick = {}, onMapClick = {}, modifier = Modifier.fillMaxSize(),
                            onMapTap = { lat, lng -> point = lat to lng })
                    }
                    Text(if (point != null) stringResource(R.string.business_pick_point_value, point!!.first, point!!.second)
                        else stringResource(R.string.business_pick_point_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { point?.let { onDecideWash(application.id, true, "", it.first, it.second) { approvingWash = null } } }, enabled = !loading && point != null) { Text(stringResource(R.string.business_approve)) } },
            dismissButton = { TextButton(onClick = { approvingWash = null }, enabled = !loading) { Text(stringResource(R.string.business_cancel)) } })
    }
}

@Composable
private fun AdminPhoto(path: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) }
    }
    val image = bitmap
    if (image != null) Image(image.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Image, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun AdminWashes(snapshot: AppSnapshot, loading: Boolean, onPublish: (String, Boolean) -> Unit) {
    LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(stringResource(R.string.business_publication_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(snapshot.washes, key = { it.id }) { wash ->
            val application = snapshot.applications.find { it.washId == wash.id }
            val canPublish = application == null || application.status == ApplicationStatus.APPROVED
            LwPanel(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.LocalCarWash, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(wash.name, style = MaterialTheme.typography.titleMedium)
                        Text(wash.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(stringResource(R.string.business_application_type, wash.posts), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PublicationBadge(wash.published)
                        if (!canPublish) Text(stringResource(R.string.business_publication_moderation_required), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(wash.published, { onPublish(wash.id, it) }, enabled = !loading && (canPublish || wash.published))
                }
            }
        }
    }
}

@Composable
private fun AdminComplaints(snapshot: AppSnapshot, loading: Boolean, onResolve: (String) -> Unit) {
    val complaints = snapshot.complaints.sortedWith(compareBy<Complaint> { it.resolved }.thenByDescending { it.createdAt })
    LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(stringResource(R.string.business_pending_complaints, complaints.count { !it.resolved }), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (complaints.isEmpty()) item { LwEmpty(stringResource(R.string.business_no_complaints)) }
        items(complaints, key = { it.id }) { complaint ->
            LwPanel(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.ReportProblem, null, modifier = Modifier.size(22.dp), tint = if (complaint.resolved) MaterialTheme.extendedColors.success else MaterialTheme.extendedColors.warning)
                    Text(complaint.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                }
                Text(snapshot.washes.find { it.id == complaint.washId }?.name.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(complaint.description, style = MaterialTheme.typography.bodyMedium)
                Text(dateText(complaint.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (complaint.resolved) LwBadge(stringResource(R.string.business_complaint_resolved), MaterialTheme.extendedColors.success)
                else OutlinedButton(onClick = { onResolve(complaint.id) }, enabled = !loading, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)) {
                    Text(stringResource(R.string.business_resolve_complaint))
                }
            }
        }
    }
}
