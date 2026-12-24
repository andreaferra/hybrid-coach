@file:UseSerializers(LocalDateSerializer::class, LocalDateTimeSerializer::class)

package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.health.StageMinutes
import it.andreaferra.hybridcoach.util.LocalDateSerializer
import it.andreaferra.hybridcoach.util.LocalDateTimeSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Punteggio di prontezza 0-100, ispirato al Training Readiness di Garmin (sonno, HRV, recupero,
 * carico acuto) ma calcolato con i dati che l'app riesce a leggere, più la palestra.
 * Funzioni pure: niente Android, testate in ReadinessTest. Costanti in CoachConfig.Readiness e .Sleep.
 *
 * Componenti (0-100 ciascuno), media pesata di quelli disponibili (se un dato manca, il suo peso
 * si ridistribuisce sugli altri):
 *   - Sonno stanotte / Sonno 3 notti: durata rispetto al bisogno, profondo, REM, efficienza;
 *   - HRV: media 7 gg di ln(rMSSD) rispetto alla baseline di 60 gg, in deviazioni standard;
 *   - FC a riposo: come l'HRV ma su bpm e invertita (più alta = peggio);
 *   - Trend: HRV/FC degli ultimi 7 gg contro i 28 precedenti (calo progressivo);
 *   - Carico: rapporto fatica/forma (ATL/CTL) del carico unico;
 *   - Forza: giorni consecutivi di palestra e carico delle ultime sedute.
 * Poi due regole:
 *   - blocco: HRV < baseline − 1 DS e FC riposo > baseline + 1 DS → prontezza al massimo 55;
 *   - disaccordo: carico "fresco" ma fisiologia (HRV, FC, trend) scarsa → avviso e Carico ridotto.
 */

// ── Ingresso ──────────────────────────────────────────────────────────────

/**
 * Una notte: ore dormite, minuti per fase se l'orologio le registra e il punteggio del sonno dell'orologio
 * ([deviceScore], Garmin 0-100) se c'è.
 */
data class SleepNightInput(val hours: Double, val stages: StageMinutes? = null, val deviceScore: Double? = null)

/** Dati di ingresso per un giorno. Tutti facoltativi. */
data class ReadinessInput(
    val sleepLastNight: SleepNightInput? = null,
    /** Ultime 3 notti (stanotte compresa). */
    val sleepLast3: List<SleepNightInput> = emptyList(),
    /** Ore di sonno di cui hai bisogno (Profilo atleta). */
    val sleepNeedH: Double = CoachConfig.Sleep.DEFAULT_NEED_H,
    /**
     * HRV (rMSSD, ms) giorno per giorno, dal più vecchio a oggi: l'ultimo elemento è oggi (null = manca).
     * Servono BASELINE_DAYS + 1 giorni per la baseline completa.
     */
    val hrvSeries: List<Double?> = emptyList(),
    /** FC a riposo giorno per giorno, stessa disposizione di [hrvSeries]. */
    val rhrSeries: List<Double?> = emptyList(),
    /** Fatica (carico acuto, 7 gg) e forma (carico cronico, 42 gg) del carico unico. */
    val atl: Double? = null,
    val ctl: Double? = null,
    /** Carico di forza dei giorni precedenti: [0] = ieri, [1] = l'altro ieri, … (0 = niente palestra). */
    val strengthLoads: List<Double> = emptyList(),
    /** Fatica muscolare (solo forza, 3,5 gg) di ieri: mostrata nel dettaglio. */
    val muscleAtl: Double? = null,
)

// ── Uscita ────────────────────────────────────────────────────────────────

@Serializable
data class ReadinessComponent(val name: String, val score: Int, val weight: Double, val detail: String)

/** [notes]: regole applicate e incoerenze (blocco, disaccordo carico/fisiologia). [capped]: è scattato il blocco. */
@Serializable
data class Readiness(
    val score: Int,
    val level: String,
    val components: List<ReadinessComponent>,
    val notes: List<String> = emptyList(),
    val capped: Boolean = false,
)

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

