package it.andreaferra.hybridcoach.mywhoosh

import it.andreaferra.hybridcoach.data.MyWhooshSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.UUID

/** Errore 401: il token è scaduto e serve un nuovo login. */
class MyWhooshSessionExpired : IOException("Sessione MyWhoosh scaduta: rifai l'accesso nelle Impostazioni")

/**
 * Client MyWhoosh, portato da mywhoosh2garmin. API NON ufficiali (documentate dalla community):
 * possono cambiare senza preavviso. Qui serve solo l'elenco attività, niente download dei FIT.
 */
class MyWhooshClient(private val http: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonType = "application/json".toMediaType()

    private companion object {
        const val LOGIN_URL = "https://services.mywhoosh.com/http-service/api/login"
        const val ACTIVITIES_URL = "https://service14.mywhoosh.com/v2/rider/profile/activities"
    }

    suspend fun login(email: String, password: String, deviceId: String): MyWhooshSession = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("Username", email.trim())
            put("Password", password)
            put("Platform", "Android")
            put("Action", 1001)
            put("CorrelationId", UUID.randomUUID().toString())
            put("DeviceId", deviceId)
            put("Authorization", "")
        }.toString()
        val request = Request.Builder().url(LOGIN_URL).post(body.toRequestBody(jsonType)).build()
        http.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("Login MyWhoosh: errore ${resp.code}")
            val o = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
                ?: throw IOException("Login MyWhoosh: risposta non valida")
            val token = o.str("AccessToken")
            if (o["Success"]?.jsonPrimitive?.booleanOrNull == false || token == null) {
                throw IOException(o.str("Message") ?: "Email o password errate")
            }
            MyWhooshSession(token = "Bearer $token", whooshId = o.str("WhooshId"))
        }
    }

    /** Attività dalla più recente fino a [fromEpochSec], al massimo [maxPages] pagine. */
    suspend fun activitiesSince(session: MyWhooshSession, fromEpochSec: Long, maxPages: Int = 5): List<MyWhooshActivity> =
        withContext(Dispatchers.IO) {
            val all = LinkedHashMap<String, MyWhooshActivity>()
            for (page in 1..maxPages) {
                val body = buildJsonObject { put("page", page); put("sortDate", "DESC") }.toString()
                val request = Request.Builder()
                    .url(ACTIVITIES_URL)
                    .header("Authorization", session.token)
                    .apply { session.whooshId?.let { header("User-ID", it) } }
                    .post(body.toRequestBody(jsonType))
                    .build()
                val root: JsonElement = http.newCall(request).execute().use { resp ->
                    if (resp.code == 401) throw MyWhooshSessionExpired()
                    if (!resp.isSuccessful) {
                        if (all.isNotEmpty()) return@withContext all.values.toList()
                        throw IOException("Attività MyWhoosh: errore ${resp.code}")
                    }
                    json.parseToJsonElement(resp.body?.string().orEmpty())
                }
                val items = MyWhooshParser.parse(root)
                val fresh = items.filter { all.putIfAbsent(it.id, it) == null }
                if (fresh.isEmpty()) break
                if (items.minOf { it.startEpochSec } in 1 until fromEpochSec) break // arrivati prima del periodo
            }
            all.values.filter { it.startEpochSec >= fromEpochSec }.sortedByDescending { it.startEpochSec }
        }

    private fun JsonObject.str(key: String) = this[key]?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.takeIf { it.isNotBlank() }
}
