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
