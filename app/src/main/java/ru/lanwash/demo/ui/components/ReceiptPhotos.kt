package ru.lanwash.demo.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal fun orientReceiptBitmap(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
        else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

internal fun decodeReceiptPhoto(path: String): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth < 1 || bounds.outHeight < 1) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
    val decoded = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val orientation = runCatching {
        ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    return orientReceiptBitmap(decoded, orientation).also { if (it !== decoded) decoded.recycle() }
}

/** Keep a copied image only if the receipt transaction took ownership of it. */
internal suspend fun <T> saveReceiptWithPhoto(
    directory: File,
    photoUri: String?,
    openInput: (String) -> InputStream?,
    isReferenced: suspend (String) -> Boolean,
    submit: suspend (String?) -> T,
): T {
    if (photoUri == null) return submit(null)
    val target = File(directory, "${UUID.randomUUID()}.image")
    try {
        withContext(Dispatchers.IO) {
            check(directory.isDirectory || directory.mkdirs()) { "Не удалось создать папку для фотографии" }
            val input = openInput(photoUri) ?: error("Не удалось прочитать фотографию")
            input.use { source ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = source.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            }
        }
        return submit(target.absolutePath)
    } catch (failure: Throwable) {
        withContext(NonCancellable + Dispatchers.IO) {
            // A cancelled caller can observe an exception after Room has committed.
            // If ownership cannot be checked, retaining the file is safer than data loss.
            val owned = try { isReferenced(target.absolutePath) } catch (_: Exception) { true }
            if (!owned) target.delete()
        }
        throw failure
    }
}
