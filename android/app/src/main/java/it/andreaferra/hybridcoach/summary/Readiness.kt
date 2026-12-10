@file:UseSerializers(LocalDateSerializer::class, LocalDateTimeSerializer::class)

package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.util.LocalDateSerializer
import it.andreaferra.hybridcoach.util.LocalDateTimeSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Punteggio di prontezza 0-100, ispirato al Training Readiness di Garmin (che usa sonno, HRV,
 * recupero, carico acuto e stress) ma calcolato con i dati che l'app riesce a leggere, più la palestra.
 * Funzioni pure: niente Android, testate in ReadinessTest.
 *
 * Ogni componente vale 0-100. Il punteggio finale è la media pesata dei componenti disponibili:
 * se un dato manca, il suo peso si ridistribuisce sugli altri.
 */

/** Dati di ingresso per il giorno di oggi. Tutti facoltativi. */
data class ReadinessInput(
    val sleepLastNightH: Double? = null,
    /** Ore di sonno delle ultime 3 notti (stanotte compresa). */
    val sleepLast3H: List<Double> = emptyList(),
    val hrvToday: Double? = null,
    /** HRV dei giorni precedenti (oggi escluso), per la media personale. */
    val hrvHistory: List<Double> = emptyList(),
    val restingHrToday: Double? = null,
    /** FC a riposo dei giorni precedenti (oggi escluso). */
    val restingHrHistory: List<Double> = emptyList(),
    /** Fatica (carico acuto, ~7 giorni) e forma fisica (carico cronico, ~42 giorni) da Intervals.icu. */
    val atl: Double? = null,
    val ctl: Double? = null,
    /** Sedute di forza ieri e l'altro ieri. */
    val strengthYesterday: Boolean = false,
    val strengthDayBefore: Boolean = false,
)

@Serializable
data class ReadinessComponent(val name: String, val score: Int, val weight: Double, val detail: String)

@Serializable
data class Readiness(val score: Int, val level: String, val components: List<ReadinessComponent>)

/** Fascia di prontezza (macro stato), con un consiglio sul tipo di giornata. Soglie uguali a quelle di Garmin. */
data class ReadinessBand(val min: Int, val max: Int, val level: String, val advice: String)

/** Dalla fascia più bassa alla più alta. */
val READINESS_BANDS = listOf(
    ReadinessBand(0, 24, "Scarsa", "Recupera: riposo o attività molto leggera"),
    ReadinessBand(25, 49, "Bassa", "Rallenta: uscita facile in Z1-Z2, niente forza pesante"),
    ReadinessBand(50, 74, "Moderata", "Allenamento normale, intensità con giudizio"),
    ReadinessBand(75, 94, "Alta", "Pronto per lavori intensi o forza pesante"),
    ReadinessBand(95, 100, "Ottima", "Giornata ideale per un test o la seduta chiave"),
)

fun readinessBand(score: Int): ReadinessBand =
    READINESS_BANDS.last { score >= it.min }

fun readinessLevel(score: Int): String = readinessBand(score).level

private fun clamp(v: Double) = v.coerceIn(0.0, 100.0)

/** Interpolazione lineare a tratti: punti (x, punteggio) ordinati per x. */
private fun piecewise(x: Double, points: List<Pair<Double, Double>>): Double {
    if (x <= points.first().first) return points.first().second
    if (x >= points.last().first) return points.last().second
    val i = points.indexOfFirst { it.first >= x }
    val (x0, y0) = points[i - 1]
    val (x1, y1) = points[i]
    return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
}

/** Sonno: 5 ore o meno = 0, 8 ore o più = 100. */
fun sleepScore(hours: Double): Double = piecewise(hours, listOf(CoachConfig.Readiness.SLEEP_ZERO_H to 0.0, CoachConfig.Readiness.SLEEP_FULL_H to 100.0))

/** HRV rispetto alla tua media: alla media 75; +1 deviazione standard ~100; -1 ~50; -3 o peggio 0. */
fun hrvScore(today: Double, history: List<Double>): Double? {
    if (history.size < CoachConfig.Readiness.MIN_HISTORY) return null
    val mean = history.average()
    val sd = sqrt(history.sumOf { (it - mean) * (it - mean) } / (history.size - 1)).coerceAtLeast(mean * 0.05)
    val z = (today - mean) / sd
    return clamp(75 + 25 * z)
}