fun readinessBand(score: Int): ReadinessBand = READINESS_BANDS.last { score >= it.min }

fun readinessLevel(score: Int): String = readinessBand(score).level

private fun fmt1(v: Double) = "%.1f".format(java.util.Locale.ITALIAN, v)
private fun signed1(v: Double) = (if (v >= 0) "+" else "−") + fmt1(abs(v))

// ── Baseline personali (HRV e FC a riposo) ────────────────────────────────

/** Media e deviazione standard campionaria di una serie, con DS minima [minSd]. Null se i valori sono meno di [minValues]. */
data class Baseline(val mean: Double, val sd: Double, val n: Int)

fun baselineOf(values: List<Double>, minValues: Int, minSd: Double): Baseline? {
    if (values.size < minValues || values.size < 2) return null
    val mean = values.average()
    val sd = sqrt(values.sumOf { (it - mean) * (it - mean) } / (values.size - 1))
    return Baseline(mean, sd.coerceAtLeast(minSd), values.size)
}

/**
 * Stato di un indicatore di recupero (sulla scala già trasformata: ln(rMSSD) per l'HRV, bpm per la FC):
 * - [today]: valore di oggi (può mancare);
 * - [recent]: media degli ultimi 7 giorni (oggi compreso);
 * - [baseline]: media e DS dei 60 giorni precedenti a oggi;
 * - [z] = (recent − baseline.mean) / baseline.sd;
 * - [trendZ] = (recent − media dei 28 giorni prima dei 7 recenti) / baseline.sd (null se pochi dati).
 */
data class MarkerStatus(
    val today: Double?,
    val recent: Double,
    val baseline: Baseline,
    val z: Double,
    val previous: Double?,
    val trendZ: Double?,
) {
    /** Valore per la regola di blocco: oggi se c'è, altrimenti la media recente. */
    val acute get() = today ?: recent
}

/**
 * Calcola [MarkerStatus] da una serie giornaliera (ultimo elemento = oggi) già trasformata.
 * Null se mancano i dati minimi per la media recente o per la baseline.
 */
fun markerStatus(series: List<Double?>, minSd: Double): MarkerStatus? {
    val c = CoachConfig.Readiness
    if (series.isEmpty()) return null
    val today = series.last()
    val recentVals = series.takeLast(c.RECENT_DAYS).filterNotNull()
    if (recentVals.size < c.MIN_RECENT_VALUES) return null
    val baseVals = series.dropLast(1).takeLast(c.BASELINE_DAYS).filterNotNull()
    val base = baselineOf(baseVals, c.MIN_BASELINE_VALUES, minSd) ?: return null
    val recent = recentVals.average()
    val prevVals = series.dropLast(c.RECENT_DAYS).takeLast(c.TREND_PREVIOUS_DAYS).filterNotNull()
    val previous = prevVals.takeIf { it.size >= c.MIN_TREND_PREVIOUS_VALUES }?.average()
    return MarkerStatus(
        today = today,
        recent = recent,
        baseline = base,
        z = (recent - base.mean) / base.sd,
        previous = previous,
        trendZ = previous?.let { (recent - it) / base.sd },
    )
}

/**
 * HRV da una sola fonte: Intervals (Garmin, notturna) se ha almeno MIN_BASELINE_VALUES giorni, altrimenti Health Connect.
 * Mescolarle giorno per giorno falsa la baseline: le app scrivono misure diverse (notturna, a campione di giorno…)
 * con valori anche molto lontani, e media e deviazione standard ne escono "a caso".
 */
fun singleSourceHrv(intervals: Map<java.time.LocalDate, Double>, healthConnect: Map<java.time.LocalDate, Double>): Map<java.time.LocalDate, Double> =
    if (intervals.count { it.value > 0 } >= CoachConfig.Readiness.MIN_BASELINE_VALUES || healthConnect.isEmpty()) intervals else healthConnect

