package ru.lanwash.demo.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.lanwash.demo.R
import ru.lanwash.demo.ui.map.washLogoPin

private fun decodeLogoSource(context: Context, uri: Uri): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth < 1 || bounds.outHeight < 1) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
    val decoded = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    val orientation = context.contentResolver.openInputStream(uri)?.use {
        runCatching { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
            .getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    } ?: ExifInterface.ORIENTATION_NORMAL
    return orientReceiptBitmap(decoded, orientation).also { if (it !== decoded) decoded.recycle() }
}

/** Mirrors the on-screen transform: offsets are fractions of the crop box side. */
internal fun renderLogoCrop(source: Bitmap, zoom: Float, fractionX: Float, fractionY: Float, out: Int): Bitmap {
    val result = Bitmap.createBitmap(out, out, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    canvas.drawColor(android.graphics.Color.WHITE)
    val total = maxOf(out.toFloat() / source.width, out.toFloat() / source.height) * zoom
    val width = source.width * total
    val height = source.height * total
    val left = (out - width) / 2 + fractionX * out
    val top = (out - height) / 2 + fractionY * out
    canvas.drawBitmap(source, null, RectF(left, top, left + width, top + height), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    return result
}

@Composable
fun LogoCropDialog(source: Uri, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bitmap by produceState<Bitmap?>(null, source) {
        value = withContext(Dispatchers.IO) { decodeLogoSource(context, source) }
    }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var fractionX by rememberSaveable { mutableFloatStateOf(0f) }
    var fractionY by rememberSaveable { mutableFloatStateOf(0f) }
    var saving by remember { mutableStateOf(false) }
    val density = LocalDensity.current.density
    val boxPx = with(LocalDensity.current) { 280.dp.toPx() }
    Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.logo_crop_title), style = MaterialTheme.typography.titleMedium)
                val image = bitmap
                if (image == null) Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                else {
                    val boxDp = 280.dp
                    val base = maxOf(boxPx / image.width, boxPx / image.height)
                    val total = base * zoom
                    val maxFractionX = ((image.width * total - boxPx) / 2).coerceAtLeast(0f) / boxPx
                    val maxFractionY = ((image.height * total - boxPx) / 2).coerceAtLeast(0f) / boxPx
                    Box(Modifier.size(boxDp).clip(RoundedCornerShape(16.dp)).background(Color.White)
                        .pointerInput(image) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                zoom = (zoom * gestureZoom).coerceIn(1f, 6f)
                                val baseScale = maxOf(boxPx / image.width, boxPx / image.height)
                                val current = baseScale * zoom
                                val maxX = ((image.width * current - boxPx) / 2).coerceAtLeast(0f)
                                val maxY = ((image.height * current - boxPx) / 2).coerceAtLeast(0f)
                                fractionX = ((fractionX * boxPx + pan.x).coerceIn(-maxX, maxX)) / boxPx
                                fractionY = ((fractionY * boxPx + pan.y).coerceIn(-maxY, maxY)) / boxPx
                            }
                        }) {
                        Image(image.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer {
                            scaleX = total; scaleY = total
                            translationX = fractionX.coerceIn(-maxFractionX, maxFractionX) * boxPx
                            translationY = fractionY.coerceIn(-maxFractionY, maxFractionY) * boxPx
                        }, contentScale = ContentScale.None)
                    }
                    val preview = remember(image, zoom, fractionX, fractionY) {
                        renderLogoCrop(image, zoom, fractionX.coerceIn(-maxFractionX, maxFractionX), fractionY.coerceIn(-maxFractionY, maxFractionY), 128)
                    }
                    Text(stringResource(R.string.logo_crop_result), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(remember(preview) { washLogoPin(preview, 64, density) }.asImageBitmap(), null, Modifier.size(64.dp))
                        Surface(color = Color.White, shape = RoundedCornerShape(12.dp)) {
                            Image(preview.asImageBitmap(), null, Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismiss, enabled = !saving, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.business_cancel)) }
                    Button(onClick = {
                        val image = bitmap ?: return@Button
                        saving = true
                        scope.launch {
                            val path = withContext(Dispatchers.IO) {
                                val directory = File(context.filesDir, "wash_applications")
                                check(directory.isDirectory || directory.mkdirs()) { "Не удалось создать папку для фотографии" }
                                val target = File(directory, "${UUID.randomUUID()}.png")
                                val baseScale = maxOf(boxPx / image.width, boxPx / image.height)
                                val current = baseScale * zoom
                                val clampedX = (fractionX * boxPx).coerceIn(-((image.width * current - boxPx) / 2).coerceAtLeast(0f),
                                    ((image.width * current - boxPx) / 2).coerceAtLeast(0f)) / boxPx
                                val clampedY = (fractionY * boxPx).coerceIn(-((image.height * current - boxPx) / 2).coerceAtLeast(0f),
                                    ((image.height * current - boxPx) / 2).coerceAtLeast(0f)) / boxPx
                                target.outputStream().use {
                                    renderLogoCrop(image, zoom, clampedX, clampedY, 512).compress(Bitmap.CompressFormat.PNG, 100, it)
                                }
                                target.absolutePath
                            }
                            onDone(path)
                        }
                    }, enabled = bitmap != null && !saving, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Text(stringResource(if (saving) R.string.client_loading else R.string.logo_crop_done))
                    }
                }
            }
        }
    }
}
