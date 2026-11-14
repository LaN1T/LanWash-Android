package ru.lanwash.ui

/** Как часто опрашивать сервер, пока приложение на экране. */
object RefreshPolicy {
    const val INTERVAL_MILLIS = 30_000L
    const val MAX_BACKOFF_MILLIS = 5 * 60_000L

    /**
     * Пауза до следующего опроса после [failures] ошибок подряд: 30 с без ошибок, дальше 1, 2, 4 минуты и потолок 5 минут.
     * При ошибках пауза случайно укорачивается до 25 %, чтобы телефоны не приходили к поднявшемуся серверу одновременно.
     */
    fun delayAfter(failures: Int, random: Double = Math.random()): Long {
        if (failures <= 0) return INTERVAL_MILLIS
        val backoff = INTERVAL_MILLIS shl failures.coerceAtMost(10)
        val capped = minOf(backoff, MAX_BACKOFF_MILLIS)
        return (capped * (0.75 + 0.25 * random.coerceIn(0.0, 1.0))).toLong()
    }
}
