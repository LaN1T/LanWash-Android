package ru.lanwash.demo.ui.business

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.theme.extendedColors
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val russian: Locale = Locale.forLanguageTag("ru-RU")

internal val screenPadding: PaddingValues get() = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)

@Composable
internal fun NavigationRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    LwPanel(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun Metric(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun NumberField(value: String, onValue: (String) -> Unit, label: String, supporting: String? = null, enabled: Boolean = true) {
    OutlinedTextField(value, { onValue(it.filter(Char::isDigit).take(7)) }, Modifier.fillMaxWidth(), enabled = enabled, singleLine = true,
        label = { Text(label) }, supportingText = supporting?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(12.dp))
}

@Composable
internal fun PublicationBadge(published: Boolean) {
    LwBadge(stringResource(if (published) R.string.business_published else R.string.business_draft), if (published) MaterialTheme.extendedColors.success else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun AppointmentBadge(status: AppointmentStatus) {
    LwBadge(stringResource(when (status) {
        AppointmentStatus.EXPECTED -> R.string.business_status_expected
        AppointmentStatus.COMPLETED -> R.string.business_status_completed
        AppointmentStatus.CANCELLED -> R.string.business_status_cancelled
    }), when (status) { AppointmentStatus.EXPECTED -> MaterialTheme.extendedColors.warning; AppointmentStatus.COMPLETED -> MaterialTheme.extendedColors.success; AppointmentStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant })
}

@Composable
internal fun washTypeText(type: WashType): String = stringResource(when (type) {
    WashType.SELF_SERVICE -> R.string.business_type_self
    WashType.CLASSIC -> R.string.business_type_classic
    WashType.COMBINED -> R.string.business_type_combined
})

@Composable
internal fun applicationStatusText(status: ApplicationStatus): String = stringResource(when (status) {
    ApplicationStatus.PENDING -> R.string.business_application_pending
    ApplicationStatus.APPROVED -> R.string.business_application_approved
    ApplicationStatus.REJECTED -> R.string.business_application_rejected
})

@Composable
internal fun operationTypeText(type: OperationType): String = stringResource(when (type) {
    OperationType.PAYMENT -> R.string.business_operation_payment
    OperationType.CASHBACK -> R.string.business_operation_cashback
    OperationType.SPEND -> R.string.business_operation_spend
    OperationType.EXPIRED -> R.string.business_operation_expired
    OperationType.TOP_UP -> R.string.business_operation_topup
})

internal fun localDate(timestamp: Long): LocalDate = Instant.ofEpochMilli(timestamp).atZone(WashTime.zone).toLocalDate()
internal fun timeText(timestamp: Long): String = Instant.ofEpochMilli(timestamp).atZone(WashTime.zone).format(DateTimeFormatter.ofPattern("HH:mm", russian))
internal fun dateText(timestamp: Long): String = Instant.ofEpochMilli(timestamp).atZone(WashTime.zone).format(DateTimeFormatter.ofPattern("d MMMM yyyy", russian))
internal fun dateTimeText(timestamp: Long): String = Instant.ofEpochMilli(timestamp).atZone(WashTime.zone).format(DateTimeFormatter.ofPattern("d MMM, HH:mm", russian))
