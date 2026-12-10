package it.andreaferra.hybridcoach.summary

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/*
 * Stato dell'allenamento aerobico, sul modello del Training Status di Garmin: un'etichetta (Produttivo,
 * Mantenimento, Sbilanciato…) decisa da quattro fattori:
 *   - trend del VO2max (Garmin via Intervals): media degli ultimi 7 giorni contro quella di 4-5 settimane fa;
 *     se Garmin non lo manda, stima dalla miglior potenza sui 5 minuti delle ultime 4 settimane contro le 4 prima;
 *   - stato HRV: media 7 gg di ln(rMSSD) contro la baseline di 60 gg (come la prontezza);
 *   - carico acuto: ATL / CTL del carico totale (sotto 0,8 basso, 0,8-1,3 ottimale, oltre alto);
 *   - Load Focus: come si divide il carico aerobico delle ultime 4 settimane tra aerobico basso,
 *     aerobico alto e anaerobico, rispetto a range ottimali.
 * Regole (in quest'ordine, la prima che vale):
 *   1. HRV bassa/sbilanciata → Sbilanciato (il corpo non sta assorbendo il carico, qualunque esso sia)
 *   2. carico molto alto (> 1,5) → Overreaching
 *   3. forma < 75% di 4 settimane fa e carico basso → Detraining
 *   4. carico basso (< 0,8) → Recupero
 *   5. carico 0,8-0,95, forma non in calo, VO2max non in calo → Picco
 *   6. VO2max in aumento → Produttivo; in calo → Improduttivo; stabile → Mantenimento
 *   7. senza VO2max: Mantenimento, segnalato come stima senza VO2max
 * Non è il Training Status di Garmin (non leggibile): ne riproduce la logica pubblica con i dati dell'app.
 * Funzioni pure: testate in TrainingStatusTest. Costanti in CoachConfig.TrainingStatus.
 */

@Serializable
enum class TrainingState(val label: String, val advice: String) {
    PEAKING("Picco", "Sei in forma per una gara: il carico in calo ti sta facendo recuperare."),
    PRODUCTIVE("Produttivo", "Il carico sta migliorando la tua forma."),
    MAINTAINING("Mantenimento", "Il carico mantiene la forma: per migliorare serve più varietà o volume."),
    RECOVERY("Recupero", "Carico leggero: il corpo recupera. Va bene per qualche giorno."),
    UNPRODUCTIVE("Improduttivo", "Il carico è adeguato ma la forma cala: forse recuperi poco (sonno, stress)."),
    STRAINED("Sbilanciato", "L'HRV dice che non stai recuperando, anche se il carico non è alto: serve più riposo."),
    DETRAINING("Detraining", "Ti stai allenando molto meno del solito: la forma sta calando."),
    OVERREACHING("Overreaching", "Carico molto più alto del solito: fermati qualche giorno prima di farti male."),
}

/** Divisione del carico aerobico delle ultime 4 settimane per fascia (quote 0-1) e cosa manca o eccede. */
@Serializable
data class LoadFocus(val low: Double, val high: Double, val anaerobic: Double, val totalLoad: Int, val message: String)

@Serializable
data class TrainingStatus(
    val state: TrainingState,
    /** Fattori mostrati sotto l'etichetta: (nome, valore leggibile). */
    val factors: List<Pair<String, String>>,
    val loadFocus: LoadFocus? = null,
    /** Spiegazione della regola che ha deciso lo stato. */
    val reason: String,
    val withoutVo2max: Boolean = false,
    /** VO2max stimato dalla potenza sui 5 minuti (Intervals) perché Garmin non lo manda. */
    val vo2Estimated: Boolean = false,
)

private fun fmt1(v: Double) = "%.1f".format(Locale.ITALIAN, v)
private fun pct(v: Double) = "${(v * 100).roundToInt()}%"

