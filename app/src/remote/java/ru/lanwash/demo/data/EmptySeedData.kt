package ru.lanwash.demo.data

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import ru.lanwash.demo.domain.AppSnapshot

/** client и business: пустая база без встроенных аккаунтов и демо-истории. Временно, до репозитория на сервере. */
class EmptySeedData @Inject constructor() : SeedData {
    override fun create(now: Long): AppSnapshot = AppSnapshot(ready = true)
    override fun complete(snapshot: AppSnapshot, now: Long): AppSnapshot = snapshot
    override val builtInPassword: String? = null
    override val repairedIdentityIds: Set<String> = emptySet()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SeedModule {
    @Binds
    @Singleton
    abstract fun seed(impl: EmptySeedData): SeedData
}
