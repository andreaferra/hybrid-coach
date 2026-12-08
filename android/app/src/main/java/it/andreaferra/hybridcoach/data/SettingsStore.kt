package it.andreaferra.hybridcoach.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "settings")

data class UserSettings(
    val intervalsAthleteId: String = "",
    /** Già decifrata, solo in memoria: non mostrarla nella UI né scriverla nei log. */
    val intervalsApiKey: String = "",
    val goal: String = "",
    val myWhooshEmail: String = "",
    val myWhooshLoggedIn: Boolean = false,
    /** Per il carico bici da potenza. Null = si usa quella di Intervals, se c'è. */
    val ftpW: Int? = null,
    /** Già decifrata, solo in memoria: non mostrarla nella UI né scriverla nei log. */
    val hevyApiKey: String = "",
    /** Per il carico da cardio. Null = si usa quella di Intervals, se c'è. */
    val maxHr: Int? = null,
) {
    val intervalsConfigured get() = intervalsAthleteId.isNotBlank() && intervalsApiKey.isNotBlank()
    val hevyConfigured get() = hevyApiKey.isNotBlank()
}

/** Sessione MyWhoosh: token e id utente ottenuti al login (la password non si salva). */
data class MyWhooshSession(val token: String, val whooshId: String?)

/**
 * Impostazioni in DataStore. I segreti (API key Intervals, token MyWhoosh) sono salvati cifrati
 * con [SecretBox]; le chiavi in chiaro della versione precedente vengono migrate e cancellate.
 */
class SettingsStore(private val context: Context) {

    private object Keys {
        val athleteId = stringPreferencesKey("intervals_athlete_id")
        /** Versioni fino alla build 7: API key in chiaro. Letta solo per migrarla. */
        val apiKeyPlain = stringPreferencesKey("intervals_api_key")
        val apiKeyEnc = stringPreferencesKey("intervals_api_key_enc")
        val goal = stringPreferencesKey("goal")
        val mwEmail = stringPreferencesKey("mywhoosh_email")
        val mwTokenEnc = stringPreferencesKey("mywhoosh_token_enc")
        val mwWhooshId = stringPreferencesKey("mywhoosh_whoosh_id")
        val mwDeviceId = stringPreferencesKey("mywhoosh_device_id")
        val ftp = intPreferencesKey("ftp_w")
        val hevyKeyEnc = stringPreferencesKey("hevy_api_key_enc")
        val maxHr = intPreferencesKey("max_hr")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { it.toSettings() }

    /** Impostazioni correnti; alla prima lettura cifra l'eventuale API key rimasta in chiaro. */
    suspend fun current(): UserSettings {
        migratePlainApiKey()
        return settings.first()
    }

    /** [newApiKey] vuota = lascia quella già salvata. */
    suspend fun saveSettings(athleteId: String, goal: String, newApiKey: String) {
        context.dataStore.edit {
            it[Keys.athleteId] = athleteId.trim()
            it[Keys.goal] = goal.trim()
            if (newApiKey.isNotBlank()) {
                it[Keys.apiKeyEnc] = SecretBox.encrypt(newApiKey.trim())
                it.remove(Keys.apiKeyPlain)
            }
        }
    }

    /** Profilo atleta per il calcolo del carico; null = cancella il valore (si torna a quello di Intervals). */
    suspend fun saveProfile(ftpW: Int?, maxHr: Int?) {
        context.dataStore.edit {
            if (ftpW != null) it[Keys.ftp] = ftpW else it.remove(Keys.ftp)
            if (maxHr != null) it[Keys.maxHr] = maxHr else it.remove(Keys.maxHr)
        }
    }

    // ── Hevy ──

    suspend fun saveHevyApiKey(key: String) {
        if (key.isBlank()) return
        context.dataStore.edit { it[Keys.hevyKeyEnc] = SecretBox.encrypt(key.trim()) }
    }

    suspend fun clearHevyApiKey() {
        context.dataStore.edit { it.remove(Keys.hevyKeyEnc) }
    }

    suspend fun clearIntervalsApiKey() {
        context.dataStore.edit { it.remove(Keys.apiKeyEnc); it.remove(Keys.apiKeyPlain) }
    }

    // ── MyWhoosh ──

    suspend fun myWhooshSession(): MyWhooshSession? {
        val p = context.dataStore.data.first()
        val token = p[Keys.mwTokenEnc]?.let { SecretBox.decrypt(it) } ?: return null
        return MyWhooshSession(token, p[Keys.mwWhooshId])
    }

    suspend fun saveMyWhooshSession(email: String, session: MyWhooshSession) {
        context.dataStore.edit {
            it[Keys.mwEmail] = email.trim()
            it[Keys.mwTokenEnc] = SecretBox.encrypt(session.token)
            if (session.whooshId != null) it[Keys.mwWhooshId] = session.whooshId else it.remove(Keys.mwWhooshId)
        }
    }

    suspend fun clearMyWhoosh() {
        context.dataStore.edit { it.remove(Keys.mwTokenEnc); it.remove(Keys.mwWhooshId) }
    }

    /** Id dispositivo per il login MyWhoosh: generato una volta e poi sempre uguale. */
    suspend fun myWhooshDeviceId(): String {
        context.dataStore.data.first()[Keys.mwDeviceId]?.let { return it }
        val id = UUID.randomUUID().toString()
        context.dataStore.edit { it[Keys.mwDeviceId] = id }
        return id
    }

    private suspend fun migratePlainApiKey() {
        val plain = context.dataStore.data.first()[Keys.apiKeyPlain] ?: return
        context.dataStore.edit {
            if (plain.isNotBlank()) it[Keys.apiKeyEnc] = SecretBox.encrypt(plain)
            it.remove(Keys.apiKeyPlain)
        }
    }

    private fun Preferences.toSettings() = UserSettings(
        intervalsAthleteId = this[Keys.athleteId] ?: "",
        intervalsApiKey = this[Keys.apiKeyEnc]?.let { SecretBox.decrypt(it) } ?: this[Keys.apiKeyPlain] ?: "",
        goal = this[Keys.goal] ?: "",
        myWhooshEmail = this[Keys.mwEmail] ?: "",
        myWhooshLoggedIn = this[Keys.mwTokenEnc] != null,
        ftpW = this[Keys.ftp],
        hevyApiKey = this[Keys.hevyKeyEnc]?.let { SecretBox.decrypt(it) } ?: "",
        maxHr = this[Keys.maxHr],
    )
}
