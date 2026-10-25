package ru.lanwash.demo.ui.components

/**
 * Фото в моделях — путь к файлу на устройстве (demo) или `media:<id>` на сервере (client и business).
 * Серверное фото скачивается в кэш приложения; загрузчик задаёт RemoteLanWashRepository.
 */
object MediaFiles {
    const val PREFIX = "media:"

    @Volatile var resolver: suspend (String) -> String? = { null }

    /** Путь к файлу, который можно открыть BitmapFactory.decodeFile, или null, если фото недоступно. */
    suspend fun localPath(path: String): String? = if (path.startsWith(PREFIX)) resolver(path) else path
}
