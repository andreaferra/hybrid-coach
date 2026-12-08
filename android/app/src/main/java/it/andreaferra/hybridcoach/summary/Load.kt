package it.andreaferra.hybridcoach.summary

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
