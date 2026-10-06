package ru.lanwash.demo.data

import android.content.Context
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import ru.lanwash.demo.domain.LanWashRepository

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun repository(impl: LocalLanWashRepository): LanWashRepository

    companion object {
        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context): DemoDatabase =
            Room.databaseBuilder(context, DemoDatabase::class.java, "lanwash.db").fallbackToDestructiveMigration().build()
    }
}
