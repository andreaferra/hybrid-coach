@file:UseSerializers(LocalDateSerializer::class, LocalDateTimeSerializer::class)

package it.andreaferra.hybridcoach.health

import it.andreaferra.hybridcoach.util.LocalDateSerializer
import it.andreaferra.hybridcoach.util.LocalDateTimeSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.reflect.KClass

data class HealthWorkout(
    val date: LocalDate,
    /** Ora di inizio locale: serve a riconoscere la stessa attività arrivata anche da Intervals. */
    val start: LocalDateTime,
    val type: Int,
    val title: String?,
    val durationMin: Long,
    /** App che ha scritto il dato (es. com.garmin.android.apps.connectmobile). */
    val source: String,
    /** FC media durante la seduta (campioni HeartRateRecord nell'intervallo); null senza permesso o dati. */
    val avgHr: Int? = null,
    /** Campioni di FC della seduta: (secondi dall'inizio, bpm). Servono a calcolare il tempo per zona. */
    val hrSamples: List<Pair<Long, Int>> = emptyList(),
)

/** Riga della diagnostica: quanti record di un tipo ci sono e da quali app arrivano. */
data class SourceCheck(val label: String, val granted: Boolean, val count: Int, val sources: Set<String>, val error: String?)

/** Legge da Health Connect i dati scritti da Garmin Connect (e altre app). */
class HealthRepository(private val context: Context) {

    /** Tipi letti dall'app, con un nome leggibile. Tenere allineato con i permessi nel manifest. */
    private val types: Map<KClass<out Record>, String> = linkedMapOf(
        ExerciseSessionRecord::class to "Allenamenti",
        HeartRateRecord::class to "Frequenza cardiaca",
        HeartRateVariabilityRmssdRecord::class to "HRV",
        RestingHeartRateRecord::class to "FC a riposo",
        SleepSessionRecord::class to "Sonno",
        WeightRecord::class to "Peso",
    )

    val permissions: Set<String> = types.keys.map { HealthPermission.getReadPermission(it) }.toSet()

    /**
     * Lettura in background (notifica del mattino, widget): permesso separato, disponibile solo
     * sulle versioni recenti di Health Connect. Se manca, il lavoro in background usa solo Intervals.
     */
    fun backgroundReadAvailable(): Boolean = featureAvailable(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND)

    /**
     * Dati più vecchi di 30 giorni prima del primo consenso. L'app ne usa di più (carico 8 settimane, baseline 60 giorni) e
     * reinstallandola il conto riparte da capo. Permesso facoltativo: se manca, Health Connect restituisce solo i dati recenti.
     */
    fun historyReadAvailable(): Boolean = featureAvailable(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY)

    suspend fun historyGranted(): Boolean = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in grantedPermissions()

    private fun featureAvailable(feature: Int): Boolean = isAvailable() && runCatching {
        client.features.getFeatureStatus(feature) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    }.getOrDefault(false)

    /** Permessi da chiedere: quelli dei dati più, se disponibili, la lettura in background e quella dello storico. */
    fun permissionsToRequest(): Set<String> = buildSet {
        addAll(permissions)
        if (backgroundReadAvailable()) add(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND)
        if (historyReadAvailable()) add(HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY)
    }

    fun isAvailable(): Boolean =
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    private val client: HealthConnectClient by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun grantedPermissions(): Set<String> =
        if (isAvailable()) client.permissionController.getGrantedPermissions() else emptySet()

    suspend fun hasAllPermissions(): Boolean = grantedPermissions().containsAll(permissions)

    private fun Set<String>.canRead(type: KClass<out Record>) = HealthPermission.getReadPermission(type) in this

    /**
     * Legge solo i tipi per cui c'è il permesso: se l'utente nega per esempio l'HRV,
     * sonno e FC a riposo devono comunque arrivare.
     */
    suspend fun recovery(days: Int, granted: Set<String>): List<DailyRecovery> {
        val zone = ZoneId.systemDefault()
        val end = Instant.now()
        val start = LocalDate.now(zone).minusDays(days.toLong() - 1).atStartOfDay(zone).toInstant()

        val hrv = if (granted.canRead(HeartRateVariabilityRmssdRecord::class)) {
            read(HeartRateVariabilityRmssdRecord::class, start, end)
                .groupBy { it.time.atZone(zone).toLocalDate() }
                .mapValues { (_, v) -> v.map { it.heartRateVariabilityMillis }.average() }
        } else emptyMap()

        val rhr = if (granted.canRead(RestingHeartRateRecord::class)) {
            read(RestingHeartRateRecord::class, start, end)
                .groupBy { it.time.atZone(zone).toLocalDate() }
                .mapValues { (_, v) -> v.minOf { it.beatsPerMinute } }
        } else emptyMap()

        // Il sonno si attribuisce al giorno in cui ci si sveglia
        // Sessioni di sonno per giorno del risveglio
        val sleepByDay = if (granted.canRead(SleepSessionRecord::class)) {
            read(SleepSessionRecord::class, start.minus(Duration.ofHours(12)), end)
                .groupBy { it.endTime.atZone(zone).toLocalDate() }
                .mapValues { (_, v) -> v.map { it.toSleepSession() } }
        } else emptyMap()
        // Tempo effettivamente dormito (fasi di sonno), non il tempo passato a letto: vedi SleepCalc.
        // I sonnellini si tengono a parte: non allungano la notte (punteggio, prontezza), riducono il bisogno della notte dopo
        val nightByDay = sleepByDay.mapValues { (_, v) -> v.filterNot { isNap(it, zone) } }.filterValues { it.isNotEmpty() }
        val sleep = nightByDay.mapValues { (_, v) -> asleepHoursForDay(v) ?: 0.0 }
        val naps = sleepByDay.mapValues { (_, v) -> asleepHoursForDay(v.filter { isNap(it, zone) }) }

        return (0 until days).map { offset ->
            val d = LocalDate.now(zone).minusDays(offset.toLong())
            DailyRecovery(d, hrv[d], rhr[d], sleep[d], nightByDay[d]?.let { stageMinutesForDay(it) }, napHours = naps[d])
        }.reversed()
    }

