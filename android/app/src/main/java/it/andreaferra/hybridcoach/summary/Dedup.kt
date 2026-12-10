package it.andreaferra.hybridcoach.summary

import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.max

/*
 * Riconoscimento dei doppioni. Funzioni pure (niente Android) così si testano con JUnit.
 *
 * Perché servono: la stessa seduta può arrivare più volte, per esempio
 * - MyWhoosh carica l'uscita su Intervals e mywhoosh2garmin la ricarica su Garmin, che la manda di nuovo a Intervals;
 * - Garmin scrive la seduta di pesi sia su Intervals sia su Health Connect.
 */

/** Tolleranza sull'orario di inizio. */
private val START_TOLERANCE: Duration = Duration.ofMinutes(CoachConfig.Dedup.START_TOLERANCE_MIN)

/**
 * Due sedute sono la stessa se iniziano a meno di 10 minuti di distanza e durano quasi uguale
 * (differenza entro il 15% o entro 3 minuti). Se manca una durata basta l'orario.
 */
fun isSameSession(start1: LocalDateTime, durationSec1: Int?, start2: LocalDateTime, durationSec2: Int?): Boolean {
    if (Duration.between(start1, start2).abs() > START_TOLERANCE) return false
    if (durationSec1 == null || durationSec2 == null) return true
    val diff = abs(durationSec1 - durationSec2)
    return diff <= CoachConfig.Dedup.DURATION_TOLERANCE_SEC || diff <= max(durationSec1, durationSec2) * CoachConfig.Dedup.DURATION_TOLERANCE_FRACTION
}

/**
 * Tiene una sola copia per ogni seduta. Tra i doppioni sceglie quella con [score] più alto
 * (a parità, la prima incontrata in ordine di inizio). Gli elementi senza orario restano tutti.
 */
fun <T> dedupeSessions(
    items: List<T>,
    start: (T) -> LocalDateTime?,
    durationSec: (T) -> Int?,
    score: (T) -> Int = { 0 },
): List<T> {
    val (timed, untimed) = items.partition { start(it) != null }
    val kept = mutableListOf<T>()
    for (item in timed.sortedBy { start(it) }) {
        val idx = kept.indexOfFirst { isSameSession(start(it)!!, durationSec(it), start(item)!!, durationSec(item)) }
        when {
            idx < 0 -> kept += item
            score(item) > score(kept[idx]) -> kept[idx] = item
        }
    }
    return kept + untimed
}

/** Toglie da [items] quelli che corrispondono a una seduta già presente in [reference]. */
fun <T, R> removeMatching(
    items: List<T>,
    start: (T) -> LocalDateTime,
    durationSec: (T) -> Int?,
    reference: List<R>,
    refStart: (R) -> LocalDateTime?,
    refDurationSec: (R) -> Int?,
): List<T> = items.filterNot { item ->
    reference.any { ref ->
        val rs = refStart(ref)
        rs != null && isSameSession(start(item), durationSec(item), rs, refDurationSec(ref))
    }
}
