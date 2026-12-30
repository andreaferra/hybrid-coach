@file:UseSerializers(LocalDateSerializer::class)

package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.util.LocalDateSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Calcoli stile WHOOP, con i dati dell'app (le formule di WHOOP non sono pubbliche, si riproduce il comportamento):
 *   - Strain 0-21: sforzo del giorno (sport aerobici + palestra) su scala logaritmica, fasce leggero/moderato/alto/massimale
 *   - Recovery %: HRV di stanotte e FC a riposo rispetto alla tua media di 30 giorni + prestazione del sonno;
 *     verde 67-99, giallo 34-66, rosso 1-33
 *   - Strain target: quanto sforzo fare oggi in base alla recovery e alla forma
 *   - Bisogno di sonno: base + strain del giorno + debito delle ultime notti − sonnellini del giorno;
 *     prestazione del sonno = dormito nella notte (sonnellini esclusi) / bisogno
 * Funzioni pure: testate in WhoopTest. Costanti in CoachConfig.Whoop.
 */

enum class StrainBand(val label: String) { LIGHT("Leggero"), MODERATE("Moderato"), HIGH("Alto"), ALL_OUT("Massimale") }
enum class RecoveryColor(val label: String) { GREEN("Verde"), YELLOW("Giallo"), RED("Rosso") }

/** Strain 0-21 da un carico giornaliero sulla scala unica (tipo TSS). */
fun strainFromLoad(load: Double): Double = with(CoachConfig.Whoop) {
    if (load <= 0) 0.0 else (STRAIN_A * ln(1 + load / STRAIN_B)).coerceAtMost(STRAIN_MAX)
}

/** Inversa: il carico che dà uno strain (per tradurre il target in tempo di allenamento). */
fun loadForStrain(strain: Double): Double = with(CoachConfig.Whoop) {
    STRAIN_B * (exp(strain.coerceIn(0.0, STRAIN_MAX - 0.01) / STRAIN_A) - 1)
}

fun strainBand(strain: Double): StrainBand = with(CoachConfig.Whoop) {
    when {
        strain >= STRAIN_ALL_OUT -> StrainBand.ALL_OUT
        strain >= STRAIN_HIGH -> StrainBand.HIGH
        strain >= STRAIN_MODERATE -> StrainBand.MODERATE
        else -> StrainBand.LIGHT
    }
}

fun recoveryColor(pct: Int): RecoveryColor = with(CoachConfig.Whoop) {
    when {
        pct >= RECOVERY_GREEN -> RecoveryColor.GREEN
        pct >= RECOVERY_YELLOW -> RecoveryColor.YELLOW
        else -> RecoveryColor.RED
    }
}

// ── Bisogno e prestazione del sonno ──

@Serializable
data class SleepNeed(val baseMin: Int, val strainMin: Int, val debtMin: Int, val napMin: Int = 0) {
    /** Bisogno della notte: i sonnellini del giorno si tolgono per intero (mai sotto zero). */
    val totalMin get() = (baseMin + strainMin + debtMin - napMin).coerceAtLeast(0)
}

/**
 * Bisogno di sonno per la notte dopo un giorno con [strain]. [previousNightsH]: ore dormite nelle notti precedenti,
 * dalla più recente (null = dato mancante, non conta nel debito). [napH]: sonnellini di quel giorno, tolti dal bisogno.
 */
fun sleepNeed(baseNeedH: Double, strain: Double?, previousNightsH: List<Double?>, napH: Double? = null): SleepNeed = with(CoachConfig.Whoop) {
    val baseMin = baseNeedH * 60
    val strainMin = ((strain ?: 0.0) - SLEEP_STRAIN_FREE).coerceAtLeast(0.0) * SLEEP_MIN_PER_STRAIN
    val shortfall = previousNightsH.take(SLEEP_DEBT_NIGHTS).filterNotNull().sumOf { (baseMin - it * 60).coerceAtLeast(0.0) }
    val debtMin = (shortfall * SLEEP_DEBT_SHARE).coerceAtMost(SLEEP_DEBT_MAX_MIN)
    SleepNeed(baseMin.roundToInt(), strainMin.roundToInt(), debtMin.roundToInt(), ((napH ?: 0.0) * 60).roundToInt())
}