/** HRV su scala logaritmica: ln(rMSSD) rende la distribuzione simmetrica (cali e aumenti pesano uguale). */
fun hrvStatus(hrvMs: List<Double?>): MarkerStatus? =
    markerStatus(hrvMs.map { v -> v?.takeIf { it > 0 }?.let { ln(it) } }, CoachConfig.Readiness.MIN_SD_LN_HRV)

fun restingHrStatus(rhr: List<Double?>): MarkerStatus? =
    markerStatus(rhr.map { v -> v?.takeIf { it > 0 } }, CoachConfig.Readiness.MIN_SD_RHR)

/**
 * Baseline in unità leggibili (ms per l'HRV, bpm per la FC) per UI ed export:
 * media, range normale (media ± 1 DS), media degli ultimi 7 giorni e dei 28 precedenti, valore di oggi.
 */
@Serializable
data class BaselineInfo(
    val mean: Double,
    val low: Double,
    val high: Double,
    val recent7: Double,
    val previous28: Double?,
    val today: Double?,
    val days: Int,
)

/** HRV: si torna dai logaritmi ai ms (la media è geometrica, il range è asimmetrico come la distribuzione). */
fun hrvBaselineInfo(s: MarkerStatus) = BaselineInfo(
    mean = exp(s.baseline.mean), low = exp(s.baseline.mean - s.baseline.sd), high = exp(s.baseline.mean + s.baseline.sd),
    recent7 = exp(s.recent), previous28 = s.previous?.let { exp(it) }, today = s.today?.let { exp(it) }, days = s.baseline.n,
)

fun rhrBaselineInfo(s: MarkerStatus) = BaselineInfo(
    mean = s.baseline.mean, low = s.baseline.mean - s.baseline.sd, high = s.baseline.mean + s.baseline.sd,
    recent7 = s.recent, previous28 = s.previous, today = s.today, days = s.baseline.n,
)

/** Da deviazioni standard a punteggio (Z_SCORE_POINTS): alla baseline 75. */
fun zScoreToPoints(z: Double): Double = interpolate(z, CoachConfig.Readiness.Z_SCORE_POINTS)

/** HRV: più alta della baseline = meglio. */
fun hrvScore(s: MarkerStatus): Double = zScoreToPoints(s.z)

/** FC a riposo: più alta della baseline = peggio (z invertito). */
fun restingHrScore(s: MarkerStatus): Double = zScoreToPoints(-s.z)

/**
 * Trend: media dei z di tendenza disponibili (HRV così com'è, FC invertita) → TREND_POINTS.
 * Un calo dell'HRV (o un aumento della FC) nelle ultime settimane abbassa il punteggio anche se oggi
 * il valore è nella norma.
 */
fun trendScore(hrv: MarkerStatus?, rhr: MarkerStatus?): Double? {
    val zs = listOfNotNull(hrv?.trendZ, rhr?.trendZ?.let { -it })
    if (zs.isEmpty()) return null
    return interpolate(zs.average(), CoachConfig.Readiness.TREND_POINTS)
}

/** Regola di blocco: HRV sotto la baseline di oltre 1 DS e FC a riposo sopra di oltre 1 DS. */
fun isRecoveryBlocked(hrv: MarkerStatus?, rhr: MarkerStatus?): Boolean {
    if (hrv == null || rhr == null) return false
    val k = CoachConfig.Readiness.BLOCK_SD
    return hrv.acute < hrv.baseline.mean - k * hrv.baseline.sd && rhr.acute > rhr.baseline.mean + k * rhr.baseline.sd
}

// ── Sonno ─────────────────────────────────────────────────────────────────

/** Sotto-punteggi del sonno di una notte; null = dato mancante (non zero). */
data class SleepBreakdown(
    val score: Double,
    val duration: Double,
    val deep: Double?,
    val rem: Double?,
    val efficiency: Double?,
)

