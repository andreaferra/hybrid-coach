package it.andreaferra.hybridcoach.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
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
    /** Sessione scaduta: MyWhoosh resta una fonte mancante finché l'utente non rifà l'accesso o scollega. */
    val myWhooshExpired: Boolean = false,
    /** Notifica del mattino con la prontezza. */
    val morningNotification: Boolean = false,
    /** Minuti dalla mezzanotte (default 7:30). */
    val morningTimeMinute: Int = 7 * 60 + 30,
    /** Token GitHub facoltativo (solo lettura) per controllare gli aggiornamenti: già decifrato, solo in memoria. */
    val githubToken: String = "",
    /** Per il carico bici da potenza. Null = si usa quella di Intervals, se c'è. */
    val ftpW: Int? = null,
    /** Già decifrata, solo in memoria: non mostrarla nella UI né scriverla nei log. */
    val hevyApiKey: String = "",
    /** Per il carico da cardio. Null = si usa quella di Intervals, se c'è. */
    val maxHr: Int? = null,
    /** Ore di sonno di cui l'atleta ha bisogno (prontezza); null = 7,5 h. */
    val sleepNeedH: Double? = null,
    /** FC di soglia (SAFC/LTHR di Garmin); null = stimata da riposo + 85% della riserva. */
    val lthr: Int? = null,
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
        val mwExpired = booleanPreferencesKey("mywhoosh_expired")
        val mwDeviceId = stringPreferencesKey("mywhoosh_device_id")
        val morningOn = booleanPreferencesKey("morning_notification")
        val morningMinute = intPreferencesKey("morning_minute")
        val githubTokenEnc = stringPreferencesKey("github_token_enc")
        val ftp = intPreferencesKey("ftp_w")
        val hevyKeyEnc = stringPreferencesKey("hevy_api_key_enc")
        val maxHr = intPreferencesKey("max_hr")
        /** Bisogno di sonno in minuti (intero: più semplice da salvare di un decimale). */
        val sleepNeedMin = intPreferencesKey("sleep_need_min")
        val lthr = intPreferencesKey("lthr")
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

    /** Solo l'obiettivo (chiesto prima dell'export se manca). */
    suspend fun saveGoal(goal: String) {
        context.dataStore.edit { it[Keys.goal] = goal.trim() }
    }

    /** Ripristino da backup: riempie solo i campi ancora vuoti, senza toccare quelli già impostati. */
    suspend fun restoreIfEmpty(
        athleteId: String, goal: String, myWhooshEmail: String, ftpW: Int?, maxHr: Int?,
        lthr: Int?, sleepNeedMin: Int?, morningNotification: Boolean?, morningMinute: Int?,
    ) {
        context.dataStore.edit {
            if (it[Keys.athleteId].isNullOrBlank() && athleteId.isNotBlank()) it[Keys.athleteId] = athleteId
            if (it[Keys.goal].isNullOrBlank() && goal.isNotBlank()) it[Keys.goal] = goal
            if (it[Keys.mwEmail].isNullOrBlank() && myWhooshEmail.isNotBlank()) it[Keys.mwEmail] = myWhooshEmail
            if (it[Keys.ftp] == null && ftpW != null) it[Keys.ftp] = ftpW
            if (it[Keys.maxHr] == null && maxHr != null) it[Keys.maxHr] = maxHr
            if (it[Keys.lthr] == null && lthr != null) it[Keys.lthr] = lthr
            if (it[Keys.sleepNeedMin] == null && sleepNeedMin != null) it[Keys.sleepNeedMin] = sleepNeedMin
            // Interruttore e ora vanno insieme: se l'utente ha già scelto qui, non si toccano
            if (it[Keys.morningOn] == null && morningNotification != null) {
                it[Keys.morningOn] = morningNotification
                if (morningMinute != null) it[Keys.morningMinute] = morningMinute
            }
        }
    }

    /** Profilo atleta per il calcolo del carico; null = cancella il valore (si torna a quello di Intervals). */
    suspend fun saveProfile(ftpW: Int?, maxHr: Int?, sleepNeedMin: Int? = null, lthr: Int? = null) {
        context.dataStore.edit {
            if (lthr != null) it[Keys.lthr] = lthr else it.remove(Keys.lthr)
            if (ftpW != null) it[Keys.ftp] = ftpW else it.remove(Keys.ftp)
            if (maxHr != null) it[Keys.maxHr] = maxHr else it.remove(Keys.maxHr)
            if (sleepNeedMin != null) it[Keys.sleepNeedMin] = sleepNeedMin else it.remove(Keys.sleepNeedMin)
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

    // ── Notifica e aggiornamenti ──

    suspend fun saveMorningNotification(enabled: Boolean, minuteOfDay: Int) {
        context.dataStore.edit {
            it[Keys.morningOn] = enabled
            it[Keys.morningMinute] = minuteOfDay
        }
    }

    /** Vuoto = cancella il token. */
    suspend fun saveGithubToken(token: String) {
        context.dataStore.edit {
            if (token.isBlank()) it.remove(Keys.githubTokenEnc) else it[Keys.githubTokenEnc] = SecretBox.encrypt(token.trim())
        }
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
            it.remove(Keys.mwExpired)
            if (session.whooshId != null) it[Keys.mwWhooshId] = session.whooshId else it.remove(Keys.mwWhooshId)
        }
    }

    /** Scollegamento voluto: MyWhoosh non è più una fonte attesa. */
    suspend fun clearMyWhoosh() {
        context.dataStore.edit { it.remove(Keys.mwTokenEnc); it.remove(Keys.mwWhooshId); it.remove(Keys.mwExpired) }
    }

    /**
     * Token rifiutato (401): si cancella ma si ricorda che la sessione è scaduta.
     * Se intanto l'utente ha rifatto l'accesso, il token salvato è un altro e non si tocca.
     */
    suspend fun expireMyWhoosh(session: MyWhooshSession) {
        context.dataStore.edit {
            if (it[Keys.mwTokenEnc]?.let { t -> SecretBox.decrypt(t) } == session.token) {
                it.remove(Keys.mwTokenEnc)
                it.remove(Keys.mwWhooshId)
                it[Keys.mwExpired] = true
            }
        }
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
        myWhooshExpired = this[Keys.mwExpired] ?: false,
        morningNotification = this[Keys.morningOn] ?: false,
        morningTimeMinute = this[Keys.morningMinute] ?: (7 * 60 + 30),
        githubToken = this[Keys.githubTokenEnc]?.let { SecretBox.decrypt(it) } ?: "",
        ftpW = this[Keys.ftp],
        hevyApiKey = this[Keys.hevyKeyEnc]?.let { SecretBox.decrypt(it) } ?: "",
        maxHr = this[Keys.maxHr],
        sleepNeedH = this[Keys.sleepNeedMin]?.let { it / 60.0 },
        lthr = this[Keys.lthr],
    )
}