/** Prestazione del sonno 0-1: dormito / bisogno (come WHOOP, al massimo 100%). */
fun sleepPerformance(sleptH: Double, need: SleepNeed): Double =
    if (need.totalMin <= 0) 1.0 else (sleptH * 60 / need.totalMin).coerceIn(0.0, 1.0)

// ── Recovery ──

@Serializable
data class WhoopRecovery(
    val pct: Int,
    val color: RecoveryColor,
    /** Scostamenti di stanotte dalla media di 30 giorni, in deviazioni standard (null = dato mancante). */
    val hrvZ: Double?,
    val rhrZ: Double?,
    val sleepPerformance: Double?,
)

/** z del valore di oggi (ultimo della serie) contro i giorni precedenti della serie. */
fun todayZ(series: List<Double?>, minSd: Double, minValues: Int): Double? {
    val today = series.lastOrNull() ?: return null
    val prev = series.dropLast(1).filterNotNull()
    if (prev.size < minValues) return null
    val mean = prev.average()
    val sd = sqrt(prev.sumOf { (it - mean) * (it - mean) } / (prev.size - 1)).coerceAtLeast(minSd)
    return (today - mean) / sd
}

/**
 * Recovery % del giorno. [hrvMs]/[restingHr]: serie dei 30 giorni precedenti più oggi (ultimo = oggi);
 * l'HRV si confronta in scala logaritmica. Senza HRV di oggi non c'è recovery (come WHOOP).
 */
fun whoopRecovery(hrvMs: List<Double?>, restingHr: List<Double?>, sleepPerformance: Double?): WhoopRecovery? = with(CoachConfig.Whoop) {
    val hrvZ = todayZ(hrvMs.map { v -> v?.takeIf { it > 0 }?.let { ln(it) } }, RECOVERY_MIN_SD_LN_HRV, RECOVERY_MIN_BASELINE) ?: return null
    val rhrZ = todayZ(restingHr.map { v -> v?.takeIf { it > 0 } }, RECOVERY_MIN_SD_RHR, RECOVERY_MIN_BASELINE)
    val x = RECOVERY_OFFSET + RECOVERY_K_HRV * hrvZ - RECOVERY_K_RHR * (rhrZ ?: 0.0) +
        RECOVERY_K_SLEEP * ((sleepPerformance ?: RECOVERY_SLEEP_REF) - RECOVERY_SLEEP_REF)
    val pct = (100 * normalCdf(x)).roundToInt().coerceIn(1, 99)
    WhoopRecovery(pct, recoveryColor(pct), hrvZ, rhrZ, sleepPerformance)
}

/** Funzione di ripartizione della normale standard (approssimazione di Abramowitz-Stegun, errore < 1e-7). */
fun normalCdf(x: Double): Double {
    val t = 1 / (1 + 0.2316419 * abs(x))
    val d = 0.3989422804014327 * exp(-x * x / 2)
    val p = d * t * (0.319381530 + t * (-0.356563782 + t * (1.781477937 + t * (-1.821255978 + t * 1.330274429))))
    return if (x >= 0) 1 - p else p
}

// ── Strain target ──

/** Range di strain consigliato oggi da recovery e forma ([ctl] = forma totale, sport aerobici + palestra). */
fun strainTarget(recoveryPct: Int, ctl: Double): ClosedFloatingPointRange<Double> = with(CoachConfig.Whoop) {
    val range = when (recoveryColor(recoveryPct)) {
        RecoveryColor.GREEN -> TARGET_GREEN
        RecoveryColor.YELLOW -> TARGET_YELLOW
        RecoveryColor.RED -> TARGET_RED
    }
    val base = ctl.coerceAtLeast(TARGET_MIN_CTL)
    strainFromLoad(base * range.start)..strainFromLoad(base * range.endInclusive)
}

// ── Riepilogo per la UI ──

@Serializable
data class WhoopPoint(val date: LocalDate, val strain: Double, val recoveryPct: Int?, val sleepPerformance: Double?)

