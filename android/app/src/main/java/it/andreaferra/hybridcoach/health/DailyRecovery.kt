@file:UseSerializers(LocalDateSerializer::class)

package it.andreaferra.hybridcoach.health

import it.andreaferra.hybridcoach.util.LocalDateSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

@Serializable
data class DailyRecovery(
    val date: LocalDate,
    val hrvMs: Double?,
    val restingHr: Long?,
    val sleepHours: Double?,
    /** Minuti per fase del sonno della notte (profondo, leggero, REM, sveglio). */
    val sleepStages: StageMinutes? = null,
    /** Punteggio del sonno calcolato dall'orologio (Garmin via Intervals, 0-100). */
    val deviceSleepScore: Double? = null,
    /** Prontezza dell'orologio dal benessere Intervals (Garmin Training Readiness, se Intervals la riceve). */
    val deviceReadiness: Int? = null,
    /** VO2max dell'orologio (Garmin via Intervals). */
    val vo2max: Double? = null,
)