/** Durata rispetto al bisogno: ore / bisogno → DURATION_POINTS (al bisogno o oltre = 100). */
fun sleepDurationScore(hours: Double, needH: Double): Double = interpolate(hours / needH, CoachConfig.Sleep.DURATION_POINTS)

/**
 * Punteggio di una notte. Se l'orologio dà il suo punteggio del sonno (Garmin), si usa quello: è lo stesso
 * che usa il Training Readiness e considera anche stress e FC notturni, che l'app non vede.
 * Altrimenti: media pesata di durata (50%), profondo (20%), REM (15%) ed efficienza (15%).
 * - Fasi mancanti (nessuna fase o solo sonno "generico") → si usa solo la durata.
 * - REM = 0 → dato mancante (l'orologio non l'ha distinto), non zero.
 * - Sotto i 40' di profondo il punteggio non supera 70 (penalità forte).
 */
fun nightSleepScore(night: SleepNightInput, needH: Double): SleepBreakdown {
    val c = CoachConfig.Sleep
    val duration = sleepDurationScore(night.hours, needH)
    night.deviceScore?.let { return SleepBreakdown(it.coerceIn(0.0, 100.0), duration, null, null, null) }
    val st = night.stages?.takeIf { it.deep + it.light + it.rem > 0 }
    val deep = st?.let { interpolate(it.deep.toDouble(), c.DEEP_POINTS) }
    val rem = st?.takeIf { it.rem > 0 && it.asleep > 0 }?.let { interpolate(it.rem.toDouble() / it.asleep, c.REM_POINTS) }
    val eff = st?.takeIf { it.asleep > 0 }?.let { interpolate(it.asleep.toDouble() / (it.asleep + it.awake), c.EFFICIENCY_POINTS) }
    val parts = listOfNotNull(duration to c.W_DURATION, deep?.let { it to c.W_DEEP }, rem?.let { it to c.W_REM }, eff?.let { it to c.W_EFFICIENCY })
    var score = parts.sumOf { it.first * it.second } / parts.sumOf { it.second }
    if (st != null && st.deep < c.DEEP_CAP_BELOW_MIN) score = minOf(score, c.DEEP_CAP_SCORE)
    return SleepBreakdown(score, duration, deep, rem, eff)
}

private fun sleepDetail(n: SleepNightInput, needH: Double): String {
    val st = n.stages?.takeIf { it.deep + it.light + it.rem > 0 }
    return buildString {
        append("${fmt1(n.hours)} h su ${fmt1(needH)}")
        if (n.deviceScore != null) append(", punteggio Garmin ${n.deviceScore.roundToInt()}")
        else if (st == null) append(", fasi n.d.")
        else {
            append(", profondo ${st.deep}'")
            append(if (st.rem > 0) ", REM ${st.rem}'" else ", REM n.d.")
            if (st.asleep > 0) append(", efficienza ${(st.asleep * 100.0 / (st.asleep + st.awake)).roundToInt()}%")
        }
    }
}

// ── Carico e forza ────────────────────────────────────────────────────────

/** Carico: rapporto fatica/forma (ATL/CTL) → LOAD_RATIO_POINTS. Null se la forma è troppo bassa. */
fun loadScore(atl: Double, ctl: Double): Double? {
    if (ctl < CoachConfig.Readiness.MIN_CTL) return null
    return interpolate(atl / ctl, CoachConfig.Readiness.LOAD_RATIO_POINTS)
}

/** Giorni consecutivi di palestra fino a ieri compreso. */
fun strengthStreak(loads: List<Double>): Int = loads.takeWhile { it > 0 }.size

/**
 * Forza: 100 − penalità giorni consecutivi (1 → 15, 2 → 30, 3+ → 50)
 *            − penalità carico = 30 × (ieri + ½ l'altro ieri) / seduta di riferimento (60' a RPE 7), max 40.
 * Esempi: niente palestra = 100; un'ora a RPE 7 ieri = 55; tre giorni di fila di sedute standard = 10.
 */
