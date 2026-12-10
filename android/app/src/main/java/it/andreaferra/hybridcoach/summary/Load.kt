@file:UseSerializers(LocalDateSerializer::class)

package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.data.GymEntry
import it.andreaferra.hybridcoach.util.LocalDateSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate
import kotlin.math.exp
import kotlin.math.roundToInt

/*
 * Carico di allenamento su una scala unica per tutti gli sport aerobici, simile al TSS:
 * un'ora alla soglia ≈ 100. Così bici, corsa, nuoto e camminata si possono sommare.
 *
 * - Bici: potenza (TSS da NP e FTP); se manca la potenza, cardio.
 * - Tutti gli altri sport aerobici: solo cardio (hrTSS dal TRIMP di Banister).
 * - Ultima scelta: fatica percepita (RPE) per le attività a mano, o il carico della fonte (Intervals).
 * - Forza: session-RPE (minuti × RPE × k), con l'RPE dell'utente o, se manca, stimato da FC media
 *   (in % della riserva) e numero di serie. Mai il solo carico di Intervals (basato sulla FC, sottostima i pesi).
 *
 * Costanti in CoachConfig. Funzioni pure: testate in LoadTest.
 */

@Serializable
enum class LoadBasis(val label: String) {
    POWER("potenza"),
    HR("cardio"),
    RPE("RPE"),
    /** Carico calcolato dalla fonte (es. Intervals) quando non abbiamo i dati per farlo noi. */
    SOURCE("fonte"),
    /** Forza: minuti × RPE della seduta × k (session-RPE). */
    SESSION_RPE("RPE seduta"),
}

/** Dati dell'atleta che servono al calcolo. Ognuno può mancare: in quel caso si scende al metodo successivo. */
data class LoadProfile(
    val ftpW: Int? = null,
    val maxHr: Int? = null,
    val restHr: Int? = null,
)

/** TRIMP di Banister per minuto: HRR × a × e^(b × HRR), con HRR = frazione della riserva cardiaca. */
private fun trimpPerMin(hrr: Double) = hrr * CoachConfig.Load.TRIMP_A * exp(CoachConfig.Load.TRIMP_B * hrr)

/** TSS da potenza: ore × IF² × 100, con IF = potenza / FTP. Usa la NP se c'è, altrimenti la media. */
fun powerLoad(durationSec: Int, powerW: Int, ftpW: Int): Int {
    val intensity = powerW.toDouble() / ftpW
    return (durationSec / 3600.0 * intensity * intensity * 100).roundToInt()
}

/** FC di soglia usata dall'hrTSS: FC riposo + 85% della riserva (FC max − FC riposo). */
fun thresholdHr(maxHr: Int, restHr: Int): Int = (restHr + CoachConfig.Load.THRESHOLD_HRR * (maxHr - restHr)).roundToInt()

/** hrTSS: TRIMP della seduta diviso il TRIMP di un'ora alla soglia, × 100. Null se i dati non hanno senso. */
fun hrLoad(durationSec: Int, avgHr: Int, maxHr: Int, restHr: Int): Int? {
    if (maxHr <= restHr || avgHr <= restHr) return null
    val hrr = ((avgHr - restHr).toDouble() / (maxHr - restHr)).coerceAtMost(1.0)
    val trimp = durationSec / 60.0 * trimpPerMin(hrr)
    val trimpThresholdHour = 60 * trimpPerMin(CoachConfig.Load.THRESHOLD_HRR)
    return (trimp / trimpThresholdHour * 100).roundToInt()
}

/** Interpolazione lineare a tratti: punti (x, y) ordinati per x; fuori dai punti si tiene il valore estremo. */
internal fun interpolate(x: Double, points: List<Pair<Double, Double>>): Double {
    if (x <= points.first().first) return points.first().second
    if (x >= points.last().first) return points.last().second
    val i = points.indexOfFirst { it.first >= x }
    val (x0, y0) = points[i - 1]
    val (x1, y1) = points[i]
    return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
}

/**
 * Carico di forza da session-RPE (Foster): minuti × RPE × k, con k = CoachConfig.Gym.SRPE_K
 * tarato perché 60' a RPE 7 ≈ 47 (come 1 h in Z2 in bici).
 */
fun sessionRpeLoad(durationMin: Double, rpe: Double): Double = durationMin * rpe * CoachConfig.Gym.SRPE_K

