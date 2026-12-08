@file:UseSerializers(LocalDateSerializer::class, LocalDateTimeSerializer::class)

package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.util.LocalDateSerializer
import it.andreaferra.hybridcoach.util.LocalDateTimeSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import androidx.health.connect.client.records.ExerciseSessionRecord
import it.andreaferra.hybridcoach.data.GymDao
import it.andreaferra.hybridcoach.data.ManualActivityDao
import it.andreaferra.hybridcoach.data.SettingsStore
import it.andreaferra.hybridcoach.health.DailyRecovery
import it.andreaferra.hybridcoach.health.HealthRepository
import it.andreaferra.hybridcoach.health.HealthWorkout
import it.andreaferra.hybridcoach.intervals.IntervalsActivity
import it.andreaferra.hybridcoach.intervals.IntervalsClient
import it.andreaferra.hybridcoach.mywhoosh.MyWhooshActivity
import it.andreaferra.hybridcoach.mywhoosh.MyWhooshClient
import it.andreaferra.hybridcoach.mywhoosh.MyWhooshSessionExpired
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt

@Serializable
data class DaySummary(
    val date: LocalDate,
    /** Attività del giorno da tutte le fonti, già senza doppioni. */
    val activities: List<ActivityItem>,
    /** Esercizi di palestra registrati nell'app. */
    val gym: List<String>,
    val recovery: DailyRecovery?,
)

@Serializable
data class ReadinessPoint(val date: LocalDate, val score: Int?)

@Serializable
data class Summary(
    val days: List<DaySummary>,
    val hrvAvg: Int?,
    val restingHrAvg: Int?,
    val weeklyLoad: Int,
    val weeklyGymSessions: Int,
    val weeklyRides: Int,
    val weeklyOther: Int,
    /** Prontezza di oggi; null se mancano dati. */
    val readiness: Readiness?,
    /** Punteggio giorno per giorno, dal più vecchio a oggi (null dove mancano dati). */
    val readinessHistory: List<ReadinessPoint>,
    val warnings: List<String>,
    /** Carico unico bici + palestra: fatica, forma e freschezza per i giorni mostrati (dal più vecchio). */
    val load: List<LoadPoint> = emptyList(),
    val weeklyStrengthLoad: Int = 0,
    val weeklyTotalLoad: Int = 0,
    /** Peso per giorno (kg), ultime 8 settimane, dal più vecchio. */
    val weight: List<WeightPoint> = emptyList(),
)

@Serializable
data class WeightPoint(val date: LocalDate, val kg: Double)

/** Tipi di attività Intervals.icu considerati bici. */
private val RIDE_TYPES = setOf(
    "Ride", "VirtualRide", "MountainBikeRide", "GravelRide", "EBikeRide", "EMountainBikeRide", "TrackRide", "Velomobile", "Handcycle",
)

/** Tipi Intervals.icu considerati allenamento di forza. */
private val STRENGTH_TYPES = setOf("WeightTraining")

/**
 * Mette insieme, giorno per giorno, attività da Intervals.icu, MyWhoosh, Health Connect e inserite a mano
 * (senza doppioni), la palestra registrata nell'app e il recupero (Health Connect + benessere Intervals).
 */
