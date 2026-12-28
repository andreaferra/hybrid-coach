package it.andreaferra.hybridcoach.summary

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

/*
 * Obiettivi per fascia di intensità: quanto allenarsi in aerobica bassa, alta e anaerobica.
 *
 * 1. Carico della settimana consigliato = forma aerobica (CTL) × 7 × [1,0 – 1,2]
 *    (1,0 mantiene la forma, 1,2 la fa crescere senza strappi). Più sei allenato, più alto l'obiettivo, come Garmin.
 * 2. Diviso tra le fasce con i range ottimali del Load Focus (bassa 55-75%, alta 20-35%, anaerobica 5-15%).
 * 3. Tradotto in tempo con il carico per ora della fascia (50 / 80 / 120 punti all'ora).
 * Poi si confronta con quanto fatto da lunedì (tempo) e nelle ultime 4 settimane (carico, Load Focus).
 * Funzioni pure: testate in ZoneTargetsTest. Costanti in CoachConfig.ZoneTargets.
 */

enum class ZoneBand(val label: String) { LOW("Aerobica bassa"), HIGH("Aerobica alta"), ANAEROBIC("Anaerobica") }

@Serializable
data class BandTarget(
    val band: ZoneBand,
    /** Tempo in questa fascia da lunedì a oggi. */
    val weekSec: Int,
    /** Tempo consigliato per la settimana (minimo e massimo). */
    val weekMinSec: Int,
    val weekMaxSec: Int,
    /** Quota del carico delle ultime 4 settimane e range ottimale (Load Focus). */
    val share4w: Double,
    val shareRange: ShareRange,
) {
    /** Quanto manca per arrivare al minimo della settimana (0 se già raggiunto). */
    val missingSec get() = (weekMinSec - weekSec).coerceAtLeast(0)
    val over get() = weekSec > weekMaxSec
}

/** Range serializzabile (ClosedFloatingPointRange non lo è). */
@Serializable
data class ShareRange(val start: Double, val end: Double) {
    operator fun contains(v: Double) = v in start..end
}

@Serializable
data class ZoneTargets(
    val bands: List<BandTarget>,
    /** Forma aerobica usata (CTL) e carico settimanale consigliato. */
    val ctl: Int,
    val weekLoadMin: Int,
    val weekLoadMax: Int,
    /** Carico aerobico fatto da lunedì. */
    val weekLoad: Int,
    /** Giorni rimasti nella settimana, oggi compreso. */
    val daysLeft: Int,
    val message: String,
)

/** Carico per ora di una fascia (CoachConfig.ZoneTargets). */
fun loadPerHour(band: ZoneBand): Double = with(CoachConfig.ZoneTargets) {
    when (band) {
        ZoneBand.LOW -> LOAD_PER_HOUR_LOW
        ZoneBand.HIGH -> LOAD_PER_HOUR_HIGH
        ZoneBand.ANAEROBIC -> LOAD_PER_HOUR_ANAEROBIC
    }
}

/**
 * Carico di un'attività diviso tra le fasce in proporzione a tempo × intensità (carico per ora della fascia):
 * 10 minuti sopra soglia pesano più di 10 minuti di fondo. Senza zone tutto aerobico basso.
 */
fun bandLoads(load: Double, zones: IntensitySplit?): Triple<Double, Double, Double> {
    val z = zones?.takeIf { it.totalSec > 0 } ?: return Triple(load, 0.0, 0.0)
    val wl = z.lowSec * loadPerHour(ZoneBand.LOW)
    val wh = z.highSec * loadPerHour(ZoneBand.HIGH)
    val wa = z.anaerobicSec * loadPerHour(ZoneBand.ANAEROBIC)
    val w = wl + wh + wa
    return Triple(load * wl / w, load * wh / w, load * wa / w)
}

private fun ClosedFloatingPointRange<Double>.serial() = ShareRange(start, endInclusive)

/**
 * Obiettivi della settimana in corso (lunedì-domenica). [aerobicCtl]: forma dei soli sport aerobici
 * ([LoadPoint.enduranceCtl]); null se troppo bassa per proporre qualcosa. [focus]: Load Focus delle ultime 4 settimane.
 */
fun zoneTargets(activities: List<ActivityItem>, today: LocalDate, aerobicCtl: Double, focus: LoadFocus?): ZoneTargets? {
    val c = CoachConfig.ZoneTargets
    val f = CoachConfig.TrainingStatus
    if (aerobicCtl < c.MIN_CTL) return null
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val week = activities.filter { it.kind.endurance && !it.date.isBefore(monday) && !it.date.isAfter(today) }
    val done = week.fold(IntensitySplit()) { acc, a ->
        acc + (a.zones?.takeIf { it.totalSec > 0 } ?: IntensitySplit(lowSec = a.durationSec ?: 0))
    }
    val loadMin = aerobicCtl * 7 * c.WEEK_LOAD_MIN_FACTOR
    val loadMax = aerobicCtl * 7 * c.WEEK_LOAD_MAX_FACTOR
    fun target(band: ZoneBand, range: ClosedFloatingPointRange<Double>, sec: Int, share: Double?) = BandTarget(
        band = band,
        weekSec = sec,
        weekMinSec = (loadMin * range.start / loadPerHour(band) * 3600).roundToInt(),
        weekMaxSec = (loadMax * range.endInclusive / loadPerHour(band) * 3600).roundToInt(),
        share4w = share ?: 0.0,
        shareRange = range.serial(),
    )
    val bands = listOf(
        target(ZoneBand.LOW, f.FOCUS_LOW_RANGE, done.lowSec, focus?.low),
        target(ZoneBand.HIGH, f.FOCUS_HIGH_RANGE, done.highSec, focus?.high),
        target(ZoneBand.ANAEROBIC, f.FOCUS_ANAEROBIC_RANGE, done.anaerobicSec, focus?.anaerobic),
    )
    val daysLeft = (7 - (today.dayOfWeek.value - 1))
    return ZoneTargets(
        bands = bands,
        ctl = aerobicCtl.roundToInt(),
        weekLoadMin = loadMin.roundToInt(),
        weekLoadMax = loadMax.roundToInt(),
        weekLoad = week.sumOf { it.load ?: 0 },
        daysLeft = daysLeft,
        message = targetsMessage(bands, focus),
    )
}

/** Il consiglio della settimana: cosa manca, cosa è già troppo; tiene conto delle ultime 4 settimane. */
fun targetsMessage(bands: List<BandTarget>, focus: LoadFocus?): String {
    val over = bands.filter { it.over && it.band != ZoneBand.LOW }
    val missing = bands.filter { it.missingSec >= 5 * 60 }
    val parts = mutableListOf<String>()
    if (missing.isEmpty()) parts += "Obiettivi minimi della settimana raggiunti"
    else parts += "Ti mancano " + missing.joinToString(" e ") { "${formatDuration(it.missingSec)} in ${it.band.label.lowercase()}" }
    over.forEach { parts += "${it.band.label} già oltre il consigliato: evitala fino a lunedì" }
    // Dalle 4 settimane: la fascia più fuori range suggerisce dove spostare il lavoro
    focus?.takeIf { it.message != "Bilanciato" }?.let { parts += "Ultime 4 settimane: ${it.message.lowercase()}" }
    return parts.joinToString(". ") + "."
}

fun formatDuration(sec: Int): String {
    val m = (sec + 30) / 60
    return when {
        m >= 60 && m % 60 == 0 -> "${m / 60} h"
        m >= 60 -> "${m / 60} h ${m % 60} min"
        else -> "$m min"
    }
}