/**
 * RPE stimato di una seduta di forza quando l'utente non l'ha indicato:
 * - da FC media: HRR = (FC media − FC riposo) / (FC max − FC riposo), convertita con RPE_FROM_HRR;
 * - dal numero di serie allenanti, con RPE_FROM_SETS;
 * - con entrambe: media pesata (FC 60%, serie 40%); con nessuna: null.
 */
fun estimateStrengthRpe(avgHr: Int?, maxHr: Int?, restHr: Int?, sets: Int?): Double? {
    val byHr = if (avgHr != null && maxHr != null && restHr != null && maxHr > restHr && avgHr > restHr) {
        interpolate((avgHr - restHr).toDouble() / (maxHr - restHr), CoachConfig.Gym.RPE_FROM_HRR)
    } else null
    val bySets = sets?.takeIf { it > 0 }?.let { interpolate(it.toDouble(), CoachConfig.Gym.RPE_FROM_SETS) }
    return when {
        byHr != null && bySets != null -> byHr * CoachConfig.Gym.HR_ESTIMATE_WEIGHT + bySets * (1 - CoachConfig.Gym.HR_ESTIMATE_WEIGHT)
        else -> byHr ?: bySets
    }
}

/**
 * Ricalcola il carico di un'attività secondo le regole sopra. I valori del profilo (impostazioni / medie
 * dell'app) hanno la precedenza su quelli che arrivano con l'attività (es. FTP e FC max di Intervals).
 */
fun withComputedLoad(a: ActivityItem, profile: LoadProfile): ActivityItem {
    val dur = a.durationSec?.takeIf { it > 0 } ?: return a
    val maxHr = profile.maxHr ?: a.athleteMaxHr
    val restHr = profile.restHr ?: a.athleteRestHr
    val ftp = profile.ftpW ?: a.ftpW

    fun byPower(): Int? {
        if (a.kind != ActivityKind.RIDE || ftp == null || ftp <= 0) return null
        val w = a.normalizedW ?: a.avgW ?: return null
        return powerLoad(dur, w, ftp)
    }

    fun byHr(): Int? {
        if (!a.kind.endurance || a.avgHr == null || maxHr == null || restHr == null) return null
        return hrLoad(dur, a.avgHr, maxHr, restHr)
    }

    // Forza: sempre session-RPE (anche se Intervals ha un suo carico)
    if (a.kind == ActivityKind.STRENGTH) {
        val estimated = a.rpe == null
        val rpe = a.rpe?.toDouble() ?: estimateStrengthRpe(a.avgHr, maxHr, restHr, a.sets) ?: CoachConfig.Gym.FALLBACK_RPE
        return a.copy(
            load = sessionRpeLoad(dur / 60.0, rpe).roundToInt(),
            loadBasis = LoadBasis.SESSION_RPE,
            loadEstimated = estimated,
            sessionRpe = rpe,
            rpeEstimated = estimated,
        )
    }

    byPower()?.let {
        val w = a.normalizedW ?: a.avgW!!
        return a.copy(load = it, loadBasis = LoadBasis.POWER, loadEstimated = false, intensityFactor = w.toDouble() / ftp!!)
    }
    byHr()?.let { return a.copy(load = it, loadBasis = LoadBasis.HR, loadEstimated = false) }
    // Nessun dato per calcolarlo: si tiene quello che c'era (RPE per le manuali, Intervals per le altre)
    return when {
        a.load == null -> a
        a.loadEstimated -> a.copy(loadBasis = LoadBasis.RPE)
        else -> a.copy(loadBasis = LoadBasis.SOURCE)
    }
}

// ════════════════════════════════════════════════════════════════════════

/*
 * Fatica e forma giornaliere (carico unico sport aerobici + palestra). Intervals.icu calcola fatica (ATL) e forma (CTL) solo sulle attività
 * che conosce; qui si sommano tutte le fonti, palestra compresa, con lo stesso modello:
 *   CTL = media esponenziale del carico giornaliero su 42 giorni (forma)
 *   ATL = media esponenziale su 7 giorni (fatica)
 *   TSB = CTL - ATL (freschezza: negativo = affaticato)
 *   forma aerobica / forma di forza = la stessa CTL calcolata solo sugli sport aerobici o solo sulla forza
 *   fatica muscolare = media esponenziale del SOLO carico di forza su 3,5 giorni: la fatica
 *   neuromuscolare non è uguale a quella aerobica e si smaltisce più in fretta (serve alla prontezza)
 * Ogni media esponenziale: valore += (carico del giorno − valore) × (1 − e^(−1/costante)).
 * Funzioni pure: testate in LoadTest.
 */

