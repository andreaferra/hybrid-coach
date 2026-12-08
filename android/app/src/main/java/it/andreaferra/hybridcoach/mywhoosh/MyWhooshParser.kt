package it.andreaferra.hybridcoach.mywhoosh

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.OffsetDateTime

data class MyWhooshActivity(
    val id: String,
    val name: String,
    val startEpochSec: Long,
    val durationSec: Int,
    val distanceM: Double,
    val avgPowerW: Int?,
    val avgHr: Int?,
)

/**
 * Lettura tollerante dell'elenco attività MyWhoosh (la forma della risposta non è documentata).
 * Stesse chiavi di mywhoosh2garmin. Funzioni pure: testate in MyWhooshParserTest.
 */
object MyWhooshParser {
    private val LIST_KEYS = listOf("activities", "data", "rides", "rideHistory", "items", "results")

    fun extractList(root: JsonElement?): JsonArray? = when (root) {
        is JsonArray -> root
        is JsonObject -> LIST_KEYS.firstNotNullOfOrNull { k ->
            when (val v = root[k]) {
                is JsonArray -> v
                is JsonObject -> extractList(v) // es. {"data": {"results": [...]}}
                else -> null
            }
        }
        else -> null
    }

    fun parse(root: JsonElement?): List<MyWhooshActivity> =
        extractList(root).orEmpty().mapNotNull { (it as? JsonObject)?.let(::toActivity) }.sortedByDescending { it.startEpochSec }

    fun toActivity(o: JsonObject): MyWhooshActivity? {
        val id = str(o, "id", "_id", "Id", "activityId", "rideId") ?: return null
        return MyWhooshActivity(
            id = id,
            name = str(o, "title", "name", "RideName", "rideName", "worldName") ?: "Attività MyWhoosh",
            startEpochSec = epochSeconds(o, "startDatetime", "date", "startTime", "createdAt", "StartTime", "start_time") ?: 0L,
            durationSec = num(o, "duration", "Duration", "elapsedTime", "movingTime")?.toInt()
                ?: str(o, "rideDuration")?.let { clockToSeconds(it) } ?: 0,
            distanceM = num(o, "distance", "Distance", "distanceMeters")?.let { if (it in 0.0..500.0) it * 1000 else it } ?: 0.0,
            avgPowerW = num(o, "avgPower", "averagePower", "AvgPower")?.toInt(),
            avgHr = num(o, "avgHeartRate", "averageHeartRate", "AvgHeartRate", "heartrate")?.toInt(),
        )
    }

    /** "01:02:03" / "62:03" / "3723" → secondi */
    fun clockToSeconds(s: String): Int? {
        val parts = s.trim().split(":").map { it.trim().toDoubleOrNull() ?: return null }
        return when (parts.size) {
            1 -> parts[0].toInt()
            2 -> (parts[0] * 60 + parts[1]).toInt()
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]).toInt()
            else -> null
        }
    }

    private fun epochSeconds(o: JsonObject, vararg keys: String): Long? {
        for (k in keys) {
            val p = o[k] as? JsonPrimitive ?: continue
            p.doubleOrNull?.let { n -> return n.toLong().let { if (it > 100_000_000_000L) it / 1000 else it } } // ms → s
            val s = p.contentOrNull ?: continue
            runCatching { return Instant.parse(s).epochSecond }
            runCatching { return OffsetDateTime.parse(s).toEpochSecond() }
            runCatching { return Instant.parse(s + "Z").epochSecond }
        }
        return null
    }

    private fun str(o: JsonObject, vararg keys: String): String? =
        keys.firstNotNullOfOrNull { k -> (o[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } }

    private fun num(o: JsonObject, vararg keys: String): Double? =
        keys.firstNotNullOfOrNull { k -> (o[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() } }
}
