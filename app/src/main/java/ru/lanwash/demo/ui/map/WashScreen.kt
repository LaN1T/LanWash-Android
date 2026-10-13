package ru.lanwash.demo.ui.map

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.theme.extendedColors

@Composable
fun WashScreen(snapshot: AppSnapshot, washId: String, onBack: () -> Unit, onBook: () -> Unit) {
    val wash = snapshot.washes.find { it.id == washId } ?: return
    val now = rememberAppNow()
    val rules = snapshot.rulesFor(wash.ownerId)
    var reviews by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = { LwTopBar(wash.name, onBack) }, bottomBar = {
        Surface(shadowElevation = 2.dp) {
            Row(Modifier.fillMaxWidth().padding(16.dp)) {
                LwPrimaryButton(stringResource(R.string.book_wash), onBook, Modifier.weight(1f))
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val logo = rememberWashLogo(wash.logoPath)
            val cover = rememberWashLogo(wash.coverPath)
            Box(Modifier.fillMaxWidth().height(140.dp).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                if (cover != null) Image(cover.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (logo != null) Surface(color = Color.White, shape = RoundedCornerShape(16.dp),
                    modifier = if (cover != null) Modifier.align(Alignment.BottomStart).padding(12.dp) else Modifier) {
                    Image(logo.asImageBitmap(), wash.name, Modifier.size(if (cover != null) 56.dp else 110.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                }
                else if (cover == null) Image(painterResource(R.drawable.lw_logo_white), null, Modifier.size(98.dp), colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onPrimary))
            }
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(wash.name, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    LwBadge(if (wash.open) wash.hours else stringResource(R.string.wash_closed), if (wash.open) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.error)
                }
                Text("${wash.address}\n${wash.hours}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (wash.description.isNotBlank()) Text(wash.description, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LwBadge("★ ${wash.rating} · ${wash.reviewCount}")
                    LwBadge(distanceLabel(washDistanceKm(wash)))
                }
                LwBadge(stringResource(R.string.map_posts, snapshot.freePosts(wash, now), wash.posts), MaterialTheme.extendedColors.success)
                LwPanel(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.wash_loyalty_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.wash_loyalty_info, rules.cashbackPercent, rules.maxSpendPercent), style = MaterialTheme.typography.bodyMedium)
                }
                LwSectionTitle(stringResource(R.string.wash_services))
                snapshot.services.filter { it.washId == wash.id && it.enabled }.forEach { service ->
                    LwPanel(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(service.name, style = MaterialTheme.typography.titleMedium)
                                Text(listOf(durationText(service.durationMinutes), service.description).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(money(service.price), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                TextButton({ reviews = !reviews }) { Text(stringResource(R.string.wash_reviews)); Icon(if (reviews) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null) }
                if (reviews) LwPanel(Modifier.fillMaxWidth()) { Text(stringResource(R.string.wash_reviews_text, wash.rating, wash.reviewCount)) }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
