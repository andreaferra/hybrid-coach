package it.andreaferra.hybridcoach.hevy

import it.andreaferra.hybridcoach.summary.CoachConfig
import it.andreaferra.hybridcoach.summary.estimated1Rm
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale
import kotlin.math.roundToInt

/*
 * Conversioni dei dati Hevy in quello che mostra l'app. Funzioni pure: testate in HevyMappingTest.
 */

/** Accetta sia "2026-12-08T17:30:00Z" sia le forme con offset o millisecondi. */
fun parseInstant(s: String?): Instant? {
    if (s.isNullOrBlank()) return null
    return runCatching { Instant.parse(s) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(s).toInstant() }.getOrNull()
}

/** Durata dell'allenamento in secondi, se inizio e fine sono validi. */
fun HevyWorkout.durationSec(): Int? {
    val start = parseInstant(startTime) ?: return null
    val end = parseInstant(endTime) ?: return null
    return Duration.between(start, end).seconds.toInt().takeIf { it > 0 }
}

/** Serie "allenanti": senza riscaldamento. Se sono tutte di riscaldamento, si tengono tutte. */
private fun HevyExercise.workingSets() = sets.filter { it.type != "warmup" }.ifEmpty { sets }

/**
 * Riga leggibile per un esercizio, nello stesso stile della palestra registrata nell'app:
 * "Squat (Barbell) 4x6 @ 100 kg", "Panca 4 serie (10/8/8/6) @ 80 kg", "Plank 3x45 s".
 * Il peso è il massimo delle serie allenanti.
 */
fun HevyExercise.summaryLine(): String {
    val working = workingSets()
    if (working.isEmpty()) return title
    val reps = working.mapNotNull { it.reps?.roundToInt() }
    val secs = working.mapNotNull { it.durationSec?.roundToInt() }
    val volume = when {
        reps.size == working.size && reps.distinct().size == 1 -> "${working.size}x${reps.first()}"
        reps.size == working.size -> "${working.size} serie (${reps.joinToString("/")})"
        secs.size == working.size && secs.distinct().size == 1 -> "${working.size}x${secs.first()} s"
        else -> "${working.size} serie"
    }
    val weight = working.mapNotNull { it.weightKg }.filter { it > 0 }.maxOrNull()?.let { " @ ${kg(it)} kg" } ?: ""
    return "$title $volume$weight"
}

/** RPE medio delle serie allenanti che lo hanno; null se nessuna serie ha l'RPE (in Hevy è facoltativo). */
fun HevyWorkout.averageRpe(): Int? =
    exercises.flatMap { it.workingSets() }.mapNotNull { it.rpe }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.coerceIn(1, 10)

/** Numero di serie allenanti (senza riscaldamento) dell'allenamento. */
fun HevyWorkout.workingSetCount(): Int = exercises.sumOf { it.sets.count { s -> s.type != "warmup" } }

/** Volume: somma di kg × ripetizioni delle serie allenanti con peso; null se nessuna serie ha peso e ripetizioni. */
fun HevyWorkout.volumeKg(): Double? =
    exercises.flatMap { e -> e.sets.filter { it.type != "warmup" } }
        .mapNotNull { s -> if ((s.weightKg ?: 0.0) > 0 && (s.reps ?: 0.0) > 0) s.weightKg!! * s.reps!! else null }
        .takeIf { it.isNotEmpty() }?.sum()

/**
 * Miglior 1RM stimato (Epley) di ogni esercizio dell'allenamento, dalle serie allenanti con peso e
 * al massimo 12 ripetizioni: coppie (nome esercizio, kg).
 */
fun HevyWorkout.best1Rms(): List<Pair<String, Double>> = exercises.mapNotNull { e ->
    e.sets.filter { it.type != "warmup" }
        .mapNotNull { s ->
            val kg = s.weightKg ?: return@mapNotNull null
            val reps = s.reps?.roundToInt() ?: return@mapNotNull null
            if (kg > 0 && reps in 1..CoachConfig.Fitness.MAX_REPS_FOR_1RM) estimated1Rm(kg, reps) else null
        }
        .maxOrNull()?.let { e.title.trim() to it }
}

/** "100" invece di "100.0", "82,5" con la virgola come in italiano. */
private fun kg(v: Double): String =
    if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(Locale.ITALIAN, v)
