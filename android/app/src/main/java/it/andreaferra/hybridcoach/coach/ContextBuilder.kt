package it.andreaferra.hybridcoach.coach

import androidx.health.connect.client.records.ExerciseSessionRecord
import it.andreaferra.hybridcoach.data.GymDao
import it.andreaferra.hybridcoach.data.SettingsStore
import it.andreaferra.hybridcoach.health.HealthRepository
import it.andreaferra.hybridcoach.intervals.IntervalsClient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Prepara il riassunto compatto che viene mandato a Claude:
 * niente stream grezzi, solo i numeri che servono a decidere la seduta di oggi.
 */
class ContextBuilder(
    private val health: HealthRepository,
    private val intervals: IntervalsClient,
    private val gymDao: GymDao,
    private val settings: SettingsStore,
) {
    private val days = 14
    private val cyclingTypes = setOf(
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY,
    )

    /** Ritorna il contesto e l'elenco delle fonti che non è stato possibile leggere. */
    suspend fun build(): Pair<JsonObject, List<String>> {
        val warnings = mutableListOf<String>()
        val s = settings.current()
        val today = LocalDate.now()
        val from = today.minusDays(days.toLong() - 1)
        val useIntervals = s.intervalsAthleteId.isNotBlank() && s.intervalsApiKey.isNotBlank()

        val rides = if (useIntervals) {
            runCatching { intervals.activities(s.intervalsAthleteId, s.intervalsApiKey, from, today) }
                .onFailure { warnings += "Intervals.icu: ${it.message}" }
                .getOrDefault(emptyList())
        } else emptyList()

        val healthOk = runCatching { health.hasAllPermissions() }.getOrDefault(false)
        if (!healthOk) warnings += "Health Connect: permessi mancanti"
        val recovery = if (healthOk) {
            runCatching { health.recovery(days) }.onFailure { warnings += "Recupero: ${it.message}" }.getOrDefault(emptyList())
        } else emptyList()
        val otherWorkouts = if (healthOk) {
            runCatching { health.workouts(days) }.getOrDefault(emptyList())
                // Se le uscite arrivano da Intervals, da Health Connect prendiamo solo il resto (evita doppioni)
                .filter { !useIntervals || it.type !in cyclingTypes }
        } else emptyList()

        val gym = gymDao.since(from.toEpochDay())

        val context = buildJsonObject {
            put("oggi", today.toString())
            if (s.goal.isNotBlank()) put("obiettivo", s.goal)

            putJsonArray("bici_intervals") {
                rides.forEach { a ->
                    addJsonObject {
                        put("data", a.startDateLocal?.take(10))
                        put("tipo", a.type)
                        put("nome", a.name?.take(60))
                        a.movingTimeSec?.let { put("durata_min", it / 60) }
                        a.distance?.let { put("km", (it / 100).roundToInt() / 10.0) }
                        a.elevationGain?.let { put("dislivello_m", it.roundToInt()) }
                        a.trainingLoad?.let { put("carico", it) }
                        a.normalizedWatts?.let { put("np_w", it) }
                        a.avgWatts?.let { put("media_w", it) }
                        a.avgHr?.let { put("fc_media", it) }
                        a.intensity?.let { put("intensita_pct", it.roundToInt()) }
                    }
                }
            }

            putJsonArray("palestra") {
                gym.groupBy { it.epochDay }.forEach { (day, entries) ->
                    addJsonObject {
                        put("data", LocalDate.ofEpochDay(day).toString())
                        putJsonArray("esercizi") {
                            entries.forEach { e ->
                                val load = e.weightKg?.let { " @${it}kg" } ?: ""
                                val rpe = e.rpe?.let { " RPE $it" } ?: ""
                                add(kotlinx.serialization.json.JsonPrimitive("${e.exercise} ${e.sets}x${e.reps}$load$rpe"))
                            }
                        }
                    }
                }
            }

            putJsonArray("altre_attivita_garmin") {
                otherWorkouts.forEach { w ->
                    addJsonObject {
                        put("data", w.date.toString())
                        put("tipo", exerciseName(w.type))
                        w.title?.let { put("nome", it.take(60)) }
                        put("durata_min", w.durationMin)
                    }
                }
            }

            putJsonObject("recupero") {
                putJsonArray("giorni") {
                    recovery.forEach { r ->
                        addJsonObject {
                            put("data", r.date.toString())
                            r.hrvMs?.let { put("hrv_ms", it.roundToInt()) }
                            r.restingHr?.let { put("fc_riposo", it) }
                            r.sleepHours?.let { put("sonno_h", (it * 10).roundToInt() / 10.0) }
                        }
                    }
                }
                recovery.mapNotNull { it.hrvMs }.takeIf { it.isNotEmpty() }?.let {
                    put("hrv_media_periodo", it.average().roundToInt())
                }
                recovery.mapNotNull { it.restingHr }.takeIf { it.isNotEmpty() }?.let {
                    put("fc_riposo_media_periodo", it.average().roundToInt())
                }
            }
        }
        return context to warnings
    }

    private fun exerciseName(type: Int): String = when (type) {
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "bici"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "rulli"
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "corsa"
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "camminata"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "escursione"
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "forza"
        ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "pesi"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "nuoto"
        ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "yoga"
        else -> "altro"
    }
}