@Serializable
data class WhoopToday(
    val strain: Double,
    val recovery: WhoopRecovery?,
    /** Range di strain consigliato oggi (null senza recovery). */
    val targetMin: Double?,
    val targetMax: Double?,
    /** Bisogno di sonno di stanotte e prestazione del sonno della notte passata. */
    val sleepNeedTonight: SleepNeed,
    val lastNightSleptH: Double?,
    val lastNightNeed: SleepNeed?,
    /** Ora consigliata per andare a letto (minuti dalla mezzanotte), se è nota l'ora del risveglio. */
    val bedtimeMin: Int? = null,
    val wakeMin: Int? = null,
) {
    /** Quanto carico manca per entrare nel target, in minuti di fondo (50 punti all'ora). */
    val minutesToTarget: Int? get() = targetMin?.let { t ->
        val missing = loadForStrain(t) - loadForStrain(strain)
        if (missing <= 0) 0 else (missing / CoachConfig.ZoneTargets.LOAD_PER_HOUR_LOW * 60).roundToInt()
    }
}

@Serializable
data class WhoopSummary(val today: WhoopToday, val history: List<WhoopPoint>)

/** Ora per andare a letto per dormire [need] svegliandosi a [wakeMin] (minuti dalla mezzanotte). */
fun bedtime(wakeMin: Int, need: SleepNeed): Int =
    Math.floorMod(wakeMin - need.totalMin - CoachConfig.Whoop.FALL_ASLEEP_MIN, 24 * 60)

/**
 * Calcola oggi e lo storico. [loadByDay]: carico totale del giorno; [sleepHByDay]: sonno attribuito al giorno
 * del risveglio; [hrvByDay]/[rhrByDay]: valori della notte. [days]: giorni di storico, dal più vecchio a oggi.
 */
fun whoopSummary(
    today: LocalDate,
    days: Int,
    baseNeedH: Double,
    ctl: Double,
    loadByDay: (LocalDate) -> Double,
    sleepHByDay: (LocalDate) -> Double?,
    napHByDay: (LocalDate) -> Double? = { null },
    hrvByDay: (LocalDate) -> Double?,
    rhrByDay: (LocalDate) -> Double?,
    wakeMin: Int?,
): WhoopSummary {
    val c = CoachConfig.Whoop
    fun strain(d: LocalDate) = strainFromLoad(loadByDay(d))
    /** Bisogno della notte che finisce la mattina di [d]: strain del giorno prima e notti prima di quella. */
    /** Sonno di un giorno per il debito: notte + sonnellini (un riposino recupera anche il debito, non solo il bisogno). */
    fun restH(d: LocalDate) = sleepHByDay(d)?.let { it + (napHByDay(d) ?: 0.0) }
    fun needForNightEnding(d: LocalDate) = sleepNeed(
        baseNeedH, strain(d.minusDays(1)), (1..c.SLEEP_DEBT_NIGHTS).map { restH(d.minusDays(it.toLong())) },
        napHByDay(d.minusDays(1)),
    )
    fun recovery(d: LocalDate): WhoopRecovery? {
        val perf = sleepHByDay(d)?.let { sleepPerformance(it, needForNightEnding(d)) }
        val window = (c.RECOVERY_BASELINE_DAYS.toLong() downTo 0L).map { d.minusDays(it) }
        return whoopRecovery(window.map(hrvByDay), window.map(rhrByDay), perf)
    }
    val history = (days - 1 downTo 0).map { i ->
        val d = today.minusDays(i.toLong())
        val r = recovery(d)
        WhoopPoint(d, strain(d), r?.pct, r?.sleepPerformance)
    }
    val rec = recovery(today)
    val target = rec?.let { strainTarget(it.pct, ctl) }
    val tonight = sleepNeed(
        baseNeedH, strain(today), listOf(sleepHByDay(today)) + (1 until c.SLEEP_DEBT_NIGHTS).map { restH(today.minusDays(it.toLong())) },
        napHByDay(today),
    )
    return WhoopSummary(
        today = WhoopToday(
            strain = strain(today),
            recovery = rec,
            targetMin = target?.start,
            targetMax = target?.endInclusive,
            sleepNeedTonight = tonight,
            lastNightSleptH = sleepHByDay(today),
            lastNightNeed = needForNightEnding(today),
            bedtimeMin = wakeMin?.let { bedtime(it, tonight) },
            wakeMin = wakeMin,
        ),
        history = history,
    )
}
