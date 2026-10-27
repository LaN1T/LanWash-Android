@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.lanwash.demo.ui.business

import android.view.WindowManager
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.lanwash.demo.BuildConfig
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.client.displayPhone
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.map.MapViewport
import ru.lanwash.demo.ui.map.WashMap
import ru.lanwash.demo.ui.map.WashMapController
import ru.lanwash.demo.ui.map.WashMarker
import ru.lanwash.demo.ui.theme.isAppInDarkTheme

enum class AdminSection { APPLICATIONS, WASHES, COMPLAINTS }

@Composable
fun AdminScreen(
    snapshot: AppSnapshot,
    section: AdminSection = AdminSection.APPLICATIONS,
    onPublish: (String, Boolean) -> Unit,
    onResolve: (String) -> Unit,
    onDecideWashApplication: (String, Boolean, String, Double?, Double?, () -> Unit) -> Unit = { _, _, _, _, _, _ -> },
    loading: Boolean = false,
    error: String? = null,
) {
    when (section) {
        AdminSection.APPLICATIONS -> AdminApplications(snapshot, loading, error, onDecideWashApplication)
        AdminSection.WASHES -> AdminWashes(snapshot, loading, onPublish)
        AdminSection.COMPLAINTS -> AdminComplaints(snapshot, loading, onResolve)
    }
}

@Composable
private fun AdminApplications(snapshot: AppSnapshot, loading: Boolean, error: String?, onDecideWash: (String, Boolean, String, Double?, Double?, () -> Unit) -> Unit) {
    var approvingId by rememberSaveable { mutableStateOf<String?>(null) }
    var rejectingId by rememberSaveable { mutableStateOf<String?>(null) }
    var showDone by rememberSaveable { mutableStateOf(false) }
    val pending = snapshot.washApplications.filter { it.status == ApplicationStatus.PENDING }.sortedByDescending { it.createdAt }
    val decided = snapshot.washApplications.filter { it.status != ApplicationStatus.PENDING }.sortedByDescending { it.createdAt }
    val list = if (showDone) decided else pending
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.business_applications), subtitle = stringResource(R.string.ui_applications_waiting, pending.size))
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                LwSegmented(listOf(false to stringResource(R.string.ui_waiting_decision, pending.size), true to stringResource(R.string.ui_decided)), showDone, { showDone = it })
            }
            if (list.isEmpty()) item {
                LwEmptyState(Icons.Rounded.Inventory2, stringResource(if (showDone) R.string.ui_no_decided else R.string.business_no_wash_applications),
                    body = if (showDone) null else stringResource(R.string.ui_applications_empty_body))
            }
            items(list, key = { it.id }) { application -> ApplicationCard(application, loading, { approvingId = application.id }, { rejectingId = application.id }) }
        }
    }
    snapshot.washApplications.find { it.id == rejectingId }?.let { application ->
        RejectSheet(application, loading, error, onDismiss = { rejectingId = null }) { reason ->
            onDecideWash(application.id, false, reason, null, null) { rejectingId = null }
        }
    }
    snapshot.washApplications.find { it.id == approvingId }?.let { application ->
        ApproveDialog(application, snapshot, loading, error, onDismiss = { approvingId = null }) { lat, lng ->
            onDecideWash(application.id, true, "", lat, lng) { approvingId = null }
        }
    }
}

