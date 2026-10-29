package ru.lanwash.demo.data

import java.time.Instant
import ru.lanwash.demo.domain.AppSnapshot
import ru.lanwash.demo.domain.Review
import ru.lanwash.demo.domain.WashTime

/** Демо-отзывы для показа карточки мойки. В «Аква · Новая мойка» отзывов нет — так видно пустое состояние. */
internal object DemoReviews {
    private data class Seed(val washId: String, val author: String, val rating: Int, val daysAgo: Long, val text: String)

    private val seeds = listOf(
        Seed("arbat", "Алексей", 5, 2, "Удобная запись, приехал ко времени."),
        Seed("arbat", "Мария", 5, 5, "Хорошая пена и чистые посты."),
        Seed("arbat", "Дмитрий", 4, 9,
            "Комплексную мойку сделали аккуратно: салон пропылесосили, коврики отмыли, стёкла без разводов. " +
                "Одна звезда минус за ожидание — пост освободился на десять минут позже записи, но администратор " +
                "предупредил заранее и списал бонусы без вопросов. Вернусь ещё."),
        Seed("arbat", "Ольга", 5, 16, "Бонусы приходят сразу после оплаты, удобно копить на следующую мойку."),
        Seed("tverskaya", "Игорь", 5, 3, "Шесть постов, почти не жду даже вечером. Чернение шин — отлично."),
        Seed("tverskaya", "Светлана", 4, 12, "Всё хорошо, но парковка перед въездом тесная."),
        Seed("petrovka", "Никита", 5, 1, "Лучшая мойка в центре: быстро, вежливо и без навязывания допуслуг."),
        Seed("petrovka", "Анна", 5, 7, "Записалась на утро, к началу рабочего дня машина была готова."),
        Seed("akvasim", "Роман", 5, 4, "Круглосуточно — выручает, когда мою машину после ночной смены."),
    )

    /** Отзывы-примеры не хранятся в базе: при каждом запуске пересобираются заново, даты считаются от [now].
     *  Отзывы, которые оставили клиенты (с userId), сохраняются как есть. */
    fun attach(snapshot: AppSnapshot, now: Long): AppSnapshot {
        val today = Instant.ofEpochMilli(now).atZone(WashTime.zone).toLocalDate()
        val reviews = seeds.filter { seed -> snapshot.washes.any { it.id == seed.washId } }.mapIndexed { index, seed ->
            Review("review-demo-$index", seed.washId, seed.author, seed.rating,
                today.minusDays(seed.daysAgo).atTime(12, 0).atZone(WashTime.zone).toInstant().toEpochMilli(), seed.text)
        }
        return snapshot.copy(reviews = reviews + snapshot.reviews.filter { it.userId != null })
    }
}
