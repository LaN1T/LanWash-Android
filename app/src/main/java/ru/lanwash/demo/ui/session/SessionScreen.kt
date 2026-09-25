package ru.lanwash.demo.ui.session

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.components.*

@Composable
fun SessionScreen(snapshot: AppSnapshot, onBack: () -> Unit, onTopUp: (String, Int) -> Unit, onFinish: (String) -> Unit, onVisits: () -> Unit, loading: Boolean = false) {
    val session = snapshot.currentUserId?.let { snapshot.activeSession(it) }
    var lastSessionId by rememberSaveable { mutableStateOf(session?.id) }
    LaunchedEffect(session?.id) { if (session != null) lastSessionId = session.id }
    var confirm by remember { mutableStateOf(false) }
    var program by rememberSaveable { mutableIntStateOf(0) }
    val now = rememberAppNow()
    Scaffold(topBar = { LwTopBar(stringResource(R.string.session_title), onBack) }) { padding ->
        if (session == null) {
            Column(Modifier.padding(padding).fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(20.dp)); Text(stringResource(R.string.session_done), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(12.dp)); Text(stringResource(R.string.session_done_text))
                snapshot.sessions.find { it.id == lastSessionId && it.status == SessionStatus.FINISHED }?.let { finished ->
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.session_result_amount, money(finished.balance - finished.bonusSpend)))
                    Text(stringResource(R.string.session_result_cashback, finished.cashback))
                    val minutes = ((finished.finishedAt ?: now) - finished.startedAt).coerceAtLeast(0) / 60_000
                    Text(stringResource(R.string.session_result_minutes, minutes))
                }
                Spacer(Modifier.height(32.dp)); LwPrimaryButton(stringResource(R.string.nav_visits), onVisits, Modifier.fillMaxWidth())
            }
        } else {
            val wash = snapshot.washes.find { it.id == session.washId }
            LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                item {
                    Text(stringResource(R.string.session_post, session.post, wash?.name.orEmpty()), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp)); Text(stringResource(R.string.session_demo), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item { LwPanel(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.session_elapsed), style = MaterialTheme.typography.labelLarge)
                    val seconds = ((now - session.startedAt) / 1000).coerceAtLeast(0)
                    Text("%02d:%02d".format(seconds / 60, seconds % 60), style = MaterialTheme.typography.displayLarge)
                    HorizontalDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.session_balance)); Text(money(session.balance), style = MaterialTheme.typography.titleLarge)
                    }
                } }
                item {
                    LwSectionTitle(stringResource(R.string.session_programs))
                    Spacer(Modifier.height(12.dp))
                    val programs = remember { listOf(R.string.session_foam to Icons.Outlined.BubbleChart, R.string.session_water to Icons.Outlined.WaterDrop,
                        R.string.session_wax to Icons.Outlined.AutoAwesome, R.string.session_osmosis to Icons.Outlined.Waves) }
                    programs.chunked(2).forEachIndexed { row, values ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            values.forEachIndexed { index, (text, icon) ->
                                val selected = row * 2 + index == program
                                Surface(onClick = { program = row * 2 + index }, Modifier.weight(1f).height(100.dp), shape = RoundedCornerShape(14.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                        Icon(icon, null, tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(Modifier.height(8.dp)); Text(stringResource(text), style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
                item { LwPrimaryButton(stringResource(R.string.session_top_up), { onTopUp(session.id, 200) }, Modifier.fillMaxWidth(), enabled = !loading, icon = Icons.Outlined.Add) }
                item { OutlinedButton({ confirm = true }, Modifier.fillMaxWidth().height(52.dp), enabled = !loading, shape = RoundedCornerShape(12.dp)) { Text(stringResource(R.string.session_finish)) } }
            }
        }
    }
    if (confirm && session != null) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(stringResource(R.string.session_confirm_title)) },
        text = { Text(stringResource(R.string.session_confirm)) }, confirmButton = { TextButton({ confirm = false; onFinish(session.id) }) { Text(stringResource(R.string.session_finish)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.cancel)) } })
}
