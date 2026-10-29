package ru.lanwash.demo.ui.business

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.client.displayPhone
import ru.lanwash.demo.ui.components.*
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val russian: Locale = Locale.forLanguageTag("ru-RU")

internal val screenPadding: PaddingValues get() = ScreenPadding

@Composable
internal fun NavigationRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    LwCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp)) {
        LwListRow(title, subtitle = subtitle, icon = icon, onClick = onClick)
    }
}

@Composable
internal fun Metric(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

@Composable
internal fun NumberField(value: String, onValue: (String) -> Unit, label: String, supporting: String? = null, enabled: Boolean = true, suffix: String? = null,
    isError: Boolean = false) {
    LwTextField(value, { onValue(it.filter(Char::isDigit).take(7)) }, label, enabled = enabled, supporting = supporting, suffix = suffix, isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
internal fun PublicationBadge(published: Boolean) {
    if (published) LwStatus(stringResource(R.string.business_published), Tone.SUCCESS, icon = Icons.Rounded.Public)
    else LwStatus(stringResource(R.string.business_draft), Tone.NEUTRAL, icon = Icons.Rounded.VisibilityOff)
}

@Composable
internal fun AppointmentBadge(status: AppointmentStatus) {
    when (status) {
        AppointmentStatus.EXPECTED -> LwStatus(stringResource(R.string.business_status_expected), Tone.WARNING, icon = Icons.Rounded.Schedule)
        AppointmentStatus.COMPLETED -> LwStatus(stringResource(R.string.business_status_completed), Tone.SUCCESS, icon = Icons.Rounded.Check)
        AppointmentStatus.CANCELLED -> LwStatus(stringResource(R.string.business_status_cancelled), Tone.NEUTRAL, icon = Icons.Rounded.Close)
    }
}

@Composable
internal fun ApplicationStatusBadge(status: ApplicationStatus) {
    LwStatus(applicationStatusText(status), when (status) {
        ApplicationStatus.PENDING -> Tone.WARNING
        ApplicationStatus.APPROVED -> Tone.SUCCESS
        ApplicationStatus.REJECTED -> Tone.ERROR
    })
}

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

/** Логин и выданный пароль с кнопкой копирования: владельцу при одобрении заявки и сотруднику при создании аккаунта. */
@Composable
internal fun CredentialCard(title: String, phone: String, password: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LwCard(color = MaterialTheme.colorScheme.surfaceContainer, spacing = 4.dp) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(displayPhone(phone), style = MaterialTheme.typography.titleSmall)
                Text(password, style = MaterialTheme.typography.titleMedium)
            }
            IconButton({ copySensitive(context, "LanWash", password) }) {
                Icon(Icons.Rounded.ContentCopy, stringResource(R.string.ui_copy), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
