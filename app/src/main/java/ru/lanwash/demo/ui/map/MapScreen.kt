package ru.lanwash.demo.ui.map

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlin.math.abs
import ru.lanwash.demo.BuildConfig
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.theme.extendedColors

@Composable
fun MapScreen(snapshot: AppSnapshot, onWash: (String) -> Unit, onBook: (String) -> Unit, onSession: () -> Unit) {
    val now = rememberAppNow()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var listMode by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val visible = remember(snapshot, now, query, filter) {
        snapshot.washes.map { it.copy(freePosts = snapshot.freePosts(it, now)) }.filter {
            it.published && (query.isBlank() || (it.name + " " + it.address).contains(query, true)) &&
                when (filter) { 1 -> it.distanceKm <= 1.5; 2 -> it.freePosts > 0; 3 -> snapshot.rulesFor(it.ownerId).cashbackPercent > 0; else -> true }
        }
    }
    val selected = visible.find { it.id == selectedId }
    val active = snapshot.currentUserId?.let { snapshot.activeSession(it) }
    val context = LocalContext.current
    val viewport = rememberSaveable(saver = MapViewport.Saver) { MapViewport() }
    val controller = remember { WashMapController() }
    val mapAvailable = BuildConfig.MAPKIT_API_KEY.isNotBlank()
    var locationGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        locationGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }
    LaunchedEffect(mapAvailable) {
        if (mapAvailable && !locationGranted) {
            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
    var centeredOnUser by rememberSaveable { mutableStateOf(false) }
    val viewportIsDefault = {
        abs(viewport.latitude - MOSCOW_LATITUDE) < 0.001 && abs(viewport.longitude - MOSCOW_LONGITUDE) < 0.001
    }
    LaunchedEffect(mapAvailable, locationGranted) {
        if (!mapAvailable || !locationGranted) return@LaunchedEffect
        if (!centeredOnUser && viewportIsDefault()) {
            controller.moveToUserLocationReliably(shouldMove = viewportIsDefault) { success ->
                if (success) centeredOnUser = true
            }
        } else {
            controller.refreshUserLocation()
        }
    }
    DisposableEffect(controller) {
        onDispose { controller.cancelAutoCenter() }
    }
    val markers = remember(visible, selectedId) {
        visible.map { WashMarker(it.id, it.latitude, it.longitude, it.id == selectedId) }
    }
    LaunchedEffect(selectedId) {
        val wash = selected ?: return@LaunchedEffect
        controller.moveTo(wash.latitude, wash.longitude, WASH_ZOOM)
    }
    val nightMode = snapshot.themeMode == ThemeMode.DARK || (snapshot.themeMode == ThemeMode.SYSTEM && isSystemInDarkTheme())
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.background(MaterialTheme.colorScheme.background).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.map_title), style = MaterialTheme.typography.headlineSmall)
                    Text(pluralStringResource(R.plurals.map_count, visible.size, visible.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ listMode = !listMode }) { Icon(if (listMode) Icons.Outlined.Map else Icons.AutoMirrored.Outlined.List,
                    stringResource(if (listMode) R.string.map_view else R.string.map_list)) }
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.map_search)) },
                leadingIcon = { Icon(Icons.Outlined.Search, null) }, singleLine = true, shape = RoundedCornerShape(12.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(R.string.map_filter_all, R.string.map_filter_near, R.string.map_filter_free, R.string.map_filter_cashback).forEachIndexed { i, label ->
                    FilterChip(selected = filter == i, onClick = { filter = i }, label = { Text(stringResource(label)) })
                }
            }
            if (active != null) Surface(onClick = onSession, color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(10.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.WaterDrop, null); Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.active_session, active.post), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        if (visible.isEmpty()) LwEmpty(stringResource(R.string.map_no_results), stringResource(R.string.map_clear)) { query = ""; filter = 0 }
        else if (listMode) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(visible, key = { it.id }) { wash -> WashPreview(wash, snapshot.rulesFor(wash.ownerId), distanceLabel(washDistanceKm(wash)), { onWash(wash.id) }, { onBook(wash.id) }) }
        } else if (!mapAvailable) Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
            LwPanel(Modifier.fillMaxWidth()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.Map, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.map_unavailable_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Text(stringResource(R.string.map_unavailable_text), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    LwPrimaryButton(stringResource(R.string.map_open_list), { listMode = true }, Modifier.fillMaxWidth())
                }
            }
        } else Box(Modifier.weight(1f).clipToBounds()) {
            WashMap(
                markers = markers,
                viewport = viewport,
                controller = controller,
                nightMode = nightMode,
                showUserLocation = locationGranted,
                onMarkerClick = { id -> selectedId = if (selectedId == id) null else id },
                onMapClick = { selectedId = null },
                modifier = Modifier.fillMaxSize().clipToBounds(),
            )
            Column(Modifier.align(Alignment.TopEnd).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MapControl(Icons.Outlined.Add, R.string.map_zoom_in) { controller.zoomIn() }
                MapControl(Icons.Outlined.Remove, R.string.map_zoom_out) { controller.zoomOut() }
                MapControl(Icons.Outlined.MyLocation, R.string.map_location) {
                    if (locationGranted) controller.moveToUserLocation()
                    else controller.moveTo(MOSCOW_LATITUDE, MOSCOW_LONGITUDE, DEFAULT_ZOOM.toFloat())
                }
            }
            if (selected != null) Column(Modifier.align(Alignment.BottomCenter).padding(16.dp)) {
                WashPreview(selected, snapshot.rulesFor(selected.ownerId), distanceLabel(washDistanceKm(selected)), { onWash(selected.id) }, { onBook(selected.id) })
            }
        }
    }
}

@Composable private fun MapControl(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, click: () -> Unit) {
    Surface(onClick = click, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Icon(icon, stringResource(label), Modifier.size(22.dp)) }
    }
}
@Composable private fun WashPreview(wash: Wash, rules: LoyaltyRules, distance: String, onDetails: () -> Unit, onBook: () -> Unit) {
    LwPanel(Modifier.fillMaxWidth().clickable(onClick = onDetails)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp)) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.WaterDrop, null, tint = MaterialTheme.colorScheme.primary) }
            }
            Column(Modifier.weight(1f)) {
                Text(wash.name, style = MaterialTheme.typography.titleMedium)
                Text("${wash.type.title} · $distance", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("★ ${wash.rating}", style = MaterialTheme.typography.labelLarge)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LwBadge(stringResource(R.string.map_posts, wash.freePosts, wash.posts), MaterialTheme.extendedColors.success)
            LwBadge(stringResource(R.string.map_cashback, rules.cashbackPercent))
        }
        LwPrimaryButton(stringResource(if (wash.type == WashType.SELF_SERVICE) R.string.start_self_wash else R.string.book_wash), onBook, Modifier.fillMaxWidth())
    }
}