@Serializable
data class DayLoad(val date: LocalDate, val endurance: Double, val strength: Double) {
    val total get() = endurance + strength
}

/**
 * Un giorno della serie: [load] totale, [atl]/[ctl]/[tsb] sul totale, [strength] = carico di forza del giorno
 * e [muscleAtl] = fatica muscolare (media esponenziale del solo carico di forza, costante 3,5 giorni).
 */
@Serializable
data class LoadPoint(
    val date: LocalDate,
    val load: Double,
    val atl: Double,
    val ctl: Double,
    val strength: Double = 0.0,
    val muscleAtl: Double = 0.0,
    /** Forma (CTL, 42 gg) dei soli sport aerobici e della sola forza: servono al livello di forma (Fitness.kt). */
    val enduranceCtl: Double = 0.0,
    val strengthCtl: Double = 0.0,
) {
    val tsb get() = ctl - atl
}

/**
 * Carico di un'attività per fatica/forma: quello calcolato da [withComputedLoad] (potenza, cardio, RPE o fonte)
 * se c'è, altrimenti una stima dalla sola durata, così nessuna seduta conta zero.
 */
fun activityLoad(a: ActivityItem): Double {
    a.load?.let { return it.toDouble() }
    val min = (a.durationSec ?: 0) / 60
    return when {
        a.kind == ActivityKind.RIDE -> min / 60.0 * CoachConfig.Load.RIDE_LOAD_PER_HOUR
        a.kind == ActivityKind.STRENGTH -> sessionRpeLoad(min.toDouble(), CoachConfig.Gym.FALLBACK_RPE)
        else -> estimatedLoad(min, CoachConfig.Load.FALLBACK_RPE_OTHER).toDouble()
    }
}

/** Seduta di palestra registrata nell'app in un giorno (più esercizi = una seduta). */
data class AppGymSession(val sets: Int, val volumeKg: Double?, val rpe: Double?) {
    /** La palestra dell'app non ha una durata: serie × 3 minuti (recupero compreso). */
    val durationMin get() = sets * CoachConfig.Gym.MINUTES_PER_SET
}

/** Riassunto della palestra dell'app di un giorno: serie totali, volume (kg × ripetizioni), RPE medio delle righe che lo hanno. */
fun appGymSession(entries: List<GymEntry>): AppGymSession? {
    if (entries.isEmpty()) return null
    val volume = entries.filter { it.weightKg != null }.sumOf { it.sets * it.reps * it.weightKg!! }
    return AppGymSession(
        sets = entries.sumOf { it.sets },
        volumeKg = volume.takeIf { it > 0 },
        rpe = entries.mapNotNull { it.rpe }.takeIf { it.isNotEmpty() }?.average(),
    )
}

/** Palestra dell'app di un giorno con il carico già calcolato (per UI ed export). */
@Serializable
data class GymDayInfo(
    val sets: Int,
    val volumeKg: Double?,
    val durationMin: Int,
    val rpe: Double,
    val rpeEstimated: Boolean,
    val load: Double,
)

/**
 * Carico della palestra dell'app in un giorno: session-RPE con durata = serie × 3 min e RPE medio
 * (se manca, stimato dal numero di serie).
 */
fun gymDayInfo(entries: List<GymEntry>): GymDayInfo? {
    val g = appGymSession(entries) ?: return null
    val rpe = g.rpe ?: estimateStrengthRpe(null, null, null, g.sets) ?: CoachConfig.Gym.FALLBACK_RPE
    return GymDayInfo(g.sets, g.volumeKg, g.durationMin, rpe, g.rpe == null, sessionRpeLoad(g.durationMin.toDouble(), rpe))
}

fun gymLoad(entries: List<GymEntry>): Double = gymDayInfo(entries)?.load ?: 0.0

/**
 * Se nello stesso giorno c'è una seduta di forza dall'orologio/Intervals e la palestra registrata nell'app,
 * sono la stessa seduta: la più lunga del giorno prende dall'app RPE, serie e volume che le mancano.
 * Così il carico usa la durata vera dell'orologio e l'RPE scritto dall'utente.
 */
