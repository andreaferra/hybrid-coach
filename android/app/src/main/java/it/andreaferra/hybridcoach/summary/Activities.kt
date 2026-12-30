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

/**
 * Tipo di attività. [endurance] = sport aerobico: il carico si calcola dal cardio (o dalla potenza per la bici)
 * e si somma nel carico aerobico. I nomi sono salvati nel DB per le attività manuali: non rinominarli.
 */
@Serializable
enum class ActivityKind(val label: String, val endurance: Boolean) {
    RIDE("Bici", true),
    RUN("Corsa", true),
    SWIM("Nuoto", true),
    WALK("Camminata", true),
    STRENGTH("Forza", false),
    /** Altri sport aerobici (canoa, sci di fondo, ellittica…): contano col cardio come gli altri. */
    OTHER("Altro", true),
}

/** Fonti in ordine di preferenza a parità di dati: Intervals ha il carico calcolato, il manuale è l'ultima scelta. */
@Serializable
enum class ActivitySource(val label: String, val rank: Int) {
    INTERVALS("Intervals", 4),
    MYWHOOSH("MyWhoosh", 3),
    /** Hevy (palestra): tra i doppioni di forza vince sull'orologio, perché porta gli esercizi. */
    HEVY("Hevy", 3),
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
    /** Come è stato calcolato [load]: lo imposta [withComputedLoad]. */
    val loadBasis: LoadBasis? = null,
    /** FTP, FC max e FC a riposo dell'atleta come le conosce la fonte (Intervals): riserva se mancano nelle impostazioni. */
    val ftpW: Int? = null,
    val athleteMaxHr: Int? = null,
    val athleteRestHr: Int? = null,
    /** Per Intervals: il nome inizia con "MyWhoosh" (copia caricata da MyWhoosh, con il nome del percorso). */
    val preferredName: Boolean = false,
    /** Fatica percepita 1-10 indicata dall'utente (manuali, Hevy, RPE di Intervals). */
    val rpe: Int? = null,
    /** Tempo nelle tre fasce di intensità (aerobica bassa/alta, anaerobica): vedi Zones.kt. */
    val zones: IntensitySplit? = null,
    /**
     * Le stesse tre fasce ma dalla **frequenza cardiaca** (zone FC di Intervals, campioni di Health Connect o FC media):
     * servono per il beneficio principale come Garmin, che lo decide dalla FC (EPOC), non dalla potenza.
     */
    val hrZones: IntensitySplit? = null,
    /** Beneficio principale calcolato da [withZones] (serve la FC massima del profilo): vedi [benefit]. */
    val benefitBand: ZoneBand? = null,
    /** Le tre fasce dalla **potenza** (zone di potenza di Intervals): decidono il beneficio anaerobico. */
    val powerZones: IntensitySplit? = null,
    /** Bici con potenza: IF = potenza (NP o media) / FTP usata per il carico. */
    val intensityFactor: Double? = null,
    /** Serie allenanti (forza: Hevy o palestra dell'app). */
    val sets: Int? = null,
    /** Volume della seduta di forza: somma di kg × ripetizioni delle serie allenanti. */
    val volumeKg: Double? = null,
    /** RPE usato per il carico di forza: quello dell'utente o, se manca, stimato ([rpeEstimated]). */
    val sessionRpe: Double? = null,
    val rpeEstimated: Boolean = false,
    /** Seduta finita a pochi minuti dall'inizio di un'altra dello stesso tipo: probabile riscaldamento. */
    val possibleWarmup: Boolean = false,
)

/**
 * Livello dei dati di intensità: potenza (2) > FC (1) > niente (0). Tra i doppioni conta prima di tutto:
 * l'uscita con la potenza vince sempre su quella con la sola FC, che vince su quella senza dati.
 */
fun dataLevel(a: ActivityItem): Int = when {
    (a.normalizedW ?: 0) > 0 || (a.avgW ?: 0) > 0 -> 2
    (a.avgHr ?: 0) > 0 -> 1
    else -> 0
}

/** Più dati ha un'attività, più è "ricca"; a parità vince la fonte con rank più alto. */
fun richness(a: ActivityItem): Int =
    listOfNotNull(a.durationSec, a.distanceM?.takeIf { it > 0 }, a.load?.takeIf { !a.loadEstimated }, a.normalizedW, a.avgW, a.avgHr).size * 10 +
        a.source.rank * 2 + (if (a.preferredName) 1 else 0)

