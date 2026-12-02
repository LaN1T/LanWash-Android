package ru.lanwash.ui.business

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.lanwash.domain.*
import ru.lanwash.ui.components.*

@Composable
fun OwnerEngagementScreen(snapshot: AppSnapshot, repository: LanWashRepository, showEvents: Boolean, onMessage: (String) -> Unit, onBack: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var events by remember(showEvents) { mutableStateOf(showEvents) }
    var reviews by remember { mutableStateOf<List<Review>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reply by remember { mutableStateOf<Review?>(null) }
    var unansweredOnly by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try { reviews = repository.ownerReviews() }
        catch (cause: Exception) { error = cause.message }
        loading = false
    }

    val now = rememberAppNow()
    val upcoming = snapshot.appointments.filter { it.status == AppointmentStatus.EXPECTED && it.startAt >= now }.sortedBy { it.startAt }
    val pendingReceipts = snapshot.receiptClaims.filter { it.approved == null }
    val unanswered = reviews.filter { it.replyText.isBlank() }
    val visibleReviews = if (unansweredOnly) unanswered else reviews

    Column(Modifier.fillMaxSize()) {
        LwHeader(if (events) "События" else "Отзывы", subtitle = if (events) "Задачи, записи и сроки по вашей сети" else "Оценки клиентов и публичные ответы владельца", onBack = onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { LwSegmented(listOf(true to "События", false to "Отзывы"), events, { events = it }) }
            item { LwErrorText(error) }
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (events) {
                item { LwSectionTitle("Требует внимания") }
                if (pendingReceipts.isEmpty() && unanswered.isEmpty()) item { LwEmptyState(Icons.AutoMirrored.Rounded.EventNote, "Срочных событий нет", body = "Новые чеки и отзывы без ответа появятся здесь.") }
                if (pendingReceipts.isNotEmpty()) item {
                    LwCard(color = MaterialTheme.colorScheme.primaryContainer, spacing = 4.dp) {
                        Text("Чеки на проверку: ${pendingReceipts.size}", style = MaterialTheme.typography.titleSmall)
                        Text("Сумма: ${money(pendingReceipts.sumOf { it.amount })}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (unanswered.isNotEmpty()) item {
                    LwCard(color = MaterialTheme.colorScheme.primaryContainer, spacing = 4.dp) {
                        Text("Отзывы без ответа: ${unanswered.size}", style = MaterialTheme.typography.titleSmall)
                        Text("Ответьте клиентам публично, когда будет время.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                item { LwSectionTitle("Ближайшие записи") }
                if (upcoming.isEmpty()) item { LwEmptyState(Icons.AutoMirrored.Rounded.EventNote, "Записей нет", body = "Новые записи клиентов появятся здесь.") }
                items(upcoming.take(10), key = { it.id }) { appointment ->
                    val wash = snapshot.washes.find { it.id == appointment.washId }
                    val client = snapshot.users.find { it.id == appointment.userId }
                    LwCard(contentPadding = PaddingValues(16.dp)) {
                        Text("${dateTimeText(appointment.startAt)} · пост ${appointment.post}", style = MaterialTheme.typography.titleSmall)
                        Text("${client?.name ?: "Клиент"} · ${appointment.carTitle} ${appointment.carPlate}", style = MaterialTheme.typography.bodyMedium)
                        Text(wash?.name.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LwChip("Все · ${reviews.size}", !unansweredOnly, { unansweredOnly = false })
                        LwChip("Без ответа · ${unanswered.size}", unansweredOnly, { unansweredOnly = true })
                    }
                }
                if (visibleReviews.isEmpty() && !loading) item { LwEmptyState(Icons.Rounded.RateReview, if (unansweredOnly) "На все отзывы есть ответ" else "Отзывов пока нет", body = "После визитов клиенты смогут оценить ваши мойки.") }
                items(visibleReviews, key = { it.id }) { review ->
                    val wash = snapshot.washes.find { it.id == review.washId }
                    LwCard(contentPadding = PaddingValues(16.dp), spacing = 8.dp) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(review.author, style = MaterialTheme.typography.titleSmall)
                                Text("${dateTimeText(review.createdAt)} · ${wash?.name.orEmpty()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("★ ${review.rating}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        if (review.text.isNotBlank()) Text(review.text, style = MaterialTheme.typography.bodyMedium)
                        if (review.replyText.isNotBlank()) {
                            LwCard(color = MaterialTheme.colorScheme.secondaryContainer, spacing = 4.dp) {
                                Text("Ответ владельца · ${dateTimeText(review.replyAt ?: review.createdAt)}", style = MaterialTheme.typography.labelMedium)
                                Text(review.replyText, style = MaterialTheme.typography.bodyMedium)
                            }
                        } else LwButton("Ответить", { reply = review }, Modifier, LwButtonStyle.SECONDARY)
                        if (review.replyText.isNotBlank()) TextButton({ reply = review }) { Text("Изменить ответ", color = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
        }
    }
    reply?.let { review ->
        ReplySheet(review, repository, { reply = null }, { updated ->
            reviews = reviews.map { if (it.id == updated.id) updated else it }
            reply = null
            onMessage("Ответ опубликован")
        })
    }
}

@Composable
private fun ReplySheet(review: Review, repository: LanWashRepository, onDismiss: () -> Unit, onSaved: (Review) -> Unit) {
    val scope = rememberCoroutineScope()
    var text by remember(review.id) { mutableStateOf(review.replyText) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LwSheet(onDismiss, locked = loading) {
        LwSheetTitle("Публичный ответ владельца", "${review.author} · ${dateTimeText(review.createdAt)}")
        if (review.text.isNotBlank()) Text(review.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LwTextField(text, { text = it.take(1000) }, "Ответ", singleLine = false, minLines = 3)
        LwErrorText(error)
        LwButton("Опубликовать ответ", {
            scope.launch {
                loading = true; error = null
                try { onSaved(repository.replyReview(review.id, text.trim()) ) }
                catch (cause: Exception) { error = cause.message } finally { loading = false }
            }
        }, Modifier.fillMaxWidth(), enabled = text.trim().length >= 2 && !loading, loading = loading)
    }
}
