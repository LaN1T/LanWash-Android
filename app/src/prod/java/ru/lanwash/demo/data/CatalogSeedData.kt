package ru.lanwash.demo.data

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ru.lanwash.demo.domain.AppSnapshot
import ru.lanwash.demo.domain.LoyaltyRules
import ru.lanwash.demo.domain.Review
import ru.lanwash.demo.domain.Service
import ru.lanwash.demo.domain.Wash

/** Содержимое assets/washes.json. Формат описан в docs/CATALOG.md. */
@Serializable
data class WashCatalog(
    val washes: List<Wash> = emptyList(),
    val services: List<Service> = emptyList(),
    val rules: List<LoyaltyRules> = emptyList(),
    val reviews: List<Review> = emptyList(),
) {
    /** Каталог — источник правды для своих моек: записи с теми же id заменяются, остальные данные не трогаются. */
    fun applyTo(snapshot: AppSnapshot): AppSnapshot {
        val washIds = washes.map { it.id }.toSet()
        val serviceIds = services.map { it.id }.toSet()
        val ownerIds = rules.map { it.ownerId }.toSet()
        return snapshot.copy(
            washes = snapshot.washes.filterNot { it.id in washIds } + washes,
            services = snapshot.services.filterNot { it.id in serviceIds } + services,
            reviews = snapshot.reviews.filterNot { it.washId in washIds } + reviews.filter { it.washId in washIds },
            rules = snapshot.rules.filterNot { it.ownerId in ownerIds } + rules +
                washes.map { it.ownerId }.distinct().filter { owner -> owner !in ownerIds && snapshot.rules.none { it.ownerId == owner } }.map { LoyaltyRules(it) },
        )
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): WashCatalog = json.decodeFromString(serializer(), text)
    }
}

/** Боевая сборка: только каталог моек, без встроенных аккаунтов и демо-истории. */
class CatalogSeedData @Inject constructor(@ApplicationContext private val context: Context) : SeedData {
    private val catalog by lazy {
        context.assets.open(CATALOG_FILE).bufferedReader(Charsets.UTF_8).use { WashCatalog.parse(it.readText()) }
    }
    override fun create(now: Long): AppSnapshot = catalog.applyTo(AppSnapshot(ready = true))
    override fun complete(snapshot: AppSnapshot, now: Long): AppSnapshot = catalog.applyTo(snapshot)
    override val builtInPassword: String? = null
    override val repairedIdentityIds: Set<String> = emptySet()

    companion object {
        const val CATALOG_FILE = "washes.json"
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SeedModule {
    @Binds
    @Singleton
    abstract fun seed(impl: CatalogSeedData): SeedData
}
