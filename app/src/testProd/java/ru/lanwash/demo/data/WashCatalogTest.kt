package ru.lanwash.demo.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.lanwash.demo.domain.AppSnapshot
import ru.lanwash.demo.domain.LoyaltyRules
import ru.lanwash.demo.domain.User
import ru.lanwash.demo.domain.Role

class WashCatalogTest {
    private val sample = """
        {
          "washes": [{"id": "w1", "ownerId": "o1", "name": "Мойка", "address": "Москва, Тверская, 1",
                      "latitude": 55.75, "longitude": 37.61, "posts": 2, "freePosts": 2,
                      "rating": 0.0, "reviewCount": 0, "distanceKm": 0.0, "unknownField": true}],
          "services": [{"id": "w1-basic", "washId": "w1", "name": "Базовая мойка", "description": "", "price": 800, "durationMinutes": 40}],
          "reviews": [{"id": "r1", "washId": "w1", "author": "Гость", "rating": 5, "createdAt": 1, "text": "Хорошо"},
                      {"id": "r2", "washId": "missing", "author": "Гость", "rating": 4, "createdAt": 2, "text": "Нет такой мойки"}]
        }
    """.trimIndent()

    @Test fun bundledCatalogIsValidAndHasNoAccounts() {
        val catalog = WashCatalog.parse(File("src/prod/assets/washes.json").readText())
        val snapshot = catalog.applyTo(AppSnapshot(ready = true))
        assertTrue(snapshot.users.isEmpty())
        assertTrue(snapshot.services.all { service -> snapshot.washes.any { it.id == service.washId } })
    }

    @Test fun catalogAddsWashesAndDefaultRules() {
        val snapshot = WashCatalog.parse(sample).applyTo(AppSnapshot())
        assertEquals(listOf("w1"), snapshot.washes.map { it.id })
        assertEquals(listOf("w1-basic"), snapshot.services.map { it.id })
        assertEquals(listOf(LoyaltyRules("o1")), snapshot.rules)
        assertEquals(listOf("r1"), snapshot.reviews.map { it.id })
    }

    @Test fun catalogReplacesOwnEntriesAndKeepsUserData() {
        val user = User("u1", "Клиент", "+79990000000", Role.CLIENT)
        val first = WashCatalog.parse(sample).applyTo(AppSnapshot(users = listOf(user)))
        val updated = WashCatalog.parse(sample.replace("\"price\": 800", "\"price\": 900")).applyTo(first)
        assertEquals(listOf(900), updated.services.map { it.price })
        assertEquals(listOf(user), updated.users)
        assertEquals(1, updated.washes.size)
    }
}
