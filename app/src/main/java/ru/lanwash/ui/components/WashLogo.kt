package ru.lanwash.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.lanwash.data.media.MediaFiles

suspend fun copyImageToAppStorage(context: Context, directory: String, uri: Uri): String = withContext(Dispatchers.IO) {
    val dir = File(context.filesDir, directory)
    check(dir.isDirectory || dir.mkdirs()) { "Не удалось создать папку для фотографии" }
    val target = File(dir, "${UUID.randomUUID()}.image")
    val input = context.contentResolver.openInputStream(uri) ?: error("Не удалось прочитать фотографию")
    input.use { source -> target.outputStream().use { source.copyTo(it) } }
    target.absolutePath
}

/**
 * Уменьшенные логотипы и шапки моек. Раньше каждая карточка списка, карта и профиль заново декодировали файл
 * при каждом появлении на экране (прокрутка, смена вкладки). Путь к фото неизменяем: локальные файлы называются
 * UUID, серверные — `media:<id>`, поэтому кэш по пути не устаревает. Предел — 8 МБ пикселей.
 */
object WashImages {
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    private fun key(path: String, maxSide: Int) = "$maxSide|$path"

    fun cached(path: String?, maxSide: Int): Bitmap? = path?.let { cache.get(key(it, maxSide)) }

    /** Фото не больше [maxSide] по длинной стороне; null — файла нет или он не читается. */
    suspend fun load(path: String, maxSide: Int): Bitmap? {
        cache.get(key(path, maxSide))?.let { return it }
        val file = MediaFiles.localPath(path) ?: return null
        val bitmap = withContext(Dispatchers.IO) { decodeSampled(file, maxSide) } ?: return null
        cache.put(key(path, maxSide), bitmap)
        return bitmap
    }

    private fun decodeSampled(path: String, maxSide: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth < 1 || bounds.outHeight < 1) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}

@Composable
fun rememberWashLogo(path: String?): Bitmap? {
    // Уже декодированный логотип показывается сразу, без пустого кадра.
    val bitmap by produceState(WashImages.cached(path, 256), path) {
        value = path?.let { WashImages.load(it, 256) }
    }
    return bitmap
}
