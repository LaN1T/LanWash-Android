package ru.lanwash.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.roundToInt

/** Ограничения фото, которые уходят на сервер LanWash (client и business). */
object UploadPhotos {
    /** Чек, шапка мойки и фото для модерации: по длинной стороне. */
    const val PHOTO_MAX_SIDE = 1600
    /** Логотип рисуется не больше 96 dp, редактор и так сохраняет его квадратом 512 px. */
    const val LOGO_MAX_SIDE = 512
    /** Сервер принимает до 10 МБ; после уменьшения фото весит сотни килобайт, предел — страховка. */
    const val MAX_BYTES = 9L * 1024 * 1024

    fun maxSide(kind: String): Int = if (kind == "logo") LOGO_MAX_SIDE else PHOTO_MAX_SIDE
}

/**
 * Готовит фото к отправке: уменьшает до [maxSide] по длинной стороне, поворачивает по EXIF-ориентации
 * и перекодирует в JPEG. Bitmap.compress не пишет метаданные, поэтому EXIF (GPS, модель телефона, время) на сервер не уходит.
 * Исходный файл не меняется. Прозрачные области заливаются белым, как в редакторе логотипа.
 */
internal fun writeUploadJpeg(source: File, target: File, maxSide: Int, maxBytes: Long = UploadPhotos.MAX_BYTES): File {
    val unreadable = "Не удалось прочитать фотографию. Выберите другую"
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(source.path, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { unreadable }
    // Грубое уменьшение при декодировании (степень двойки) не опускается ниже нужного размера; дальше — точное масштабирование.
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val decoded = BitmapFactory.decodeFile(source.path, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: throw IllegalArgumentException(unreadable)
    val orientation = runCatching {
        ExifInterface(source.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val scale = minOf(1f, maxSide.toFloat() / maxOf(decoded.width, decoded.height))
    val scaled = if (scale < 1f) Bitmap.createScaledBitmap(decoded,
        (decoded.width * scale).roundToInt().coerceAtLeast(1), (decoded.height * scale).roundToInt().coerceAtLeast(1), true) else decoded
    val oriented = orientReceiptBitmap(scaled, orientation)
    val opaque = if (oriented.hasAlpha()) Bitmap.createBitmap(oriented.width, oriented.height, Bitmap.Config.ARGB_8888).also { canvas ->
        Canvas(canvas).apply { drawColor(Color.WHITE); drawBitmap(oriented, 0f, 0f, null) }
    } else oriented
    try {
        var quality = 85
        while (true) {
            target.outputStream().use { opaque.compress(Bitmap.CompressFormat.JPEG, quality, it) }
            if (target.length() <= maxBytes || quality <= 55) break
            quality -= 10
        }
        check(target.length() in 1..maxBytes) { "Фотография слишком большая. Выберите другую" }
    } finally {
        listOf(decoded, scaled, oriented, opaque).distinct().forEach { it.recycle() }
    }
    return target
}