fun strengthScore(loads: List<Double>): Double {
    val c = CoachConfig.Readiness
    val streakPenalty = interpolate(strengthStreak(loads).toDouble(), c.STRENGTH_STREAK_PENALTY)
    val recent = (loads.getOrNull(0) ?: 0.0) + c.STRENGTH_DAY_BEFORE_FACTOR * (loads.getOrNull(1) ?: 0.0)
    val loadPenalty = (c.STRENGTH_LOAD_PENALTY * recent / c.STRENGTH_REFERENCE_LOAD).coerceAtMost(c.STRENGTH_LOAD_PENALTY_MAX)
    return (100 - streakPenalty - loadPenalty).coerceIn(0.0, 100.0)
}

// ── Punteggio ─────────────────────────────────────────────────────────────

/**
 * Tetto dei fattori limitanti: tra sonno di stanotte, HRV e FC a riposo, quelli sotto LIMITER_RED_BELOW sono "rossi";
 * tetto = peggiore + 20 − 15 per ogni rosso oltre il primo (minimo 1). Null se nessuno è rosso.
 * Restituisce il tetto e i nomi dei fattori rossi (per la nota).
 */
fun limitingCap(components: List<ReadinessComponent>): Pair<Int, List<String>>? {
    val r = CoachConfig.Readiness
    val red = components.filter { it.name in r.LIMITING_COMPONENTS && it.score < r.LIMITER_RED_BELOW }
    if (red.isEmpty()) return null
    val cap = red.minOf { it.score } + r.LIMITER_OFFSET - r.LIMITER_EXTRA_RED * (red.size - 1)
    return cap.roundToInt().coerceAtLeast(1) to red.map { "${it.name.lowercase()} (${it.score})" }
}

