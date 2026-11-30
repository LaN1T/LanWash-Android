package ru.lanwash.ui.business

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.lanwash.domain.*
import ru.lanwash.ui.client.displayPhone
import ru.lanwash.ui.components.*

@Composable
fun AdminInvoicesScreen(snapshot: AppSnapshot, repository: LanWashRepository, onMessage: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var invoices by remember { mutableStateOf<List<NetworkInvoice>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<NetworkInvoice?>(null) }

    fun load() {
        scope.launch {
            loading = true; error = null
            try { invoices = repository.networkInvoices().sortedByDescending { it.createdAt } }
            catch (cause: Exception) { error = cause.message } finally { loading = false }
        }
    }
    LaunchedEffect(Unit) { load() }

    Column(Modifier.fillMaxSize()) {
        LwHeader("Счета за «Сеть»", subtitle = "Проверка оплаты и продление подписки моек")
        LazyColumn(Modifier.weight(1f), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { LwErrorText(error) }
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            if (!loading && invoices.isEmpty()) item { LwEmptyState(Icons.AutoMirrored.Rounded.ReceiptLong, "Счетов пока нет", body = "Заявки владельцев появятся здесь после создания.") }
            items(invoices, key = { it.id }) { invoice ->
                val owner = snapshot.users.find { it.id == invoice.ownerId || it.ownerId == invoice.ownerId }
                LwCard(contentPadding = PaddingValues(16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(if (invoice.period == NetworkPeriod.YEAR) "Годовой счёт" else "Месячный счёт", style = MaterialTheme.typography.titleSmall)
                            Text(dateTimeText(invoice.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(owner?.name ?: "Владелец", style = MaterialTheme.typography.bodyMedium)
                            Text(displayPhone(owner?.phone.orEmpty()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Моек: ${invoice.washCount}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("№ ${invoice.id}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = androidx.compose.ui.Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(money(invoice.amount), style = MaterialTheme.typography.titleMedium)
                            if (invoice.status == "PAID") LwStatus("Оплачен", Tone.SUCCESS)
                            else LwButton("Отметить оплаченным", { selected = invoice }, Modifier, LwButtonStyle.SECONDARY)
                        }
                    }
                }
            }
        }
    }
    selected?.let { invoice ->
        LwConfirmSheet("Подтвердить оплату счёта?", "Счёт на ${money(invoice.amount)}. Срок подписки будет продлён. Нажимайте только после фактического поступления денег.", "Оплата получена", {
            scope.launch {
                loading = true; error = null
                try {
                    repository.markNetworkInvoicePaid(invoice.id)
                    selected = null
                    load()
                    onMessage("Оплата отмечена")
                } catch (cause: Exception) { error = cause.message } finally { loading = false }
            }
        }, { selected = null }, loading = loading, error = error)
    }
}
