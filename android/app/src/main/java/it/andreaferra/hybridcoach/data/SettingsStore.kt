package it.andreaferra.hybridcoach.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

data class UserSettings(
    val intervalsAthleteId: String = "",
    val intervalsApiKey: String = "",
    val goal: String = "",
)

data class CachedAdvice(val text: String, val epochDay: Long)

data class Session(val accessToken: String, val refreshToken: String, val expiresAtEpochSec: Long)

class SettingsStore(private val context: Context) {

    private object Keys {
        val athleteId = stringPreferencesKey("intervals_athlete_id")
        val apiKey = stringPreferencesKey("intervals_api_key")
        val goal = stringPreferencesKey("goal")
        val adviceText = stringPreferencesKey("advice_text")
        val adviceDay = longPreferencesKey("advice_day")
        val accessToken = stringPreferencesKey("sb_access_token")
        val refreshToken = stringPreferencesKey("sb_refresh_token")
        val expiresAt = longPreferencesKey("sb_expires_at")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { it.toSettings() }

    val cachedAdvice: Flow<CachedAdvice?> = context.dataStore.data.map { p ->
        val text = p[Keys.adviceText] ?: return@map null
        CachedAdvice(text, p[Keys.adviceDay] ?: 0L)
    }

    suspend fun current(): UserSettings = settings.first()

    suspend fun saveSettings(s: UserSettings) {
        context.dataStore.edit {
            it[Keys.athleteId] = s.intervalsAthleteId.trim()
            it[Keys.apiKey] = s.intervalsApiKey.trim()
            it[Keys.goal] = s.goal.trim()
        }
    }

    suspend fun saveAdvice(text: String, epochDay: Long) {
        context.dataStore.edit {
            it[Keys.adviceText] = text
            it[Keys.adviceDay] = epochDay
        }
    }

    suspend fun session(): Session? {
        val p = context.dataStore.data.first()
        val access = p[Keys.accessToken] ?: return null
        val refresh = p[Keys.refreshToken] ?: return null
        return Session(access, refresh, p[Keys.expiresAt] ?: 0L)
    }

    suspend fun saveSession(s: Session) {
        context.dataStore.edit {
            it[Keys.accessToken] = s.accessToken
            it[Keys.refreshToken] = s.refreshToken
            it[Keys.expiresAt] = s.expiresAtEpochSec
        }
    }

    private fun Preferences.toSettings() = UserSettings(
        intervalsAthleteId = this[Keys.athleteId] ?: "",
        intervalsApiKey = this[Keys.apiKey] ?: "",
        goal = this[Keys.goal] ?: "",
    )
}