@Composable
private fun ApplicationCard(application: WashApplication, loading: Boolean, onApprove: () -> Unit, onReject: () -> Unit) {
    val context = LocalContext.current
    LwCard(spacing = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val logo = application.logoPath
            if (logo != null) AdminPhoto(logo, Modifier.size(52.dp).clip(CircleShape))
            else LwIconTile(Icons.Rounded.Storefront, size = 52.dp)
            Column(Modifier.weight(1f)) {
                Text(application.washName, style = MaterialTheme.typography.titleMedium)
                Text(application.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ApplicationStatusBadge(application.status)
        }
        application.coverPath?.let { AdminPhoto(it, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(18.dp))) }
        Column(Modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 4.dp)) {
            LwListRow(application.contactName.ifBlank { stringResource(R.string.ui_owner_existing) }, subtitle = application.phone.ifBlank { null }?.let(::displayPhone), icon = Icons.Rounded.Person, tone = Tone.NEUTRAL)
            LwListRow(stringResource(R.string.business_wash_application_posts, application.posts), subtitle = application.description.takeIf { it.isNotBlank() },
                icon = Icons.Rounded.LocalCarWash, tone = Tone.NEUTRAL)
        }
        if (application.services.isNotEmpty()) {
            Text(stringResource(R.string.wash_services), style = MaterialTheme.typography.titleSmall)
            application.services.forEach { service ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(service.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (service.extra) LwStatus(stringResource(R.string.business_service_extra_badge), Tone.NEUTRAL)
                    Text(money(service.price) + " · " + durationText(service.durationMinutes), style = MaterialTheme.typography.labelMedium)
                }
            }
            if (application.services.none { !it.extra }) LwNote(stringResource(R.string.ui_application_no_main_service), tone = Tone.WARNING, icon = Icons.Rounded.Warning)
        }
        if (application.photoPaths.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            application.photoPaths.forEach { path -> AdminPhoto(path, Modifier.size(96.dp).clip(RoundedCornerShape(16.dp))) }
        } else if (application.status == ApplicationStatus.PENDING) LwNote(stringResource(R.string.ui_application_no_photos), tone = Tone.WARNING, icon = Icons.Rounded.HideImage)
        when (application.status) {
            ApplicationStatus.PENDING -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LwButton(stringResource(R.string.business_reject), onReject, style = LwButtonStyle.DANGER, enabled = !loading, height = 50.dp)
                LwButton(stringResource(R.string.business_approve), onApprove, Modifier.weight(1f), enabled = !loading, height = 50.dp, icon = Icons.Rounded.Check)
            }
            ApplicationStatus.REJECTED -> if (application.rejectionReason.isNotBlank()) LwNote(stringResource(R.string.business_rejection_reason_value, application.rejectionReason), tone = Tone.ERROR)
            ApplicationStatus.APPROVED -> if (application.temporaryPassword.isNotBlank()) LwCard(color = MaterialTheme.colorScheme.surfaceContainer, spacing = 4.dp) {
                Text(stringResource(R.string.ui_owner_login), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(displayPhone(application.phone), style = MaterialTheme.typography.titleSmall)
                        Text(application.temporaryPassword, style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton({ copySensitive(context, "LanWash", application.temporaryPassword) }) {
                        Icon(Icons.Rounded.ContentCopy, stringResource(R.string.ui_copy), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun RejectSheet(application: WashApplication, loading: Boolean, error: String?, onDismiss: () -> Unit, onReject: (String) -> Unit) {
    val presets = listOf(stringResource(R.string.ui_reason_tax), stringResource(R.string.ui_reason_address), stringResource(R.string.ui_reason_photos), stringResource(R.string.ui_reason_duplicate))
    var reasons by rememberSaveable(application.id) { mutableStateOf(listOf<String>()) }
    var comment by rememberSaveable(application.id) { mutableStateOf("") }
    val text = (reasons + comment.trim()).filter { it.isNotBlank() }.joinToString(". ")
    LwSheet(onDismiss, locked = loading) {
        LwSheetTitle(stringResource(R.string.business_reject_application), stringResource(R.string.ui_reject_hint, application.washName), Icons.Rounded.Close, Tone.ERROR)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            presets.forEach { reason -> LwChip(reason, reason in reasons, { reasons = if (reason in reasons) reasons - reason else reasons + reason }, enabled = !loading) }
        }
        LwTextField(comment, { comment = it.take(200) }, stringResource(R.string.ui_reject_comment), singleLine = false, minLines = 2, enabled = !loading)
        LwErrorText(error)
        LwButton(stringResource(R.string.business_reject_application), { onReject(text) }, Modifier.fillMaxWidth(), LwButtonStyle.DANGER,
            enabled = text.length >= 3, loading = loading)
        LwButton(stringResource(R.string.business_cancel), onDismiss, Modifier.fillMaxWidth(), LwButtonStyle.GHOST, enabled = !loading)
    }
}

@Composable
private fun ApproveDialog(application: WashApplication, snapshot: AppSnapshot, loading: Boolean, error: String?, onDismiss: () -> Unit, onApprove: (Double, Double) -> Unit) {
    var point by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    val viewport = rememberSaveable(saver = MapViewport.Saver) { MapViewport() }
    val controller = remember { WashMapController() }
    val neighbours = snapshot.washes.filter { it.published }.map { WashMarker(it.id, it.latitude, it.longitude, selected = false, logoPath = it.logoPath) }
    val markers = neighbours + point?.let { listOf(WashMarker("selected", it.first, it.second, selected = true)) }.orEmpty()
    // Окно диалога не получает системные отступы: растягиваем его на весь экран и берём отступы у основного окна.
    val bars = WindowInsets.safeDrawing.asPaddingValues()
    Dialog(onDismissRequest = { if (!loading) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            ((view as? DialogWindowProvider) ?: (view.parent as? DialogWindowProvider))?.window
                ?.setFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(bars)) {
                LwHeader(stringResource(R.string.ui_pick_point_title), subtitle = application.address, onBack = { if (!loading) onDismiss() })
                Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(28.dp))) {
                    if (BuildConfig.MAPKIT_API_KEY.isBlank()) LwEmptyState(Icons.Rounded.Map, stringResource(R.string.map_unavailable_title), body = stringResource(R.string.ui_pick_point_unavailable))
                    else WashMap(markers = markers, viewport = viewport, controller = controller, nightMode = isAppInDarkTheme(snapshot.themeMode),
                        showUserLocation = false, onMarkerClick = {}, onMapClick = {}, modifier = Modifier.fillMaxSize(),
                        onMapTap = { lat, lng -> point = lat to lng })
                    if (point == null && BuildConfig.MAPKIT_API_KEY.isNotBlank()) Surface(Modifier.align(Alignment.TopCenter).padding(12.dp), shape = CircleShape,
                        color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface) {
                        Text(stringResource(R.string.business_pick_point_hint), Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.labelMedium)
                    }
                }
                LwBottomBar {
                    Text(point?.let { stringResource(R.string.business_pick_point_value, it.first, it.second) } ?: stringResource(R.string.business_pick_point_empty),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LwErrorText(error)
                    LwButton(stringResource(R.string.ui_approve_and_publish), { point?.let { onApprove(it.first, it.second) } }, Modifier.fillMaxWidth(),
                        enabled = point != null, loading = loading, icon = Icons.Rounded.Check)
                }
            }
        }
    }
}

@Composable
private fun AdminPhoto(path: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, path) {
        val file = ru.lanwash.demo.ui.components.MediaFiles.localPath(path)
        value = if (file == null) null else withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1280) sample *= 2
                BitmapFactory.decodeFile(file, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
    }
    val image = bitmap
    if (image != null) Image(image.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Image, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AdminWashes(snapshot: AppSnapshot, loading: Boolean, onPublish: (String, Boolean) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var unpublishId by rememberSaveable { mutableStateOf<String?>(null) }
    val washes = snapshot.washes.filter { query.isBlank() || (it.name + " " + it.address).contains(query.trim(), true) }
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.business_platform_washes), subtitle = stringResource(R.string.business_publication_note))
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { LwTextField(query, { query = it }, stringResource(R.string.map_search), leadingIcon = Icons.Rounded.Search) }
            items(washes, key = { it.id }) { wash ->
                val complaints = snapshot.complaints.count { it.washId == wash.id && !it.resolved }
                LwCard(spacing = 10.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LwIconTile(Icons.Rounded.LocalCarWash, tone = if (wash.published) Tone.BRAND else Tone.NEUTRAL)
                        Column(Modifier.weight(1f)) {
                            Text(wash.name, style = MaterialTheme.typography.titleMedium)
                            Text(wash.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        PublicationBadge(wash.published)
                        LwStatus(stringResource(R.string.ui_posts_short, wash.posts), Tone.NEUTRAL)
                        if (wash.reviewCount > 0) LwStatus("%.1f".format(russian, wash.rating), Tone.NEUTRAL, icon = Icons.Rounded.Star)
                        if (complaints > 0) LwStatus(stringResource(R.string.ui_complaints_count, complaints), Tone.WARNING, icon = Icons.Rounded.Flag)
                    }
                    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                        LwSwitchRow(stringResource(R.string.ui_visible_on_map), wash.published,
                            { visible -> if (visible) onPublish(wash.id, true) else unpublishId = wash.id }, enabled = !loading)
                    }
                }
            }
        }
    }
    snapshot.washes.find { it.id == unpublishId }?.let { wash ->
        val upcoming = snapshot.appointments.count { it.washId == wash.id && it.status == AppointmentStatus.EXPECTED }
        LwConfirmSheet(stringResource(R.string.ui_unpublish_title, wash.name),
            stringResource(R.string.ui_unpublish_body) + if (upcoming > 0) "\n" + stringResource(R.string.ui_unpublish_bookings, upcoming) else "",
            confirm = stringResource(R.string.ui_unpublish), onConfirm = { onPublish(wash.id, false); unpublishId = null }, onDismiss = { unpublishId = null },
            destructive = true, loading = loading, icon = Icons.Rounded.VisibilityOff)
    }
}

