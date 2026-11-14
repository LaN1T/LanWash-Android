package ru.lanwash.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.lanwash.domain.ThemeMode

private val Context.lanWashPreferences by preferencesDataStore(name = "lanwash_settings")

internal data class AppSettings(val userId: String? = null, val theme: ThemeMode = ThemeMode.SYSTEM)

@Singleton
open class SettingsStore @Inject constructor(@ApplicationContext context: Context, private val cipher: SessionCipher) {
    private val appContext = context
    private val store = context.lanWashPreferences
    // Сессия хранится зашифрованной ключом Android Keystore. Открытый ключ «current_user» из версий
    // до 1.2.0 не читается и удаляется при следующем входе или выходе — после обновления нужно войти заново.
    private val sessionKey = stringPreferencesKey("session")
    private val legacyUserKey = stringPreferencesKey("current_user")
    // client и business: токен сессии на сервере, тоже зашифрован ключом Keystore.
    private val apiTokenKey = stringPreferencesKey("api_session")
    private val themeKey = stringPreferencesKey("theme_mode")
    private val deliveredRemindersKey = stringSetPreferencesKey("delivered_visit_reminders")
    private val submittedApplicationsKey = stringSetPreferencesKey("submitted_wash_applications")
    internal val submittedApplicationIds = store.data.catch { error ->
        if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw error
    }.map { preferences -> preferences[submittedApplicationsKey].orEmpty() }
    /**
     * Заявка, поданная с этого телефона. [claimToken] (client и business) — одноразовый ключ для получения пароля владельца;
     * хранится зашифрованным ключом Android Keystore, как сессия, и удаляется после выдачи пароля.
     */
    internal suspend fun addSubmittedApplication(id: String, claimToken: String? = null) {
        val sealed = claimToken?.takeIf { it.isNotBlank() }?.let(cipher::encrypt)
        store.edit { preferences ->
            preferences[submittedApplicationsKey] = preferences[submittedApplicationsKey].orEmpty() + id
            if (sealed != null) preferences[applicationClaimKey(id)] = sealed
        }
    }

    private fun applicationClaimKey(id: String) = stringPreferencesKey("$APPLICATION_CLAIM_PREFIX$id")

    /** Ключ получения пароля по заявке или null, если его нет на этом телефоне (или он не расшифровывается). */
    internal suspend fun applicationClaim(id: String): String? = store.data.first()[applicationClaimKey(id)]?.let(cipher::decrypt)

    /** Заявки, по которым на телефоне есть ключ получения пароля. */
    internal suspend fun applicationClaimIds(): Set<String> = store.data.first().asMap().keys
        .map { it.name }.filter { it.startsWith(APPLICATION_CLAIM_PREFIX) }.map { it.removePrefix(APPLICATION_CLAIM_PREFIX) }.toSet()

    internal suspend fun removeApplicationClaims(ids: Collection<String>) {
        if (ids.isEmpty()) return
        store.edit { preferences -> ids.forEach { preferences.remove(applicationClaimKey(it)) } }
    }
    internal val settings = store.data.catch { error ->
        if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw error
    }.map { preferences ->
        AppSettings(preferences[sessionKey]?.let(cipher::decrypt),
            runCatching { ThemeMode.valueOf(preferences[themeKey].orEmpty()) }.getOrDefault(ThemeMode.SYSTEM))
    }

    private fun favoriteWashesKey(userId: String) = stringSetPreferencesKey("favorite_wash_ids_$userId")
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal val favoriteWashIds = settings.flatMapLatest { current ->
        store.data.catch { error ->
            if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw error
        }.map { preferences ->
            val userId = current.userId
            if (userId == null) emptySet() else preferences[favoriteWashesKey(userId)].orEmpty()
        }
    }
    internal suspend fun toggleFavorite(id: String) {
        val userId = settings.first().userId ?: return
        val key = favoriteWashesKey(userId)
        store.edit { preferences ->
            val current = preferences[key].orEmpty()
            preferences[key] = if (id in current) current - id else current + id
        }
    }

    internal suspend fun setUser(id: String?) {
        withReminderDelivery {
            val sealed = id?.let(cipher::encrypt)
            store.edit { preferences ->
                preferences.remove(legacyUserKey)
                if (sealed == null) preferences.remove(sessionKey) else preferences[sessionKey] = sealed
            }
        }
    }

    internal val apiToken = store.data.catch { error ->
        if (error is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw error
    }.map { preferences -> preferences[apiTokenKey]?.let(cipher::decrypt) }

    /** Вход и выход в client и business: пользователь и токен сервера меняются вместе. */
    internal suspend fun setSession(userId: String?, token: String?) {
        withReminderDelivery {
            val sealedUser = userId?.let(cipher::encrypt)
            val sealedToken = token?.let(cipher::encrypt)
            store.edit { preferences ->
                preferences.remove(legacyUserKey)
                if (sealedUser == null) preferences.remove(sessionKey) else preferences[sessionKey] = sealedUser
                if (sealedToken == null) preferences.remove(apiTokenKey) else preferences[apiTokenKey] = sealedToken
            }
        }
    }

    /** Только для тестов: записать значение в обход шифрования, как это сделал бы злоумышленник или старая версия. */
    @androidx.annotation.VisibleForTesting
    internal suspend fun writeRawForTest(key: String, value: String) {
        store.edit { it[stringPreferencesKey(key)] = value }
    }

    @androidx.annotation.VisibleForTesting
    internal suspend fun readRawForTest(key: String): String? = store.data.first()[stringPreferencesKey(key)]

    internal suspend fun setTheme(mode: ThemeMode) {
        ThemePrefs.save(appContext, mode)
        store.edit { it[themeKey] = mode.name }
    }

    internal suspend fun deliveredReminders(): Set<String> = store.data.first()[deliveredRemindersKey].orEmpty()

    /** Отмечает напоминание показанным — только после показа. Отметки прежних версий сохраняются. */
    internal open suspend fun claimReminder(key: String): Boolean {
        var claimed = false
        store.edit { preferences ->
            val delivered = preferences[deliveredRemindersKey].orEmpty()
            if (key !in delivered) {
                preferences[deliveredRemindersKey] = delivered + key
                claimed = true
            }
        }
        return claimed
    }

    /** Смена аккаунта, отмена и показ напоминания выполняются по очереди, в одном порядке. */
    internal suspend fun <T> withReminderDelivery(block: suspend () -> T): T = reminderDeliveryMutex.withLock { block() }

    private companion object {
        // DataStore один на контекст, даже если SettingsStore создан несколько раз (тесты, Worker).
        val reminderDeliveryMutex = Mutex()
        const val APPLICATION_CLAIM_PREFIX = "wash_application_claim_"
    }
}
