package it.andreaferra.hybridcoach.summary

import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * Riconoscimento dei doppioni. Funzioni pure (niente Android) così si testano con JUnit.
 *
 * Perché servono: la stessa seduta può arrivare più volte, per esempio
 * - MyWhoosh carica l'uscita su Intervals e mywhoosh2garmin la ricarica su Garmin, che la manda di nuovo a Intervals;
 * - Garmin scrive la seduta di pesi sia su Intervals sia su Health Connect;
 * - l'orologio registra un "indoor" senza potenza mentre MyWhoosh registra la stessa uscita con la potenza.
 *
 * Costanti in CoachConfig.Dedup.
 */

/** Relazione nel tempo tra due sedute dello stesso tipo. */
enum class SessionRelation {
    /** Stessa seduta vista da due fonti: se ne tiene una. */
    SAME,
    /** Una finisce (quasi) quando inizia l'altra: possibile riscaldamento seguito dalla seduta. */
    CONSECUTIVE,
    SEPARATE,
}

private val START_TOLERANCE: Duration = Duration.ofMinutes(CoachConfig.Dedup.START_TOLERANCE_MIN)

/**
 * Relazione tra due sedute.
 *
 * Con entrambe le durate note si guarda la sovrapposizione degli intervalli [inizio, fine]:
 *   sovrapposizione = min(fine1, fine2) − max(inizio1, inizio2)   (negativa = pausa tra le due)
 *   - SAME se sovrapposizione > 5 min (OVERLAP_TOLERANCE_MIN) oppure ≥ 50% della seduta più corta;
 *   - CONSECUTIVE se non sono la stessa e la pausa è al massimo 10 min (CONSECUTIVE_GAP_MIN),
 *     comprese le piccole sovrapposizioni entro la tolleranza;
 *   - altrimenti SEPARATE.
 * Esempio reale: indoor 06:13 per 21' (fine 06:34) e MyWhoosh 06:30 → 4' di sovrapposizione, entro
 * la tolleranza: non è un doppione ma un possibile riscaldamento.
 *
 * Se manca una durata non si può calcolare la sovrapposizione: si usa la regola sull'orario
 * di inizio (entro 10 minuti = stessa seduta).
 */
fun sessionRelation(start1: LocalDateTime, durationSec1: Int?, start2: LocalDateTime, durationSec2: Int?): SessionRelation {
    if (durationSec1 == null || durationSec2 == null || durationSec1 <= 0 || durationSec2 <= 0) {
        return if (Duration.between(start1, start2).abs() <= START_TOLERANCE) SessionRelation.SAME else SessionRelation.SEPARATE
    }
    val end1 = start1.plusSeconds(durationSec1.toLong())
    val end2 = start2.plusSeconds(durationSec2.toLong())
    val overlapSec = Duration.between(maxOf(start1, start2), minOf(end1, end2)).seconds
    val shorter = min(durationSec1, durationSec2)
    val tolerance = CoachConfig.Dedup.OVERLAP_TOLERANCE_MIN * 60
    return when {
        overlapSec > tolerance || overlapSec >= shorter * CoachConfig.Dedup.OVERLAP_MIN_FRACTION -> SessionRelation.SAME
        overlapSec >= -CoachConfig.Dedup.CONSECUTIVE_GAP_MIN * 60 -> SessionRelation.CONSECUTIVE
        else -> SessionRelation.SEPARATE
    }
}

/** Vecchia regola (inizio entro 10 minuti e durata quasi uguale): resta per [removeMatching]. */
fun isSameSession(start1: LocalDateTime, durationSec1: Int?, start2: LocalDateTime, durationSec2: Int?): Boolean {
    if (Duration.between(start1, start2).abs() > START_TOLERANCE) return false
    if (durationSec1 == null || durationSec2 == null) return true
    val diff = abs(durationSec1 - durationSec2)
    return diff <= CoachConfig.Dedup.DURATION_TOLERANCE_SEC ||
        diff <= max(durationSec1, durationSec2) * CoachConfig.Dedup.DURATION_TOLERANCE_FRACTION
}

/**
 * Tiene una sola copia per ogni seduta (relazione [SessionRelation.SAME]). Tra i doppioni sceglie quella
 * con [score] più alto (a parità, la prima incontrata in ordine di inizio) e la unisce all'altra con
 * [combine] (es. per recuperare un dato che ha solo la copia scartata). Gli elementi senza orario restano tutti.
 */
fun <T> dedupeSessions(
    items: List<T>,
    start: (T) -> LocalDateTime?,
    durationSec: (T) -> Int?,
    score: (T) -> Int = { 0 },
    combine: (winner: T, other: T) -> T = { winner, _ -> winner },
): List<T> {
    val (timed, untimed) = items.partition { start(it) != null }
    val kept = mutableListOf<T>()
    for (item in timed.sortedBy { start(it) }) {
        val idx = kept.indexOfFirst {
            sessionRelation(start(it)!!, durationSec(it), start(item)!!, durationSec(item)) == SessionRelation.SAME
        }
        when {
            idx < 0 -> kept += item
            score(item) > score(kept[idx]) -> kept[idx] = combine(item, kept[idx])
            else -> kept[idx] = combine(kept[idx], item)
        }
    }
    return kept + untimed
}

/**
 * Coppie di sedute consecutive (la prima finisce al massimo 10 minuti prima che inizi la seconda):
 * la prima è un possibile riscaldamento. Gli elementi vanno già senza doppioni.
 */
fun <T> consecutivePairs(items: List<T>, start: (T) -> LocalDateTime?, durationSec: (T) -> Int?): List<Pair<T, T>> =
    items.filter { start(it) != null }.sortedBy { start(it) }.zipWithNext().filter { (a, b) ->
        sessionRelation(start(a)!!, durationSec(a), start(b)!!, durationSec(b)) == SessionRelation.CONSECUTIVE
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
