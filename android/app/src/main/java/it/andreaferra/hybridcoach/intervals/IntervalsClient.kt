package it.andreaferra.hybridcoach.intervals

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.LocalDate

@Serializable
data class IntervalsActivity(
    val id: String,
    val name: String? = null,
    val type: String? = null,
    @SerialName("start_date_local") val startDateLocal: String? = null,
    @SerialName("moving_time") val movingTimeSec: Int? = null,
    val distance: Double? = null,
    @SerialName("total_elevation_gain") val elevationGain: Double? = null,
    @SerialName("icu_training_load") val trainingLoad: Int? = null,
    @SerialName("icu_average_watts") val avgWatts: Int? = null,
    @SerialName("icu_weighted_avg_watts") val normalizedWatts: Int? = null,
    @SerialName("average_heartrate") val avgHr: Int? = null,
    @SerialName("icu_intensity") val intensity: Double? = null,
    /** Fatica percepita 1-10 segnata dall'utente su Intervals/Garmin (può mancare). */
    @SerialName("icu_rpe") val rpe: Int? = null,
    /** FTP e FC dell'atleta al momento dell'attività, come impostate su Intervals (possono mancare). */
    @SerialName("icu_ftp") val ftp: Int? = null,
    @SerialName("athlete_max_hr") val athleteMaxHr: Int? = null,
    @SerialName("icu_resting_hr") val restingHr: Int? = null,
    /** Secondi per zona di potenza e di FC. Formato tollerante: lista di numeri o di oggetti {id, secs}. */
    @SerialName("icu_zone_times") val powerZoneTimes: JsonElement? = null,
    @SerialName("icu_hr_zone_times") val hrZoneTimes: JsonElement? = null,
)

/**
 * Secondi per zona dal JSON di Intervals. Accetta [120, 300, …] oppure [{"id":"Z1","secs":120}, …];
 * la voce "SS" (sweet spot) si salta perché si sovrappone alle zone 3-4.
 */
fun zoneSeconds(el: JsonElement?): List<Int> {
    val arr = el as? JsonArray ?: return emptyList()
    return arr.mapNotNull { item ->
        when (item) {
            is JsonPrimitive -> item.intOrNull ?: item.doubleOrNull?.toInt()
            is JsonObject -> {
                val id = (item["id"] as? JsonPrimitive)?.contentOrNull
                if (id.equals("SS", ignoreCase = true)) null
                else (item["secs"] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }
            }
            else -> null
        }
    }
}

/** Una giornata di benessere su Intervals.icu (id = data "2026-12-08"). HRV e sonno arrivano dal Garmin. */
@Serializable
data class IntervalsWellness(
    val id: String,
    /** Forma fisica: carico cronico (~42 giorni). */
    val ctl: Double? = null,
    /** Fatica: carico acuto (~7 giorni). */
    val atl: Double? = null,
    val restingHR: Int? = null,
    /** HRV rMSSD notturno, in ms. */
    val hrv: Double? = null,
    val sleepSecs: Int? = null,
    /** Punteggio del sonno dell'orologio (Garmin, 0-100). */
    val sleepScore: Double? = null,
    /** VO2max dell'orologio (Garmin), ml/kg/min. */
    val vo2max: Double? = null,
    /** Prontezza scritta nel benessere Intervals (da Garmin o a mano): solo per confronto, se c'è. */
    val readiness: Double? = null,
    /** Peso in kg (da Garmin o inserito su Intervals). */
    val weight: Double? = null,
)

/**
 * Client per l'API di Intervals.icu con la API key personale dell'utente
 * (Impostazioni > Developer Settings su intervals.icu). Autenticazione Basic: utente "API_KEY".
 */
class IntervalsClient(private val http: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    suspend fun activities(athleteId: String, apiKey: String, oldest: LocalDate, newest: LocalDate): List<IntervalsActivity> =
        withContext(Dispatchers.IO) {
            val url = "https://intervals.icu/api/v1/athlete/$athleteId/activities?oldest=$oldest&newest=$newest"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", Credentials.basic("API_KEY", apiKey))
                .build()
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Intervals.icu ha risposto ${resp.code}")
                json.decodeFromString<List<IntervalsActivity>>(resp.body?.string().orEmpty())
            }
        }

    suspend fun wellness(athleteId: String, apiKey: String, oldest: LocalDate, newest: LocalDate): List<IntervalsWellness> =
        withContext(Dispatchers.IO) {
            val url = "https://intervals.icu/api/v1/athlete/$athleteId/wellness?oldest=$oldest&newest=$newest"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", Credentials.basic("API_KEY", apiKey))
                .build()
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Intervals.icu (benessere) ha risposto ${resp.code}")
                json.decodeFromString<List<IntervalsWellness>>(resp.body?.string().orEmpty())
            }
        }

    /**
     * Curva di potenza degli ultimi [days] giorni fino a [newest] per un tipo di attività
     * ("Ride" o "VirtualRide"): serve alla stima del VO2max quando Garmin non lo manda.
     */
    suspend fun powerCurve(athleteId: String, apiKey: String, type: String, newest: LocalDate, days: Long): List<IntervalsCurve> =
        withContext(Dispatchers.IO) {
            val url = "https://intervals.icu/api/v1/athlete/$athleteId/power-curves?type=$type&curves=${days}d&newest=$newest"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", Credentials.basic("API_KEY", apiKey))
                .build()
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Intervals.icu (curve di potenza) ha risposto ${resp.code}")
                json.decodeFromString<IntervalsCurveSet>(resp.body?.string().orEmpty()).list
            }
        }
}
