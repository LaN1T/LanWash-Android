package ru.lanwash.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import ru.lanwash.domain.WashTime
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Текущее время для балансов, свободных постов и «через 25 мин», пока экран виден.
 * Все экраны показывают время с точностью до минуты (тяжёлые расчёты и так ключуются `now / 60_000`),
 * поэтому значение меняется на границе минуты, а не каждую секунду: экран перерисовывается раз в минуту, а не 60 раз.
 * При возврате на экран время обновляется сразу.
 */
@Composable
internal fun rememberAppNow(): Long {
    val owner = LocalLifecycleOwner.current
    val now by produceState(System.currentTimeMillis(), owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val current = System.currentTimeMillis()
                value = current
                delay(nextMinuteDelay(current))
            }
        }
    }
    return now
}

/** Пауза до начала следующей минуты (с запасом 50 мс, чтобы не проснуться на 59-й секунде). */
internal fun nextMinuteDelay(now: Long): Long = 60_000L - now % 60_000L + 50L

private val ru = Locale.forLanguageTag("ru-RU")
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", ru)
private val dayFormat = DateTimeFormatter.ofPattern("EE, d MMMM", ru)

fun clockTime(time: Long): String = Instant.ofEpochMilli(time).atZone(WashTime.zone).format(timeFormat)

/** «Сегодня», «Завтра», «Вчера» или «чт, 23 октября». */
fun relativeDay(time: Long): String {
    val date = Instant.ofEpochMilli(time).atZone(WashTime.zone).toLocalDate()
    val today = LocalDate.now(WashTime.zone)
    return when (date) {
        today -> "Сегодня"
        today.plusDays(1) -> "Завтра"
        today.minusDays(1) -> "Вчера"
        else -> date.format(dayFormat)
    }
}

fun relativeDayTime(time: Long): String = "${relativeDay(time)}, ${clockTime(time)}"

/** «через 2 ч 10 мин», «через 25 мин», «сейчас». */
fun untilText(time: Long, now: Long): String {
    val minutes = ((time - now) / 60_000).toInt()
    return when {
        minutes <= 0 -> "сейчас"
        minutes < 60 -> "через $minutes мин"
        minutes < 24 * 60 -> if (minutes % 60 == 0) "через ${minutes / 60} ч" else "через ${minutes / 60} ч ${minutes % 60} мин"
        else -> {
            val days = minutes / (24 * 60)
            "через $days ${plural(days, "день", "дня", "дней")}"
        }
    }
}
