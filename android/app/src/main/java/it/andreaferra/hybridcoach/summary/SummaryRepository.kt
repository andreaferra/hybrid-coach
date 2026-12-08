package it.andreaferra.hybridcoach.summary

import androidx.health.connect.client.records.ExerciseSessionRecord
import it.andreaferra.hybridcoach.data.GymDao
import it.andreaferra.hybridcoach.data.SettingsStore
import it.andreaferra.hybridcoach.health.DailyRecovery
import it.andreaferra.hybridcoach.health.HealthRepository
import it.andreaferra.hybridcoach.intervals.IntervalsClient
import java.time.LocalDate
import kotlin.math.roundToInt

data class DaySummary(
    val date: LocalDate,
    val rides: List<String>,
    val gym: List<String>,
    val other: List<String>,
    val recovery: DailyRecovery?,
)

data class Summary(
    val days: List<DaySummary>,
    val hrvAvg: Int?,
    val restingHrAvg: Int?,
    val weeklyLoad: Int,
    val weeklyGymSessions: Int,
    val warnings: List<String>,
)

/** Mette insieme bici (Intervals.icu), palestra (locale) e recupero (Health Connect) giorno per giorno. */
class SummaryRepository(
    private val health: HealthRepository,
    private val intervals: IntervalsClient,
    private val gymDao: GymDao,
    private val settings: SettingsStore,
) {
    private val cyclingTypes = setOf(
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY,
    )

    suspend fun build(days: Int = 14): Summary {
        val warnings = mutableListOf<String>()
        val s = settings.current()
        val today = LocalDate.now()
        val from = today.minusDays(days.toLong() - 1)
        val useIntervals = s.intervalsAthleteId.isNotBlank() && s.intervalsApiKey.isNotBlank()
        if (!useIntervals) warnings += "Intervals.icu non configurato (Impostazioni)"

        val rides = if (useIntervals) {
            runCatching { intervals.activities(s.intervalsAthleteId, s.intervalsApiKey, from, today) }
                .onFailure { warnings += "Intervals.icu: ${it.message}" }
                .getOrDefault(emptyList())
        } else emptyList()

        // Ogni tipo di dato si legge se il suo permesso è concesso, indipendentemente dagli altri
        val granted = runCatching { health.grantedPermissions() }.getOrDefault(emptySet())
        if (granted.isEmpty()) {
            warnings += "Health Connect: nessun permesso concesso"
        } else if (!granted.containsAll(health.permissions)) {
            warnings += "Health Connect: alcuni permessi mancanti"
        }
        val recovery = runCatching { health.recovery(days, granted) }
            .onFailure { warnings += "Recupero: ${it.message}" }
            .getOrDefault(emptyList())
        val allHealthWorkouts = runCatching { health.workouts(days, granted) }
            .onFailure { warnings += "Allenamenti Health Connect: ${it.message}" }
            .getOrDefault(emptyList())
        // Se le uscite arrivano da Intervals, da Health Connect prendiamo solo il resto (evita doppioni)
        val otherWorkouts = allHealthWorkouts.filter { !useIntervals || it.type !in cyclingTypes }

        if (!useIntervals && allHealthWorkouts.isEmpty()) {
            warnings += "Nessuna uscita trovata: configura Intervals.icu oppure attiva Health Connect in Garmin Connect (Impostazioni > Verifica fonti)"
        }

        val gym = gymDao.since(from.toEpochDay())

        val ridesByDay = rides.groupBy { it.startDateLocal?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } }
        val gymByDay = gym.groupBy { LocalDate.ofEpochDay(it.epochDay) }
        val otherByDay = otherWorkouts.groupBy { it.date }
        val recoveryByDay = recovery.associateBy { it.date }

        val daySummaries = (0 until days).map { offset ->
            val d = today.minusDays(offset.toLong())
            DaySummary(
                date = d,
                rides = ridesByDay[d].orEmpty().map { a ->
                    buildList {
                        add(a.name ?: a.type ?: "Uscita")
                        a.movingTimeSec?.let { add("${it / 60} min") }
                        a.distance?.let { add("${(it / 1000).roundToInt()} km") }
                        a.trainingLoad?.let { add("carico $it") }
                        a.normalizedWatts?.let { add("NP $it W") }
                    }.joinToString(" · ")
                },
                gym = gymByDay[d].orEmpty().map { e ->
                    "${e.exercise} ${e.sets}x${e.reps}" + (e.weightKg?.let { " @ $it kg" } ?: "")
                },
                other = otherByDay[d].orEmpty().map { "${exerciseName(it.type)} · ${it.durationMin} min" },
                recovery = recoveryByDay[d],
            )
        }

        val lastWeek = today.minusDays(6)
        return Summary(
            days = daySummaries,
            hrvAvg = recovery.mapNotNull { it.hrvMs }.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            restingHrAvg = recovery.mapNotNull { it.restingHr }.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            weeklyLoad = rides.filter { a ->
                a.startDateLocal?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { !it.isBefore(lastWeek) } == true
            }.sumOf { it.trainingLoad ?: 0 },
            weeklyGymSessions = gymByDay.keys.count { !it.isBefore(lastWeek) },
            warnings = warnings,
        )
    }

    private fun exerciseName(type: Int): String = when (type) {
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "Bici"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> "Rulli"
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "Corsa"
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Camminata"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Escursione"
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "Forza"
        ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "Pesi"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "Nuoto"
        ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
        else -> "Attività"
    }
}