/** Calcola il punteggio; null se ci sono meno di 2 componenti con dati. */
fun computeReadiness(input: ReadinessInput): Readiness? {
    val r = CoachConfig.Readiness
    val c = mutableListOf<ReadinessComponent>()
    val notes = mutableListOf<String>()

    input.sleepLastNight?.let { n ->
        c += ReadinessComponent("Sonno stanotte", nightSleepScore(n, input.sleepNeedH).score.roundToInt(), r.W_SLEEP_NIGHT, sleepDetail(n, input.sleepNeedH))
    }
    if (input.sleepLast3.size >= 2) {
        val avg = input.sleepLast3.map { nightSleepScore(it, input.sleepNeedH).score }.average()
        c += ReadinessComponent("Sonno 3 notti", avg.roundToInt(), r.W_SLEEP_3, "media ${fmt1(input.sleepLast3.map { it.hours }.average())} h")
    }

    val hrv = hrvStatus(input.hrvSeries)
    val rhr = restingHrStatus(input.rhrSeries)
    val physio = mutableListOf<Pair<Double, Double>>() // (punteggio, peso) per il confronto con il carico
    hrv?.let { s ->
        val score = hrvScore(s)
        physio += score to r.W_HRV
        c += ReadinessComponent(
            "HRV", score.roundToInt(), r.W_HRV,
            "7 gg ${exp(s.recent).roundToInt()} ms, base ${exp(s.baseline.mean).roundToInt()} " +
                "(normale ${exp(s.baseline.mean - s.baseline.sd).roundToInt()}-${exp(s.baseline.mean + s.baseline.sd).roundToInt()}), " +
                "${signed1(s.z)} DS" + (s.today?.let { "; oggi ${exp(it).roundToInt()}" } ?: ""),
        )
    }
    rhr?.let { s ->
        val score = restingHrScore(s)
        physio += score to r.W_RHR
        c += ReadinessComponent(
            "FC a riposo", score.roundToInt(), r.W_RHR,
            "7 gg ${s.recent.roundToInt()}, base ${s.baseline.mean.roundToInt()} " +
                "(normale ${(s.baseline.mean - s.baseline.sd).roundToInt()}-${(s.baseline.mean + s.baseline.sd).roundToInt()}), " +
                "${signed1(s.z)} DS" + (s.today?.let { "; oggi ${it.roundToInt()}" } ?: ""),
        )
    }
    trendScore(hrv, rhr)?.let { score ->
        physio += score to r.W_TREND
        val parts = listOfNotNull(
            hrv?.previous?.let { "HRV ${signedPct(exp(hrv.recent) / exp(it) - 1)}" },
            rhr?.previous?.let { "FC ${signed1(rhr.recent - it)} bpm" },
        )
        c += ReadinessComponent("Trend", score.roundToInt(), r.W_TREND, parts.joinToString(", ") + " (7 gg vs 28 precedenti)")
    }

    if (input.atl != null && input.ctl != null) {
        loadScore(input.atl, input.ctl)?.let { raw ->
            var score = raw
            val physioScore = physio.takeIf { it.isNotEmpty() }?.let { p -> p.sumOf { it.first * it.second } / p.sumOf { it.second } }
            if (physioScore != null && raw >= r.LOAD_FRESH && physioScore < r.PHYSIO_POOR) {
                score = minOf(raw, physioScore + r.LOAD_PHYSIO_MAX_GAP)
                notes += "Carico basso ma recupero incompleto: possibile fatica non misurata (stress, malattia, palestra non registrata)"
            } else if (physioScore != null && raw <= r.LOAD_HEAVY && physioScore >= r.PHYSIO_GOOD) {
                notes += "Carico alto ma HRV e FC a riposo buone: stai assorbendo bene il lavoro"
            }
            val tsb = input.ctl - input.atl
            c += ReadinessComponent(
                "Carico", score.roundToInt(), r.W_LOAD,
                "fatica ${input.atl.roundToInt()} / forma ${input.ctl.roundToInt()}, TSB ${if (tsb >= 0) "+" else ""}${tsb.roundToInt()}" +
                    (if (score < raw) " (ridotto da ${raw.roundToInt()})" else ""),
            )
        }
    }

    // La palestra conta solo se c'è almeno un altro dato: da sola non dice nulla sul recupero
    if (c.isNotEmpty()) {
        val streak = strengthStreak(input.strengthLoads)
        val detail = buildList {
            add(
                when {
                    streak >= 2 -> "$streak giorni di fila"
                    streak == 1 -> "ieri"
                    (input.strengthLoads.getOrNull(1) ?: 0.0) > 0 -> "l'altro ieri"
                    else -> "nessuna negli ultimi 2 giorni"
                }
            )
            input.strengthLoads.getOrNull(0)?.takeIf { it > 0 }?.let { add("carico ieri ${it.roundToInt()}") }
            input.muscleAtl?.takeIf { it >= 1 }?.let { add("fatica muscolare ${it.roundToInt()}") }
        }.joinToString(", ")
        c += ReadinessComponent("Forza", strengthScore(input.strengthLoads).roundToInt(), r.W_STRENGTH, detail)
    }

    if (c.size < r.MIN_COMPONENTS) return null
    var score = (c.sumOf { it.score * it.weight } / c.sumOf { it.weight }).roundToInt()
    limitingCap(c)?.let { (cap, names) ->
        if (score > cap) {
            notes += "Limitata a $cap da ${names.joinToString(" e ")}: un fattore basso non si compensa con gli altri"
            score = cap
        }
    }
    val blocked = isRecoveryBlocked(hrv, rhr)
    if (blocked && score > r.BLOCK_MAX_SCORE) {
        score = r.BLOCK_MAX_SCORE
        notes.add(0, "HRV sotto e FC a riposo sopra la tua norma: prontezza limitata a ${r.BLOCK_MAX_SCORE}, qualunque sia il carico")
    }
    return Readiness(score, readinessLevel(score), c, notes, capped = blocked && score == r.BLOCK_MAX_SCORE)
}

private fun signedPct(v: Double) = (if (v >= 0) "+" else "−") + "${(abs(v) * 100).roundToInt()}%"
