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
import it.andreaferra.hybridcoach.health.SleepNight
import it.andreaferra.hybridcoach.hevy.HevyClient
import it.andreaferra.hybridcoach.hevy.HevyWorkout
import it.andreaferra.hybridcoach.hevy.averageRpe
import it.andreaferra.hybridcoach.hevy.durationSec
import it.andreaferra.hybridcoach.hevy.parseInstant
import it.andreaferra.hybridcoach.hevy.summaryLine
import it.andreaferra.hybridcoach.intervals.IntervalsActivity
import it.andreaferra.hybridcoach.intervals.IntervalsClient
import it.andreaferra.hybridcoach.intervals.zoneSeconds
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
    /** Carico aerobico della settimana (tutti gli sport [ActivityKind.endurance]), scala tipo TSS. */
    val weeklyLoad: Int,
    /** Lo stesso carico diviso per sport (solo quelli presenti). */
    val weeklyLoadByKind: Map<ActivityKind, Int>,
    val weeklyGymSessions: Int,
    /** Sedute aerobiche della settimana (bici, corsa, nuoto, camminata, altro). */
    val weeklyEndurance: Int,
    /** Prontezza di oggi; null se mancano dati. */
    val readiness: Readiness?,
    /** Punteggio giorno per giorno, dal più vecchio a oggi (null dove mancano dati). */
    val readinessHistory: List<ReadinessPoint>,
    val warnings: List<String>,
    /** Carico unico (sport aerobici + palestra): fatica, forma e freschezza per i giorni mostrati (dal più vecchio). */
    val load: List<LoadPoint> = emptyList(),
    val weeklyStrengthLoad: Int = 0,
    val weeklyTotalLoad: Int = 0,
    /** Peso per giorno (kg), ultime 8 settimane, dal più vecchio. */
    val weight: List<WeightPoint> = emptyList(),
    /** Tempo negli sport aerobici diviso in aerobica bassa/alta e anaerobica, ultime 4 settimane (dalla più vecchia). */
    val zoneWeeks: List<ZoneWeek> = emptyList(),
    /** La notte appena passata con le fasi del sonno (per il grafico). */
    val lastNight: SleepNight? = null,
)

@Serializable
data class WeightPoint(val date: LocalDate, val kg: Double)

/** Tipi di attività Intervals.icu considerati bici. */
private val RIDE_TYPES = setOf(
    "Ride", "VirtualRide", "MountainBikeRide", "GravelRide", "EBikeRide", "EMountainBikeRide", "TrackRide", "Velomobile", "Handcycle",
)

/** Tipi Intervals.icu considerati allenamento di forza. */
private val STRENGTH_TYPES = setOf("WeightTraining")

private val RUN_TYPES = setOf("Run", "VirtualRun", "TrailRun")
private val SWIM_TYPES = setOf("Swim", "OpenWaterSwim")
private val WALK_TYPES = setOf("Walk", "Hike")

private fun intervalsKind(type: String?): ActivityKind = when (type) {
    in RIDE_TYPES -> ActivityKind.RIDE
    in RUN_TYPES -> ActivityKind.RUN
    in SWIM_TYPES -> ActivityKind.SWIM
    in WALK_TYPES -> ActivityKind.WALK
    in STRENGTH_TYPES -> ActivityKind.STRENGTH
    else -> ActivityKind.OTHER
}

/**
 * Mette insieme, giorno per giorno, attività da Intervals.icu, MyWhoosh, Health Connect e inserite a mano
 * (senza doppioni), la palestra registrata nell'app e il recupero (Health Connect + benessere Intervals).
 */
