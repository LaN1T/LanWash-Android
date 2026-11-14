package ru.lanwash.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** База версии 5 (приложение 1.4) открывается новой версией: кэш сохраняется, таблица паролей удаляется. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class DatabaseMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** Создаёт базу ровно по экспортированной схеме версии [version], как её оставило установленное приложение. */
    private fun createFromSchema(file: File, version: Int) {
        val schema = Json.parseToJsonElement(File("schemas/${LanWashDatabase::class.java.name}/$version.json").readText())
            .jsonObject.getValue("database").jsonObject
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            schema.getValue("entities").jsonArray.forEach { entity ->
                val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                db.execSQL(entity.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
            }
            schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.execSQL("INSERT INTO appointments (id, payload) VALUES ('booking-1', '{}')")
            db.execSQL("INSERT INTO credentials (userId, salt, hash) VALUES ('user-1', 'salt', 'hash')")
            db.version = version
        }
    }

    @Test fun version5CacheSurvivesAndPasswordTableIsDropped() = runBlocking {
        val file = context.getDatabasePath("migration-test.db").apply { parentFile?.mkdirs(); delete() }
        createFromSchema(file, 5)
        val database = Room.databaseBuilder(context, LanWashDatabase::class.java, file.absolutePath)
            .addMigrations(RepositoryModule.MIGRATION_3_4, RepositoryModule.MIGRATION_4_5, RepositoryModule.MIGRATION_5_6)
            .build()
        try {
            // Room сверяет схему после миграции: при расхождении открытие базы упадёт.
            assertEquals(listOf("booking-1"), database.dao().appointments().map { it.id })
            database.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { cursor ->
                val tables = generateSequence { if (cursor.moveToNext()) cursor.getString(0) else null }.toList()
                assertFalse("credentials" in tables)
            }
        } finally {
            database.close()
        }
    }
}