/** FC a riposo: uguale alla tua media = 85; ogni battito sopra -10; ogni battito sotto +5. */
fun restingHrScore(today: Double, history: List<Double>): Double? {
    if (history.size < CoachConfig.Readiness.MIN_HISTORY) return null
    val diff = today - history.average()
    return clamp(if (diff >= 0) 85 - 10 * diff else 85 - 5 * diff)
}

/** Carico: rapporto fatica/forma (ATL/CTL). Fino a 0,8 = fresco (100); 1,0 = 80; 1,3 = 40; 1,5+ = 10. */
fun loadScore(atl: Double, ctl: Double): Double? {
    if (ctl < CoachConfig.Readiness.MIN_CTL) return null // forma troppo bassa per un rapporto significativo
    return piecewise(atl / ctl, listOf(0.8 to 100.0, 1.0 to 80.0, 1.3 to 40.0, 1.5 to 10.0))
}

/** Palestra: forza ieri -50, l'altro ieri -25. */
fun strengthScore(yesterday: Boolean, dayBefore: Boolean): Double =
    100.0 - (if (yesterday) 50 else 0) - (if (dayBefore) 25 else 0)

private fun fmt1(v: Double) = "%.1f".format(java.util.Locale.ITALIAN, v)

/** Calcola il punteggio; null se ci sono meno di 2 componenti con dati. */
fun computeReadiness(input: ReadinessInput): Readiness? {
    val c = mutableListOf<ReadinessComponent>()

    input.sleepLastNightH?.let {
        c += ReadinessComponent("Sonno stanotte", sleepScore(it).roundToInt(), CoachConfig.Readiness.W_SLEEP_NIGHT, "${fmt1(it)} h")
    }
    if (input.sleepLast3H.size >= 2) {
        val avg = input.sleepLast3H.average()
        c += ReadinessComponent("Sonno 3 notti", sleepScore(avg).roundToInt(), CoachConfig.Readiness.W_SLEEP_3, "media ${fmt1(avg)} h")
    }
    input.hrvToday?.let { today ->
        hrvScore(today, input.hrvHistory)?.let {
            c += ReadinessComponent("HRV", it.roundToInt(), CoachConfig.Readiness.W_HRV, "${today.roundToInt()} ms (media ${input.hrvHistory.average().roundToInt()})")
        }
    }
    input.restingHrToday?.let { today ->
        restingHrScore(today, input.restingHrHistory)?.let {
            c += ReadinessComponent("FC a riposo", it.roundToInt(), CoachConfig.Readiness.W_RHR, "${today.roundToInt()} (media ${input.restingHrHistory.average().roundToInt()})")
        }
    }
    if (input.atl != null && input.ctl != null) {
        loadScore(input.atl, input.ctl)?.let {
            c += ReadinessComponent("Carico", it.roundToInt(), CoachConfig.Readiness.W_LOAD, "fatica ${input.atl.roundToInt()} / forma ${input.ctl.roundToInt()}")
        }
    }
    // La palestra conta solo se c'è almeno un altro dato: da sola non dice nulla sul recupero
    if (c.isNotEmpty()) {
        val detail = when {
            input.strengthYesterday && input.strengthDayBefore -> "ieri e l'altro ieri"
            input.strengthYesterday -> "ieri"
            input.strengthDayBefore -> "l'altro ieri"
            else -> "nessuna negli ultimi 2 giorni"
        }
        c += ReadinessComponent("Forza", strengthScore(input.strengthYesterday, input.strengthDayBefore).roundToInt(), CoachConfig.Readiness.W_STRENGTH, detail)
    }

    if (c.size < CoachConfig.Readiness.MIN_COMPONENTS) return null
    val score = (c.sumOf { it.score * it.weight } / c.sumOf { it.weight }).roundToInt()
    return Readiness(score, readinessLevel(score), c)
}