/** Stato HRV come Garmin: Bassa (z < −1), Sbilanciata (|z| > 0,5), Bilanciata. */
fun hrvStatusLabel(z: Double): String = when {
    z < CoachConfig.TrainingStatus.HRV_LOW_Z -> "Bassa"
    z < -CoachConfig.TrainingStatus.HRV_UNBALANCED_Z || z > -CoachConfig.TrainingStatus.HRV_LOW_Z -> "Sbilanciata"
    else -> "Bilanciata"
}

/** Livello del carico acuto da ATL / CTL. */
fun acuteLoadLabel(ratio: Double): String {
    val c = CoachConfig.TrainingStatus
    return when {
        ratio < c.RATIO_LOW -> "Basso"
        ratio <= c.RATIO_HIGH -> "Ottimale"
        ratio <= c.RATIO_VERY_HIGH -> "Alto"
        else -> "Molto alto"
    }
}

/** Trend del VO2max di Garmin: +1 in aumento, −1 in calo, 0 stabile; null se mancano i dati in una delle due finestre. */
fun vo2maxTrend(byDay: Map<LocalDate, Double>, today: LocalDate): Int? {
    val c = CoachConfig.TrainingStatus
    val recent = (0L..6L).mapNotNull { byDay[today.minusDays(it)] }.takeIf { it.isNotEmpty() }?.average() ?: return null
    val before = (c.VO2_TREND_DAYS..c.VO2_TREND_DAYS + 6).mapNotNull { byDay[today.minusDays(it)] }.takeIf { it.isNotEmpty() }?.average() ?: return null
    return vo2Change(recent, before)
}

/** Da due valori di VO2max a trend: differenza di almeno 1 ml/kg/min = aumento o calo. */
fun vo2Change(recent: Double, before: Double): Int {
    val c = CoachConfig.TrainingStatus
    return when {
        recent - before >= c.VO2_CHANGE -> 1
        before - recent >= c.VO2_CHANGE -> -1
        else -> 0
    }
}

/**
 * Load Focus: il carico di ogni attività aerobica degli ultimi 28 giorni si divide tra le tre fasce in proporzione
 * al tempo in zona (attività senza zone: tutto aerobico basso). Il messaggio indica la fascia più fuori dal suo range.
 */
fun loadFocus(activities: List<ActivityItem>, today: LocalDate): LoadFocus? {
    val c = CoachConfig.TrainingStatus
    val from = today.minusDays(c.FOCUS_DAYS - 1)
    var low = 0.0; var high = 0.0; var ana = 0.0
    activities.filter { it.kind.endurance && !it.date.isBefore(from) && !it.date.isAfter(today) }.forEach { a ->
        val load = a.load?.toDouble() ?: return@forEach
        val z = a.zones?.takeIf { it.totalSec > 0 }
        if (z == null) low += load
        else {
            low += load * z.lowSec / z.totalSec
            high += load * z.highSec / z.totalSec
            ana += load * z.anaerobicSec / z.totalSec
        }
    }
    val total = low + high + ana
    if (total <= 0) return null
    val shares = listOf(
        Triple("aerobico basso", low / total, c.FOCUS_LOW_RANGE),
        Triple("aerobico alto", high / total, c.FOCUS_HIGH_RANGE),
        Triple("anaerobico", ana / total, c.FOCUS_ANAEROBIC_RANGE),
    )
    // Quanto ogni fascia è fuori dal suo range, in proporzione all'ampiezza del range
    val worst = shares.map { (name, v, r) ->
        val gap = when {
            v < r.start -> (r.start - v) / (r.endInclusive - r.start)
            v > r.endInclusive -> (v - r.endInclusive) / (r.endInclusive - r.start)
            else -> 0.0
        }
        Triple(name, gap, v < r.start)
    }.maxBy { it.second }
    val message = when {
        worst.second == 0.0 -> "Bilanciato"
        worst.third -> "Mancanza di ${worst.first}"
        else -> "Eccesso di ${worst.first}"
    }
    return LoadFocus(low / total, high / total, ana / total, total.roundToInt(), message)
}

