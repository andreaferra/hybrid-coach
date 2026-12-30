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
            failedSources = setOf(DataSource.HEVY),
            weeklyStrengthLoad = 26, weeklyTotalLoad = 120,
            weight = listOf(WeightPoint(d, 86.0)),
            params = CalcParams(ftpW = 250, ftpFromProfile = true, maxHr = 185, restHr = 55, thresholdHr = 166),
            hrvBaseline = BaselineInfo(50.0, 45.0, 55.0, 48.0, 51.0, 47.0, 58),
        )
        val cached = CachedSummary(1_765_000_000_000, summary)
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(cached, json.decodeFromString<CachedSummary>(json.encodeToString(cached)))
    }

    @Test
    fun `migrazione - la cache senza versione delle formule non e attuale`() {
        val json = Json { ignoreUnknownKeys = true }
        val d = LocalDate.of(2026, 12, 8)
        val summary = Summary(
            days = emptyList(), hrvAvg = null, restingHrAvg = null, weeklyLoad = 0, weeklyLoadByKind = emptyMap(),
            weeklyGymSessions = 0, weeklyEndurance = 0, readiness = null, readinessHistory = listOf(ReadinessPoint(d, null)), warnings = emptyList(),
        )
        // JSON scritto da una versione precedente: niente campo formulaVersion
        val old = json.encodeToString(CachedSummary(1L, summary)).replace(",\"formulaVersion\":0", "")
        val decoded = json.decodeFromString<CachedSummary>(old)
        assertEquals(0, decoded.formulaVersion)
        assertEquals(false, isCacheCurrent(decoded))
        assertEquals(true, isCacheCurrent(CachedSummary(1L, summary, CoachConfig.FORMULA_VERSION)))
    }
}