    /** Peso per giorno (l'ultima misura del giorno), in kg. */
    suspend fun weights(days: Int, granted: Set<String>): Map<LocalDate, Double> {
        if (!granted.canRead(WeightRecord::class)) return emptyMap()
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now(zone).minusDays(days.toLong() - 1).atStartOfDay(zone).toInstant()
        return read(WeightRecord::class, start, Instant.now())
            .groupBy { it.time.atZone(zone).toLocalDate() }
            .mapValues { (_, v) -> v.maxBy { it.time }.weight.inKilograms }
    }

    /** La notte appena passata (sonno che finisce oggi), con le fasi, per il grafico. */
    suspend fun lastNight(granted: Set<String>): SleepNight? {
        if (!granted.canRead(SleepSessionRecord::class)) return null
        val zone = ZoneId.systemDefault()
        val todayStart = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        return mainNight(
            read(SleepSessionRecord::class, todayStart.minus(Duration.ofHours(14)), Instant.now())
                .filter { it.endTime.atZone(zone).toLocalDate() == LocalDate.now(zone) }
                .map { it.toSleepSession() }
                .filterNot { isNap(it, zone) }
        )
    }

    suspend fun workouts(days: Int, granted: Set<String>): List<HealthWorkout> {
        if (!granted.canRead(ExerciseSessionRecord::class)) return emptyList()
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now(zone).minusDays(days.toLong() - 1).atStartOfDay(zone).toInstant()
        val end = Instant.now()
        // Campioni di FC del periodo, letti una volta sola e poi divisi per seduta.
        // Senza permesso la seduta arriva lo stesso, solo senza FC media.
        val hrSamples = if (granted.canRead(HeartRateRecord::class)) {
            runCatching { read(HeartRateRecord::class, start, end).flatMap { it.samples } }.getOrDefault(emptyList())
        } else emptyList()
        return read(ExerciseSessionRecord::class, start, end).map {
            val inSession = hrSamples.filter { s -> !s.time.isBefore(it.startTime) && s.time.isBefore(it.endTime) }
            HealthWorkout(
                date = it.startTime.atZone(zone).toLocalDate(),
                start = it.startTime.atZone(zone).toLocalDateTime(),
                type = it.exerciseType,
                title = it.title,
                durationMin = Duration.between(it.startTime, it.endTime).toMinutes(),
                source = it.metadata.dataOrigin.packageName,
                avgHr = inSession.takeIf { l -> l.isNotEmpty() }?.map { s -> s.beatsPerMinute }?.average()?.toInt(),
                hrSamples = inSession.map { s -> Duration.between(it.startTime, s.time).seconds to s.beatsPerMinute.toInt() },
            )
        }
    }

    /** Per ogni tipo: permesso concesso?, quanti record negli ultimi [days] giorni, da quali app. */
    suspend fun diagnostics(days: Int): List<SourceCheck> {
        val granted = runCatching { grantedPermissions() }.getOrDefault(emptySet())
        val end = Instant.now()
        val start = end.minus(Duration.ofDays(days.toLong()))
        return types.map { (type, label) ->
            if (!granted.canRead(type)) {
                SourceCheck(label, granted = false, count = 0, sources = emptySet(), error = null)
            } else {
                runCatching { readAny(type, start, end) }.fold(
                    { recs -> SourceCheck(label, true, recs.size, recs.map { it.metadata.dataOrigin.packageName }.toSet(), null) },
                    { e -> SourceCheck(label, true, 0, emptySet(), e.message ?: e.javaClass.simpleName) },
                )
            }
        }
    }

    // Kotlin non riesce a chiamare read<T> con un KClass<out Record> generico: si elencano i tipi a mano.
    private suspend fun readAny(type: KClass<out Record>, start: Instant, end: Instant): List<Record> = when (type) {
        ExerciseSessionRecord::class -> read(ExerciseSessionRecord::class, start, end)
        HeartRateRecord::class -> read(HeartRateRecord::class, start, end)
        HeartRateVariabilityRmssdRecord::class -> read(HeartRateVariabilityRmssdRecord::class, start, end)
        RestingHeartRateRecord::class -> read(RestingHeartRateRecord::class, start, end)
        SleepSessionRecord::class -> read(SleepSessionRecord::class, start, end)
        WeightRecord::class -> read(WeightRecord::class, start, end)
        else -> emptyList()
    }

    private fun SleepSessionRecord.toSleepSession() = SleepSession(
        startMs = startTime.toEpochMilli(),
        endMs = endTime.toEpochMilli(),
        stages = stages.map { SleepStage(it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), it.stage) },
        source = metadata.dataOrigin.packageName,
    )

    private suspend fun <T : Record> read(type: KClass<T>, start: Instant, end: Instant): List<T> {
        val out = mutableListOf<T>()
        var pageToken: String? = null
        do {
            val resp = client.readRecords(
                ReadRecordsRequest(
                    recordType = type,
                    timeRangeFilter = TimeRangeFilter.between(start, end),
                    pageToken = pageToken,
                )
            )
            out += resp.records
            pageToken = resp.pageToken
        } while (pageToken != null)
        return out
    }
}
