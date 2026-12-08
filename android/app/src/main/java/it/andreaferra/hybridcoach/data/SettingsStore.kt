package it.andreaferra.hybridcoach.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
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

class SettingsStore(private val context: Context) {

    private object Keys {
        val athleteId = stringPreferencesKey("intervals_athlete_id")
        val apiKey = stringPreferencesKey("intervals_api_key")
        val goal = stringPreferencesKey("goal")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): UserSettings = settings.first()

    suspend fun saveSettings(s: UserSettings) {
        context.dataStore.edit {
            it[Keys.athleteId] = s.intervalsAthleteId.trim()
            it[Keys.apiKey] = s.intervalsApiKey.trim()
            it[Keys.goal] = s.goal.trim()
        }
    }

    private fun Preferences.toSettings() = UserSettings(
        intervalsAthleteId = this[Keys.athleteId] ?: "",
        intervalsApiKey = this[Keys.apiKey] ?: "",
        goal = this[Keys.goal] ?: "",
    )
}
