package ru.lanwash.ui.components

/**
 * Фото в моделях — `media:<id>` на сервере или путь к только что выбранному файлу на устройстве (до отправки).
 * Серверное фото скачивается в кэш приложения; загрузчик задаёт RemoteLanWashRepository.
 */
object MediaFiles {
    const val PREFIX = "media:"

    @Volatile var resolver: suspend (String) -> String? = { null }

    /** Путь к файлу, который можно открыть BitmapFactory.decodeFile, или null, если фото недоступно. */
    suspend fun localPath(path: String): String? = if (path.startsWith(PREFIX)) resolver(path) else path
}
