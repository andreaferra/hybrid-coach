@file:UseSerializers(LocalDateSerializer::class)

package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.util.LocalDateSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/*
 * Zone di allenamento in tre fasce, come il "focus carico" di Garmin:
 *   - aerobica bassa: Z1-Z2 (fondo, recupero)
 *   - aerobica alta: Z3-Z4 (medio, soglia)
 *   - anaerobica: Z5 e oltre (sopra la soglia)
 * Funzioni pure: testate in ZonesTest.
 */

@Serializable
data class IntensitySplit(val lowSec: Int = 0, val highSec: Int = 0, val anaerobicSec: Int = 0, val estimated: Boolean = false) {
    val totalSec get() = lowSec + highSec + anaerobicSec
    operator fun plus(o: IntensitySplit) =
        IntensitySplit(lowSec + o.lowSec, highSec + o.highSec, anaerobicSec + o.anaerobicSec, estimated || o.estimated)
}

@Serializable
data class ZoneWeek(val weekStart: LocalDate, val split: IntensitySplit)

/** Soglie in % della FC massima: sotto l'80% bassa, 80-90% alta, sopra il 90% anaerobica. */
const val HR_HIGH_PCT = 0.80
const val HR_ANAEROBIC_PCT = 0.90
/** Soglie in % dell'FTP: fino al 75% bassa (Z1-Z2), 76-105% alta (Z3-Z4), oltre anaerobica (Z5+). */
const val POWER_HIGH_PCT = 0.75
const val POWER_ANAEROBIC_PCT = 1.05

/**
 * Da secondi per zona (Intervals, zone di potenza o cardio) alle tre fasce:
 * zone 1-2 bassa, 3-4 alta, dalla 5 in su anaerobica. Vale sia per schemi a 5 sia a 7 zone.
 */
fun splitFromZoneSeconds(secs: List<Int>): IntensitySplit? {
    if (secs.isEmpty() || secs.sum() <= 0) return null
    return IntensitySplit(
        lowSec = secs.take(2).sum(),
        highSec = secs.drop(2).take(2).sum(),
        anaerobicSec = secs.drop(4).sum(),
    )
}

/**
 * Dai campioni di FC (secondo dall'inizio, bpm) alle tre fasce. Ogni campione vale fino al successivo
 * (al massimo 60 s, così un buco nei dati non viene attribuito tutto a una fascia).
 */
fun splitFromHrSamples(samples: List<Pair<Long, Int>>, maxHr: Int): IntensitySplit? {
    if (samples.size < 2 || maxHr <= 0) return null
    var low = 0L; var high = 0L; var ana = 0L
    val sorted = samples.sortedBy { it.first }
    sorted.zipWithNext().forEach { (a, b) ->
        val dt = (b.first - a.first).coerceIn(0, 60)
        val pct = a.second.toDouble() / maxHr
        when {
            pct >= HR_ANAEROBIC_PCT -> ana += dt
            pct >= HR_HIGH_PCT -> high += dt
            else -> low += dt
        }
    }
    return IntensitySplit(low.toInt(), high.toInt(), ana.toInt()).takeIf { it.totalSec > 0 }
}

/** Senza dati per zona: tutta la durata va nella fascia indicata dall'intensità media (stima). */
fun splitFromAverage(durationSec: Int, intensityPct: Double, highFrom: Double, anaerobicFrom: Double): IntensitySplit = when {
    intensityPct >= anaerobicFrom -> IntensitySplit(anaerobicSec = durationSec, estimated = true)
    intensityPct >= highFrom -> IntensitySplit(highSec = durationSec, estimated = true)
    else -> IntensitySplit(lowSec = durationSec, estimated = true)
}

/** Fascia dalla fatica percepita (attività manuali): RPE 1-4 bassa, 5-7 alta, 8-10 anaerobica. */
fun splitFromRpe(durationSec: Int, rpe: Int): IntensitySplit = when {
    rpe >= 8 -> IntensitySplit(anaerobicSec = durationSec, estimated = true)
    rpe >= 5 -> IntensitySplit(highSec = durationSec, estimated = true)
    else -> IntensitySplit(lowSec = durationSec, estimated = true)
}

/**
 * Zone di un'attività quando la fonte non le ha già fornite (stima sulla durata intera):
 * bici con potenza e FTP → intensità = NP (o potenza media) / FTP; altrimenti FC media / FC max;
 * attività manuali → fatica percepita. La forza non ha zone.
 */
fun withZones(a: ActivityItem, maxHr: Int?, ftpW: Int?, thresholdHr: Int? = null): ActivityItem {
    if (a.kind == ActivityKind.STRENGTH) return a
    val mhr = maxHr ?: a.athleteMaxHr
    val withBenefit = zonesFor(a, mhr, ftpW)
    return if (withBenefit.kind.endurance) withBenefit.copy(benefitBand = enduranceBenefit(withBenefit, mhr, thresholdHr)) else withBenefit
}

private fun zonesFor(a: ActivityItem, mhr: Int?, ftpW: Int?): ActivityItem {
    val dur = a.durationSec?.takeIf { it > 0 } ?: return a
    val ftp = ftpW ?: a.ftpW
    // Zone FC per il beneficio principale: se la fonte non le dà, stima dalla FC media (tutta la seduta in una fascia)
    val hrZones = a.hrZones ?: if (a.avgHr != null && mhr != null && mhr > 0)
        splitFromAverage(dur, a.avgHr.toDouble() / mhr, HR_HIGH_PCT, HR_ANAEROBIC_PCT) else null
    if (a.zones != null) return a.copy(hrZones = hrZones)
    val watts = a.normalizedW ?: a.avgW
    val split = when {
        a.kind == ActivityKind.RIDE && watts != null && ftp != null && ftp > 0 ->
            splitFromAverage(dur, watts.toDouble() / ftp, POWER_HIGH_PCT, POWER_ANAEROBIC_PCT)
        a.avgHr != null && mhr != null && mhr > 0 ->
            splitFromAverage(dur, a.avgHr.toDouble() / mhr, HR_HIGH_PCT, HR_ANAEROBIC_PCT)
        a.rpe != null -> splitFromRpe(dur, a.rpe)
        else -> null
    }
    return a.copy(zones = split, hrZones = hrZones)
}

/** Somma delle fasce per settimana (lunedì-domenica), ultime [weeks] settimane, dalla più vecchia. */
fun zoneWeeks(items: List<Pair<LocalDate, IntensitySplit>>, today: LocalDate, weeks: Int = 4): List<ZoneWeek> {
    val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return (weeks - 1 downTo 0).map { w ->
        val start = thisMonday.minusWeeks(w.toLong())
        val end = start.plusDays(6)
        ZoneWeek(
            start,
            items.filter { (d, _) -> !d.isBefore(start) && !d.isAfter(end) }
                .fold(IntensitySplit()) { acc, (_, s) -> acc + s },
        )
    }
}
