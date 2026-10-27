package ru.lanwash.demo.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

suspend fun copyImageToAppStorage(context: Context, directory: String, uri: Uri): String = withContext(Dispatchers.IO) {
    val dir = File(context.filesDir, directory)
    check(dir.isDirectory || dir.mkdirs()) { "Не удалось создать папку для фотографии" }
    val target = File(dir, "${UUID.randomUUID()}.image")
    val input = context.contentResolver.openInputStream(uri) ?: error("Не удалось прочитать фотографию")
    input.use { source -> target.outputStream().use { source.copyTo(it) } }
    target.absolutePath
}

@Composable
fun rememberWashLogo(path: String?): Bitmap? {
    val bitmap by produceState<Bitmap?>(null, path) {
        value = path?.let { MediaFiles.localPath(it) }?.let {
            withContext(Dispatchers.IO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(it, bounds)
                if (bounds.outWidth < 1 || bounds.outHeight < 1) return@withContext null
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 256) sample *= 2
                BitmapFactory.decodeFile(it, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }
    }
    return bitmap
}
