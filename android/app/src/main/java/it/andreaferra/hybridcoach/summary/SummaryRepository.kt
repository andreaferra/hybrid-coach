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
import it.andreaferra.hybridcoach.hevy.best1Rms
import it.andreaferra.hybridcoach.hevy.durationSec
import it.andreaferra.hybridcoach.hevy.parseInstant
import it.andreaferra.hybridcoach.hevy.summaryLine
import it.andreaferra.hybridcoach.hevy.volumeKg
import it.andreaferra.hybridcoach.hevy.workingSetCount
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
        // Fonti configurate che non hanno risposto (vedi DataSources.kt)
        val failed = mutableSetOf<DataSource>()
        val s = settings.current()
        val today = LocalDate.now()
        val from = today.minusDays(days.toLong() - 1)
        // Per lo storico della prontezza servono dati da prima del periodo mostrato:
        // ogni giorno confronta HRV/FC con la baseline dei 60 giorni precedenti (vedi Readiness.kt)
        val baselineDays = days + CoachConfig.Readiness.BASELINE_DAYS
        // Il carico (fatica/forma) ha bisogno di più storia: 8 settimane di attività e palestra
        val loadDays = 56
        val activitiesFrom = today.minusDays(loadDays.toLong() - 1)
        val useIntervals = s.intervalsConfigured

        if (!useIntervals && !s.myWhooshLoggedIn && !s.myWhooshExpired) {
            warnings += "Collega Intervals.icu o MyWhoosh nelle Impostazioni per vedere le uscite in bici"
        }

        // ── Intervals.icu: attività e benessere ──
        val intervalsActs = if (useIntervals) {
            runCatching { intervals.activities(s.intervalsAthleteId, s.intervalsApiKey, activitiesFrom, today) }
                .onFailure { failed += DataSource.INTERVALS_ACTIVITIES; warnings += "Intervals.icu: ${it.message}" }
                .getOrDefault(emptyList())
        } else emptyList()
        val wellness = if (useIntervals) {
            // Benessere più lungo del resto: l'HRV si confronta con una baseline di 180 giorni (anche per lo storico)
            val wellnessFrom = minOf(activitiesFrom.minusDays(1), today.minusDays((CoachConfig.Readiness.HRV_BASELINE_DAYS + days).toLong()))
            runCatching { intervals.wellness(s.intervalsAthleteId, s.intervalsApiKey, wellnessFrom, today) }
                .onFailure { failed += DataSource.INTERVALS_WELLNESS; warnings += "Intervals.icu benessere: ${it.message}" }
                .getOrDefault(emptyList())
        } else emptyList()
        val wellnessByDay = wellness.associateBy { wellnessDate(it.id) }

        // ── MyWhoosh ──
        val mwSession = settings.myWhooshSession()
        if (myWhooshNeedsLogin(mwSession != null, s.myWhooshLoggedIn, s.myWhooshExpired)) {
            failed += DataSource.MYWHOOSH
            warnings += "MyWhoosh: ${MyWhooshSessionExpired().message}"
        }
        val mwActs = mwSession?.let { session ->
            runCatching { myWhoosh.activitiesSince(session, activitiesFrom.atStartOfDay(zone).toEpochSecond(), maxPages = 10) }
                .onFailure {
                    failed += DataSource.MYWHOOSH
                    if (it is MyWhooshSessionExpired) settings.expireMyWhoosh(session)
                    warnings += "MyWhoosh: ${it.message}"
                }
                .getOrDefault(emptyList())
        }.orEmpty()

        // ── Hevy (palestra) ──
        val hevyWorkouts = if (s.hevyConfigured) {
            runCatching { hevy.workoutsSince(s.hevyApiKey, activitiesFrom.atStartOfDay(zone).toInstant()) }
                .onFailure { failed += DataSource.HEVY; warnings += "Hevy: ${it.message}" }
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
            .onFailure { failed += DataSource.HEALTH_RECOVERY; warnings += "Recupero: ${it.message}" }
            .getOrDefault(emptyList())
            .associateBy { it.date }
        val hcWorkouts = runCatching { health.workouts(loadDays, granted) }
            .onFailure { failed += DataSource.HEALTH_WORKOUTS; warnings += "Allenamenti Health Connect: ${it.message}" }
            .getOrDefault(emptyList())
            // Se Intervals ha risposto le uscite in bici arrivano da lì (Garmin le scrive in entrambi i posti)
            .filter { !skipHealthRides(useIntervals, failed) || it.type !in cyclingTypes }

        // ── Manuali e palestra ──
        val manual = manualDao.since(activitiesFrom.toEpochDay())
        val gym = gymDao.since(activitiesFrom.toEpochDay())

        // ── Unione di tutte le fonti, senza doppioni ──
        val merge = mergeActivitiesReport(
            intervalsActs.mapNotNull { it.toItem() } +
                mwActs.map { it.toItem() } +
                hevyWorkouts.mapNotNull { it.toItem() } +
                hcWorkouts.map { w ->
                    val maxHr = s.maxHr ?: intervalsActs.firstNotNullOfOrNull { it.athleteMaxHr }
                    w.toItem().let { item ->
                        val hr = maxHr?.let { splitFromHrSamples(w.hrSamples, it) }
                        item.copy(zones = hr, hrZones = hr)
                    }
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
        val allActivities = merge.activities
        if (merge.discarded.isNotEmpty()) {
            warnings += "Scartate ${merge.discarded.size} attività senza dati (durata 0 o senza FC, potenza e distanza): " +
                merge.discarded.take(5).joinToString(", ") { "${it.title} ${it.date.dayOfMonth}/${it.date.monthValue}" } +
                    (if (merge.discarded.size > 5) "…" else "")
        }
        if (merge.warmups > 0) {
            warnings += "${merge.warmups} attività subito prima di un'altra dello stesso tipo: segnate come possibile riscaldamento"
        }

        // ── Recupero: HRV da una sola fonte (Intervals/Garmin se basta), FC a riposo e sonno da Health Connect ──
        val hrvByDay = singleSourceHrv(
            wellnessByDay.mapNotNull { (d, w) -> if (d != null && w.hrv != null) d to w.hrv else null }.toMap(),
            hcRecovery.mapNotNull { (d, r) -> r.hrvMs?.let { d to it } }.toMap(),
        )
        val recoveryAll = (0 until baselineDays).map { offset ->
            val d = today.minusDays((baselineDays - 1 - offset).toLong())
            val hc = hcRecovery[d]
            val w = wellnessByDay[d]
            DailyRecovery(
                date = d,
                hrvMs = hrvByDay[d],
                restingHr = hc?.restingHr ?: w?.restingHR?.toLong(),
                sleepHours = hc?.sleepHours ?: w?.sleepSecs?.let { it / 3600.0 },
                sleepStages = hc?.sleepStages,
                deviceSleepScore = w?.sleepScore?.takeIf { it > 0 },
                deviceReadiness = w?.readiness?.takeIf { it > 0 }?.roundToInt(),
                vo2max = w?.vo2max?.takeIf { it > 0 },
                napHours = hc?.napHours,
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
        // La forza dell'orologio prende RPE, serie e volume dalla palestra dell'app dello stesso giorno
        // FC di soglia per il beneficio (Load Focus): quella del profilo (SAFC di Garmin), altrimenti riposo + 85% riserva
        val benefitThresholdHr = s.lthr ?: profile.maxHr?.let { m -> profile.restHr?.let { r -> thresholdHr(m, r) } }
        val activitiesWithLoad = enrichStrengthWithAppGym(allActivities, gym)
            .map { withZones(withComputedLoad(it, profile), s.maxHr, s.ftpW, benefitThresholdHr) }
        if (activitiesWithLoad.any { it.kind.endurance && it.kind != ActivityKind.RIDE && it.avgHr != null && it.loadBasis != LoadBasis.HR }) {
            warnings += "Imposta la FC massima nel Profilo atleta per calcolare il carico di corsa, nuoto e camminata"
        }

        // ── Carico unico (sport aerobici + forza): fatica e forma giorno per giorno ──
        // Si parte dai valori Intervals del giorno prima della finestra, per non partire da zero.
        val seed = wellnessByDay[activitiesFrom.minusDays(1)]
        val dailyLoadsCache = dailyLoads(activitiesWithLoad, gym)
        // Load Focus e obiettivi per zona: anche la palestra registrata solo nell'app
        val focusActivities = withAppGymForFocus(activitiesWithLoad, gym)
        val loadAll = loadSeries(
            dailyLoadsCache, activitiesFrom, today,
            // Senza Intervals il totale parte dalla media del periodo come le forme per disciplina (non da 0:
            // con carico costante dava ATL/CTL ≈ 1,36 "Alto" e TSB negativo invece di una situazione di regime)
            seedAtl = seed?.atl ?: steadyCtlSeed(dailyLoadsCache, activitiesFrom, today) { it.total },
            seedCtl = seed?.ctl ?: steadyCtlSeed(dailyLoadsCache, activitiesFrom, today) { it.total },
            // Forme per disciplina: aerobica dalla forma Intervals (solo bici) o dalla media del periodo; forza dalla media
            seedEnduranceCtl = seed?.ctl ?: steadyCtlSeed(dailyLoadsCache, activitiesFrom, today) { it.endurance },
            seedStrengthCtl = steadyCtlSeed(dailyLoadsCache, activitiesFrom, today) { it.strength },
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
                appGym = gymDayInfo(gymByDay[d].orEmpty()),
            )
        }

        // Giorni con forza: palestra registrata nell'app o seduta di forza da qualsiasi fonte
        val strengthDays = (gymByDay.keys + hevyLinesByDay.keys + activitiesWithLoad.filter { it.kind == ActivityKind.STRENGTH }.map { it.date }).toSet()
        val sleepNeed = s.sleepNeedH ?: CoachConfig.Sleep.DEFAULT_NEED_H

        fun sleepNight(d: LocalDate) = recoveryAllByDay[d]?.let { r ->
            r.sleepHours?.let { SleepNightInput(it, r.sleepStages, r.deviceSleepScore) }
        }

        // Prontezza di un giorno: baseline e trend calcolati sui giorni precedenti, come per oggi
        fun hrvWindow(d: LocalDate) = (CoachConfig.Readiness.HRV_BASELINE_DAYS.toLong() downTo 0L).map { hrvByDay[d.minusDays(it)] }

        fun readinessFor(d: LocalDate): Readiness? {
            val window = (CoachConfig.Readiness.BASELINE_DAYS.toLong() downTo 0L).map { d.minusDays(it) }
            return computeReadiness(
                ReadinessInput(
                    sleepLastNight = sleepNight(d),
                    sleepLast3 = (0L..2L).mapNotNull { sleepNight(d.minusDays(it)) },
                    sleepNeedH = sleepNeed,
                    hrvSeries = hrvWindow(d),
                    rhrSeries = window.map { recoveryAllByDay[it]?.restingHr?.toDouble() },
                    atl = loadByDay[d]?.atl,
                    ctl = loadByDay[d]?.ctl,
                    // Carico di forza dei 7 giorni prima (ieri per primo); i giorni con forza senza carico contano come seduta
                    strengthLoads = (1L..7L).map { i ->
                        val day = d.minusDays(i)
                        (dailyLoadsCache[day]?.strength ?: 0.0).let { if (it <= 0 && day in strengthDays) 1.0 else it }
                    },
                    muscleAtl = loadByDay[d.minusDays(1)]?.muscleAtl,
                    recoveryHours = recoveryHours(
                        activitiesWithLoad, d.atTime(CoachConfig.Readiness.RECOVERY_WAKE_HOUR, 0), profile.maxHr, profile.restHr,
                    ),
                )
            )
        }
        val readinessHistory = (days - 1 downTo 0).map { offset ->
            val d = today.minusDays(offset.toLong())
            ReadinessPoint(d, readinessFor(d)?.score)
        }

        // Parametri effettivamente usati (per l'export): profilo, altrimenti Intervals
        val intervalsFtp = intervalsActs.firstNotNullOfOrNull { it.ftp }
        val intervalsMaxHr = intervalsActs.firstNotNullOfOrNull { it.athleteMaxHr }
        val usedMaxHr = s.maxHr ?: intervalsMaxHr
        val usedRestHr = profile.restHr ?: intervalsActs.firstNotNullOfOrNull { it.restingHr }
        val params = CalcParams(
            ftpW = s.ftpW ?: intervalsFtp,
            ftpFromProfile = s.ftpW != null,
            maxHr = usedMaxHr,
            maxHrFromProfile = s.maxHr != null,
            restHr = usedRestHr,
            thresholdHr = if (usedMaxHr != null && usedRestHr != null && usedMaxHr > usedRestHr) thresholdHr(usedMaxHr, usedRestHr) else null,
            sleepNeedH = sleepNeed,
        )
        val todayWindow = (CoachConfig.Readiness.BASELINE_DAYS.toLong() downTo 0L).map { today.minusDays(it) }

        // ── Livello di forma per disciplina (Fitness.kt) ──
        val loadToday = loadByDay[today]
        val loadBefore = loadByDay[today.minusDays(CoachConfig.Fitness.TREND_DAYS)]
        val liftSamples = liftSamplesFromGym(gym) + hevyWorkouts.flatMap { w ->
            val date = parseInstant(w.startTime)?.atZone(zone)?.toLocalDate() ?: return@flatMap emptyList()
            w.best1Rms().map { (name, kg) -> LiftSample(name, date, kg) }
        }
        // VO2max: ultimo valore Garmin noto (benessere Intervals); trend da Garmin se ci sono due letture,
        // altrimenti stimato dalla relazione FC-potenza delle uscite in bici
        val vo2ByDay = recoveryAll.mapNotNull { r -> r.vo2max?.let { r.date to it } }.toMap()
        val garminVo2 = lastKnownVo2max(vo2ByDay, today)
        var vo2Today = garminVo2?.second
        var vo2Trend = garminVo2Trend(vo2ByDay, today)
        var vo2Estimated = false
        if (vo2Trend == null) {
            estimatedVo2Trend(activitiesWithLoad, today, weight.lastOrNull()?.kg, params.maxHr, params.restHr)?.let { (est, trend) ->
                if (vo2Today == null) vo2Today = est
                vo2Trend = trend
                vo2Estimated = true
            }
        }
        val status = loadToday?.let { lt ->
            trainingStatus(
                hrv = hrvStatus(hrvWindow(today)),
                atl = lt.atl, ctl = lt.ctl, ctlBefore = loadBefore?.ctl,
                acute7 = loadAll.takeLast(7).sumOf { it.load },
                vo2Today = vo2Today,
                vo2Trend = vo2Trend,
                focus = loadFocus(focusActivities, today),
                vo2Estimated = vo2Estimated,
                vo2Date = garminVo2?.first?.takeIf { it.isBefore(today.minusDays(6)) },
                vo2ValueEstimated = garminVo2 == null && vo2Today != null,
            )
        }
        val strengthLevel = loadToday?.let { strengthFitness(it.strengthCtl, strengthProgress(liftSamples, today), loadBefore?.strengthCtl) }

        // ── Calcoli stile WHOOP (Whoop.kt): strain, recovery %, strain target, bisogno di sonno ──
        val lastNight = runCatching { health.lastNight(granted) }.getOrNull()
        val wakeMin = lastNight?.let { Instant.ofEpochMilli(it.endMs).atZone(zone).toLocalTime() }?.let { it.hour * 60 + it.minute }
        val whoop = whoopSummary(
            today = today,
            days = days,
            baseNeedH = sleepNeed,
            ctl = loadToday?.ctl ?: 0.0,
            loadByDay = { loadByDay[it]?.load ?: 0.0 },
            sleepHByDay = { recoveryAllByDay[it]?.sleepHours },
            napHByDay = { recoveryAllByDay[it]?.napHours },
            hrvByDay = { hrvByDay[it] },
            rhrByDay = { recoveryAllByDay[it]?.restingHr?.toDouble()?.takeIf { v -> v > 0 } },
            wakeMin = wakeMin,
        )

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
            failedSources = failed.toSet(),
            load = loadAll.filter { !it.date.isBefore(from) },
            weeklyStrengthLoad = loadAll.filter { !it.date.isBefore(lastWeek) }
                .sumOf { dailyLoadsCache[it.date]?.strength ?: 0.0 }.roundToInt(),
            weeklyTotalLoad = loadAll.filter { !it.date.isBefore(lastWeek) }.sumOf { it.load }.roundToInt(),
            weight = weight,
            zoneWeeks = zoneWeeks(
                activitiesWithLoad.filter { it.kind.endurance }.mapNotNull { a -> a.zones?.let { a.date to it } },
                today,
            ),
            lastNight = lastNight,
            params = params,
            hrvBaseline = hrvStatus(hrvWindow(today))?.let(::hrvBaselineInfo),
            rhrBaseline = restingHrStatus(todayWindow.map { recoveryAllByDay[it]?.restingHr?.toDouble() })?.let(::rhrBaselineInfo),
            trainingStatus = status,
            strengthFitness = strengthLevel,
            zoneTargets = loadToday?.let { zoneTargets(focusActivities, today, it.ctl) },
            whoop = whoop,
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
            rpe = rpe,
            // Bici: zone di potenza se ci sono, altrimenti di FC; altri sport solo FC
            zones = (if (intervalsKind(type) == ActivityKind.RIDE) splitFromZoneSeconds(zoneSeconds(powerZoneTimes)) else null)
                ?: splitFromZoneSeconds(zoneSeconds(hrZoneTimes)),
            hrZones = splitFromZoneSeconds(zoneSeconds(hrZoneTimes)),
            powerZones = if (intervalsKind(type) == ActivityKind.RIDE) splitFromZoneSeconds(zoneSeconds(powerZoneTimes)) else null,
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

    /** Seduta Hevy come attività di forza: serie, volume e RPE medio (se l'utente lo segna); il carico lo calcola withComputedLoad. */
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
            rpe = rpe,
            sets = workingSetCount().takeIf { it > 0 },
            volumeKg = volumeKg(),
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
