package it.andreaferra.hybridcoach.coach

import it.andreaferra.hybridcoach.BuildConfig
import it.andreaferra.hybridcoach.data.Session
import it.andreaferra.hybridcoach.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

@Serializable
private data class AuthResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_at") val expiresAt: Long? = null,
    @SerialName("expires_in") val expiresIn: Long? = null,
)

@Serializable
private data class CoachResponse(val advice: String? = null, val error: String? = null)

/**
 * Parla con Supabase: crea un utente anonimo al primo avvio, rinnova il token
 * e chiama la Edge Function "coach". La chiave di Anthropic non passa mai di qui.
 */
class CoachClient(private val http: OkHttpClient, private val settings: SettingsStore) {

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json".toMediaType()
    private val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val anonKey = BuildConfig.SUPABASE_ANON_KEY
    private val authMutex = Mutex()

    fun isConfigured(): Boolean = baseUrl.isNotBlank() && anonKey.isNotBlank()

    suspend fun advice(context: JsonObject): String = withContext(Dispatchers.IO) {
        check(isConfigured()) { "Supabase non configurato: vedi local.properties nel README" }
        val token = validAccessToken()
        val body = buildJsonObject { put("context", context) }.toString().toRequestBody(jsonType)
        val request = Request.Builder()
            .url("$baseUrl/functions/v1/coach")
            .header("apikey", anonKey)
            .header("Authorization", "Bearer $token")
            .post(body)
            .build()
        http.newCall(request).execute().use { resp ->
            val parsed = runCatching { json.decodeFromString<CoachResponse>(resp.body?.string().orEmpty()) }.getOrNull()
            if (!resp.isSuccessful) throw IOException(parsed?.error ?: "Errore del coach (${resp.code})")
            parsed?.advice ?: throw IOException("Risposta vuota dal coach")
        }
    }

    private suspend fun validAccessToken(): String = authMutex.withLock {
        val now = System.currentTimeMillis() / 1000
        val session = settings.session()
        val fresh = when {
            session == null -> signInAnonymously()
            session.expiresAtEpochSec - 60 > now -> session
            else -> runCatching { refresh(session.refreshToken) }.getOrElse { signInAnonymously() }
        }
        if (fresh != session) settings.saveSession(fresh)
        fresh.accessToken
    }

    private fun signInAnonymously(): Session = authCall("$baseUrl/auth/v1/signup", "{}")

    private fun refresh(refreshToken: String): Session {
        val body = buildJsonObject { put("refresh_token", refreshToken) }.toString()
        return authCall("$baseUrl/auth/v1/token?grant_type=refresh_token", body)
    }

    private fun authCall(url: String, body: String): Session {
        val request = Request.Builder()
            .url(url)
            .header("apikey", anonKey)
            .post(body.toRequestBody(jsonType))
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Accesso a Supabase fallito (${resp.code})")
            val auth = json.decodeFromString<AuthResponse>(resp.body?.string().orEmpty())
            val expiresAt = auth.expiresAt
                ?: (System.currentTimeMillis() / 1000 + (auth.expiresIn ?: 3600))
            return Session(auth.accessToken, auth.refreshToken, expiresAt)
        }
    }
}
