package ru.lanwash.ui.map

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.StarHalf
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.CancellationException
import ru.lanwash.R
import ru.lanwash.domain.Review
import ru.lanwash.domain.Wash
import ru.lanwash.domain.WashTime
import ru.lanwash.ui.components.*
import ru.lanwash.ui.theme.extendedColors

/** Состояние блока отзывов: загрузка → список (может быть пустым) или ошибка с повтором. */
sealed interface ReviewsState {
    data object Loading : ReviewsState
    data object Failed : ReviewsState
    data class Loaded(val reviews: List<Review>) : ReviewsState
}

/** Загружает отзывы мойки; второй элемент — повтор после ошибки. */
@Composable
fun rememberReviews(washId: String, load: suspend (String) -> List<Review>): Pair<ReviewsState, () -> Unit> {
    var attempt by remember { mutableIntStateOf(0) }
    val state by produceState<ReviewsState>(ReviewsState.Loading, washId, attempt) {
        value = ReviewsState.Loading
        value = try { ReviewsState.Loaded(load(washId)) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { ReviewsState.Failed }
    }
    return state to { attempt++ }
}

private const val COLLAPSED_COUNT = 3

/** [onWrite] — клиент был в мойке и может оставить или изменить свой отзыв; null — кнопки нет. */
@Composable
fun ReviewsSection(wash: Wash, state: ReviewsState, onRetry: () -> Unit, modifier: Modifier = Modifier, userId: String? = null,
    onWrite: ((Review?) -> Unit)? = null) {
    var showAll by rememberSaveable(wash.id) { mutableStateOf(false) }
    Column(modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val total = (state as? ReviewsState.Loaded)?.reviews?.size ?: 0
        val mine = (state as? ReviewsState.Loaded)?.reviews?.find { userId != null && it.userId == userId }
        LwSectionTitle(stringResource(R.string.wash_reviews),
            action = if (total > COLLAPSED_COUNT) stringResource(if (showAll) R.string.ui_reviews_collapse else R.string.ui_reviews_all, total) else null,
            onAction = { showAll = !showAll })
        if (wash.reviewCount > 0) RatingSummary(wash)
        if (onWrite != null && state is ReviewsState.Loaded) LwButton(stringResource(if (mine == null) R.string.review_leave else R.string.review_edit),
            { onWrite(mine) }, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY, icon = Icons.Rounded.RateReview, height = 48.dp)
        when (state) {
            ReviewsState.Loading -> repeat(2) { ReviewSkeleton() }
            ReviewsState.Failed -> LwCard(spacing = 10.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LwIconTile(Icons.Rounded.CloudOff, tone = Tone.ERROR)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ui_reviews_error_title), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.ui_reviews_error_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                LwButton(stringResource(R.string.ui_retry), onRetry, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY, icon = Icons.Rounded.Refresh, height = 46.dp)
            }
            is ReviewsState.Loaded -> if (state.reviews.isEmpty()) LwCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LwIconTile(Icons.Rounded.Forum, tone = Tone.NEUTRAL)
                    Text(stringResource(R.string.ui_reviews_empty), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                }
            } else {
                // Свой отзыв — первым, чтобы клиент видел, что он опубликован.
                val ordered = listOfNotNull(mine) + state.reviews.filter { it.id != mine?.id }
                val visible = if (showAll) ordered else ordered.take(COLLAPSED_COUNT)
                visible.forEach { ReviewCard(it, mine = it.id == mine?.id) }
            }
        }
    }
}

