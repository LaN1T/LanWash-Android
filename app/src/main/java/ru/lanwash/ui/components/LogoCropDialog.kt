package ru.lanwash.ui.components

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
import ru.lanwash.R
import ru.lanwash.data.media.orientReceiptBitmap
import ru.lanwash.ui.map.washLogoPin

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

/** Повторяет преобразование на экране: смещения — доли размеров рамки кадрирования. */
internal fun renderLogoCrop(source: Bitmap, zoom: Float, fractionX: Float, fractionY: Float, outWidth: Int, outHeight: Int = outWidth): Bitmap {
    val result = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    canvas.drawColor(android.graphics.Color.WHITE)
    val total = maxOf(outWidth.toFloat() / source.width, outHeight.toFloat() / source.height) * zoom
    val width = source.width * total
    val height = source.height * total
    val left = (outWidth - width) / 2 + fractionX * outWidth
    val top = (outHeight - height) / 2 + fractionY * outHeight
    canvas.drawBitmap(source, null, RectF(left, top, left + width, top + height), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    return result
}

/** Кадрирование: квадрат для логотипа, 16:9 для шапки мойки. */
@Composable
fun LogoCropDialog(source: Uri, wide: Boolean = false, onDismiss: () -> Unit, onDone: (String) -> Unit) {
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
    val boxWidthPx = with(LocalDensity.current) { 280.dp.toPx() }
    val boxHeightPx = boxWidthPx / (if (wide) 16f / 9f else 1f)
    Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(if (wide) R.string.cover_crop_title else R.string.logo_crop_title), style = MaterialTheme.typography.titleMedium)
                val image = bitmap
                if (image == null) Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                else {
                    val base = maxOf(boxWidthPx / image.width, boxHeightPx / image.height)
                    val total = base * zoom
                    val maxFractionX = ((image.width * total - boxWidthPx) / 2).coerceAtLeast(0f) / boxWidthPx
                    val maxFractionY = ((image.height * total - boxHeightPx) / 2).coerceAtLeast(0f) / boxHeightPx
                    Box(Modifier.fillMaxWidth().aspectRatio(if (wide) 16f / 9f else 1f).clip(RoundedCornerShape(16.dp)).background(Color.White)
                        .pointerInput(image) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                zoom = (zoom * gestureZoom).coerceIn(1f, 6f)
                                val current = maxOf(boxWidthPx / image.width, boxHeightPx / image.height) * zoom
                                val maxX = ((image.width * current - boxWidthPx) / 2).coerceAtLeast(0f)
                                val maxY = ((image.height * current - boxHeightPx) / 2).coerceAtLeast(0f)
                                fractionX = ((fractionX * boxWidthPx + pan.x).coerceIn(-maxX, maxX)) / boxWidthPx
                                fractionY = ((fractionY * boxHeightPx + pan.y).coerceIn(-maxY, maxY)) / boxHeightPx
                            }
                        }) {
                        Image(image.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer {
                            scaleX = total; scaleY = total
                            translationX = fractionX.coerceIn(-maxFractionX, maxFractionX) * boxWidthPx
                            translationY = fractionY.coerceIn(-maxFractionY, maxFractionY) * boxHeightPx
                        }, contentScale = ContentScale.None)
                    }
                    Text(stringResource(R.string.logo_crop_result), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (wide) {
                        val preview = remember(image, zoom, fractionX, fractionY) {
                            renderLogoCrop(image, zoom, fractionX.coerceIn(-maxFractionX, maxFractionX),
                                fractionY.coerceIn(-maxFractionY, maxFractionY), 256, 144)
                        }
                        Image(preview.asImageBitmap(), null, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop)
                    } else {
                        val preview = remember(image, zoom, fractionX, fractionY) {
                            renderLogoCrop(image, zoom, fractionX.coerceIn(-maxFractionX, maxFractionX),
                                fractionY.coerceIn(-maxFractionY, maxFractionY), 128)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Image(remember(preview) { washLogoPin(preview, 64, density) }.asImageBitmap(), null, Modifier.size(64.dp))
                            Surface(color = Color.White, shape = RoundedCornerShape(12.dp)) {
                                Image(preview.asImageBitmap(), null, Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                            }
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
                                val current = maxOf(boxWidthPx / image.width, boxHeightPx / image.height) * zoom
                                val clampedX = (fractionX * boxWidthPx).coerceIn(-((image.width * current - boxWidthPx) / 2).coerceAtLeast(0f),
                                    ((image.width * current - boxWidthPx) / 2).coerceAtLeast(0f)) / boxWidthPx
                                val clampedY = (fractionY * boxHeightPx).coerceIn(-((image.height * current - boxHeightPx) / 2).coerceAtLeast(0f),
                                    ((image.height * current - boxHeightPx) / 2).coerceAtLeast(0f)) / boxHeightPx
                                target.outputStream().use {
                                    renderLogoCrop(image, zoom, clampedX, clampedY, if (wide) 1024 else 512, if (wide) 576 else 512)
                                        .compress(Bitmap.CompressFormat.PNG, 100, it)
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
