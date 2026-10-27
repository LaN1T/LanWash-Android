package ru.lanwash.demo.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import ru.lanwash.demo.domain.WashTime
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Refresh clock-dependent balances and availability only while the screen is visible. */
@Composable
internal fun rememberAppNow(): Long {
    val owner = LocalLifecycleOwner.current
    val now by produceState(System.currentTimeMillis(), owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                value = System.currentTimeMillis()
                delay(1_000)
            }
        }
    }
    return now
}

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