@Composable
private fun RatingSummary(wash: Wash) {
    val ratingText = "%.1f".format(Locale.forLanguageTag("ru-RU"), wash.rating)
    LwCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(ratingText, style = MaterialTheme.typography.headlineLarge)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Stars(wash.rating, 18.dp)
                Text(stringResource(R.string.ui_ratings_total, wash.reviewCount, plural(wash.reviewCount, "оценка", "оценки", "оценок")),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ReviewCard(review: Review, mine: Boolean = false) {
    var expanded by rememberSaveable(review.id) { mutableStateOf(false) }
    var overflows by remember(review.id) { mutableStateOf(false) }
    LwCard(spacing = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Text(initials(review.author), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(review.author, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(reviewDate(review.createdAt), stringResource(R.string.review_mine).takeIf { mine }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Stars(review.rating.toDouble(), 16.dp)
        }
        if (review.text.isNotBlank()) Text(review.text, style = MaterialTheme.typography.bodyMedium, maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow })
        if (overflows || expanded) Text(stringResource(if (expanded) R.string.ui_reviews_less else R.string.ui_reviews_more),
            Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { expanded = !expanded }.padding(vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        if (review.replyText.isNotBlank()) {
            LwCard(color = MaterialTheme.colorScheme.secondaryContainer, spacing = 4.dp) {
                Text(stringResource(R.string.review_owner_reply), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(review.replyText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
}

@Composable
private fun Stars(rating: Double, size: Dp) {
    val description = stringResource(R.string.ui_reviews_stars, "%.1f".format(Locale.forLanguageTag("ru-RU"), rating).removeSuffix(",0"))
    Row(Modifier.semantics { contentDescription = description }, horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        repeat(5) { index ->
            // 4,8 — пять звёзд, 4,5 — четыре с половиной, 4,2 — четыре.
            val icon = when {
                rating >= index + .75 -> Icons.Rounded.Star
                rating >= index + .25 -> Icons.AutoMirrored.Rounded.StarHalf
                else -> Icons.Rounded.StarBorder
            }
            Icon(icon, null, Modifier.size(size),
                tint = if (icon == Icons.Rounded.StarBorder) MaterialTheme.colorScheme.outline else MaterialTheme.extendedColors.warning)
        }
    }
}

@Composable
private fun ReviewSkeleton() {
    val pulse by rememberInfiniteTransition(label = "reviews-skeleton")
        .animateFloat(.35f, .8f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha")
    val placeholder = MaterialTheme.colorScheme.surfaceContainerHighest
    LwCard(Modifier.alpha(pulse).semantics { contentDescription = "" }, spacing = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(placeholder))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth(.45f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(placeholder))
                Box(Modifier.fillMaxWidth(.3f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(placeholder))
            }
        }
        Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(placeholder))
        Box(Modifier.fillMaxWidth(.7f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(placeholder))
    }
}

/** Оценка звёздами и текст отзыва; [previous] — свой прежний отзыв, его можно изменить. */
@Composable
fun ReviewSheet(washName: String, previous: Review?, loading: Boolean, error: String?, onDismiss: () -> Unit, onSend: (Int, String) -> Unit) {
    var rating by rememberSaveable { mutableIntStateOf(previous?.rating ?: 0) }
    var text by rememberSaveable { mutableStateOf(previous?.text.orEmpty()) }
    LwSheet(onDismiss, locked = loading) {
        LwSheetTitle(stringResource(R.string.review_title), washName + "\n" + stringResource(R.string.review_body), Icons.Rounded.RateReview)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            (1..5).forEach { value ->
                val label = stringResource(R.string.review_star, value)
                Icon(if (value <= rating) Icons.Rounded.Star else Icons.Rounded.StarBorder, label,
                    Modifier.size(52.dp).clip(CircleShape).clickable(enabled = !loading, role = Role.Button) { rating = value }.padding(6.dp),
                    tint = if (value <= rating) MaterialTheme.extendedColors.warning else MaterialTheme.colorScheme.outline)
            }
        }
        LwTextField(text, { text = it.take(1000) }, stringResource(R.string.review_text), enabled = !loading, singleLine = false, minLines = 3)
        LwErrorText(error)
        LwButton(stringResource(R.string.review_send), { onSend(rating, text.trim()) }, Modifier.fillMaxWidth(), enabled = rating in 1..5, loading = loading)
    }
}

/** «Мария Иванова» → «МИ», «Алексей» → «А». */
internal fun initials(name: String): String =
    name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "•" }

private val reviewDateFormat = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru-RU"))

@Composable
private fun reviewDate(time: Long): String {
    val now = rememberAppNow()
    val date = Instant.ofEpochMilli(time).atZone(WashTime.zone).toLocalDate()
    val days = ChronoUnit.DAYS.between(date, Instant.ofEpochMilli(now).atZone(WashTime.zone).toLocalDate())
    return when {
        days <= 0L -> stringResource(R.string.ui_today)
        days == 1L -> stringResource(R.string.ui_yesterday)
        days < 7L -> stringResource(R.string.ui_days_ago, days.toInt(), plural(days.toInt(), "день", "дня", "дней"))
        else -> date.format(reviewDateFormat)
    }
}
