package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.health.DailyRecovery
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class ExportFormatterTest {

    private val today = LocalDate.of(2026, 12, 8)

    private fun summary(activities: List<ActivityItem>, gym: List<String> = emptyList()) = Summary(
        days = listOf(
            DaySummary(today, activities, gym, DailyRecovery(today, 52.4, 55, 7.25)),
            DaySummary(today.minusDays(1), emptyList(), emptyList(), null),
        ),
        hrvAvg = 50, restingHrAvg = 55, weeklyLoad = 63, weeklyLoadByKind = mapOf(ActivityKind.RIDE to 63), weeklyGymSessions = 1, weeklyEndurance = 1,
        readiness = Readiness(78, "Alta", listOf(ReadinessComponent("HRV", 80, 0.25, "52 ms (media 50)"))),
        readinessHistory = listOf(ReadinessPoint(today, 78)),
        warnings = emptyList(),
    )

    private val ride = ActivityItem(
        ActivitySource.INTERVALS, ActivityKind.RIDE, today, LocalDateTime.of(2026, 12, 8, 18, 5),
        "MyWhoosh | Anime", 3360, distanceM = 19200.0, load = 63, normalizedW = 147, loadBasis = LoadBasis.POWER,
    )

    @Test
    fun `contiene obiettivo, prontezza, attivita, palestra e recupero`() {
        val md = exportMarkdown(summary(listOf(ride), gym = listOf("Squat 4x6 @ 100.0 kg")), "Granfondo a maggio", today)
        assertTrue(md.contains("## Obiettivo\nGranfondo a maggio"))
        assertTrue(md.contains("Prontezza di oggi: 78/100 (Alta)"))
        assertTrue(md.contains("| 18:05 | Bici | MyWhoosh / Anime | 56 | 19,2 | 63 | potenza | 147 |"))
        assertTrue(md.contains("Carico aerobico (scala tipo TSS, 1 h alla soglia ≈ 100): 63 (bici 63)"))
        assertTrue(md.contains("Squat 4x6 @ 100.0 kg"))
        assertTrue(md.contains("| 52 | 55 | 7,3 |") || md.contains("| 52 | 55 | 7,2 |"))
        assertTrue(md.contains("## Richiesta"))
    }

    @Test
    fun `obiettivo vuoto e nessuna attivita`() {
        val md = exportMarkdown(summary(emptyList()), "  ", today, question = "Domanda mia")
        assertTrue(md.contains("Non indicato."))
        assertTrue(md.contains("Nessuna attività registrata."))
        assertTrue(md.trimEnd().endsWith("Domanda mia"))
        assertFalse(md.contains("## Palestra"))
    }

    @Test
    fun `i giorni sono in ordine dal piu vecchio`() {
        val md = exportMarkdown(summary(emptyList()), "", today)
        val recovery = md.substring(md.indexOf("## Recupero"))
        assertTrue(recovery.indexOf("07/12/2026") < recovery.indexOf("08/12/2026"))
    }
}
