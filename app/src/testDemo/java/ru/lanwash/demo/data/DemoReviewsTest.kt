package ru.lanwash.demo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.lanwash.demo.ui.map.initials

class DemoReviewsTest {
    private val now = 1_790_000_000_000L

    @Test fun demoSeedHasReviewsOnlyForExistingWashesAndNoneForNewWash() {
        val snapshot = DemoSeedData().create(now)
        assertTrue(snapshot.reviews.isNotEmpty())
        assertTrue(snapshot.reviews.all { review -> snapshot.washes.any { it.id == review.washId } })
        assertTrue(snapshot.reviews.none { it.washId == "aqua" })
        assertTrue(snapshot.reviews.all { it.rating in 1..5 && it.createdAt <= now })
    }

    @Test fun reviewsAreRebuiltOnEveryLaunchWithoutDuplicates() {
        val seed = DemoSeedData()
        val first = seed.create(now)
        val again = seed.complete(first.copy(reviews = emptyList()), now)
        assertEquals(first.reviews, again.reviews)
        assertEquals(again.reviews, seed.complete(again, now).reviews)
    }

    @Test fun initialsTakeFirstLettersOfTwoWords() {
        assertEquals("МИ", initials("мария  иванова"))
        assertEquals("А", initials("Алексей"))
        assertEquals("•", initials("   "))
    }
}
