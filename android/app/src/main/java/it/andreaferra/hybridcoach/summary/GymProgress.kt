package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.data.GymEntry
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/*
 * Progressi in palestra: massimale stimato (1RM), carico massimo e volume.
 * Funzioni pure: testate in GymProgressTest.
 */

/** Massimale stimato con la formula di Epley: peso × (1 + ripetizioni / 30). Con 1 ripetizione è il peso stesso. */
fun estimated1Rm(weightKg: Double, reps: Int): Double = if (reps <= 1) weightKg else weightKg * (1 + reps / 30.0)

data class ProgressPoint(val date: LocalDate, val maxWeightKg: Double, val best1RmKg: Double, val volumeKg: Double)

/** Nomi degli esercizi, dal più usato di recente. Il confronto ignora maiuscole e spazi. */
fun exerciseNames(entries: List<GymEntry>): List<String> =
    entries.groupBy { it.exercise.trim().lowercase() }
        .values
        .sortedByDescending { group -> group.maxOf { it.epochDay } }
        .map { group -> group.maxBy { it.epochDay }.exercise.trim() }

/** Un punto per giorno in cui l'esercizio è stato fatto con un peso. */
fun exerciseProgress(entries: List<GymEntry>, exercise: String): List<ProgressPoint> {
    val key = exercise.trim().lowercase()
    return entries
        .filter { it.exercise.trim().lowercase() == key && (it.weightKg ?: 0.0) > 0 }
        .groupBy { it.epochDay }
        .toSortedMap()
        .map { (day, list) ->
            ProgressPoint(
                date = LocalDate.ofEpochDay(day),
                maxWeightKg = list.maxOf { it.weightKg!! },
                best1RmKg = list.maxOf { estimated1Rm(it.weightKg!!, it.reps) },
                volumeKg = list.sumOf { it.sets * it.reps * it.weightKg!! },
            )
        }
}

/** Volume (serie × ripetizioni × kg) di tutti gli esercizi per settimana, lunedì-domenica, ultime [weeks] settimane. */
fun weeklyVolume(entries: List<GymEntry>, today: LocalDate, weeks: Int = 8): List<Pair<LocalDate, Double>> {
    val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return (weeks - 1 downTo 0).map { w ->
        val start = thisMonday.minusWeeks(w.toLong())
        val end = start.plusDays(6)
        start to entries
            .filter { LocalDate.ofEpochDay(it.epochDay).let { d -> !d.isBefore(start) && !d.isAfter(end) } }
            .sumOf { it.sets * it.reps * (it.weightKg ?: 0.0) }
    }
}