/** Punteggio per scegliere tra doppioni: prima [dataLevel] (potenza > FC > nulla), poi [richness]. */
fun duplicateScore(a: ActivityItem): Int = dataLevel(a) * 1000 + richness(a)

/** Gli zeri delle fonti (FC 0, potenza 0, distanza 0) sono "dato mancante", non misure. */
fun sanitize(a: ActivityItem): ActivityItem = a.copy(
    durationSec = a.durationSec?.takeIf { it > 0 },
    distanceM = a.distanceM?.takeIf { it > 0 },
    normalizedW = a.normalizedW?.takeIf { it > 0 },
    avgW = a.avgW?.takeIf { it > 0 },
    avgHr = a.avgHr?.takeIf { it > 0 },
    rpe = a.rpe?.takeIf { it in 1..10 },
)

/**
 * Attività da scartare (dopo [sanitize]): durata 0 o assente, oppure nessun dato oltre alla durata
 * (né FC, né potenza, né distanza, né RPE, né carico della fonte). Hevy non si scarta mai: porta gli esercizi.
 * Le manuali hanno sempre almeno la durata scelta dall'utente: si scartano solo se è 0.
 */
fun isEmptyActivity(a: ActivityItem): Boolean {
    if (a.durationSec == null) return true
    if (a.source == ActivitySource.MANUAL || a.source == ActivitySource.HEVY) return false
    val hasData = a.avgHr != null || a.avgW != null || a.normalizedW != null || a.distanceM != null ||
        a.rpe != null || a.sets != null || (a.load != null && !a.loadEstimated)
    return !hasData
}

/** Tra due copie della stessa seduta: si tiene [winner] e si prendono dall'altra i dati che le mancano. */
fun combineDuplicates(winner: ActivityItem, other: ActivityItem): ActivityItem = winner.copy(
    avgHr = winner.avgHr ?: other.avgHr,
    distanceM = winner.distanceM ?: other.distanceM,
    rpe = winner.rpe ?: other.rpe,
    sets = winner.sets ?: other.sets,
    volumeKg = winner.volumeKg ?: other.volumeKg,
    zones = winner.zones ?: other.zones,
    hrZones = winner.hrZones ?: other.hrZones,
    powerZones = winner.powerZones ?: other.powerZones,
)

/** Esito dell'unione: attività tenute, scartate perché vuote, e quante sono segnate come riscaldamento. */
data class MergeResult(val activities: List<ActivityItem>, val discarded: List<ActivityItem>, val warmups: Int)

/**
 * Unisce le attività di tutte le fonti:
 * 1. azzera i valori 0 ([sanitize]) e scarta le attività senza dati ([isEmptyActivity]);
 * 2. per ogni tipo, tiene una sola copia per seduta ([sessionRelation] = SAME), scegliendo con
 *    [duplicateScore] e completandola con i dati dell'altra ([combineDuplicates]);
 * 3. segna come possibile riscaldamento la prima di due sedute consecutive dello stesso tipo.
 * Il tipo (bici/forza/altro) deve coincidere per essere un doppione.
 */
fun mergeActivitiesReport(all: List<ActivityItem>): MergeResult {
    val (empty, valid) = all.map(::sanitize).partition(::isEmptyActivity)
    var warmups = 0
    val merged = ActivityKind.entries.flatMap { kind ->
        val unique = dedupeSessions(valid.filter { it.kind == kind }, { it.start }, { it.durationSec }, ::duplicateScore, ::combineDuplicates)
        val warmupSet = consecutivePairs(unique, { it.start }, { it.durationSec }).map { it.first }.toSet()
        warmups += warmupSet.size
        unique.map { if (it in warmupSet) it.copy(possibleWarmup = true) else it }
    }.sortedWith(compareBy<ActivityItem> { it.date }.thenBy { it.start })
    return MergeResult(merged, empty, warmups)
}

/** Solo le attività di [mergeActivitiesReport]. */
fun mergeActivities(all: List<ActivityItem>): List<ActivityItem> = mergeActivitiesReport(all).activities

/** Stima del carico da durata e fatica percepita (RPE 1-10): un'ora a RPE 10 ≈ 100, come il TSS. */
fun estimatedLoad(durationMin: Int, rpe: Int): Int = (durationMin / 60.0 * (rpe / 10.0) * (rpe / 10.0) * 100).roundToInt()
