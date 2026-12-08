package it.andreaferra.hybridcoach.summary

import androidx.health.connect.client.records.ExerciseSessionRecord
import it.andreaferra.hybridcoach.data.GymDao
import it.andreaferra.hybridcoach.data.SettingsStore
import it.andreaferra.hybridcoach.health.DailyRecovery
import it.andreaferra.hybridcoach.health.HealthRepository
import it.andreaferra.hybridcoach.intervals.IntervalsActivity
import it.andreaferra.hybridcoach.intervals.IntervalsClient
import java.time.LocalDate
import java.time.LocalDateTime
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
    val weeklyRides: Int,
    /** Prontezza di oggi; null se mancano dati. */
    val readiness: Readiness?,
    val weeklyOther: Int,
    val warnings: List<String>,
)

/** Tipi di attività Intervals.icu considerati bici. */
private val RIDE_TYPES = setOf(
    "Ride", "VirtualRide", "MountainBikeRide", "GravelRide", "EBikeRide", "EMountainBikeRide", "TrackRide", "Velomobile", "Handcycle",
)

/** Tipi Intervals.icu considerati allenamento di forza. */
private val STRENGTH_TYPES = setOf("WeightTraining")

/** Orario di inizio locale di un'attività Intervals (es. "2026-12-05T18:02:11"). */
private fun IntervalsActivity.startLocal(): LocalDateTime? =
    startDateLocal?.let { runCatching { LocalDateTime.parse(it.take(19)) }.getOrNull() }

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

        val intervalsRaw = if (useIntervals) {
            runCatching { intervals.activities(s.intervalsAthleteId, s.intervalsApiKey, from, today) }
                .onFailure { warnings += "Intervals.icu: ${it.message}" }
                .getOrDefault(emptyList())
        } else emptyList()
        // La stessa seduta può essere su Intervals due volte (es. MyWhoosh + copia passata da Garmin)
        val intervalsActs = dedupeSessions(intervalsRaw, { it.startLocal() }, { it.movingTimeSec }, ::intervalsScore)
        val rides = intervalsActs.filter { it.type in RIDE_TYPES }
        val intervalsOther = intervalsActs.filter { it.type !in RIDE_TYPES }

        // Benessere Intervals: HRV notturno Garmin (che non arriva in Health Connect), fatica e forma
        val wellness = if (useIntervals) {
            runCatching { intervals.wellness(s.intervalsAthleteId, s.intervalsApiKey, from, today) }
                .onFailure { warnings += "Intervals.icu benessere: ${it.message}" }
                .getOrDefault(emptyList())
        } else emptyList()
        val wellnessByDay = wellness.associateBy { runCatching { LocalDate.parse(it.id.take(10)) }.getOrNull() }

        // Ogni tipo di dato si legge se il suo permesso è concesso, indipendentemente dagli altri
        val granted = runCatching { health.grantedPermissions() }.getOrDefault(emptySet())
        if (granted.isEmpty()) {
            warnings += "Health Connect: nessun permesso concesso"
        } else if (!granted.containsAll(health.permissions)) {
            warnings += "Health Connect: alcuni permessi mancanti"
        }
        val hcRecovery = runCatching { health.recovery(days, granted) }
            .onFailure { warnings += "Recupero: ${it.message}" }
            .getOrDefault(emptyList())
            .associateBy { it.date }
        // Unisce le due fonti: HRV preferibilmente da Intervals (Garmin), FC a riposo e sonno da Health Connect
        val recovery = (0 until days).map { offset ->
            val d = today.minusDays((days - 1 - offset).toLong())
            val hc = hcRecovery[d]
            val w = wellnessByDay[d]
            DailyRecovery(
                date = d,
                hrvMs = w?.hrv ?: hc?.hrvMs,
                restingHr = hc?.restingHr ?: w?.restingHR?.toLong(),
                sleepHours = hc?.sleepHours ?: w?.sleepSecs?.let { it / 3600.0 },
            )
        }
        val allHealthWorkouts = runCatching { health.workouts(days, granted) }
            .onFailure { warnings += "Allenamenti Health Connect: ${it.message}" }
            .getOrDefault(emptyList())
        // Se Intervals è configurato, da Health Connect togliamo le uscite in bici
        // e ogni seduta già presente su Intervals (es. i pesi che Garmin scrive in entrambi)
        val healthWorkouts = if (useIntervals) {
            removeMatching(
                allHealthWorkouts.filter { it.type !in cyclingTypes },
                { it.start }, { (it.durationMin * 60).toInt() },
                intervalsActs, { it.startLocal() }, { it.movingTimeSec },
            )
        } else allHealthWorkouts

        if (!useIntervals && allHealthWorkouts.isEmpty()) {
            warnings += "Nessuna uscita trovata: configura Intervals.icu oppure attiva Health Connect in Garmin Connect (Impostazioni > Verifica fonti)"
        }

        val gym = gymDao.since(from.toEpochDay())

        val ridesByDay = rides.groupBy { it.startLocal()?.toLocalDate() }
        val gymByDay = gym.groupBy { LocalDate.ofEpochDay(it.epochDay) }
        val intervalsOtherByDay = intervalsOther.groupBy { it.startLocal()?.toLocalDate() }
        val healthByDay = healthWorkouts.groupBy { it.date }
        val recoveryByDay = recovery.associateBy { it.date }

        val daySummaries = (0 until days).map { offset ->
            val d = today.minusDays(offset.toLong())
            DaySummary(
                date = d,
                rides = ridesByDay[d].orEmpty().map { a -> describe(a, a.name ?: "Uscita") },
                gym = gymByDay[d].orEmpty().map { e ->
                    "${e.exercise} ${e.sets}x${e.reps}" + (e.weightKg?.let { " @ $it kg" } ?: "")
                },
                other = intervalsOtherByDay[d].orEmpty().map { a -> describe(a, intervalsTypeName(a.type) ?: a.name ?: "Attività") } +
                    healthByDay[d].orEmpty().map { "${exerciseName(it.type)} · ${it.durationMin} min" },
                recovery = recoveryByDay[d],
            )
        }

        val strengthDays = gymByDay.keys +
            intervalsOther.filter { it.type in STRENGTH_TYPES }.mapNotNull { it.startLocal()?.toLocalDate() } +
            healthWorkouts.filter { it.type in strengthTypes }.map { it.date }

        val past = recovery.filter { it.date.isBefore(today) }
        val todayRec = recovery.lastOrNull { it.date == today }
        val todayWellness = wellnessByDay[today] ?: wellness.lastOrNull { it.atl != null && it.ctl != null }
        val readiness = computeReadiness(
            ReadinessInput(
                sleepLastNightH = todayRec?.sleepHours,
                sleepLast3H = recovery.filter { !it.date.isBefore(today.minusDays(2)) }.mapNotNull { it.sleepHours },
                hrvToday = todayRec?.hrvMs,
                hrvHistory = past.mapNotNull { it.hrvMs },
                restingHrToday = todayRec?.restingHr?.toDouble(),
                restingHrHistory = past.mapNotNull { it.restingHr?.toDouble() },
                atl = todayWellness?.atl,
                ctl = todayWellness?.ctl,
                strengthYesterday = today.minusDays(1) in strengthDays,
                strengthDayBefore = today.minusDays(2) in strengthDays,
            )
        )

        val lastWeek = today.minusDays(6)
        return Summary(
            readiness = readiness,
            days = daySummaries,
            hrvAvg = recovery.mapNotNull { it.hrvMs }.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            restingHrAvg = recovery.mapNotNull { it.restingHr }.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            weeklyRides = rides.count { a -> a.startLocal()?.toLocalDate()?.let { !it.isBefore(lastWeek) } == true },
            weeklyOther = intervalsOther.count { a ->
                a.type !in STRENGTH_TYPES && a.startLocal()?.toLocalDate()?.let { !it.isBefore(lastWeek) } == true
            } + healthWorkouts.count { it.type !in strengthTypes && !it.date.isBefore(lastWeek) },
            weeklyLoad = rides.filter { a -> a.startLocal()?.toLocalDate()?.let { !it.isBefore(lastWeek) } == true }
                .sumOf { it.trainingLoad ?: 0 },
            // Giorni con forza: registrata nell'app, oppure arrivata da Garmin (Intervals o Health Connect)
            weeklyGymSessions = strengthDays.toSet().count { !it.isBefore(lastWeek) },
            warnings = warnings,
        )
    }

    private val strengthTypes = setOf(
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
        ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING,
    )

    private fun describe(a: IntervalsActivity, title: String): String = buildList {
        add(title)
        a.movingTimeSec?.let { add("${it / 60} min") }
        a.distance?.takeIf { it > 0 }?.let { add("${(it / 1000).roundToInt()} km") }
        a.trainingLoad?.let { add("carico $it") }
        a.normalizedWatts?.let { add("NP $it W") }
    }.joinToString(" · ")

    /** Tra due copie della stessa seduta tiene quella con più dati; a parità quella di MyWhoosh (nome del percorso). */
    private fun intervalsScore(a: IntervalsActivity): Int =
        listOfNotNull(a.movingTimeSec, a.distance, a.trainingLoad, a.normalizedWatts, a.avgWatts, a.avgHr).size * 2 +
            (if (a.name?.startsWith("MyWhoosh") == true) 1 else 0)

    private fun intervalsTypeName(type: String?): String? = when (type) {
        "WeightTraining" -> "Pesi"
        "Run", "VirtualRun", "TrailRun" -> "Corsa"
        "Walk" -> "Camminata"
        "Hike" -> "Escursione"
        "Swim" -> "Nuoto"
        "Yoga" -> "Yoga"
        else -> null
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