class SummaryRepository(
    private val health: HealthRepository,
    private val intervals: IntervalsClient,
    private val myWhoosh: MyWhooshClient,
    private val hevy: HevyClient,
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
    private val runTypes = setOf(
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL,
    )
    private val swimTypes = setOf(
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL,
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER,
    )
    private val walkTypes = setOf(
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING,
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING,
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
            warnings += "Collega Intervals.icu o MyWhoosh nelle Impostazioni per vedere le uscite in bici"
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

        // ── Hevy (palestra) ──
        val hevyWorkouts = if (s.hevyConfigured) {
            runCatching { hevy.workoutsSince(s.hevyApiKey, activitiesFrom.atStartOfDay(zone).toInstant()) }
                .onFailure { warnings += "Hevy: ${it.message}" }
                .getOrDefault(emptyList())
        } else emptyList()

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
                hevyWorkouts.mapNotNull { it.toItem() } +
                hcWorkouts.map { w ->
                    val maxHr = s.maxHr ?: intervalsActs.firstNotNullOfOrNull { it.athleteMaxHr }
                    w.toItem().copy(zones = maxHr?.let { splitFromHrSamples(w.hrSamples, it) })
                } +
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
                        rpe = m.rpe,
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
                sleepStages = hc?.sleepStages,
            )
        }
        val recoveryAllByDay = recoveryAll.associateBy { it.date }

        // ── Peso: Health Connect, altrimenti Intervals ──
        val hcWeights = runCatching { health.weights(loadDays, granted) }.getOrDefault(emptyMap())
        val weight = (hcWeights.keys + wellness.filter { it.weight != null }.mapNotNull { wellnessDate(it.id) })
            .toSortedSet()
            .filter { !it.isBefore(activitiesFrom) }
            .mapNotNull { d -> (hcWeights[d] ?: wellnessByDay[d]?.weight)?.let { WeightPoint(d, it) } }
        val recovery = recoveryAll.filter { !it.date.isBefore(from) }

        // ── Carico su scala unica: bici da potenza, altri sport da cardio (vedi Load.kt) ──
        // FC a riposo: media personale dei giorni con dato (più stabile del valore di un giorno)
        val profile = LoadProfile(
            ftpW = s.ftpW,
            maxHr = s.maxHr,
            restHr = recoveryAll.mapNotNull { it.restingHr }.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
        )
        // Carico e zone di intensità di ogni attività (zone stimate dove la fonte non le fornisce)
        val activitiesWithLoad = allActivities.map { withZones(withComputedLoad(it, profile), s.maxHr, s.ftpW) }
        if (activitiesWithLoad.any { it.kind.endurance && it.kind != ActivityKind.RIDE && it.avgHr != null && it.loadBasis != LoadBasis.HR }) {
            warnings += "Imposta la FC massima nel Profilo atleta per calcolare il carico di corsa, nuoto e camminata"
        }

        // ── Carico unico (sport aerobici + forza): fatica e forma giorno per giorno ──
        // Si parte dai valori Intervals del giorno prima della finestra, per non partire da zero.
        val seed = wellnessByDay[activitiesFrom.minusDays(1)]
        val dailyLoadsCache = dailyLoads(activitiesWithLoad, gym)
        val loadAll = loadSeries(
            dailyLoadsCache, activitiesFrom, today,
            seedAtl = seed?.atl ?: 0.0, seedCtl = seed?.ctl ?: 0.0,
        )
        val loadByDay = loadAll.associateBy { it.date }

        val activitiesByDay = activitiesWithLoad.groupBy { it.date }
        val gymByDay = gym.groupBy { LocalDate.ofEpochDay(it.epochDay) }
        // Esercizi da Hevy, per giorno: si mostrano sempre, anche se tra i doppioni ha vinto la seduta dell'orologio
        val hevyLinesByDay = hevyWorkouts
            .mapNotNull { w -> parseInstant(w.startTime)?.let { it.atZone(zone).toLocalDate() to w } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, ws) -> ws.flatMap { w -> w.exercises.sortedBy { it.index ?: 0.0 }.map { it.summaryLine() } } }

        val daySummaries = (0 until days).map { offset ->
            val d = today.minusDays(offset.toLong())
            DaySummary(
                date = d,
                activities = activitiesByDay[d].orEmpty(),
                gym = gymByDay[d].orEmpty().map { e ->
                    "${e.exercise} ${e.sets}x${e.reps}" + (e.weightKg?.let { " @ $it kg" } ?: "")
                } + hevyLinesByDay[d].orEmpty(),
                recovery = recoveryAllByDay[d],
            )
        }

        // Giorni con forza: palestra registrata nell'app o seduta di forza da qualsiasi fonte
        val strengthDays = (gymByDay.keys + hevyLinesByDay.keys + activitiesWithLoad.filter { it.kind == ActivityKind.STRENGTH }.map { it.date }).toSet()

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
        val week = activitiesWithLoad.filter { !it.date.isBefore(lastWeek) }
        val enduranceWeek = week.filter { it.kind.endurance }
        return Summary(
            days = daySummaries,
            hrvAvg = recovery.mapNotNull { it.hrvMs }.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            restingHrAvg = recovery.mapNotNull { it.restingHr }.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            weeklyEndurance = enduranceWeek.size,
            weeklyLoad = enduranceWeek.sumOf { it.load ?: 0 },
            weeklyLoadByKind = enduranceWeek.groupBy { it.kind }.mapValues { (_, l) -> l.sumOf { it.load ?: 0 } }
                .filterValues { it > 0 },
            weeklyGymSessions = strengthDays.count { !it.isBefore(lastWeek) },
            readiness = readinessFor(today),
            readinessHistory = readinessHistory,
            warnings = warnings,
            load = loadAll.filter { !it.date.isBefore(from) },
            weeklyStrengthLoad = loadAll.filter { !it.date.isBefore(lastWeek) }
                .sumOf { dailyLoadsCache[it.date]?.strength ?: 0.0 }.roundToInt(),
            weeklyTotalLoad = loadAll.filter { !it.date.isBefore(lastWeek) }.sumOf { it.load }.roundToInt(),
            weight = weight,
            zoneWeeks = zoneWeeks(
                activitiesWithLoad.filter { it.kind.endurance }.mapNotNull { a -> a.zones?.let { a.date to it } },
                today,
            ),
            lastNight = runCatching { health.lastNight(granted) }.getOrNull(),
        )
    }

    private fun wellnessDate(id: String): LocalDate? = runCatching { LocalDate.parse(id.take(10)) }.getOrNull()

    // ── Conversioni verso il modello unico ──

    private fun IntervalsActivity.toItem(): ActivityItem? {
        val start = startDateLocal?.let { runCatching { LocalDateTime.parse(it.take(19)) }.getOrNull() } ?: return null
        return ActivityItem(
            source = ActivitySource.INTERVALS,
            kind = intervalsKind(type),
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
            ftpW = ftp,
            athleteMaxHr = athleteMaxHr,
            athleteRestHr = restingHr,
            // Bici: zone di potenza se ci sono, altrimenti di FC; altri sport solo FC
            zones = (if (intervalsKind(type) == ActivityKind.RIDE) splitFromZoneSeconds(zoneSeconds(powerZoneTimes)) else null)
                ?: splitFromZoneSeconds(zoneSeconds(hrZoneTimes)),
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

    /** Seduta Hevy come attività di forza; carico ≈ da durata e RPE medio delle serie, se l'utente lo segna. */
    private fun HevyWorkout.toItem(): ActivityItem? {
        val start = parseInstant(startTime)?.let { LocalDateTime.ofInstant(it, zone) } ?: return null
        val dur = durationSec()
        val rpe = averageRpe()
        return ActivityItem(
            source = ActivitySource.HEVY,
            kind = ActivityKind.STRENGTH,
            date = start.toLocalDate(),
            start = start,
            title = title?.takeIf { it.isNotBlank() } ?: "Palestra",
            durationSec = dur,
            load = if (dur != null && rpe != null) estimatedLoad(dur / 60, rpe) else null,
            loadEstimated = true,
        )
    }

    private fun HealthWorkout.toItem(): ActivityItem = ActivityItem(
        source = ActivitySource.HEALTH_CONNECT,
        kind = when (type) {
            in cyclingTypes -> ActivityKind.RIDE
            in runTypes -> ActivityKind.RUN
            in swimTypes -> ActivityKind.SWIM
            in walkTypes -> ActivityKind.WALK
            in strengthTypes -> ActivityKind.STRENGTH
            else -> ActivityKind.OTHER
        },
        date = date,
        start = start,
        title = title?.takeIf { it.isNotBlank() } ?: exerciseName(type),
        durationSec = (durationMin * 60).toInt(),
        avgHr = avgHr,
    )

    private fun intervalsTypeName(type: String?): String? = when (type) {
        "WeightTraining" -> "Pesi"
        "Run", "VirtualRun", "TrailRun" -> "Corsa"
        "OpenWaterSwim" -> "Nuoto in acque libere"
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
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> "Tapis roulant"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> "Nuoto in acque libere"
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Camminata"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Escursione"
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "Forza"
        ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING -> "Pesi"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "Nuoto"
        ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
        else -> "Attività"
    }
}
