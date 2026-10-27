package ru.lanwash.demo.data

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import ru.lanwash.demo.domain.AppSnapshot

/** Демо-сборка: мойки, аккаунты четырёх ролей и история визитов для показа без сервера. */
class DemoSeedData @Inject constructor() : SeedData {
    override fun create(now: Long): AppSnapshot = DemoReviews.attach(DemoData.create(now), now)
    override fun complete(snapshot: AppSnapshot, now: Long): AppSnapshot = DemoReviews.attach(DemoAccounts.complete(snapshot), now)
    override val builtInPassword: String = DemoData.DEMO_PASSWORD
    override val repairedIdentityIds: Set<String> = DemoAccounts.repairedIdentityIds
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SeedModule {
    @Binds
    @Singleton
    abstract fun seed(impl: DemoSeedData): SeedData
}
