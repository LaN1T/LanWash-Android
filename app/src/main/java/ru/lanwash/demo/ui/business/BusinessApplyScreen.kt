@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.lanwash.demo.ui.business

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.auth.PhoneField
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.map.washLogoPin
import ru.lanwash.demo.ui.theme.extendedColors

private class ServiceInput(name: String = "", price: String = "") {
    var name by mutableStateOf(name)
    var price by mutableStateOf(price)
    var description by mutableStateOf("")
    var extra by mutableStateOf(false)
}

private suspend fun copyToStorage(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val directory = File(context.filesDir, "wash_applications")
    check(directory.isDirectory || directory.mkdirs()) { "Не удалось создать папку для фотографии" }
    val target = File(directory, "${UUID.randomUUID()}.image")
    val input = context.contentResolver.openInputStream(uri) ?: error("Не удалось прочитать фотографию")
    input.use { source -> target.outputStream().use { source.copyTo(it) } }
    target.absolutePath
}

@Composable
private fun ApplicationPhoto(path: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(path) }
    }
    val image = bitmap
    if (image != null) Image(image.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Image, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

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
        else BusinessApplyForm(loading, error,
            onSubmit = { name, phone, washName, address, posts, services, logo, photos, description, cover ->
                onSubmit(name, phone, washName, address, posts, services, logo, photos, description, cover) { form = false }
            },
            onList = if (mine.isNotEmpty()) ({ form = false }) else null)
    }
}

