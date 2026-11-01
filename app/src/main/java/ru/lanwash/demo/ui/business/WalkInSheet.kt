package ru.lanwash.demo.ui.business

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.client.availableSubscriptionVisits
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.theme.extendedColors

/**
 * Визит без записи по личному QR клиента: кассир выбирает услуги, списание бонусов или абонемент и способ оплаты.
 * Кешбэк начисляется так же, как за визит по записи, — это главная выгода клиента.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WalkInSheet(snapshot: AppSnapshot, clientId: String, loading: Boolean, error: String?, onDismiss: () -> Unit,
    onConfirm: (serviceIds: List<String>, bonusSpend: Int, channel: PaymentChannel, subscriptionId: String?) -> Unit,
    onActivateSubscription: (planId: String, channel: PaymentChannel) -> Unit = { _, _ -> }) {
    val user = snapshot.currentUser ?: return
    val wash = snapshot.washes.find { it.id == user.washId } ?: return
    val client = snapshot.users.find { it.id == clientId } ?: return
    val now = rememberAppNow()
    val services = snapshot.services.filter { it.washId == wash.id && it.enabled }
    var baseId by rememberSaveable { mutableStateOf(services.firstOrNull { !it.extra }?.id) }
    var extras by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var spend by rememberSaveable { mutableStateOf(false) }
    var useSubscription by rememberSaveable { mutableStateOf(false) }
    var channel by rememberSaveable { mutableStateOf(PaymentChannel.CASHIER) }
    val selected = services.filter { it.id == baseId || it.id in extras }
    val total = selected.sumOf { it.price }
    val rules = snapshot.rulesFor(wash.ownerId)
    val available = snapshot.availableBonusBalance(client.id, wash.ownerId, now)
    val maxSpend = BonusEngine.maxSpend(total, available, rules)
    val subscription = snapshot.subscriptions.filter { it.userId == client.id && it.ownerId == wash.ownerId && it.expiresAt > now &&
        availableSubscriptionVisits(snapshot, it) > 0 }.minByOrNull { it.expiresAt }
    val subscriptionFits = subscription != null && extras.isEmpty() && total in 1..subscription.maxVisitTotal
    val bySubscription = useSubscription && subscriptionFits
    val bonusSpend = if (spend && !bySubscription) maxSpend else 0
    val cashback = if (bySubscription) 0 else BonusEngine.cashback(total, bonusSpend, rules)
    val plans = snapshot.subscriptionPlans.filter { it.ownerId == wash.ownerId && it.active }
    var planId by rememberSaveable { mutableStateOf(plans.firstOrNull()?.id.orEmpty()) }
    LwSheet(onDismiss, locked = loading) {
        LwSheetTitle(stringResource(R.string.walkin_title), stringResource(R.string.walkin_body, client.name, bonuses(available)), Icons.Rounded.PersonPin)
        Text(stringResource(R.string.walkin_services), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            services.filter { !it.extra }.forEach { service ->
                LwChip(service.name + " · " + money(service.price), service.id == baseId, { baseId = service.id }, enabled = !loading)
            }
        }
        if (services.any { it.extra }) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            services.filter { it.extra }.forEach { service ->
                LwChip("+ " + service.name + " · " + money(service.price), service.id in extras,
                    { extras = if (service.id in extras) extras - service.id else extras + service.id }, enabled = !loading)
            }
        }
        if (subscription != null) LwSwitchRow(stringResource(R.string.walkin_subscription), bySubscription, { useSubscription = it },
            subtitle = stringResource(R.string.walkin_subscription_hint, subscription.title, availableSubscriptionVisits(snapshot, subscription),
                money(subscription.maxVisitTotal)), enabled = !loading && subscriptionFits, icon = Icons.Rounded.CardMembership)
        if (!bySubscription && available > 0) LwSwitchRow(stringResource(R.string.walkin_spend), spend && maxSpend > 0, { spend = it },
            subtitle = stringResource(R.string.walkin_spend_hint, bonuses(maxSpend)), enabled = !loading && maxSpend > 0, icon = Icons.Rounded.Redeem)
        if (!bySubscription) {
            Text(stringResource(R.string.walkin_channel), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(PaymentChannel.CASHIER, PaymentChannel.CASH, PaymentChannel.CASHIER_CARD).forEach { option ->
                    LwChip(option.title, option == channel, { channel = option }, enabled = !loading)
                }
            }
        }
        LwCard(color = MaterialTheme.colorScheme.surfaceContainer, spacing = 8.dp) {
            selected.forEach { LwKeyValue(it.name, money(it.price)) }
            if (bonusSpend > 0) LwKeyValue(stringResource(R.string.ui_paid_with_bonuses), "−" + number(bonusSpend),
                valueColor = MaterialTheme.extendedColors.success)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (bySubscription) LwKeyValue(stringResource(R.string.business_subscription_payment), stringResource(R.string.ui_one_visit), emphasized = true)
            else {
                Text(stringResource(R.string.ui_to_collect_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(money(total - bonusSpend), style = MaterialTheme.typography.displaySmall)
                if (cashback > 0) LwStatus(stringResource(R.string.ui_client_gets, bonuses(cashback)), Tone.SUCCESS, icon = Icons.Rounded.AutoAwesome)
            }
        }
        LwErrorText(error)
        LwButton(if (bySubscription) stringResource(R.string.walkin_confirm_subscription) else stringResource(R.string.walkin_confirm, money(total - bonusSpend)),
            { onConfirm(selected.map { it.id }, bonusSpend, channel, subscription?.id?.takeIf { bySubscription }) }, Modifier.fillMaxWidth(),
            enabled = baseId != null && total > 0, loading = loading, height = 58.dp)
        if (plans.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(stringResource(R.string.subscription_sell), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                plans.forEach { plan ->
                    LwChip(plan.title + " · " + money(plan.price), plan.id == planId, { planId = plan.id }, enabled = !loading)
                }
            }
            val plan = plans.find { it.id == planId }
            LwButton(stringResource(R.string.subscription_sell_received, money(plan?.price ?: 0)),
                { if (plan != null) onActivateSubscription(plan.id, channel) }, Modifier.fillMaxWidth(),
                LwButtonStyle.SECONDARY, enabled = plan != null && !loading, height = 50.dp)
        }
        LwButton(stringResource(R.string.business_cancel), onDismiss, Modifier.fillMaxWidth(), LwButtonStyle.GHOST, enabled = !loading)
    }
}
