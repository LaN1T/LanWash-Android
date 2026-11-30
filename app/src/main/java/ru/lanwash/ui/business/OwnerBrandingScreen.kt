@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ru.lanwash.ui.business

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.lanwash.R
import ru.lanwash.domain.BrandingCatalog
import ru.lanwash.domain.BrandingDesign
import ru.lanwash.domain.BrandingFormat
import ru.lanwash.ui.components.*

@Composable
fun OwnerBrandingScreen(onBack: () -> Unit, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var designName by rememberSaveable { mutableStateOf(BrandingDesign.BLUE.name) }
    var formatName by rememberSaveable { mutableStateOf(BrandingFormat.A4_LANDSCAPE.name) }
    var busy by remember { mutableStateOf(false) }
    val design = BrandingDesign.valueOf(designName)
    val format = BrandingFormat.valueOf(formatName)
    val template = BrandingCatalog.template(design, format)
    var saveTemplate by remember { mutableStateOf(template) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri == null) {
            busy = false
        } else {
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.buffered()?.use { output ->
                            BrandingFiles.writePdf(context, saveTemplate, output)
                        } ?: error("output")
                    }
                }
                busy = false
                onMessage(context.getString(if (result.isSuccess) R.string.business_branding_saved else R.string.business_branding_error))
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        LwHeader(stringResource(R.string.business_branding), subtitle = stringResource(R.string.business_branding_subtitle), onBack = onBack)
        LazyColumn(Modifier.weight(1f), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                LwCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LwIconTile(Icons.Rounded.Print)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.business_branding_ready), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.business_branding_ready_body), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item {
                LwSegmented(BrandingFormat.entries.map { it to brandingFormatLabel(it) }, format, { formatName = it.name })
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.business_branding_design), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BrandingDesign.entries.forEach { option ->
                            LwChip(brandingDesignLabel(option), option == design, { designName = option.name })
                        }
                    }
                }
            }
            item {
                val preview = remember(template) {
                    context.assets.open(template.previewAsset).use { BitmapFactory.decodeStream(it) }
                }
                LwCard(contentPadding = PaddingValues(12.dp)) {
                    Image(preview.asImageBitmap(), stringResource(R.string.business_branding_preview_description),
                        Modifier.fillMaxWidth().aspectRatio(format.widthMm.toFloat() / format.heightMm)
                            .clip(RoundedCornerShape(12.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Fit)
                    Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(brandingDesignLabel(design), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.business_branding_dimensions, format.widthMm, format.heightMm),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                LwButton(stringResource(R.string.business_branding_download), {
                    if (!busy) {
                        saveTemplate = template
                        busy = true
                        saver.launch(template.downloadName)
                    }
                }, Modifier.fillMaxWidth(), enabled = !busy, icon = Icons.Rounded.FileDownload)
            }
            item {
                LwButton(stringResource(R.string.business_branding_share), {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            val result = runCatching {
                                val file = withContext(Dispatchers.IO) { BrandingFiles.copyForShare(context, template) }
                                FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                            }
                            busy = false
                            result.onSuccess { uri ->
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/pdf"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.business_branding_share_subject))
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(send, context.getString(R.string.business_branding_share)))
                                }.onFailure { onMessage(context.getString(R.string.business_branding_error)) }
                            }.onFailure { onMessage(context.getString(R.string.business_branding_error)) }
                        }
                    }
                }, Modifier.fillMaxWidth(), LwButtonStyle.SECONDARY, enabled = !busy, icon = Icons.Rounded.Share)
            }
            item { LwNote(stringResource(R.string.business_branding_print_note), tone = Tone.NEUTRAL, icon = Icons.Rounded.Info) }
        }
    }
}

@Composable
private fun brandingDesignLabel(design: BrandingDesign) = stringResource(when (design) {
    BrandingDesign.BLUE -> R.string.business_branding_blue
    BrandingDesign.LIGHT -> R.string.business_branding_light
    BrandingDesign.DARK -> R.string.business_branding_dark
})

@Composable
private fun brandingFormatLabel(format: BrandingFormat) = stringResource(when (format) {
    BrandingFormat.A4_LANDSCAPE -> R.string.business_branding_a4
    BrandingFormat.A5_PORTRAIT -> R.string.business_branding_a5
})
