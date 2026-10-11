package ru.lanwash.demo.ui.business

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.theme.extendedColors

@Composable
fun BusinessApplyScreen(
    snapshot: AppSnapshot,
    myIds: Set<String>,
    loading: Boolean,
    error: String?,
    onSubmit: (String, String, String, String, Int, List<WashApplicationService>, String?, List<String>, String, String?, () -> Unit) -> Unit,
    onBack: () -> Unit,
) {
    val mine = snapshot.washApplications.filter { it.id in myIds }.sortedByDescending { it.createdAt }
    var form by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(mine.isEmpty()) { if (mine.isEmpty()) form = true }
    Column(Modifier.fillMaxSize()) {
        LwTopBar(stringResource(R.string.business_apply_title), onBack)
        if (!form) LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { LwPrimaryButton(stringResource(R.string.business_apply_connect), { form = true }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Add) }
            if (mine.isEmpty()) item { LwEmpty(stringResource(R.string.business_apply_empty)) }
            items(mine, key = { it.id }) { application ->
                LwPanel(Modifier.fillMaxWidth()) {
                    Text(application.washName, style = MaterialTheme.typography.titleMedium)
                    LwBadge(applicationStatusText(application.status), when (application.status) {
                        ApplicationStatus.PENDING -> MaterialTheme.extendedColors.warning
                        ApplicationStatus.APPROVED -> MaterialTheme.extendedColors.success
                        ApplicationStatus.REJECTED -> MaterialTheme.colorScheme.error
                    })
                    Text(application.address, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (application.status == ApplicationStatus.APPROVED && application.temporaryPassword.isNotBlank()) {
                        Text(stringResource(R.string.business_apply_approved_hint, application.phone, application.temporaryPassword),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extendedColors.success)
                    }
                    if (application.rejectionReason.isNotBlank()) {
                        Text(stringResource(R.string.business_rejection_reason_value, application.rejectionReason),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        else Column(Modifier.fillMaxSize()) {
            WashApplicationForm(showContactFields = true, loading = loading, error = error,
                onSubmit = { name, phone, washName, address, posts, services, logo, photos, description, cover ->
                    onSubmit(name, phone, washName, address, posts, services, logo, photos, description, cover) { form = false }
                })
            if (mine.isNotEmpty()) TextButton({ form = false }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.business_apply_my_list)) }
        }
    }
}
