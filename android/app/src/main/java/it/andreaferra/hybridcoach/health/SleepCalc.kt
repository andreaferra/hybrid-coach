package it.andreaferra.hybridcoach.health

import it.andreaferra.hybridcoach.summary.CoachConfig
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId

/*
 * Calcolo del tempo effettivamente dormito. Funzioni pure (niente Android): testate in SleepCalcTest.
 *
 * Una sessione di sonno di Health Connect va da quando ti metti a letto a quando ti alzi.
 * Il tempo dormito è la somma delle fasi di sonno (leggero, profondo, REM, "dormendo"),
 * esclusi i momenti da sveglio, fuori dal letto o sveglio a letto.
 */

/** Una fase dentro la sessione: inizio e fine in millisecondi, tipo come in SleepSessionRecord.STAGE_TYPE_*. */
@Serializable
data class SleepStage(val startMs: Long, val endMs: Long, val type: Int)

/** Una sessione di sonno con le sue fasi e l'app che l'ha scritta. */
data class SleepSession(val startMs: Long, val endMs: Long, val stages: List<SleepStage>, val source: String)

/**
 * true se la sessione è un sonnellino: inizia dalle 10 in poi, finisce prima delle 20 dello stesso giorno
 * e dura meno di 3 ore (costanti in CoachConfig.Sleep). Tutto il resto è sonno della notte.
 */
fun isNap(s: SleepSession, zone: ZoneId): Boolean {
    val c = CoachConfig.Sleep
    val start = Instant.ofEpochMilli(s.startMs).atZone(zone)
    val end = Instant.ofEpochMilli(s.endMs).atZone(zone)
    return start.toLocalDate() == end.toLocalDate() &&
        start.hour >= c.NAP_START_FROM_H && end.hour < c.NAP_END_BEFORE_H &&
        (s.endMs - s.startMs) < c.NAP_MAX_H * 3_600_000
}

/** Valori di SleepSessionRecord.STAGE_TYPE_*: copiati qui per non dipendere da Android nei test. */
object StageType {
    const val UNKNOWN = 0
    const val AWAKE = 1
    const val SLEEPING = 2
    const val OUT_OF_BED = 3
    const val LIGHT = 4
    const val DEEP = 5
    const val REM = 6
    const val AWAKE_IN_BED = 7
}

private val ASLEEP = setOf(StageType.SLEEPING, StageType.LIGHT, StageType.DEEP, StageType.REM)
private val AWAKE = setOf(StageType.AWAKE, StageType.OUT_OF_BED, StageType.AWAKE_IN_BED)

/**
 * Minuti dormiti in una sessione.
 * - Con le fasi: somma delle fasi di sonno. Le fasi "sconosciute" contano come sonno solo se
 *   non ci sono altre informazioni (alcune app scrivono solo quelle).
 * - Senza fasi: durata della sessione (non c'è modo di sapere quanto sei stato sveglio).
 */
fun asleepMinutes(session: SleepSession): Long {
    val stages = session.stages.filter { it.endMs > it.startMs }
    if (stages.isEmpty()) return (session.endMs - session.startMs) / 60_000
    val asleep = stages.filter { it.type in ASLEEP }.sumOf { it.endMs - it.startMs }
    val known = stages.any { it.type in ASLEEP || it.type in AWAKE }
    val unknown = if (known) 0L else stages.filter { it.type == StageType.UNKNOWN }.sumOf { it.endMs - it.startMs }
    return (asleep + unknown) / 60_000
}

/** Minuti per fase di una notte (o di un giorno). "other" = sonno senza fase (alcune app non le distinguono). */
@Serializable
data class StageMinutes(val deep: Int = 0, val light: Int = 0, val rem: Int = 0, val awake: Int = 0, val other: Int = 0) {
    val asleep get() = deep + light + rem + other
    operator fun plus(o: StageMinutes) = StageMinutes(deep + o.deep, light + o.light, rem + o.rem, awake + o.awake, other + o.other)
}

/** Sessione principale da mostrare come grafico (la notte): inizio, fine e fasi. */
@Serializable
data class SleepNight(val startMs: Long, val endMs: Long, val stages: List<SleepStage>)

fun stageMinutes(session: SleepSession): StageMinutes {
    fun sum(vararg types: Int) = (session.stages.filter { it.type in types }.sumOf { it.endMs - it.startMs } / 60_000).toInt()
    if (session.stages.isEmpty()) return StageMinutes(other = ((session.endMs - session.startMs) / 60_000).toInt())
    return StageMinutes(
        deep = sum(StageType.DEEP),
        light = sum(StageType.LIGHT),
        rem = sum(StageType.REM),
        awake = sum(StageType.AWAKE, StageType.AWAKE_IN_BED, StageType.OUT_OF_BED),
        other = sum(StageType.SLEEPING) + if (session.stages.any { it.type in ASLEEP || it.type in AWAKE }) 0 else sum(StageType.UNKNOWN),
    )
}

/** L'app che ha registrato più sonno quel giorno (per non sommare lo stesso sonno scritto da due app). */
private fun bestSource(sessions: List<SleepSession>): List<SleepSession> =
    sessions.groupBy { it.source }.values.maxByOrNull { perApp -> perApp.sumOf { asleepMinutes(it) } }.orEmpty()

/** Minuti per fase in un giorno (stessa scelta dell'app di [asleepHoursForDay]). */
fun stageMinutesForDay(sessions: List<SleepSession>): StageMinutes? =
    bestSource(sessions).takeIf { it.isNotEmpty() }?.fold(StageMinutes()) { acc, s -> acc + stageMinutes(s) }

/** La notte (sessione più lunga) da disegnare come grafico delle fasi. */
fun mainNight(sessions: List<SleepSession>): SleepNight? =
    bestSource(sessions).maxByOrNull { it.endMs - it.startMs }?.let { SleepNight(it.startMs, it.endMs, it.stages.sortedBy { s -> s.startMs }) }

/**
 * Ore dormite in un giorno da tutte le sessioni che finiscono quel giorno.
 * Se più app scrivono lo stesso sonno (es. Garmin e Samsung Health), non si sommano:
 * si sommano le sessioni di ogni app (sonno notturno + pisolini) e si tiene l'app con il totale più alto.
 */
fun asleepHoursForDay(sessions: List<SleepSession>): Double? {
    if (sessions.isEmpty()) return null
    return sessions.groupBy { it.source }.values.maxOf { perApp -> perApp.sumOf { asleepMinutes(it) } } / 60.0
}
