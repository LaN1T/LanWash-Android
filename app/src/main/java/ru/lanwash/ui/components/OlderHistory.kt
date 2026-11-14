package ru.lanwash.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import ru.lanwash.domain.HistoryPage

/**
 * История старше снимка по кнопке «Показать раньше» (client и business). Хранится, пока экран открыт:
 * снимок сервера содержит последний год, более старое подгружается страницами.
 */
@Stable
class OlderHistory<T>(private val load: suspend (before: Long) -> HistoryPage<T>) {
    var items by mutableStateOf(emptyList<T>())
        private set
    var loading by mutableStateOf(false)
        private set
    var exhausted by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var cursor: Long? = null

    /**
     * Следующая страница. Первая — от самой старой записи на экране [oldestShown]; граница включается
     * (+1 мс), чтобы не потерять записи с тем же временем, дубли экран убирает по id.
     */
    suspend fun loadMore(oldestShown: Long) {
        if (loading || exhausted) return
        loading = true
        error = null
        try {
            val page = load(cursor ?: (oldestShown + 1))
            items = items + page.items
            cursor = page.next
            exhausted = page.next == null || page.items.isEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: "Не удалось загрузить историю"
        } finally {
            loading = false
        }
    }
}