@Composable
private fun AdminComplaints(snapshot: AppSnapshot, loading: Boolean, onResolve: (String) -> Unit) {
    var showResolved by rememberSaveable { mutableStateOf(false) }
    var resolveId by rememberSaveable { mutableStateOf<String?>(null) }
    val open = snapshot.complaints.filter { !it.resolved }.sortedByDescending { it.createdAt }
    val resolved = snapshot.complaints.filter { it.resolved }.sortedByDescending { it.createdAt }
    val list = if (showResolved) resolved else open
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.business_complaints), subtitle = stringResource(R.string.business_pending_complaints, open.size))
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { LwSegmented(listOf(false to stringResource(R.string.ui_open_count, open.size), true to stringResource(R.string.ui_resolved)), showResolved, { showResolved = it }) }
            if (list.isEmpty()) item { LwEmptyState(Icons.Rounded.SentimentSatisfied, stringResource(R.string.business_no_complaints)) }
            items(list, key = { it.id }) { complaint ->
                LwCard(spacing = 10.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LwIconTile(if (complaint.resolved) Icons.Rounded.Check else Icons.Rounded.Flag, tone = if (complaint.resolved) Tone.SUCCESS else Tone.WARNING)
                        Column(Modifier.weight(1f)) {
                            Text(complaint.title, style = MaterialTheme.typography.titleMedium)
                            Text(snapshot.washes.find { it.id == complaint.washId }?.name.orEmpty() + " · " + relativeDay(complaint.createdAt),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(complaint.description, style = MaterialTheme.typography.bodyLarge)
                    if (complaint.resolved) LwStatus(stringResource(R.string.business_complaint_resolved), Tone.SUCCESS, icon = Icons.Rounded.Check)
                    else LwButton(stringResource(R.string.business_resolve_complaint), { resolveId = complaint.id }, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY,
                        enabled = !loading, height = 48.dp)
                }
            }
        }
    }
    snapshot.complaints.find { it.id == resolveId }?.let { complaint ->
        LwConfirmSheet(stringResource(R.string.ui_resolve_title), stringResource(R.string.ui_resolve_body, complaint.title),
            confirm = stringResource(R.string.business_resolve_complaint), onConfirm = { onResolve(complaint.id); resolveId = null }, onDismiss = { resolveId = null },
            loading = loading, icon = Icons.Rounded.Check)
    }
}
