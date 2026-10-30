package ru.lanwash.demo.ui.map

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.theme.BrandBlue

@Composable
fun WashScreen(
    snapshot: AppSnapshot,
    washId: String,
    onBack: () -> Unit,
    onBook: () -> Unit,
    favorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    loadReviews: suspend (String) -> List<Review> = { emptyList() },
    onSubmitReview: ((Int, String, () -> Unit) -> Unit)? = null,
    loading: Boolean = false,
    error: String? = null,
) {
    val wash = snapshot.washes.find { it.id == washId } ?: return
    val now = rememberAppNow()
    val rules = snapshot.rulesFor(wash.ownerId)
    val user = snapshot.currentUser
    val bonus = if (user != null) snapshot.availableBonusBalance(user.id, wash.ownerId, now) else 0
    val services = snapshot.services.filter { it.washId == wash.id && it.enabled }
    val free = snapshot.freePosts(wash, now)
    val context = LocalContext.current
    var shareMenu by remember { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf<Review?>(null) }
    fun open(uri: String, fallback: String) {
        val result = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
        if (result.isFailure) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallback))) }
    }
    val route = { open("yandexmaps://maps.yandex.ru/?rtext=~${wash.latitude},${wash.longitude}", "https://yandex.ru/maps/?rtext=~${wash.latitude},${wash.longitude}") }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(232.dp)) {
                val cover = rememberWashLogo(wash.coverPath)
                if (cover != null) Image(cover.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Box(Modifier.fillMaxSize().background(BrandBlue)) {
                    Image(painterResource(R.drawable.lw_logo_white), null, Modifier.align(Alignment.Center).size(width = 220.dp, height = 88.dp), alpha = .22f)
                }
                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LwIconButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), onBack)
                    Spacer(Modifier.weight(1f))
                    Box {
                        LwIconButton(Icons.Rounded.Share, stringResource(R.string.map_share), { shareMenu = true })
                        DropdownMenu(shareMenu, { shareMenu = false }, shape = RoundedCornerShape(18.dp)) {
                            DropdownMenuItem({ Text(stringResource(R.string.map_route_yandex)) }, { shareMenu = false; route() }, leadingIcon = { Icon(Icons.Rounded.Directions, null) })
                            DropdownMenuItem({ Text(stringResource(R.string.map_open_yandex)) }, {
                                shareMenu = false
                                open("yandexmaps://maps.yandex.ru/?pt=${wash.longitude},${wash.latitude}&z=17", "https://yandex.ru/maps/?pt=${wash.longitude},${wash.latitude}&z=17")
                            }, leadingIcon = { Icon(Icons.Rounded.Map, null) })
                            DropdownMenuItem({ Text(stringResource(R.string.map_send_link)) }, {
                                shareMenu = false
                                val text = "${wash.name}\n${wash.address}\nhttps://yandex.ru/maps/?pt=${wash.longitude},${wash.latitude}&z=17"
                                val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
                                runCatching { context.startActivity(Intent.createChooser(send, null)) }
                            }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Send, null) })
                        }
                    }
                    LwIconButton(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, stringResource(R.string.map_favorite), onToggleFavorite,
                        tint = if (favorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
            }
            Column(Modifier.offset(y = (-28).dp).clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(MaterialTheme.colorScheme.background)
                .padding(start = 20.dp, end = 20.dp, top = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    WashLogo(wash, 60.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(wash.name, style = MaterialTheme.typography.headlineMedium)
                        Text(wash.address, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    InfoTile(Icons.Rounded.LocalCarWash, stringResource(R.string.ui_posts_value, free, wash.posts), stringResource(R.string.ui_free_now), Modifier.weight(1f), if (free > 0) Tone.SUCCESS else Tone.NEUTRAL)
                    val hours = hoursState(wash.hours, now)
                    InfoTile(Icons.Rounded.Schedule, hours.first, stringResource(hours.second), Modifier.weight(1f), if (hours.third) Tone.SUCCESS else Tone.NEUTRAL)
                    InfoTile(Icons.Rounded.Star, if (wash.reviewCount > 0) "%.1f".format(java.util.Locale.forLanguageTag("ru-RU"), wash.rating) else "—",
                        if (wash.reviewCount > 0) stringResource(R.string.ui_reviews_count, wash.reviewCount) else stringResource(R.string.ui_no_reviews), Modifier.weight(1f), Tone.WARNING)
                }
                LwHeroCard(contentPadding = PaddingValues(20.dp)) {
                    Text(stringResource(R.string.ui_your_bonuses_here), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = .86f))
                    Text(bonuses(bonus), style = MaterialTheme.typography.headlineLarge)
                    Text(stringResource(R.string.wash_loyalty_info, rules.cashbackPercent, rules.maxSpendPercent), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .9f))
                }
                if (wash.description.isNotBlank()) Text(wash.description, style = MaterialTheme.typography.bodyLarge)
                val base = services.filter { !it.extra }
                val extras = services.filter { it.extra }
                if (base.isNotEmpty()) {
                    LwSectionTitle(stringResource(R.string.ui_services_main))
                    LwGroup {
                        base.forEachIndexed { index, service ->
                            if (index > 0) LwDivider()
                            ServiceRow(service, onBook)
                        }
                    }
                }
                if (extras.isNotEmpty()) {
                    LwSectionTitle(stringResource(R.string.ui_services_extra))
                    LwGroup {
                        extras.forEachIndexed { index, service ->
                            if (index > 0) LwDivider()
                            ServiceRow(service, onBook)
                        }
                    }
                }
                val (reviewsState, retryReviews) = rememberReviews(wash.id, loadReviews)
                // Отзыв — только после визита: оплаченная запись или принятый чек в этой мойке.
                val canReview = onSubmitReview != null && user?.role == Role.CLIENT && snapshot.visited(user.id, wash.id)
                ReviewsSection(wash, reviewsState, retryReviews, userId = user?.id, onWrite = if (canReview) { mine -> reviewing = mine ?: NEW_REVIEW } else null)
                reviewing?.let { previous ->
                    ReviewSheet(wash.name, previous.takeIf { it !== NEW_REVIEW }, loading, error, onDismiss = { reviewing = null }) { rating, text ->
                        onSubmitReview?.invoke(rating, text) { reviewing = null; retryReviews() }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        LwBottomBar {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LwButton(stringResource(R.string.ui_route), route, style = LwButtonStyle.SECONDARY, icon = Icons.Rounded.Directions)
                LwButton(stringResource(R.string.book_wash), onBook, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun InfoTile(icon: androidx.compose.ui.graphics.vector.ImageVector, value: String, label: String, modifier: Modifier, tone: Tone = Tone.BRAND) {
    LwCard(modifier, contentPadding = PaddingValues(14.dp), spacing = 8.dp) {
        LwIconTile(icon, tone = tone, size = 34.dp)
        Column {
            Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun ServiceRow(service: Service, onBook: () -> Unit) {
    LwListRow(service.name,
        subtitle = listOf(durationText(service.durationMinutes), service.description).filter { it.isNotBlank() }.joinToString(" · "),
        icon = if (service.extra) Icons.Rounded.AddCircleOutline else Icons.Rounded.WaterDrop, tone = if (service.extra) Tone.NEUTRAL else Tone.BRAND,
        onClick = onBook,
        trailing = { Text((if (service.extra) "+" else "") + money(service.price), style = MaterialTheme.typography.titleMedium) })
}

/** «до 22:00 / открыто» или «до 08:00 / закрыто» вместо обрезанного «08:00–22:00». */
private fun hoursState(hours: String, now: Long): Triple<String, Int, Boolean> {
    val match = Regex("""(\d{1,2}):(\d{2})\s*[–-]\s*(\d{1,2}):(\d{2})""").find(hours)
        ?: return Triple(if (hours.contains("руглосуточно")) "24/7" else hours, R.string.ui_hours_open, true)
    val (oh, om, ch, cm) = match.destructured
    val open = oh.toInt() * 60 + om.toInt()
    val close = ch.toInt() * 60 + cm.toInt()
    val time = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
    val minute = time.hour * 60 + time.minute
    val isOpen = if (close > open) minute in open until close else minute >= open || minute < close
    return if (isOpen) Triple("до $ch:$cm", R.string.ui_hours_open, true) else Triple("до $oh:$om", R.string.ui_hours_closed, false)
}

/** Маркер «новый отзыв» для листа отзыва. */
private val NEW_REVIEW = Review("", "", "", 0, 0, "")