/**
 * Stato dell'allenamento di oggi. [hrv]: stato HRV della prontezza (null se mancano i dati);
 * [atl]/[ctl] di oggi, [ctlBefore] di 4 settimane fa; [acute7]: somma del carico degli ultimi 7 giorni (per mostrarla).
 */
fun trainingStatus(
    hrv: MarkerStatus?,
    atl: Double,
    ctl: Double,
    ctlBefore: Double?,
    acute7: Double,
    vo2Today: Double?,
    vo2Trend: Int?,
    focus: LoadFocus?,
    /** true = VO2max stimato dalla potenza (Intervals), non quello di Garmin. */
    vo2Estimated: Boolean = false,
): TrainingStatus? {
    if (ctl < CoachConfig.Readiness.MIN_CTL) return null
    val c = CoachConfig.TrainingStatus
    val ratio = atl / ctl
    val hrvLabel = hrv?.let { hrvStatusLabel(it.z) }

    val factors = buildList {
        add("VO2max" to (vo2Today?.let { v ->
            (if (vo2Estimated) "≈${fmt1(v)}" else "${v.roundToInt()}") +
                when (vo2Trend) { 1 -> " ▲ in aumento"; -1 -> " ▼ in calo"; 0 -> " = stabile"; else -> "" } +
                (if (vo2Estimated) " (stima dalla potenza sui 5')" else "")
        } ?: "n.d."))
        add("Stato HRV" to (hrv?.let { "${kotlin.math.exp(it.recent).roundToInt()} ms — $hrvLabel" } ?: "n.d."))
        add("Carico acuto" to "${acute7.roundToInt()} (7 gg) — ${acuteLoadLabel(ratio)}, ATL/CTL ${fmt1(ratio)}")
        focus?.let { add("Load Focus" to "${it.message} (basso ${pct(it.low)}, alto ${pct(it.high)}, anaerobico ${pct(it.anaerobic)})") }
    }

    val (state, reason) = when {
        hrvLabel == "Bassa" || hrvLabel == "Sbilanciata" -> TrainingState.STRAINED to
            (if (ratio < c.RATIO_LOW) "Il carico recente è stato leggero, ma l'HRV indica che serve più tempo per recuperare."
            else "L'HRV è fuori dalla tua norma: il carico non viene assorbito.")
        ratio > c.RATIO_VERY_HIGH -> TrainingState.OVERREACHING to "Carico acuto oltre 1,5 volte la tua forma."
        ctlBefore != null && ctl < ctlBefore * c.DETRAINING_CTL_FRACTION && ratio < c.RATIO_LOW ->
            TrainingState.DETRAINING to "Forma scesa da ${ctlBefore.roundToInt()} a ${ctl.roundToInt()} in 4 settimane."
        ratio < c.RATIO_LOW -> TrainingState.RECOVERY to "Carico acuto sotto la tua forma (ATL/CTL ${fmt1(ratio)})."
        ratio < c.RATIO_PEAK_MAX && (ctlBefore == null || ctl >= ctlBefore) && vo2Trend != -1 ->
            TrainingState.PEAKING to "Carico in calo dopo aver costruito la forma."
        vo2Trend == 1 -> TrainingState.PRODUCTIVE to "VO2max in aumento con carico ottimale."
        vo2Trend == -1 -> TrainingState.UNPRODUCTIVE to "VO2max in calo nonostante un carico ottimale."
        vo2Trend == 0 -> TrainingState.MAINTAINING to "VO2max stabile con carico ottimale."
        else -> TrainingState.MAINTAINING to "Carico ottimale; VO2max non disponibile, trend non valutabile."
    }
    return TrainingStatus(state, factors, focus, reason, withoutVo2max = vo2Trend == null, vo2Estimated = vo2Estimated && vo2Today != null)
}
