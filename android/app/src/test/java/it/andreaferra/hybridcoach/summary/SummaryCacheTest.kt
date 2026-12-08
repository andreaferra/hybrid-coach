package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.health.DailyRecovery
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** La cache salva il riepilogo in JSON: andata e ritorno devono dare lo stesso oggetto. */
class SummaryCacheTest {
    @Test
    fun `riepilogo in JSON e ritorno`() {
        val d = LocalDate.of(2026, 12, 8)
        val summary = Summary(
            days = listOf(
                DaySummary(
                    d,
                    listOf(ActivityItem(ActivitySource.MYWHOOSH, ActivityKind.RIDE, d, LocalDateTime.of(2026, 12, 8, 18, 5), "Anime", 3360, distanceM = 19200.0)),
                    listOf("Squat 4x6 @ 100.0 kg"),
                    DailyRecovery(d, 52.0, 55, 7.5),
                )
            ),
            hrvAvg = 50, restingHrAvg = 55, weeklyLoad = 63, weeklyGymSessions = 1, weeklyEndurance = 1, weeklyLoadByKind = mapOf(ActivityKind.RIDE to 63),
            readiness = Readiness(78, "Alta", listOf(ReadinessComponent("HRV", 80, 0.25, "52 ms"))),
            readinessHistory = listOf(ReadinessPoint(d, 78), ReadinessPoint(d.minusDays(1), null)),
            warnings = listOf("Health Connect: alcuni permessi mancanti"),
            load = listOf(LoadPoint(d, 80.0, 55.5, 48.2)),
            weeklyStrengthLoad = 26, weeklyTotalLoad = 120,
            weight = listOf(WeightPoint(d, 86.0)),
        )
        val cached = CachedSummary(1_765_000_000_000, summary)
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(cached, json.decodeFromString<CachedSummary>(json.encodeToString(cached)))
    }
}
