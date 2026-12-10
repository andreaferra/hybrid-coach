@file:UseSerializers(LocalDateSerializer::class)

package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.health.DailyRecovery
import it.andreaferra.hybridcoach.health.SleepNight
import it.andreaferra.hybridcoach.util.LocalDateSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

/*
 * Modello del riepilogo mostrato da app, widget ed export (senza Android: si usa nei test).
 * È anche salvato in cache come JSON: ogni campo nuovo deve avere un valore di default.
 */

@Serializable
data class DaySummary(
    val date: LocalDate,
    /** Attività del giorno da tutte le fonti, già senza doppioni. */
    val activities: List<ActivityItem>,
    /** Esercizi di palestra registrati nell'app. */
    val gym: List<String>,
    val recovery: DailyRecovery?,
)

@Serializable
data class ReadinessPoint(val date: LocalDate, val score: Int?)

@Serializable
data class Summary(
    val days: List<DaySummary>,
    val hrvAvg: Int?,
    val restingHrAvg: Int?,
    /** Carico aerobico della settimana (tutti gli sport [ActivityKind.endurance]), scala tipo TSS. */
    val weeklyLoad: Int,
    /** Lo stesso carico diviso per sport (solo quelli presenti). */
    val weeklyLoadByKind: Map<ActivityKind, Int>,
    val weeklyGymSessions: Int,
    /** Sedute aerobiche della settimana (bici, corsa, nuoto, camminata, altro). */
    val weeklyEndurance: Int,
    /** Prontezza di oggi; null se mancano dati. */
    val readiness: Readiness?,
    /** Punteggio giorno per giorno, dal più vecchio a oggi (null dove mancano dati). */
    val readinessHistory: List<ReadinessPoint>,
    val warnings: List<String>,
    /** Carico unico (sport aerobici + palestra): fatica, forma e freschezza per i giorni mostrati (dal più vecchio). */
    val load: List<LoadPoint> = emptyList(),
    val weeklyStrengthLoad: Int = 0,
    val weeklyTotalLoad: Int = 0,
    /** Peso per giorno (kg), ultime 8 settimane, dal più vecchio. */
    val weight: List<WeightPoint> = emptyList(),
    /** Tempo negli sport aerobici diviso in aerobica bassa/alta e anaerobica, ultime 4 settimane (dalla più vecchia). */
    val zoneWeeks: List<ZoneWeek> = emptyList(),
    /** La notte appena passata con le fasi del sonno (per il grafico). */
    val lastNight: SleepNight? = null,
)

@Serializable
data class WeightPoint(val date: LocalDate, val kg: Double)
