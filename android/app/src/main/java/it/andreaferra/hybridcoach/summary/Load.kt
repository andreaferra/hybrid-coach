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
 * - Forza: non usa il cardio (la FC in palestra non dice quanto è pesante la seduta), solo l'RPE.
 *
 * Funzioni pure: testate in LoadTest.
 */

@Serializable
enum class LoadBasis(val label: String) {
    POWER("potenza"),
    HR("cardio"),
    RPE("RPE"),
    /** Carico calcolato dalla fonte (es. Intervals) quando non abbiamo i dati per farlo noi. */
    SOURCE("fonte"),
}

/** Dati dell'atleta che servono al calcolo. Ognuno può mancare: in quel caso si scende al metodo successivo. */
data class LoadProfile(
    val ftpW: Int? = null,
    val maxHr: Int? = null,
    val restHr: Int? = null,
)

/** Frazione della riserva cardiaca considerata "soglia" (≈ FC di soglia lattato per un amatore). */
private const val THRESHOLD_HRR = 0.85

/** TRIMP di Banister per minuto (coefficienti per uomo: 0,64 e 1,92). */
private fun trimpPerMin(hrr: Double) = hrr * 0.64 * exp(1.92 * hrr)

/** TSS da potenza: ore × IF² × 100, con IF = potenza / FTP. Usa la NP se c'è, altrimenti la media. */
fun powerLoad(durationSec: Int, powerW: Int, ftpW: Int): Int {
    val intensity = powerW.toDouble() / ftpW
    return (durationSec / 3600.0 * intensity * intensity * 100).roundToInt()
}

/** hrTSS: TRIMP della seduta diviso il TRIMP di un'ora alla soglia, × 100. Null se i dati non hanno senso. */
fun hrLoad(durationSec: Int, avgHr: Int, maxHr: Int, restHr: Int): Int? {
    if (maxHr <= restHr || avgHr <= restHr) return null
    val hrr = ((avgHr - restHr).toDouble() / (maxHr - restHr)).coerceAtMost(1.0)
    val trimp = durationSec / 60.0 * trimpPerMin(hrr)
    val trimpThresholdHour = 60 * trimpPerMin(THRESHOLD_HRR)
    return (trimp / trimpThresholdHour * 100).roundToInt()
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

    byPower()?.let { return a.copy(load = it, loadBasis = LoadBasis.POWER, loadEstimated = false) }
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
 * Funzioni pure: testate in LoadTest.
 */

@Serializable
data class DayLoad(val date: LocalDate, val endurance: Double, val strength: Double) {
    val total get() = endurance + strength
}

@Serializable
data class LoadPoint(val date: LocalDate, val load: Double, val atl: Double, val ctl: Double) {
    val tsb get() = ctl - atl
}

/** Un'ora di bici senza carico noto: valore di un'uscita moderata (IF ~0,75). */
private const val RIDE_LOAD_PER_HOUR = 55.0
/** Minuti stimati per una serie di palestra, recupero compreso. */
private const val MINUTES_PER_SET = 3
/** Fatica percepita di default per palestra senza RPE. */
private const val DEFAULT_GYM_RPE = 7

/**
 * Carico di un'attività per fatica/forma: quello calcolato da [withComputedLoad] (potenza, cardio, RPE o fonte)
 * se c'è, altrimenti una stima dalla sola durata, così nessuna seduta conta zero.
 */
fun activityLoad(a: ActivityItem): Double {
    a.load?.let { return it.toDouble() }
    val min = (a.durationSec ?: 0) / 60
    return when {
        a.kind == ActivityKind.RIDE -> min / 60.0 * RIDE_LOAD_PER_HOUR
        a.kind == ActivityKind.STRENGTH -> estimatedLoad(min, 6).toDouble()
        else -> estimatedLoad(min, 5).toDouble()
    }
}

/** Carico della palestra registrata nell'app in un giorno: serie × 3 min alla fatica media (RPE). */
fun gymLoad(entries: List<GymEntry>): Double {
    if (entries.isEmpty()) return 0.0
    val sets = entries.sumOf { it.sets }
    val rpe = entries.mapNotNull { it.rpe }.takeIf { it.isNotEmpty() }?.average()?.roundToInt() ?: DEFAULT_GYM_RPE
    return estimatedLoad(sets * MINUTES_PER_SET, rpe).toDouble()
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
 * Fatica e forma giorno per giorno da [from] a [to]. [seedAtl]/[seedCtl]: valori del giorno prima
 * di [from] (es. da Intervals, solo bici) per non partire da zero.
 */
fun loadSeries(
    daily: Map<LocalDate, DayLoad>,
    from: LocalDate,
    to: LocalDate,
    seedAtl: Double = 0.0,
    seedCtl: Double = 0.0,
): List<LoadPoint> {
    val kAtl = 1 - exp(-1.0 / 7)
    val kCtl = 1 - exp(-1.0 / 42)
    var atl = seedAtl
    var ctl = seedCtl
    val out = mutableListOf<LoadPoint>()
    var d = from
    while (!d.isAfter(to)) {
        val load = daily[d]?.total ?: 0.0
        atl += (load - atl) * kAtl
        ctl += (load - ctl) * kCtl
        out += LoadPoint(d, load, atl, ctl)
        d = d.plusDays(1)
    }
    return out
}
