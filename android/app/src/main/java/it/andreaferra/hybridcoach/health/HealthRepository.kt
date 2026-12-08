package it.andreaferra.hybridcoach.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.reflect.KClass

data class DailyRecovery(
    val date: LocalDate,
    val hrvMs: Double?,
    val restingHr: Long?,
    val sleepHours: Double?,
)

data class HealthWorkout(
    val date: LocalDate,
    val type: Int,
    val title: String?,
    val durationMin: Long,
)

/** Legge da Health Connect i dati scritti da Garmin Connect (e altre app). */
class HealthRepository(private val context: Context) {

    val permissions: Set<String> = setOf(
        HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class),
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
    )

    fun isAvailable(): Boolean =
        HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    private val client: HealthConnectClient by lazy { HealthConnectClient.getOrCreate(context) }

    suspend fun hasAllPermissions(): Boolean =
        isAvailable() && client.permissionController.getGrantedPermissions().containsAll(permissions)

    suspend fun recovery(days: Int): List<DailyRecovery> {
        val zone = ZoneId.systemDefault()
        val end = Instant.now()
        val start = LocalDate.now(zone).minusDays(days.toLong() - 1).atStartOfDay(zone).toInstant()

        val hrv = read(HeartRateVariabilityRmssdRecord::class, start, end)
            .groupBy { it.time.atZone(zone).toLocalDate() }
            .mapValues { (_, v) -> v.map { it.heartRateVariabilityMillis }.average() }

        val rhr = read(RestingHeartRateRecord::class, start, end)
            .groupBy { it.time.atZone(zone).toLocalDate() }
            .mapValues { (_, v) -> v.minOf { it.beatsPerMinute } }

        // Il sonno si attribuisce al giorno in cui ci si sveglia
        val sleep = read(SleepSessionRecord::class, start.minus(Duration.ofHours(12)), end)
            .groupBy { it.endTime.atZone(zone).toLocalDate() }
            .mapValues { (_, v) -> v.sumOf { Duration.between(it.startTime, it.endTime).toMinutes() } / 60.0 }

        return (0 until days).map { offset ->
            val d = LocalDate.now(zone).minusDays(offset.toLong())
            DailyRecovery(d, hrv[d], rhr[d], sleep[d])
        }.reversed()
    }

    suspend fun workouts(days: Int): List<HealthWorkout> {
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now(zone).minusDays(days.toLong() - 1).atStartOfDay(zone).toInstant()
        return read(ExerciseSessionRecord::class, start, Instant.now()).map {
            HealthWorkout(
                date = it.startTime.atZone(zone).toLocalDate(),
                type = it.exerciseType,
                title = it.title,
                durationMin = Duration.between(it.startTime, it.endTime).toMinutes(),
            )
        }
    }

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