fun enrichStrengthWithAppGym(activities: List<ActivityItem>, gym: List<GymEntry>): List<ActivityItem> {
    val gymByDay = gym.groupBy { LocalDate.ofEpochDay(it.epochDay) }.mapValues { appGymSession(it.value) }
    val target = activities.filter { it.kind == ActivityKind.STRENGTH && gymByDay[it.date] != null }
        .groupBy { it.date }.mapValues { (_, l) -> l.maxByOrNull { it.durationSec ?: 0 } }
    return activities.map { a ->
        if (target[a.date] !== a) return@map a
        val g = gymByDay.getValue(a.date)!!
        a.copy(
            rpe = a.rpe ?: g.rpe?.roundToInt(),
            sets = a.sets ?: g.sets,
            volumeKg = a.volumeKg ?: g.volumeKg,
        )
    }
}

/**
 * Carico per giorno da tutte le attività (già senza doppioni) e dalla palestra dell'app.
 * Se nello stesso giorno c'è anche una seduta di forza registrata dal Garmin, è la stessa
 * seduta vista due volte: si tiene il valore più alto, non la somma.
 */
fun dailyLoads(activities: List<ActivityItem>, gym: List<GymEntry>): Map<LocalDate, DayLoad> {
    val gymByDay = gym.groupBy { LocalDate.ofEpochDay(it.epochDay) }
    val actByDay = activities.groupBy { it.date }
    return (gymByDay.keys + actByDay.keys).associateWith { d ->
        val acts = actByDay[d].orEmpty()
        val strengthActs = acts.filter { it.kind == ActivityKind.STRENGTH }.sumOf(::activityLoad)
        DayLoad(
            date = d,
            endurance = acts.filter { it.kind.endurance }.sumOf(::activityLoad),
            strength = maxOf(strengthActs, gymLoad(gymByDay[d].orEmpty())),
        )
    }
}

/**
 * Punto di partenza di una CTL quando non c'è un valore della fonte: media del carico giornaliero nella
 * finestra, come se prima fosse andata allo stesso modo. Partire da zero sottostimerebbe la forma di
 * un quarto anche dopo 8 settimane (la costante è 42 giorni).
 */
fun steadyCtlSeed(daily: Map<LocalDate, DayLoad>, from: LocalDate, to: LocalDate, value: (DayLoad) -> Double): Double {
    val days = java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1
    if (days <= 0) return 0.0
    return daily.filterKeys { !it.isBefore(from) && !it.isAfter(to) }.values.sumOf(value) / days
}

/**
 * Fatica e forma giorno per giorno da [from] a [to]. [seedAtl]/[seedCtl]: valori del giorno prima
 * di [from] (es. da Intervals, solo bici) per non partire da zero. [seedEnduranceCtl]/[seedStrengthCtl]:
 * punto di partenza delle forme per disciplina (vedi [steadyCtlSeed]).
 */
fun loadSeries(
    daily: Map<LocalDate, DayLoad>,
    from: LocalDate,
    to: LocalDate,
    seedAtl: Double = 0.0,
    seedCtl: Double = 0.0,
    seedEnduranceCtl: Double = seedCtl,
    seedStrengthCtl: Double = 0.0,
): List<LoadPoint> {
    val kAtl = 1 - exp(-1.0 / CoachConfig.Pmc.ATL_DAYS)
    val kCtl = 1 - exp(-1.0 / CoachConfig.Pmc.CTL_DAYS)
    val kMuscle = 1 - exp(-1.0 / CoachConfig.Pmc.MUSCLE_ATL_DAYS)
    var atl = seedAtl
    var ctl = seedCtl
    var muscle = 0.0 // Intervals non conosce la palestra: si parte da zero (8 settimane bastano ad azzerare l'errore)
    var endCtl = seedEnduranceCtl
    var strCtl = seedStrengthCtl
    val out = mutableListOf<LoadPoint>()
    var d = from
    while (!d.isAfter(to)) {
        val load = daily[d]?.total ?: 0.0
        val strength = daily[d]?.strength ?: 0.0
        atl += (load - atl) * kAtl
        ctl += (load - ctl) * kCtl
        muscle += (strength - muscle) * kMuscle
        endCtl += ((daily[d]?.endurance ?: 0.0) - endCtl) * kCtl
        strCtl += (strength - strCtl) * kCtl
        out += LoadPoint(d, load, atl, ctl, strength, muscle, endCtl, strCtl)
        d = d.plusDays(1)
    }
    return out
}
