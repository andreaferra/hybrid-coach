package it.andreaferra.hybridcoach.summary

import kotlinx.serialization.Serializable
import java.time.LocalDate
import kotlin.math.roundToInt

/*
 * Obiettivi per fascia di intensità, come il Load Focus di Garmin: non si riparte ogni lunedì,
 * è il carico delle ultime 4 settimane (finestra mobile) in ogni fascia contro un range ottimale.
 *
 * 1. Carico consigliato in 4 settimane = forma aerobica (CTL) × 28 × [1,0 – 1,2]
 *    (1,0 mantiene la forma, 1,2 la fa crescere senza strappi). Più sei allenato, più alto l'obiettivo, come Garmin.
 * 2. Range di ogni fascia = quel carico × la sua quota ottimale (bassa 25-55%, alta 45-75%, anaerobica 3-30%, tarate su Garmin).
 * 3. Il carico fatto in ogni fascia viene da [bandLoads] (tempo in zona × intensità); quanto manca si traduce
 *    anche in tempo con il carico per ora della fascia (50 / 80 / 120 punti all'ora).
 * Funzioni pure: testate in ZoneTargetsTest. Costanti in CoachConfig.ZoneTargets.
 */

enum class ZoneBand(val label: String) { LOW("Aerobica bassa"), HIGH("Aerobica alta"), ANAEROBIC("Anaerobica") }

@Serializable
data class BandTarget(
    val band: ZoneBand,
    /** Carico in questa fascia nelle ultime 4 settimane e range ottimale. */
    val load: Int,
    val minLoad: Int,
    val maxLoad: Int,
) {
    val missingLoad get() = (minLoad - load).coerceAtLeast(0)
    /** Quanto manca al minimo, in tempo di allenamento in questa fascia. */
    val missingSec get() = (missingLoad / loadPerHour(band) * 3600).roundToInt()
    val over get() = load > maxLoad
    /** Raggiunto: dentro il range, o oltre solo per l'aerobica bassa (fondo in più non è un problema). */
    val reached get() = missingLoad == 0 && (!over || band == ZoneBand.LOW)
}

@Serializable
data class ZoneTargets(
    val bands: List<BandTarget>,
    /** Forma aerobica usata (CTL) e carico aerobico consigliato e fatto nelle ultime 4 settimane. */
    val ctl: Int,
    val totalMin: Int,
    val totalMax: Int,
    val total: Int,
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

/**
 * Obiettivi delle ultime 4 settimane (finestra mobile fino a oggi). [aerobicCtl]: forma dei soli sport aerobici
 * ([LoadPoint.enduranceCtl]); sotto il minimo non si propone nulla.
 */
fun zoneTargets(activities: List<ActivityItem>, today: LocalDate, aerobicCtl: Double): ZoneTargets? {
    val c = CoachConfig.ZoneTargets
    val f = CoachConfig.TrainingStatus
    if (aerobicCtl < c.MIN_CTL) return null
    val from = today.minusDays(f.FOCUS_DAYS - 1)
    var low = 0.0; var high = 0.0; var ana = 0.0
    activities.filter { it.kind.endurance && !it.date.isBefore(from) && !it.date.isAfter(today) }.forEach { a ->
        val (l, h, an) = bandLoads(a.load?.toDouble() ?: return@forEach, a.zones)
        low += l; high += h; ana += an
    }
    val totalMin = aerobicCtl * f.FOCUS_DAYS * c.WEEK_LOAD_MIN_FACTOR
    val totalMax = aerobicCtl * f.FOCUS_DAYS * c.WEEK_LOAD_MAX_FACTOR
    fun target(band: ZoneBand, range: ClosedFloatingPointRange<Double>, load: Double) = BandTarget(
        band = band,
        load = load.roundToInt(),
        minLoad = (totalMin * range.start).roundToInt(),
        maxLoad = (totalMax * range.endInclusive).roundToInt(),
    )
    val bands = listOf(
        target(ZoneBand.LOW, f.FOCUS_LOW_RANGE, low),
        target(ZoneBand.HIGH, f.FOCUS_HIGH_RANGE, high),
        target(ZoneBand.ANAEROBIC, f.FOCUS_ANAEROBIC_RANGE, ana),
    )
    return ZoneTargets(
        bands = bands,
        ctl = aerobicCtl.roundToInt(),
        totalMin = totalMin.roundToInt(),
        totalMax = totalMax.roundToInt(),
        total = (low + high + ana).roundToInt(),
        message = targetsMessage(bands),
    )
}

/** Il consiglio: quali fasce mancano (con il tempo indicativo per recuperarle) e quali sono in eccesso. */
fun targetsMessage(bands: List<BandTarget>): String {
    val missing = bands.filter { it.missingLoad > 0 }
    val over = bands.filter { it.over && it.band != ZoneBand.LOW }
    val parts = mutableListOf<String>()
    if (missing.isEmpty() && over.isEmpty()) parts += "Allenamento equilibrato: tutte e tre le zone nel range"
    if (missing.isNotEmpty()) {
        parts += "Manca " + missing.joinToString(" e ") { it.band.label.lowercase() } + ": circa " +
            missing.joinToString(" e ") { "${formatDuration(it.missingSec)} in ${it.band.label.lowercase()}" } +
            " nei prossimi giorni ti riportano nel range"
    }
    over.forEach { parts += "${it.band.label} in eccesso: per qualche giorno meglio lavori più tranquilli" }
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
