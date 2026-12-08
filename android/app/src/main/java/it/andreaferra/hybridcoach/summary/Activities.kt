@file:UseSerializers(LocalDateSerializer::class, LocalDateTimeSerializer::class)

package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.util.LocalDateSerializer
import it.andreaferra.hybridcoach.util.LocalDateTimeSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.roundToInt

/*
 * Modello unico delle attività, qualunque sia la fonte, e unione senza doppioni.
 * Funzioni pure: testate in ActivitiesTest.
 */

@Serializable
enum class ActivityKind { RIDE, STRENGTH, OTHER }

/** Fonti in ordine di preferenza a parità di dati: Intervals ha il carico calcolato, il manuale è l'ultima scelta. */
@Serializable
enum class ActivitySource(val label: String, val rank: Int) {
    INTERVALS("Intervals", 4),
    MYWHOOSH("MyWhoosh", 3),
    HEALTH_CONNECT("Health Connect", 2),
    MANUAL("Manuale", 1),
}

@Serializable
data class ActivityItem(
    val source: ActivitySource,
    val kind: ActivityKind,
    val date: LocalDate,
    /** Ora di inizio, se nota: senza ora l'attività non si confronta con le altre (non si scarta mai). */
    val start: LocalDateTime?,
    val title: String,
    val durationSec: Int?,
    val distanceM: Double? = null,
    /** Carico (TSS / training load); per le manuali è stimato dall'RPE. */
    val load: Int? = null,
    val normalizedW: Int? = null,
    val avgW: Int? = null,
    val avgHr: Int? = null,
    val loadEstimated: Boolean = false,
    /** Per Intervals: il nome inizia con "MyWhoosh" (copia caricata da MyWhoosh, con il nome del percorso). */
    val preferredName: Boolean = false,
)

/** Più dati ha un'attività, più è "ricca"; a parità vince la fonte con rank più alto. */
fun richness(a: ActivityItem): Int =
    listOfNotNull(a.durationSec, a.distanceM?.takeIf { it > 0 }, a.load?.takeIf { !a.loadEstimated }, a.normalizedW, a.avgW, a.avgHr).size * 10 +
        a.source.rank * 2 + (if (a.preferredName) 1 else 0)

/**
 * Unisce le attività di tutte le fonti tenendo una sola copia per seduta (stessa regola di [isSameSession]),
 * scegliendo quella con più dati. Il tipo (bici/forza/altro) deve coincidere per essere un doppione.
 */
fun mergeActivities(all: List<ActivityItem>): List<ActivityItem> =
    ActivityKind.entries.flatMap { kind ->
        dedupeSessions(all.filter { it.kind == kind }, { it.start }, { it.durationSec }, ::richness)
    }.sortedWith(compareBy<ActivityItem> { it.date }.thenBy { it.start })

/** Stima del carico da durata e fatica percepita (RPE 1-10): un'ora a RPE 10 ≈ 100, come il TSS. */
fun estimatedLoad(durationMin: Int, rpe: Int): Int = (durationMin / 60.0 * (rpe / 10.0) * (rpe / 10.0) * 100).roundToInt()
