package it.andreaferra.hybridcoach.intervals

import it.andreaferra.hybridcoach.summary.CoachConfig
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Curve di potenza di Intervals.icu (GET /athlete/{id}/power-curves?type=Ride&curves=28d&newest=…):
 * per ogni durata in "secs" la miglior potenza in "values" nel periodo. Intervals aggiunge "vo2max_5m",
 * la sua stima del VO2max dalla miglior potenza sui 5 minuti. Funzioni pure: testate in PowerCurvesTest.
 */

@Serializable
data class IntervalsCurveSet(val list: List<IntervalsCurve> = emptyList())

@Serializable
data class IntervalsCurve(
    val secs: List<Int> = emptyList(),
    val values: List<Int> = emptyList(),
    /** Peso usato da Intervals per i W/kg della curva. */
    val weight: Double? = null,
    @SerialName("vo2max_5m") val vo2max5m: Double? = null,
)

/** Miglior potenza media sui 5 minuti (300 s); null se la curva non arriva a 5 minuti. */
fun IntervalsCurve.best5MinWatts(): Int? = secs.indexOf(300).takeIf { it >= 0 }?.let { values.getOrNull(it) }?.takeIf { it > 0 }

/**
 * VO2max stimato (ml/kg/min) dalla curva: quello di Intervals se c'è, altrimenti la formula dell'ACSM per il
 * cicloergometro sulla miglior potenza di 5 minuti, che si tiene vicina alla potenza al VO2max:
 *   VO2max ≈ 10,8 × W/kg + 7
 * [fallbackWeightKg]: ultimo peso dell'app se la curva non ha il suo.
 */
fun IntervalsCurve.estimatedVo2max(fallbackWeightKg: Double?): Double? {
    vo2max5m?.takeIf { it > 0 }?.let { return it }
    val watts = best5MinWatts() ?: return null
    val kg = (weight?.takeIf { it > 0 } ?: fallbackWeightKg)?.takeIf { it > 0 } ?: return null
    return CoachConfig.TrainingStatus.VO2_FROM_POWER_SLOPE * watts / kg + CoachConfig.TrainingStatus.VO2_FROM_POWER_INTERCEPT
}

/** Il VO2max stimato più alto tra più curve dello stesso periodo (bici all'aperto e virtuale). */
fun bestVo2max(curves: List<IntervalsCurve>, fallbackWeightKg: Double?): Double? =
    curves.mapNotNull { it.estimatedVo2max(fallbackWeightKg) }.maxOrNull()
