package ru.lanwash.demo.ui.business

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.SubscriptionPlan
import ru.lanwash.demo.ui.components.*

/** Абонементы сети в программе лояльности: владелец создаёт свои, меняет и снимает с продажи. */
@Composable
internal fun PlansSection(plans: List<SubscriptionPlan>, loading: Boolean, onOpen: (SubscriptionPlan?) -> Unit) {
    val onSale = plans.count { it.active }
    LwCard(spacing = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.plans_title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            LwButton(stringResource(R.string.plans_add), { onOpen(null) }, style = LwButtonStyle.SECONDARY, icon = Icons.Rounded.Add, height = 40.dp,
                enabled = !loading && onSale < SubscriptionPlan.MAX_ACTIVE)
        }
        Text(stringResource(R.string.plans_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (plans.isEmpty()) LwNote(stringResource(R.string.plans_empty), tone = Tone.NEUTRAL, icon = Icons.Rounded.ConfirmationNumber)
        plans.sortedWith(compareByDescending<SubscriptionPlan> { it.active }.thenBy { it.price }).forEach { plan ->
            LwCard(onClick = { if (!loading) onOpen(plan) }, color = MaterialTheme.colorScheme.surfaceContainer, spacing = 4.dp,
                contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(plan.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(money(plan.price), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
                Text(planTerms(plan), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LwStatus(stringResource(if (plan.active) R.string.plans_on_sale else R.string.plans_off_sale), if (plan.active) Tone.SUCCESS else Tone.NEUTRAL)
            }
        }
        if (onSale >= SubscriptionPlan.MAX_ACTIVE) Text(stringResource(R.string.plans_limit), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun planTerms(plan: SubscriptionPlan): String = stringResource(R.string.plans_summary,
    "${plan.visits} ${plural(plan.visits, "мойка", "мойки", "моек")}",
    "${plan.validityDays} ${plural(plan.validityDays, "день", "дня", "дней")}",
    stringResource(R.string.plans_cap_line, money(plan.maxVisitTotal)))

@Composable
internal fun PlanSheet(plan: SubscriptionPlan?, loading: Boolean, error: String?, onDismiss: () -> Unit,
    onSave: (title: String, visits: Int, price: Int, days: Int, cap: Int, active: Boolean) -> Unit) {
    var title by rememberSaveable { mutableStateOf(plan?.title.orEmpty()) }
    var visits by rememberSaveable { mutableStateOf(plan?.visits?.toString() ?: "10") }
    var price by rememberSaveable { mutableStateOf(plan?.price?.toString().orEmpty()) }
    var days by rememberSaveable { mutableStateOf(plan?.validityDays?.toString() ?: "30") }
    var cap by rememberSaveable { mutableStateOf(plan?.maxVisitTotal?.toString() ?: "800") }
    var active by rememberSaveable { mutableStateOf(plan?.active ?: true) }
    val valid = runCatching {
        SubscriptionPlan.validate(title, visits.toIntOrNull() ?: 0, price.toIntOrNull() ?: 0, days.toIntOrNull() ?: 0, cap.toIntOrNull() ?: 0)
    }
    LwSheet(onDismiss, locked = loading) {
        LwSheetTitle(stringResource(if (plan == null) R.string.plans_add else R.string.plans_edit), stringResource(R.string.plans_sold_note),
            Icons.Rounded.ConfirmationNumber)
        LwTextField(title, { title = it.take(60) }, stringResource(R.string.plans_name), enabled = !loading,
            supporting = stringResource(R.string.plans_name_example))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { NumberField(visits, { visits = it.take(3) }, stringResource(R.string.plans_visits), enabled = !loading) }
            Box(Modifier.weight(1f)) { NumberField(price, { price = it.take(6) }, stringResource(R.string.plans_price), enabled = !loading, suffix = "₽") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { NumberField(days, { days = it.take(3) }, stringResource(R.string.plans_days), enabled = !loading) }
            Box(Modifier.weight(1f)) { NumberField(cap, { cap = it.take(6) }, stringResource(R.string.plans_cap), enabled = !loading, suffix = "₽") }
        }
        Text(stringResource(R.string.plans_cap_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (plan != null) LwSwitchRow(stringResource(R.string.plans_on_sale), active, { active = it }, enabled = !loading)
        LwErrorText(error ?: valid.exceptionOrNull()?.message?.takeIf { title.isNotBlank() && price.isNotBlank() })
        LwButton(stringResource(R.string.plans_save), {
            onSave(title.trim(), visits.toInt(), price.toInt(), days.toInt(), cap.toInt(), active)
        }, Modifier.fillMaxWidth(), enabled = valid.isSuccess, loading = loading)
    }
}