@Composable
private fun BusinessApplyForm(
    loading: Boolean,
    error: String?,
    onSubmit: (String, String, String, String, Int, List<WashApplicationService>, String?, List<String>, String, String?) -> Unit,
    onList: (() -> Unit)?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var washName by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var posts by rememberSaveable { mutableStateOf("") }
    val services = remember { mutableStateListOf(ServiceInput()) }
    var logoPath by remember { mutableStateOf<String?>(null) }
    var cropSource by remember { mutableStateOf<android.net.Uri?>(null) }
    var description by rememberSaveable { mutableStateOf("") }
    var coverPath by remember { mutableStateOf<String?>(null) }
    val photoPaths = remember { mutableStateListOf<String>() }
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) cropSource = uri
    }
    val photosPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        scope.launch { uris.forEach { uri -> runCatching { photoPaths += copyToStorage(context, uri) } } }
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch { runCatching { coverPath = copyToStorage(context, uri) } }
    }
    val servicesValid = services.any { it.name.trim().isNotEmpty() && it.price.toIntOrNull()?.let { price -> price > 0 } == true }
    val valid = name.trim().length >= 2 && phone.length == 10 && washName.trim().length >= 2 &&
        address.trim().length >= 5 && posts.toIntOrNull()?.let { it in 1..20 } == true && servicesValid
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.business_apply_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!error.isNullOrBlank()) Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)) {
            Text(error, Modifier.fillMaxWidth().padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
        }
        OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), enabled = !loading, singleLine = true,
            label = { Text(stringResource(R.string.business_apply_contact_name)) }, leadingIcon = { Icon(Icons.Outlined.PersonOutline, null) }, shape = RoundedCornerShape(14.dp))
        PhoneField(phone, { phone = it }, enabled = !loading)
        OutlinedTextField(washName, { washName = it.take(80) }, Modifier.fillMaxWidth(), enabled = !loading, singleLine = true,
            label = { Text(stringResource(R.string.business_wash_name)) }, shape = RoundedCornerShape(14.dp))
        OutlinedTextField(address, { address = it.take(160) }, Modifier.fillMaxWidth(), enabled = !loading, minLines = 2, maxLines = 3,
            label = { Text(stringResource(R.string.business_wash_address)) }, shape = RoundedCornerShape(14.dp))
        OutlinedTextField(posts, { posts = it.filter(Char::isDigit).take(2) }, Modifier.fillMaxWidth(), enabled = !loading, singleLine = true,
            label = { Text(stringResource(R.string.business_wash_post_count)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(14.dp))
        OutlinedTextField(description, { description = it.take(500) }, Modifier.fillMaxWidth(), enabled = !loading, minLines = 2, maxLines = 5,
            label = { Text(stringResource(R.string.business_apply_description)) }, shape = RoundedCornerShape(14.dp))
        LwSectionTitle(stringResource(R.string.business_apply_cover))
        if (coverPath != null) {
            ApplicationPhoto(coverPath!!, Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(12.dp)))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton({ coverPicker.launch("image/*") }, enabled = !loading, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Outlined.AddPhotoAlternate, null); Spacer(Modifier.width(8.dp))
                Text(stringResource(if (coverPath == null) R.string.business_apply_cover_add else R.string.business_apply_cover_change))
            }
            if (coverPath != null) TextButton(onClick = { coverPath = null }, enabled = !loading) {
                Text(stringResource(R.string.business_apply_photo_remove))
            }
        }
        LwSectionTitle(stringResource(R.string.business_apply_services))
        services.forEachIndexed { index, service ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(service.name, { service.name = it.take(60) }, Modifier.weight(1f), enabled = !loading, singleLine = true,
                    label = { Text(stringResource(R.string.business_apply_service_name)) }, shape = RoundedCornerShape(12.dp))
                OutlinedTextField(service.price, { service.price = it.filter(Char::isDigit).take(6) }, Modifier.width(110.dp), enabled = !loading, singleLine = true,
                    label = { Text(stringResource(R.string.business_price_rubles)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(12.dp))
                IconButton(onClick = { if (services.size > 1) services.removeAt(index) }, enabled = !loading && services.size > 1) {
                    Icon(Icons.Outlined.Close, stringResource(R.string.business_apply_service_remove))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(service.description, { service.description = it.take(120) }, Modifier.weight(1f), enabled = !loading, singleLine = true,
                    label = { Text(stringResource(R.string.business_apply_service_description)) }, shape = RoundedCornerShape(12.dp))
                FilterChip(selected = service.extra, onClick = { service.extra = !service.extra }, enabled = !loading,
                    label = { Text(stringResource(R.string.business_apply_service_extra)) })
            }
        }
        OutlinedButton({ services += ServiceInput() }, Modifier.fillMaxWidth(), enabled = !loading, shape = RoundedCornerShape(12.dp)) {
            Icon(Icons.Outlined.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.business_apply_service_add))
        }
        LwSectionTitle(stringResource(R.string.business_apply_logo))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (logoPath != null) ApplicationPhoto(logoPath!!, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
            OutlinedButton({ logoPicker.launch("image/*") }, enabled = !loading, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Outlined.AddPhotoAlternate, null); Spacer(Modifier.width(8.dp))
                Text(stringResource(if (logoPath == null) R.string.business_apply_logo_add else R.string.business_apply_logo_change))
            }
            if (logoPath != null) IconButton(onClick = { logoPath = null }, enabled = !loading) {
                Icon(Icons.Outlined.Close, stringResource(R.string.business_apply_photo_remove))
            }
        }
        val logoBitmap = rememberWashLogo(logoPath)
        if (logoBitmap != null) {
            val density = LocalDensity.current.density
            val pin = remember(logoBitmap) { washLogoPin(logoBitmap, 64, density) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(pin.asImageBitmap(), null, Modifier.size(64.dp))
                Text(stringResource(R.string.business_apply_pin_preview), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LwSectionTitle(stringResource(R.string.business_apply_photos))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            photoPaths.forEach { path ->
                Box {
                    ApplicationPhoto(path, Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)))
                    IconButton(onClick = { photoPaths -= path }, enabled = !loading, modifier = Modifier.align(Alignment.TopEnd).size(24.dp)) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.business_apply_photo_remove), tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        OutlinedButton({ photosPicker.launch("image/*") }, Modifier.fillMaxWidth(), enabled = !loading, shape = RoundedCornerShape(12.dp)) {
            Icon(Icons.Outlined.AddPhotoAlternate, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.business_apply_photos_add))
        }
        Text(stringResource(R.string.business_apply_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LwPrimaryButton(stringResource(if (loading) R.string.client_loading else R.string.business_apply_submit), {
            onSubmit(name.trim(), "+7$phone", washName.trim(), address.trim(), posts.toInt(),
                services.mapNotNull { service ->
                    val price = service.price.toIntOrNull()
                    if (service.name.trim().isNotEmpty() && price != null && price > 0)
                        WashApplicationService(service.name.trim(), price, service.description.trim(), service.extra) else null
                }, logoPath, photoPaths.toList(), description.trim(), coverPath)
        }, Modifier.fillMaxWidth(), enabled = valid && !loading)
        if (onList != null) TextButton(onList, Modifier.fillMaxWidth()) { Text(stringResource(R.string.business_apply_my_list)) }
        Spacer(Modifier.height(16.dp))
    }
    cropSource?.let { uri ->
        LogoCropDialog(uri, onDismiss = { cropSource = null }, onDone = { path -> logoPath = path; cropSource = null })
    }
}
