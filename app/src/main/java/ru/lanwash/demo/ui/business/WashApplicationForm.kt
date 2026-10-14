@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.lanwash.demo.ui.business

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.lanwash.demo.R
import ru.lanwash.demo.domain.*
import ru.lanwash.demo.ui.auth.PhoneField
import ru.lanwash.demo.ui.components.*
import ru.lanwash.demo.ui.map.washLogoPin

internal class ServiceInput(name: String = "", price: String = "", duration: String = "40", extra: Boolean = false) {
    var name by mutableStateOf(name)
    var price by mutableStateOf(price)
    var description by mutableStateOf("")
    var duration by mutableStateOf(duration)
    var extra by mutableStateOf(extra)
    val valid: Boolean get() = name.trim().isNotEmpty() && price.toIntOrNull()?.let { it in 1..100_000 } == true && duration.toIntOrNull()?.let { it in 5..480 } == true
}

@Composable
internal fun ApplicationPhoto(path: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<android.graphics.Bitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
    }
    val image = bitmap
    if (image != null) Image(image.asImageBitmap(), null, modifier, contentScale = ContentScale.Crop)
    else Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Image, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Мастер подключения мойки. Контакты спрашиваем только у гостя: у владельца они уже есть в профиле. */
@Composable
fun WashApplicationForm(
    showContactFields: Boolean,
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    title: String,
    onSubmit: (String, String, String, String, Int, List<WashApplicationService>, String?, List<String>, String, String?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var washName by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var posts by rememberSaveable { mutableIntStateOf(2) }
    var description by rememberSaveable { mutableStateOf("") }
    val services = remember { mutableStateListOf(ServiceInput()) }
    var logoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var coverPath by rememberSaveable { mutableStateOf<String?>(null) }
    var cropSource by remember { mutableStateOf<android.net.Uri?>(null) }
    var coverCropSource by remember { mutableStateOf<android.net.Uri?>(null) }
    var photoPaths by rememberSaveable { mutableStateOf(listOf<String>()) }
    var exitSheet by rememberSaveable { mutableStateOf(false) }
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) cropSource = uri }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) coverCropSource = uri }
    val photosPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        scope.launch { uris.forEach { uri -> runCatching { photoPaths = photoPaths + copyImageToAppStorage(context, "wash_applications", uri) } } }
    }
    val steps = listOf(R.string.ui_apply_step_wash, R.string.ui_apply_step_services, R.string.ui_apply_step_brand,
        if (showContactFields) R.string.ui_apply_step_contacts else R.string.ui_apply_step_review)
    val back = { if (step > 0) step-- else if (washName.isNotBlank() || address.isNotBlank()) exitSheet = true else onBack() }
    BackHandler(enabled = !loading) { back() }

    val stepMissing = buildList {
        when (step) {
            0 -> {
                if (washName.trim().length !in 2..80) add(stringResource(R.string.ui_missing_wash_name))
                if (address.trim().length !in 5..160) add(stringResource(R.string.ui_missing_address))
            }
            1 -> {
                if (services.none { it.valid && !it.extra }) add(stringResource(R.string.ui_missing_main_service))
                if (services.any { !it.valid }) add(stringResource(R.string.ui_missing_service_fields))
            }
            3 -> if (showContactFields) {
                if (name.trim().length < 2) add(stringResource(R.string.ui_missing_name))
                if (phone.length != 10) add(stringResource(R.string.ui_missing_phone))
            }
        }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        LwHeader(title, subtitle = stringResource(R.string.ui_step_of, step + 1, steps.size, stringResource(steps[step])), onBack = { if (!loading) back() })
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(steps.size) { index -> Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(if (index <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh)) }
        }
        AnimatedContent(step, Modifier.weight(1f), label = "apply") { current ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (current) {
                    0 -> {
                        if (showContactFields) LwNote(stringResource(R.string.business_apply_intro), tone = Tone.BRAND, icon = Icons.Rounded.Storefront)
                        LwTextField(washName, { washName = it.take(80) }, stringResource(R.string.business_wash_name), enabled = !loading,
                            supporting = stringResource(R.string.ui_wash_name_hint), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
                        LwTextField(address, { address = it.take(160) }, stringResource(R.string.business_wash_address), enabled = !loading, singleLine = false, minLines = 2,
                            leadingIcon = Icons.Rounded.Place, supporting = stringResource(R.string.ui_address_hint))
                        LwCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.business_wash_post_count), style = MaterialTheme.typography.titleSmall)
                                    Text(stringResource(R.string.ui_posts_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                LwIconButton(Icons.Rounded.Remove, stringResource(R.string.ui_less), { posts = (posts - 1).coerceAtLeast(1) }, container = MaterialTheme.colorScheme.surfaceContainerHigh, enabled = !loading)
                                Text(posts.toString(), style = MaterialTheme.typography.headlineMedium)
                                LwIconButton(Icons.Rounded.Add, stringResource(R.string.ui_more), { posts = (posts + 1).coerceAtMost(20) }, container = MaterialTheme.colorScheme.surfaceContainerHigh, enabled = !loading)
                            }
                        }
                        LwTextField(description, { description = it.take(500) }, stringResource(R.string.business_apply_description), enabled = !loading, singleLine = false, minLines = 3,
                            supporting = stringResource(R.string.ui_optional_counter, description.length, 500))
                    }
                    1 -> {
                        Text(stringResource(R.string.ui_services_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(Triple(R.string.ui_preset_basic, 800, 40), Triple(R.string.ui_preset_complex, 1500, 70)).forEach { (label, price, minutes) ->
                                val text = stringResource(label)
                                LwChip("+ $text", false, {
                                    if (services.size == 1 && services[0].name.isBlank()) services.clear()
                                    services += ServiceInput(text, price.toString(), minutes.toString())
                                }, enabled = !loading)
                            }
                            listOf(Triple(R.string.ui_preset_tires, 300, 10), Triple(R.string.ui_preset_vacuum, 200, 15)).forEach { (label, price, minutes) ->
                                val text = stringResource(label)
                                LwChip("+ $text", false, {
                                    if (services.size == 1 && services[0].name.isBlank()) services.clear()
                                    services += ServiceInput(text, price.toString(), minutes.toString(), extra = true)
                                }, enabled = !loading)
                            }
                        }
                        services.forEachIndexed { index, service -> ServiceEditor(index, service, services.size > 1, loading) { services.removeAt(index) } }
                        LwButton(stringResource(R.string.business_apply_service_add), { services += ServiceInput() }, Modifier.fillMaxWidth(), LwButtonStyle.OUTLINE,
                            icon = Icons.Rounded.Add, enabled = !loading, height = 50.dp)
                    }
                    2 -> {
                        Text(stringResource(R.string.business_apply_logo), style = MaterialTheme.typography.titleMedium)
                        LwCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Box(Modifier.size(84.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                                    val path = logoPath
                                    if (path != null) ApplicationPhoto(path, Modifier.fillMaxSize())
                                    else Text(washName.trim().take(1).uppercase().ifBlank { "LW" }, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val logoBitmap = rememberWashLogo(logoPath)
                                    if (logoBitmap != null) {
                                        val density = LocalDensity.current.density
                                        val pin = remember(logoBitmap) { washLogoPin(logoBitmap, 48, density) }
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Image(pin.asImageBitmap(), null, Modifier.size(48.dp))
                                            Text(stringResource(R.string.business_apply_pin_preview), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    } else Text(stringResource(R.string.ui_logo_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LwButton(stringResource(if (logoPath == null) R.string.business_apply_logo_add else R.string.business_apply_logo_change), { logoPicker.launch("image/*") },
                                    Modifier.weight(1f), LwButtonStyle.SECONDARY, height = 46.dp, enabled = !loading, icon = Icons.Rounded.AddPhotoAlternate)
                                if (logoPath != null) LwButton(stringResource(R.string.business_apply_photo_remove), { logoPath = null }, style = LwButtonStyle.DANGER, height = 46.dp, enabled = !loading)
                            }
                        }
                        Text(stringResource(R.string.business_apply_cover), style = MaterialTheme.typography.titleMedium)
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                            val path = coverPath
                            if (path != null) ApplicationPhoto(path, Modifier.fillMaxSize())
                            else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Panorama, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(stringResource(R.string.ui_cover_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            LwButton(stringResource(if (coverPath == null) R.string.business_apply_cover_add else R.string.business_apply_cover_change), { coverPicker.launch("image/*") },
                                Modifier.weight(1f), LwButtonStyle.SECONDARY, height = 46.dp, enabled = !loading, icon = Icons.Rounded.AddPhotoAlternate)
                            if (coverPath != null) LwButton(stringResource(R.string.business_apply_photo_remove), { coverPath = null }, style = LwButtonStyle.DANGER, height = 46.dp, enabled = !loading)
                        }
                        Text(stringResource(R.string.business_apply_photos), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.ui_photos_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            photoPaths.forEach { path ->
                                Box {
                                    ApplicationPhoto(path, Modifier.size(96.dp).clip(RoundedCornerShape(18.dp)))
                                    LwIconButton(Icons.Rounded.Close, stringResource(R.string.business_apply_photo_remove), { photoPaths = photoPaths - path },
                                        Modifier.align(Alignment.TopEnd).padding(4.dp), size = 36.dp, enabled = !loading)
                                }
                            }
                            Surface(onClick = { photosPicker.launch("image/*") }, enabled = !loading, modifier = Modifier.size(96.dp), shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline)) {
                                Column(verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Rounded.AddAPhoto, null, tint = MaterialTheme.colorScheme.primary)
                                    Text(stringResource(R.string.ui_add), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                    else -> {
                        if (showContactFields) {
                            Text(stringResource(R.string.ui_contacts_title), style = MaterialTheme.typography.titleMedium)
                            LwTextField(name, { name = it.take(60) }, stringResource(R.string.business_apply_contact_name), enabled = !loading, leadingIcon = Icons.Rounded.Person,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
                            PhoneField(phone, { phone = it }, enabled = !loading)
                            Text(stringResource(R.string.business_apply_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(stringResource(R.string.ui_check_application), style = MaterialTheme.typography.titleMedium)
                        LwCard(spacing = 0.dp, contentPadding = PaddingValues(0.dp)) {
                            LwListRow(washName.ifBlank { "—" }, subtitle = address + " · " + stringResource(R.string.ui_posts_short, posts), icon = Icons.Rounded.Storefront,
                                onClick = { step = 0 }, trailing = { Text(stringResource(R.string.ui_change), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium) })
                            LwDivider()
                            LwListRow(stringResource(R.string.ui_services_count, services.count { it.valid }),
                                subtitle = services.filter { it.valid }.joinToString(" · ") { it.name.trim() + " " + money(it.price.toInt()) },
                                icon = Icons.Rounded.WaterDrop, onClick = { step = 1 },
                                trailing = { Text(stringResource(R.string.ui_change), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium) })
                            LwDivider()
                            LwListRow(stringResource(R.string.ui_apply_step_brand),
                                subtitle = listOfNotNull(if (logoPath != null) stringResource(R.string.ui_logo_yes) else null, if (coverPath != null) stringResource(R.string.ui_cover_yes) else null,
                                    stringResource(R.string.ui_photos_count, photoPaths.size)).joinToString(" · "),
                                icon = Icons.Rounded.Palette, onClick = { step = 2 },
                                trailing = { Text(stringResource(R.string.ui_change), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium) })
                        }
                        if (photoPaths.isEmpty()) LwNote(stringResource(R.string.ui_no_photos_warning), tone = Tone.WARNING, icon = Icons.Rounded.Info)
                        LwErrorText(error)
                    }
                }
            }
        }
        LwBottomBar {
            if (step < steps.lastIndex) LwButton(stringResource(R.string.ui_next_step, stringResource(steps[step + 1]).lowercase()), { step++ }, Modifier.fillMaxWidth(),
                enabled = stepMissing.isEmpty() && !loading)
            else LwButton(stringResource(R.string.business_apply_submit), {
                onSubmit(name.trim(), if (phone.isEmpty()) "" else "+7$phone", washName.trim(), address.trim(), posts,
                    services.filter { it.valid }.map { WashApplicationService(it.name.trim(), it.price.toInt(), it.description.trim(), it.extra, it.duration.toInt()) },
                    logoPath, photoPaths, description.trim(), coverPath)
            }, Modifier.fillMaxWidth(), enabled = stepMissing.isEmpty(), loading = loading)
            LwMissingHint(stepMissing)
        }
    }
    if (exitSheet) LwConfirmSheet(stringResource(R.string.ui_exit_form_title), stringResource(R.string.ui_exit_form_body),
        confirm = stringResource(R.string.ui_exit), onConfirm = { exitSheet = false; onBack() }, onDismiss = { exitSheet = false }, destructive = true,
        dismiss = stringResource(R.string.ui_stay))
    cropSource?.let { uri -> LogoCropDialog(uri, onDismiss = { cropSource = null }, onDone = { path -> logoPath = path; cropSource = null }) }
    coverCropSource?.let { uri -> LogoCropDialog(uri, wide = true, onDismiss = { coverCropSource = null }, onDone = { path -> coverPath = path; coverCropSource = null }) }
}

@Composable
private fun ServiceEditor(index: Int, service: ServiceInput, removable: Boolean, loading: Boolean, onRemove: () -> Unit) {
    val priceBad = service.price.isNotEmpty() && service.price.toIntOrNull()?.let { it in 1..100_000 } != true
    LwCard(spacing = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.ui_service_n, index + 1), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (removable) IconButton(onRemove, enabled = !loading) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.business_apply_service_remove), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        LwSegmented(listOf(false to stringResource(R.string.ui_service_main), true to stringResource(R.string.ui_service_extra)), service.extra, { service.extra = it })
        LwTextField(service.name, { service.name = it.take(60) }, stringResource(R.string.business_apply_service_name), enabled = !loading)
        LwTextField(service.price, { service.price = it.filter(Char::isDigit).take(6) }, stringResource(R.string.ui_price), enabled = !loading, suffix = "₽",
            isError = priceBad, supporting = if (priceBad) stringResource(R.string.ui_price_range) else null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        Text(stringResource(R.string.ui_duration), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(10, 15, 30, 40, 60, 90, 120).forEach { minutes ->
                LwChip(durationText(minutes), service.duration == minutes.toString(), { service.duration = minutes.toString() }, enabled = !loading)
            }
        }
        LwTextField(service.description, { service.description = it.take(120) }, stringResource(R.string.business_apply_service_description), enabled = !loading,
            singleLine = false, minLines = 2, supporting = stringResource(R.string.ui_optional_counter, service.description.length, 120))
    }
}