class SummaryRepository(
    private val health: HealthRepository,
    private val intervals: IntervalsClient,
    private val myWhoosh: MyWhooshClient,
    private val gymDao: GymDao,
    private val manualDao: ManualActivityDao,
    private val settings: SettingsStore,
) {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    private val cyclingTypes = setOf(
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY,
    )
    private val strengthTypes = setOf(
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
        ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING,
    )

    suspend fun build(days: Int = 14): Summary {
        val warnings = mutableListOf<String>()
        val s = settings.current()
        val today = LocalDate.now()
        val from = today.minusDays(days.toLong() - 1)
        // Per lo storico della prontezza servono dati da prima del periodo mostrato:
        // 14 giorni in più per le medie di HRV/FC, 2 giorni in più per la palestra di "ieri"
        val baselineDays = days + 14
        // Il carico (fatica/forma) ha bisogno di più storia: 8 settimane di attività e palestra
        val loadDays = 56
        val activitiesFrom = today.minusDays(loadDays.toLong() - 1)
        val useIntervals = s.intervalsConfigured

        if (!useIntervals && !s.myWhooshLoggedIn) {
            warnings += "Collega Intervals.icu o MyWhoosh nelle Impostazioni per vedere le uscite"
        }

        // ── Intervals.icu: attività e benessere ──
        val intervalsActs = if (useIntervals) {
            runCatching { intervals.activities(s.intervalsAthleteId, s.intervalsApiKey, activitiesFrom, today) }
                .onFailure { warnings += "Intervals.icu: ${it.message}" }
                .getOrDefault(emptyList())
        } else emptyList()
        val wellness = if (useIntervals) {
            runCatching { intervals.wellness(s.intervalsAthleteId, s.intervalsApiKey, activitiesFrom.minusDays(1), today) }
                .onFailure { warnings += "Intervals.icu benessere: ${it.message}" }
                .getOrDefault(emptyList())
        } else emptyList()
        val wellnessByDay = wellness.associateBy { wellnessDate(it.id) }

        // ── MyWhoosh ──
        val mwActs = settings.myWhooshSession()?.let { session ->
            runCatching { myWhoosh.activitiesSince(session, activitiesFrom.atStartOfDay(zone).toEpochSecond(), maxPages = 10) }
                .onFailure {
                    if (it is MyWhooshSessionExpired) settings.clearMyWhoosh()
                    warnings += "MyWhoosh: ${it.message}"
                }
                .getOrDefault(emptyList())
        }.orEmpty()

        // ── Health Connect: ogni tipo si legge se il suo permesso è concesso ──
        val granted = runCatching { health.grantedPermissions() }.getOrDefault(emptySet())
        if (granted.isEmpty()) {
            warnings += "Health Connect: nessun permesso concesso"
        } else if (!granted.containsAll(health.permissions)) {
            warnings += "Health Connect: alcuni permessi mancanti"
        }
        val hcRecovery = runCatching { health.recovery(baselineDays, granted) }
            .onFailure { warnings += "Recupero: ${it.message}" }
            .getOrDefault(emptyList())
            .associateBy { it.date }
        val hcWorkouts = runCatching { health.workouts(loadDays, granted) }
            .onFailure { warnings += "Allenamenti Health Connect: ${it.message}" }
            .getOrDefault(emptyList())
            // Con Intervals configurato le uscite in bici arrivano da lì (Garmin le scrive in entrambi i posti)
            .filter { !useIntervals || it.type !in cyclingTypes }

        // ── Manuali e palestra ──
        val manual = manualDao.since(activitiesFrom.toEpochDay())
        val gym = gymDao.since(activitiesFrom.toEpochDay())

        // ── Unione di tutte le fonti, senza doppioni ──
        val allActivities = mergeActivities(
            intervalsActs.mapNotNull { it.toItem() } +
                mwActs.map { it.toItem() } +
                hcWorkouts.map { it.toItem() } +
                manual.map { m ->
                    val date = LocalDate.ofEpochDay(m.epochDay)
                    ActivityItem(
                        source = ActivitySource.MANUAL,
                        kind = runCatching { ActivityKind.valueOf(m.kind) }.getOrDefault(ActivityKind.OTHER),
                        date = date,
                        start = m.startMinute?.let { date.atStartOfDay().plusMinutes(it.toLong()) },
                        title = m.title,
                        durationSec = m.durationMin * 60,
                        distanceM = m.distanceKm?.let { it * 1000 },
                        load = m.rpe?.let { estimatedLoad(m.durationMin, it) },
                        loadEstimated = true,
                    )
                }
        )

        // ── Recupero: HRV preferibilmente da Intervals (Garmin), FC a riposo e sonno da Health Connect ──
        val recoveryAll = (0 until baselineDays).map { offset ->
            val d = today.minusDays((baselineDays - 1 - offset).toLong())
            val hc = hcRecovery[d]
            val w = wellnessByDay[d]
            DailyRecovery(
                date = d,
                hrvMs = w?.hrv ?: hc?.hrvMs,
                restingHr = hc?.restingHr ?: w?.restingHR?.toLong(),
                sleepHours = hc?.sleepHours ?: w?.sleepSecs?.let { it / 3600.0 },
            )
        }
        val recoveryAllByDay = recoveryAll.associateBy { it.date }

        // ── Carico unico bici + palestra, partendo dai valori Intervals (solo bici) del giorno prima ──
        val seed = wellnessByDay[activitiesFrom.minusDays(1)]
        val dailyLoadsCache = dailyLoads(allActivities, gym)
        val loadAll = loadSeries(
            dailyLoadsCache, activitiesFrom, today,
            seedAtl = seed?.atl ?: 0.0, seedCtl = seed?.ctl ?: 0.0,
        )
        val loadByDay = loadAll.associateBy { it.date }

        // ── Peso: Health Connect, altrimenti Intervals ──
        val hcWeights = runCatching { health.weights(loadDays, granted) }.getOrDefault(emptyMap())
        val weight = (hcWeights.keys + wellness.filter { it.weight != null }.mapNotNull { wellnessDate(it.id) })
            .toSortedSet()
            .filter { !it.isBefore(activitiesFrom) }
            .mapNotNull { d -> (hcWeights[d] ?: wellnessByDay[d]?.weight)?.let { WeightPoint(d, it) } }
        val recovery = recoveryAll.filter { !it.date.isBefore(from) }

        val activitiesByDay = allActivities.groupBy { it.date }
        val gymByDay = gym.groupBy { LocalDate.ofEpochDay(it.epochDay) }

        val daySummaries = (0 until days).map { offset ->
            val d = today.minusDays(offset.toLong())
            DaySummary(
                date = d,
                activities = activitiesByDay[d].orEmpty(),
                gym = gymByDay[d].orEmpty().map { e ->
                    "${e.exercise} ${e.sets}x${e.reps}" + (e.weightKg?.let { " @ $it kg" } ?: "")
                },
                recovery = recoveryAllByDay[d],
            )
        }

        // Giorni con forza: palestra registrata nell'app o seduta di forza da qualsiasi fonte
        val strengthDays = (gymByDay.keys + allActivities.filter { it.kind == ActivityKind.STRENGTH }.map { it.date }).toSet()

        // Prontezza di un giorno: medie personali sui 14 giorni precedenti, come per oggi
        fun readinessFor(d: LocalDate): Readiness? {
            val rec = recoveryAllByDay[d]
            val past = recoveryAll.filter { it.date.isBefore(d) && !it.date.isBefore(d.minusDays(14)) }
            val l = loadByDay[d]
            return computeReadiness(
                ReadinessInput(
                    sleepLastNightH = rec?.sleepHours,
                    sleepLast3H = (0L..2L).mapNotNull { recoveryAllByDay[d.minusDays(it)]?.sleepHours },
                    hrvToday = rec?.hrvMs,
                    hrvHistory = past.mapNotNull { it.hrvMs },
                    restingHrToday = rec?.restingHr?.toDouble(),
                    restingHrHistory = past.mapNotNull { it.restingHr?.toDouble() },
                    atl = l?.atl,
                    ctl = l?.ctl,
                    strengthYesterday = d.minusDays(1) in strengthDays,
                    strengthDayBefore = d.minusDays(2) in strengthDays,
                )
            )
        }
        val readinessHistory = (days - 1 downTo 0).map { offset ->
            val d = today.minusDays(offset.toLong())
            ReadinessPoint(d, readinessFor(d)?.score)
        }

        val lastWeek = today.minusDays(6)
        val week = allActivities.filter { !it.date.isBefore(lastWeek) }
        return Summary(
            days = daySummaries,
            hrvAvg = recovery.mapNotNull { it.hrvMs }.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            restingHrAvg = recovery.mapNotNull { it.restingHr }.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            weeklyRides = week.count { it.kind == ActivityKind.RIDE },
            weeklyOther = week.count { it.kind == ActivityKind.OTHER },
            weeklyLoad = week.filter { it.kind == ActivityKind.RIDE }.sumOf { it.load ?: 0 },
            weeklyGymSessions = strengthDays.count { !it.isBefore(lastWeek) },
            readiness = readinessFor(today),
            readinessHistory = readinessHistory,
            warnings = warnings,
            load = loadAll.filter { !it.date.isBefore(from) },
            weeklyStrengthLoad = loadAll.filter { !it.date.isBefore(lastWeek) }
                .sumOf { dailyLoadsCache[it.date]?.strength ?: 0.0 }.roundToInt(),
            weeklyTotalLoad = loadAll.filter { !it.date.isBefore(lastWeek) }.sumOf { it.load }.roundToInt(),
            weight = weight,
        )
    }

    private fun wellnessDate(id: String): LocalDate? = runCatching { LocalDate.parse(id.take(10)) }.getOrNull()

    // ── Conversioni verso il modello unico ──

    private fun IntervalsActivity.toItem(): ActivityItem? {
        val start = startDateLocal?.let { runCatching { LocalDateTime.parse(it.take(19)) }.getOrNull() } ?: return null
        return ActivityItem(
            source = ActivitySource.INTERVALS,
            kind = when (type) {
                in RIDE_TYPES -> ActivityKind.RIDE
                in STRENGTH_TYPES -> ActivityKind.STRENGTH
                else -> ActivityKind.OTHER
            },
            date = start.toLocalDate(),
            start = start,
            title = if (type in RIDE_TYPES) name ?: "Uscita" else intervalsTypeName(type) ?: name ?: "Attività",
            durationSec = movingTimeSec,
            distanceM = distance,
            load = trainingLoad,
            normalizedW = normalizedWatts,
            avgW = avgWatts,
            avgHr = avgHr,
            preferredName = name?.startsWith("MyWhoosh") == true,
        )
    }

    private fun MyWhooshActivity.toItem(): ActivityItem {
        val start = LocalDateTime.ofInstant(Instant.ofEpochSecond(startEpochSec), zone)
        return ActivityItem(
            source = ActivitySource.MYWHOOSH,
            kind = ActivityKind.RIDE,
            date = start.toLocalDate(),
            start = start,
            title = name,
            durationSec = durationSec.takeIf { it > 0 },
            distanceM = distanceM.takeIf { it > 0 },
            avgW = avgPowerW,
            avgHr = avgHr,
        )
    }

    private fun HealthWorkout.toItem(): ActivityItem = ActivityItem(
        source = ActivitySource.HEALTH_CONNECT,
        kind = when (type) {
            in cyclingTypes -> ActivityKind.RIDE
            in strengthTypes -> ActivityKind.STRENGTH
            else -> ActivityKind.OTHER
        },
        date = date,
        start = start,
        title = title?.takeIf { it.isNotBlank() } ?: exerciseName(type),
        durationSec = (durationMin * 60).toInt(),
    )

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
