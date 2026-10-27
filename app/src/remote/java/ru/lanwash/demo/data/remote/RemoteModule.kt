package ru.lanwash.demo.data.remote

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import ru.lanwash.demo.domain.LanWashRepository

@Module
@InstallIn(SingletonComponent::class)
abstract class RemoteModule {
    @Binds
    @Singleton
    abstract fun repository(impl: RemoteLanWashRepository): LanWashRepository
}
