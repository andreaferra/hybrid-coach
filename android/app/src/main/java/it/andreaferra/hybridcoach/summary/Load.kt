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
 * Carico unico bici + palestra. Intervals.icu calcola fatica (ATL) e forma (CTL) solo sulle attività
 * che conosce; qui si sommano tutte le fonti, palestra compresa, con lo stesso modello:
 *   CTL = media esponenziale del carico giornaliero su 42 giorni (forma)
 *   ATL = media esponenziale su 7 giorni (fatica)
 *   TSB = CTL - ATL (freschezza: negativo = affaticato)
 * Funzioni pure: testate in LoadTest.
 */

@Serializable
data class DayLoad(val date: LocalDate, val bike: Double, val strength: Double, val other: Double) {
    val total get() = bike + strength + other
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

/** Carico di un'attività: quello misurato se c'è, altrimenti una stima dalla durata. */
fun activityLoad(a: ActivityItem): Double {
    a.load?.let { return it.toDouble() }
    val min = (a.durationSec ?: 0) / 60
    return when (a.kind) {
        ActivityKind.RIDE -> min / 60.0 * RIDE_LOAD_PER_HOUR
        ActivityKind.STRENGTH -> estimatedLoad(min, 6).toDouble()
        ActivityKind.OTHER -> estimatedLoad(min, 5).toDouble()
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
            bike = acts.filter { it.kind == ActivityKind.RIDE }.sumOf(::activityLoad),
            strength = maxOf(strengthActs, gymLoad(gymByDay[d].orEmpty())),
            other = acts.filter { it.kind == ActivityKind.OTHER }.sumOf(::activityLoad),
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
