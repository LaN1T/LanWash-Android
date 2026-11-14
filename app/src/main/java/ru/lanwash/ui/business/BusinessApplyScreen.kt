package ru.lanwash.ui.business

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.lanwash.R
import ru.lanwash.domain.*
import ru.lanwash.ui.client.displayPhone
import ru.lanwash.ui.components.*

@Composable
fun BusinessApplyScreen(
    snapshot: AppSnapshot,
    myIds: Set<String>,
    loading: Boolean,
    error: String?,
    onSubmit: (String, String, String, String, Int, List<WashApplicationService>, String?, List<String>, String, String?, () -> Unit) -> Unit,
    onBack: () -> Unit,
    /** Пароли, уже выданные сервером по заявкам (только в памяти). */
    credentials: Map<String, OwnerCredentials> = emptyMap(),
    onClaimCredentials: (String) -> Unit = {},
) {
    val mine = snapshot.washApplications.filter { it.id in myIds }.sortedByDescending { it.createdAt }
    var form by rememberSaveable { mutableStateOf(mine.isEmpty()) }
    val context = LocalContext.current
    if (form) {
        WashApplicationForm(showContactFields = true, loading = loading, error = error, title = stringResource(R.string.business_apply_title),
            onBack = { if (mine.isEmpty()) onBack() else form = false },
            onSubmit = { name, phone, washName, address, posts, services, logo, photos, description, cover ->
                onSubmit(name, phone, washName, address, posts, services, logo, photos, description, cover) { form = false }
            })
        return
    }
    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.ui_my_applications), subtitle = stringResource(R.string.ui_my_applications_subtitle), onBack = onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(mine, key = { it.id }) { application ->
                LwCard(spacing = 10.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LwIconTile(Icons.Rounded.Storefront)
                        Column(Modifier.weight(1f)) {
                            Text(application.washName, style = MaterialTheme.typography.titleMedium)
                            Text(application.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    ApplicationStatusBadge(application.status)
                    when (application.status) {
                        ApplicationStatus.PENDING -> Text(stringResource(R.string.ui_application_pending_body), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ApplicationStatus.REJECTED -> if (application.rejectionReason.isNotBlank()) LwNote(stringResource(R.string.business_rejection_reason_value, application.rejectionReason), tone = Tone.ERROR)
                        ApplicationStatus.APPROVED -> {
                            val issued = credentials[application.id]
                            when {
                                // Сервер выдал пароль один раз: он только в памяти, после закрытия приложения его не будет.
                                issued != null -> {
                                    CredentialCard(stringResource(R.string.ui_owner_login), issued.phone, issued.temporaryPassword)
                                    LwNote(stringResource(R.string.ui_owner_password_once), tone = Tone.WARNING, icon = Icons.Rounded.Warning)
                                }
                                // Сервер до версии с одноразовой выдачей присылал пароль в самой заявке.
                                application.temporaryPassword.isNotBlank() -> LwCard(color = MaterialTheme.colorScheme.surfaceContainer, spacing = 4.dp) {
                                    Text(stringResource(R.string.ui_owner_login), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(displayPhone(application.phone), style = MaterialTheme.typography.titleSmall)
                                            Text(application.temporaryPassword, style = MaterialTheme.typography.titleLarge)
                                        }
                                        IconButton({ copySensitive(context, "LanWash", application.temporaryPassword) }) {
                                            Icon(Icons.Rounded.ContentCopy, stringResource(R.string.ui_copy), tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    Text(stringResource(R.string.ui_temp_password_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                application.credentialsReady -> {
                                    Text(stringResource(R.string.ui_owner_password_ready), style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    LwErrorText(error)
                                    LwButton(stringResource(R.string.ui_owner_password_get), { onClaimCredentials(application.id) }, Modifier.fillMaxWidth(),
                                        loading = loading, icon = Icons.Rounded.Key)
                                }
                                // Мойку подал действующий владелец — пароль не нужен.
                                application.existingOwnerId == null -> LwNote(stringResource(R.string.ui_owner_password_unavailable), tone = Tone.NEUTRAL, icon = Icons.Rounded.Info)
                            }
                        }
                    }
                }
            }
        }
        LwBottomBar {
            LwButton(stringResource(R.string.business_apply_connect), { form = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add)
        }
    }
}
