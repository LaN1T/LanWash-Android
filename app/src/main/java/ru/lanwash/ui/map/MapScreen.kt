@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.lanwash.ui.map

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlin.math.abs
import ru.lanwash.BuildConfig
import ru.lanwash.R
import ru.lanwash.domain.*
import ru.lanwash.ui.components.*
import ru.lanwash.ui.theme.extendedColors
import ru.lanwash.ui.theme.isAppInDarkTheme

private enum class WashFilter(val label: Int) {
    ALL(R.string.map_filter_all), NEAR(R.string.map_filter_near), FREE(R.string.ui_filter_free_now),
    CASHBACK(R.string.map_filter_cashback), FAVORITE(R.string.ui_filter_favorites)
}

@Composable
fun MapScreen(
    snapshot: AppSnapshot,
    favoriteWashIds: Set<String> = emptySet(),
    onWash: (String) -> Unit,
    onBook: (String) -> Unit,
    onToggleFavorite: (String) -> Unit = {},
    onQr: (String) -> Unit = {},
    onVisits: () -> Unit = {},
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val now = rememberAppNow()
    val mapAvailable = BuildConfig.MAPKIT_API_KEY.isNotBlank()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(WashFilter.ALL) }
    var listMode by rememberSaveable { mutableStateOf(!mapAvailable) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val minute = now / 60_000
    val visible = remember(snapshot, minute, query, filter, favoriteWashIds) {
        snapshot.washes.asSequence().filter { it.published }
            .map { it.copy(freePosts = snapshot.freePosts(it, now)) }
            .filter { query.isBlank() || (it.name + " " + it.address).contains(query.trim(), true) }
            .filter {
                when (filter) {
                    WashFilter.ALL -> true
                    WashFilter.NEAR -> washDistanceKm(it) <= 1.5
                    WashFilter.FREE -> it.freePosts > 0
                    WashFilter.CASHBACK -> snapshot.rulesFor(it.ownerId).cashbackPercent > 0
                    WashFilter.FAVORITE -> it.id in favoriteWashIds
                }
            }.sortedBy { washDistanceKm(it) }.toList()
    }
    val selected = visible.find { it.id == selectedId }
    val upcoming = remember(snapshot, minute) {
        val user = snapshot.currentUserId
        snapshot.appointments.filter { it.userId == user && it.isReservationActive(now) }.minByOrNull { it.startAt }
    }
    val context = LocalContext.current
    val viewport = rememberSaveable(saver = MapViewport.Saver) { MapViewport() }
    val controller = remember { WashMapController() }
    var locationGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    // Геолокацию спрашиваем только по действию пользователя — «Моё местоположение» или фильтр «Рядом»,
    // а не при открытии экрана. При отказе карта остаётся на центре Москвы, расстояния — от него.
    var afterGrant by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        locationGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locationGranted) afterGrant?.invoke()
        afterGrant = null
    }
    val withLocation: (() -> Unit) -> Unit = { action ->
        if (locationGranted) action()
        else {
            afterGrant = action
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
    val markers = remember(visible, selectedId, favoriteWashIds) {
        visible.map { WashMarker(it.id, it.latitude, it.longitude, it.id == selectedId, it.logoPath, it.id in favoriteWashIds) }
    }
    LaunchedEffect(selectedId) {
        val wash = selected ?: return@LaunchedEffect
        controller.moveTo(wash.latitude, wash.longitude, WASH_ZOOM)
    }
    val nightMode = isAppInDarkTheme(snapshot.themeMode)

    // Высота верхнего слоя зависит от системного шрифта, поэтому отступ списка берём из замера, а не константой.
    val density = LocalDensity.current
    var headerHeight by remember { mutableStateOf(140.dp + if (upcoming != null) 72.dp else 0.dp) }
    Box(Modifier.fillMaxSize()) {
        if (listMode || !mapAvailable) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = headerHeight + 4.dp, bottom = 24.dp + bottomPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (snapshot.washes.any { it.published }) item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.ui_wash_count, visible.size, plural(visible.size, "мойка", "мойки", "моек")), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        if (mapAvailable) TextButton({ listMode = false }) {
                            Icon(Icons.Rounded.Map, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.map_view))
                        }
                    }
                }
                if (!mapAvailable) item { LwNote(stringResource(R.string.ui_map_unavailable), tone = Tone.NEUTRAL, icon = Icons.Rounded.Info) }
                // Пустой каталог (prod до подключения моек) — не «ничего не найдено», а честное «скоро появятся».
                if (snapshot.washes.none { it.published }) item {
                    LwEmptyState(Icons.Rounded.LocalCarWash, stringResource(R.string.ui_catalog_empty_title), body = stringResource(R.string.ui_catalog_empty_body))
                } else if (visible.isEmpty()) item {
                    LwEmptyState(Icons.Rounded.SearchOff, stringResource(R.string.map_no_results), body = stringResource(R.string.ui_map_empty_body),
                        action = stringResource(R.string.map_clear), onAction = { query = ""; filter = WashFilter.ALL })
                }
                items(visible, key = { it.id }) { wash ->
                    WashCard(wash, snapshot.rulesFor(wash.ownerId), wash.id in favoriteWashIds, { onToggleFavorite(wash.id) }, { onWash(wash.id) }, { onBook(wash.id) })
                }
            }
        } else {
            WashMap(
                markers = markers, viewport = viewport, controller = controller, nightMode = nightMode,
                showUserLocation = locationGranted,
                onMarkerClick = { id -> selectedId = if (selectedId == id) null else id },
                onMapClick = { selectedId = null },
                modifier = Modifier.fillMaxSize().clipToBounds(),
            )
            Column(Modifier.align(Alignment.CenterEnd).padding(end = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MapControl(Icons.Rounded.Add, R.string.map_zoom_in) { controller.zoomIn() }
                MapControl(Icons.Rounded.Remove, R.string.map_zoom_out) { controller.zoomOut() }
                MapControl(Icons.Rounded.MyLocation, R.string.map_location) {
                    if (!locationGranted) controller.moveTo(MOSCOW_LATITUDE, MOSCOW_LONGITUDE, DEFAULT_ZOOM.toFloat())
                    withLocation { controller.moveToUserLocation() }
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp + bottomPadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AnimatedVisibility(selected != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                    selected?.let { wash ->
                        WashCard(wash, snapshot.rulesFor(wash.ownerId), wash.id in favoriteWashIds, { onToggleFavorite(wash.id) }, { onWash(wash.id) }, { onBook(wash.id) }, floating = true)
                    }
                }
                if (selected == null) Surface(onClick = { listMode = true }, shape = CircleShape, color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.List, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.ui_wash_count_list, visible.size, plural(visible.size, "мойка", "мойки", "моек")), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        if (!listMode && mapAvailable) {
            val background = MaterialTheme.colorScheme.background
            Box(Modifier.fillMaxWidth().height(28.dp).background(
                Brush.verticalGradient(
                    0f to background.copy(alpha = .96f),
                    .45f to background.copy(alpha = .48f),
                    1f to Color.Transparent,
                )))
        }

        // Верхний слой: поиск, фильтры и ближайшая запись — одинаково над картой и над списком.
        Column(Modifier.fillMaxWidth().onSizeChanged { headerHeight = with(density) { it.height.toDp() } }
            .background(if (listMode || !mapAvailable) MaterialTheme.colorScheme.background else Color.Transparent)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SearchPill(query, { query = it }, Modifier.weight(1f))
                LwIconButton(Icons.Rounded.QrCode2, stringResource(R.string.client_qr_personal), { onQr("personal") }, size = 52.dp,
                    container = MaterialTheme.colorScheme.surface, tint = MaterialTheme.colorScheme.primary)
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WashFilter.entries.forEach { option ->
                    LwChip(stringResource(option.label), filter == option, {
                        filter = option; selectedId = null
                        if (option == WashFilter.NEAR && mapAvailable) withLocation {}
                    },
                        icon = if (option == WashFilter.FAVORITE) Icons.Rounded.Favorite else null)
                }
            }
            if (upcoming != null) UpcomingStrip(snapshot, upcoming, onVisits, { onQr(upcoming.id) })
        }
    }
}

@Composable
private fun SearchPill(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Surface(modifier.height(52.dp), shape = CircleShape, color = cs.surface, shadowElevation = 6.dp) {
        Row(Modifier.padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.Search, null, tint = cs.onSurfaceVariant)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(stringResource(R.string.map_search), style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, maxLines = 1)
                BasicTextField(query, onQuery, Modifier.fillMaxWidth(), singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                    cursorBrush = SolidColor(cs.primary), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
            }
            if (query.isNotEmpty()) IconButton({ onQuery("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.map_clear)) }
        }
    }
}

@Composable
private fun UpcomingStrip(snapshot: AppSnapshot, appointment: Appointment, onOpen: () -> Unit, onQr: () -> Unit) {
    val wash = snapshot.washes.find { it.id == appointment.washId }
    Surface(onClick = onOpen, shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
        Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LwIconTile(Icons.Rounded.EventAvailable, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(relativeDayTime(appointment.startAt) + " · " + (wash?.name?.substringAfter("·")?.trim() ?: ""),
                    style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(appointment.carTitle.ifBlank { stringResource(R.string.ui_your_booking) }, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LwButton(stringResource(R.string.ui_qr_short), onQr, style = LwButtonStyle.SECONDARY, height = 44.dp, icon = Icons.Rounded.QrCode2)
        }
    }
}

@Composable
private fun MapControl(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, click: () -> Unit) {
    Surface(onClick = click, shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 6.dp) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(icon, stringResource(label), Modifier.size(22.dp)) }
    }
}

@Composable
internal fun WashLogo(wash: Wash, size: androidx.compose.ui.unit.Dp = 52.dp) {
    val logo = rememberWashLogo(wash.logoPath)
    Box(Modifier.size(size).clip(RoundedCornerShape(size * .32f)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
        if (logo != null) Image(logo.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(wash.name.trim().take(1).uppercase(), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun WashCard(wash: Wash, rules: LoyaltyRules, favorite: Boolean, onFavorite: () -> Unit, onDetails: () -> Unit, onBook: () -> Unit, floating: Boolean = false) {
    Surface(onClick = onDetails, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surface,
        shadowElevation = if (floating) 10.dp else 0.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WashLogo(wash)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(wash.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(shownDistanceKm(wash)?.let { distanceLabel(it) }, wash.address.removePrefix("Москва, "))
                        .joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onFavorite) {
                    Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, stringResource(R.string.map_favorite),
                        tint = if (favorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LwStatus(stringResource(R.string.ui_free_posts, wash.freePosts, wash.posts), if (wash.freePosts > 0) Tone.SUCCESS else Tone.NEUTRAL)
                if (wash.reviewCount > 0) LwStatus("%.1f".format(java.util.Locale.forLanguageTag("ru-RU"), wash.rating), Tone.NEUTRAL, icon = Icons.Rounded.Star)
                if (rules.cashbackPercent > 0) LwStatus(stringResource(R.string.map_cashback, rules.cashbackPercent), Tone.BRAND, icon = Icons.Rounded.Redeem)
                if (wash.hours.contains("руглосуточно")) LwStatus("24/7", Tone.NEUTRAL, icon = Icons.Rounded.Schedule)
            }
            LwButtonPair(
                { LwButton(stringResource(R.string.book_wash), onBook, it, height = 50.dp) },
                { LwButton(stringResource(R.string.ui_details), onDetails, it, LwButtonStyle.SECONDARY, height = 50.dp) },
                equal = false,
            )
        }
    }
}
