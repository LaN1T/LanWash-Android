package ru.lanwash.demo.domain

data class ClientLevel(val title: String, val nextTitle: String?, val visitsToNext: Int)

fun clientLevel(completedVisits: Int): ClientLevel {
    val count = completedVisits.coerceAtLeast(0)
    return when {
        count < 10 -> ClientLevel("На старте", "Знакомый", 10 - count)
        count < 25 -> ClientLevel("Знакомый", "Свой", 25 - count)
        count < 50 -> ClientLevel("Свой", "Легенда мойки", 50 - count)
        else -> ClientLevel("Легенда мойки", null, 0)
    }
}
