package ru.lanwash.demo.data

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

    @Binds
    @Singleton
    abstract fun sessionCipher(impl: KeystoreSessionCipher): SessionCipher

    companion object {
        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context): DemoDatabase =
            Room.databaseBuilder(context, DemoDatabase::class.java, "lanwash.db")
                .addMigrations(MIGRATION_3_4)
                // Пересоздаём только совсем старые схемы; обновление с v3 сохраняет аккаунты, записи и бонусы.
                .fallbackToDestructiveMigrationFrom(true, 1, 2)
                .build()

        /** v4 добавила только таблицу сетей моек. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `wash_networks` (`id` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`id`))")
            }
        }
    }
}
