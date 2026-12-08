package it.andreaferra.hybridcoach.hevy

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.Instant

/*
 * Client per l'API pubblica di Hevy (app di palestra). Serve un abbonamento Hevy Pro:
 * l'utente crea la API key su hevy.com > Settings > Developer e la incolla nell'app.
 * Autenticazione con l'header "api-key". Documentazione: https://api.hevyapp.com/docs
 */

// I numeri sono "number" nello schema dell'API: si leggono come Double per non fallire su "8.0"
@Serializable
data class HevySet(
    val index: Double? = null,
    /** "normal", "warmup", "dropset", "failure". */
    val type: String? = null,
    @SerialName("weight_kg") val weightKg: Double? = null,
    val reps: Double? = null,
    @SerialName("distance_meters") val distanceM: Double? = null,
    @SerialName("duration_seconds") val durationSec: Double? = null,
    val rpe: Double? = null,
)

@Serializable
data class HevyExercise(
    val index: Double? = null,
    val title: String = "",
    val sets: List<HevySet> = emptyList(),
)

@Serializable
data class HevyWorkout(
    val id: String,
    val title: String? = null,
    /** ISO 8601, es. "2026-12-08T17:30:00Z". */
    @SerialName("start_time") val startTime: String? = null,
    @SerialName("end_time") val endTime: String? = null,
    val exercises: List<HevyExercise> = emptyList(),
)

@Serializable
private data class HevyWorkoutsPage(
    val page: Int = 1,
    @SerialName("page_count") val pageCount: Int = 1,
    val workouts: List<HevyWorkout> = emptyList(),
)

class HevyClient(private val http: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    /**
     * Allenamenti iniziati da [since] in poi. L'API restituisce al massimo 10 allenamenti per pagina,
     * dal più recente: si sfoglia finché si arriva prima di [since] (con un tetto di pagine per sicurezza).
     */
    suspend fun workoutsSince(apiKey: String, since: Instant): List<HevyWorkout> = withContext(Dispatchers.IO) {
        val out = mutableListOf<HevyWorkout>()
        var page = 1
        while (page <= MAX_PAGES) {
            val resp = fetchPage(apiKey, page)
            out += resp.workouts
            val oldest = resp.workouts.mapNotNull { parseInstant(it.startTime) }.minOrNull()
            if (page >= resp.pageCount || resp.workouts.isEmpty() || (oldest != null && oldest.isBefore(since))) break
            page++
        }
        out.filter { w -> parseInstant(w.startTime)?.let { !it.isBefore(since) } ?: false }
    }

    private fun fetchPage(apiKey: String, page: Int): HevyWorkoutsPage {
        val request = Request.Builder()
            .url("https://api.hevyapp.com/v1/workouts?page=$page&pageSize=10")
            .header("api-key", apiKey)
            .header("accept", "application/json")
            .build()
        return http.newCall(request).execute().use { resp ->
            when {
                resp.code == 401 || resp.code == 403 -> throw IOException("API key non valida (serve Hevy Pro)")
                // Con zero allenamenti alcune versioni dell'API rispondono 404 alla pagina 1
                resp.code == 404 && page == 1 -> HevyWorkoutsPage()
                !resp.isSuccessful -> throw IOException("Hevy ha risposto ${resp.code}")
                else -> json.decodeFromString<HevyWorkoutsPage>(resp.body?.string().orEmpty())
            }
        }
    }

    private companion object {
        /** 20 pagine = 200 allenamenti: molto più dei 30 giorni che servono al riepilogo. */
        const val MAX_PAGES = 20
    }
}
