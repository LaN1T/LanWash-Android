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

@Module
@InstallIn(SingletonComponent::class)
/** Общее для всех сборок: шифрование сессии и локальная база (в client и business — кэш последнего снимка). */
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun sessionCipher(impl: KeystoreSessionCipher): SessionCipher

    companion object {
        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context): DemoDatabase =
            Room.databaseBuilder(context, DemoDatabase::class.java, "lanwash.db")
                .addMigrations(MIGRATION_3_4, MIGRATION_4_5)
                // Пересоздаём только совсем старые схемы; обновление с v3 сохраняет аккаунты, записи и бонусы.
                .fallbackToDestructiveMigrationFrom(true, 1, 2)
                .build()

        /** v5: абонементы сети и отзывы клиентов. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `subscription_plans` (`id` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `reviews` (`id` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`id`))")
            }
        }

        /** v4 добавила только таблицу сетей моек. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `wash_networks` (`id` TEXT NOT NULL, `payload` TEXT NOT NULL, PRIMARY KEY(`id`))")
            }
        }
    }
}
