package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.data.GymEntry
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Livello di forma per disciplina, 0-100: quanto sei allenato (non quanto sei riposato: quello è la prontezza).
 * Funzioni pure: testate in FitnessTest. Costanti in CoachConfig.Fitness.
 *
 * Aerobico = forma aerobica (CTL dei soli sport aerobici) 60% + potenza/peso (FTP / kg) 40%.
 * Palestra = costanza (CTL della sola forza) 60% + progressi del 1RM stimato (4 settimane contro le 4 prima) 40%.
 * Se un componente manca (FTP o peso assenti, nessun esercizio ripetuto nelle due finestre) il suo peso
 * passa all'altro. Andamento = punteggio di oggi − punteggio con la CTL di 28 giorni fa (gli altri componenti
 * restano quelli di oggi: misura quanto è cambiata la costanza).
 */

@Serializable
data class FitnessScore(
    val score: Int,
    val components: List<ReadinessComponent>,
    /** Variazione rispetto a 28 giorni fa (solo per effetto della CTL); null se non calcolabile. */
    val trend: Int? = null,
)

private fun fmt1(v: Double) = "%.1f".format(Locale.ITALIAN, v)
private fun pct(v: Double) = (if (v >= 0) "+" else "−") + "${(abs(v) * 100).roundToInt()}%"

/** Media pesata dei componenti presenti (punteggio, peso). */
private fun weighted(parts: List<Pair<Double, Double>>): Double = parts.sumOf { it.first * it.second } / parts.sumOf { it.second }

// ── Aerobico ──────────────────────────────────────────────────────────────

fun aerobicCtlScore(ctl: Double): Double = interpolate(ctl, CoachConfig.Fitness.AEROBIC_CTL_POINTS)

fun wattPerKgScore(ftpW: Int, weightKg: Double): Double = interpolate(ftpW / weightKg, CoachConfig.Fitness.WATT_PER_KG_POINTS)

/**
 * Livello aerobico da [enduranceCtl] (oggi) e, se ci sono, FTP e peso. [ctlBefore]: CTL aerobica di 28 giorni fa,
 * per l'andamento.
 */
fun aerobicFitness(enduranceCtl: Double, ftpW: Int?, weightKg: Double?, ctlBefore: Double? = null): FitnessScore {
    val f = CoachConfig.Fitness
    val ctlScore = aerobicCtlScore(enduranceCtl)
    val wkg = if (ftpW != null && ftpW > 0 && weightKg != null && weightKg > 0) wattPerKgScore(ftpW, weightKg) else null
    val components = buildList {
        add(ReadinessComponent("Forma aerobica", ctlScore.roundToInt(), f.W_AEROBIC_CTL, "CTL aerobica ${enduranceCtl.roundToInt()} (42 gg)"))
        if (wkg != null) add(ReadinessComponent("Potenza/peso", wkg.roundToInt(), f.W_WATT_PER_KG, "${fmt1(ftpW!! / weightKg!!)} W/kg (FTP $ftpW W, ${fmt1(weightKg)} kg)"))
    }
    fun total(ctlS: Double) = weighted(listOfNotNull(ctlS to f.W_AEROBIC_CTL, wkg?.let { it to f.W_WATT_PER_KG }))
    val score = total(ctlScore)
    return FitnessScore(
        score.roundToInt(), components,
        trend = ctlBefore?.let { (score - total(aerobicCtlScore(it))).roundToInt() },
    )
}

// ── Palestra ──────────────────────────────────────────────────────────────

/** Un massimale stimato (Epley) di un esercizio in un giorno. */
data class LiftSample(val exercise: String, val date: LocalDate, val e1rmKg: Double)

/** Il nome dell'esercizio senza maiuscole e spazi in più: "Squat " e "squat" sono lo stesso. */
private fun key(name: String) = name.trim().lowercase()

/** 1RM stimati dalla palestra dell'app: righe con peso e al massimo 12 ripetizioni. */
fun liftSamplesFromGym(entries: List<GymEntry>): List<LiftSample> =
    entries.filter { (it.weightKg ?: 0.0) > 0 && it.reps in 1..CoachConfig.Fitness.MAX_REPS_FOR_1RM }
        .map { LiftSample(it.exercise.trim(), LocalDate.ofEpochDay(it.epochDay), estimated1Rm(it.weightKg!!, it.reps)) }

/** Variazione del 1RM stimato: media sugli esercizi presenti in entrambe le finestre, con il migliore. */
data class StrengthProgress(val change: Double, val exercises: Int, val bestExercise: String, val bestChange: Double)

/**
 * Per ogni esercizio: miglior 1RM negli ultimi 28 giorni (oggi compreso) contro il migliore nei 28 precedenti.
 * Null se nessun esercizio è stato fatto in entrambe le finestre.
 */
fun strengthProgress(samples: List<LiftSample>, today: LocalDate): StrengthProgress? {
    val w = CoachConfig.Fitness.PROGRESS_WINDOW_DAYS
    val recentFrom = today.minusDays(w - 1)
    val previousFrom = recentFrom.minusDays(w)
    val changes = samples.groupBy { key(it.exercise) }.mapNotNull { (_, list) ->
        val recent = list.filter { !it.date.isBefore(recentFrom) && !it.date.isAfter(today) }.maxOfOrNull { it.e1rmKg }
        val previous = list.filter { !it.date.isBefore(previousFrom) && it.date.isBefore(recentFrom) }.maxOfOrNull { it.e1rmKg }
        if (recent == null || previous == null || previous <= 0) null else list.first().exercise to (recent / previous - 1)
    }
    if (changes.isEmpty()) return null
    val best = changes.maxBy { it.second }
    return StrengthProgress(changes.map { it.second }.average(), changes.size, best.first, best.second)
}

fun strengthCtlScore(ctl: Double): Double = interpolate(ctl, CoachConfig.Fitness.STRENGTH_CTL_POINTS)

fun progressScore(change: Double): Double = interpolate(change, CoachConfig.Fitness.PROGRESS_POINTS)

/** Livello palestra da [strengthCtl] (oggi) e dai progressi del 1RM. [ctlBefore]: CTL di forza di 28 giorni fa. */
fun strengthFitness(strengthCtl: Double, progress: StrengthProgress?, ctlBefore: Double? = null): FitnessScore {
    val f = CoachConfig.Fitness
    val ctlScore = strengthCtlScore(strengthCtl)
    val prog = progress?.let { progressScore(it.change) }
    val components = buildList {
        add(ReadinessComponent("Costanza", ctlScore.roundToInt(), f.W_STRENGTH_CTL, "CTL forza ${fmt1(strengthCtl)} (42 gg)"))
        if (progress != null) add(
            ReadinessComponent(
                "Progressi", prog!!.roundToInt(), f.W_PROGRESS,
                "1RM stimato ${pct(progress.change)} su ${progress.exercises} esercizi" +
                    (if (progress.exercises > 1) " (meglio: ${progress.bestExercise} ${pct(progress.bestChange)})" else ""),
            )
        )
    }
    fun total(ctlS: Double) = weighted(listOfNotNull(ctlS to f.W_STRENGTH_CTL, prog?.let { it to f.W_PROGRESS }))
    val score = total(ctlScore)
    return FitnessScore(
        score.roundToInt(), components,
        trend = ctlBefore?.let { (score - total(strengthCtlScore(it))).roundToInt() },
    )
}
