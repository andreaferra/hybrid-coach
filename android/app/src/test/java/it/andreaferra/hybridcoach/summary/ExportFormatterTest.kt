package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.health.DailyRecovery
import it.andreaferra.hybridcoach.health.StageMinutes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
        intensityFactor = 0.84,
    )

    @Test
    fun `contiene obiettivo, prontezza, attivita, palestra e recupero`() {
        val md = exportMarkdown(summary(listOf(ride), gym = listOf("Squat 4x6 @ 100.0 kg")), "Granfondo a maggio", today)
        assertTrue(md.contains("## Obiettivo\nGranfondo a maggio"))
        assertTrue(md.contains("Prontezza di oggi: 78/100 (Alta)"))
        assertTrue(md.contains("| 18:05 | Bici | MyWhoosh / Anime | 56 | 19,2 | 63 | potenza | 0,84 | 147 | n.d. | n.d. | Base | Intervals |"))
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

    // ── Contenuti aggiunti per l'analisi ──

    @Test
    fun `parametri usati - FTP, FC di soglia e loro origine`() {
        val md = exportMarkdown(
            summary(listOf(ride)).copy(params = CalcParams(ftpW = 250, ftpFromProfile = true, maxHr = 185, maxHrFromProfile = false, restHr = 55, thresholdHr = 166, sleepNeedH = 7.5)),
            "x", today,
        )
        assertTrue(md.contains("- FTP: 250 W (profilo)"))
        assertTrue(md.contains("- FC massima: 185 bpm (Intervals.icu)"))
        assertTrue(md.contains("FC di soglia (riposo + 85% della riserva, usata per l'hrTSS): 166 bpm"))
        assertTrue(md.contains("- Bisogno di sonno: 7,5 h"))
    }

    @Test
    fun `palestra - RPE, serie, volume e carico per seduta`() {
        val gym = ActivityItem(
            ActivitySource.HEVY, ActivityKind.STRENGTH, today, LocalDateTime.of(2026, 12, 8, 7, 0), "Gambe", 52 * 60,
            load = 44, loadEstimated = true, loadBasis = LoadBasis.SESSION_RPE, sets = 18, volumeKg = 6240.0, sessionRpe = 7.54, rpeEstimated = true,
        )
        val md = exportMarkdown(summary(listOf(gym)), "x", today)
        assertTrue(md, md.contains("| Data | Seduta | Durata min | RPE | Serie | Volume kg×rip | Carico | Fonte |"))
        assertTrue(md, md.contains("| Gambe | 52 | ≈7,5 | 18 | 6240 | ≈44 | Hevy |"))
        // per la forza IF e potenza non si applicano: "–", non "n.d."
        assertTrue(md, md.contains("| ≈44 | RPE seduta | – | – | – | n.d. | Anaerobico/VO2max | Hevy |"))
    }

    @Test
    fun `palestra solo dall'app`() {
        val s = summary(emptyList())
        val withGym = s.copy(days = listOf(s.days[0].copy(appGym = GymDayInfo(8, 2400.0, 24, 8.0, false, 21.7)), s.days[1]))
        assertTrue(exportMarkdown(withGym, "x", today).contains("| Palestra (app) | ≈24 | 8,0 | 8 | 2400 | ≈22 | App |"))
    }

    @Test
    fun `baseline e trend di HRV e FC`() {
        val md = exportMarkdown(
            summary(emptyList()).copy(
                hrvBaseline = BaselineInfo(mean = 50.0, low = 45.0, high = 55.6, recent7 = 46.0, previous28 = 50.0, today = null, days = 58),
                rhrBaseline = BaselineInfo(mean = 55.0, low = 53.5, high = 56.5, recent7 = 57.0, previous28 = 55.0, today = 58.0, days = 58),
            ),
            "x", today,
        )
        assertTrue(md, md.contains("| HRV (ms, scala log) | 50 | 45-56 | n.d. | 46 | 50 | −8% |"))
        assertTrue(md, md.contains("| FC a riposo (bpm) | 55 | 54-57 | 58 | 57,0 | 55,0 | +2,0 bpm |"))
    }

    @Test
    fun `avviso peso vecchio di oltre 14 giorni o assente`() {
        assertNull(weightWarning(listOf(WeightPoint(today.minusDays(14), 86.0)), today))
        assertTrue(weightWarning(listOf(WeightPoint(today.minusDays(20), 86.0)), today)!!.contains("20 giorni fa"))
        assertTrue(weightWarning(emptyList(), today)!!.startsWith("Nessun peso"))
        val md = exportMarkdown(summary(emptyList()).copy(weight = listOf(WeightPoint(today.minusDays(30), 86.0))), "x", today)
        assertTrue(md.contains("⚠ Ultimo peso di 30 giorni fa"))
    }

    @Test
    fun `dati mancanti n_d diversi da zero`() {
        val md = exportMarkdown(summary(emptyList()), "x", today)
        assertTrue(md.contains("**n.d.** = dato non disponibile"))
        // giorno senza recupero: n.d., non celle vuote
        assertTrue(md, md.contains("| lun 07/12/2026 | n.d. | n.d. | n.d. |"))
        // sonno senza fasi o REM 0 = n.d.; sveglio 0 resta 0
        val s = summary(emptyList())
        val stages = s.copy(days = listOf(s.days[0].copy(recovery = DailyRecovery(today, 50.0, 55, 7.0, StageMinutes(deep = 60, light = 360, rem = 0, awake = 0))), s.days[1]))
        assertTrue(exportMarkdown(stages, "x", today).contains("| 420 | 60 | 360 | n.d. | 0 |"))
    }

    @Test
    fun `riscaldamento e note della prontezza`() {
        val md = exportMarkdown(
            summary(listOf(ride.copy(possibleWarmup = true))).copy(
                readiness = Readiness(55, "Moderata", listOf(ReadinessComponent("HRV", 30, 0.2, "x")), notes = listOf("Blocco"), capped = true),
            ),
            "x", today,
        )
        assertTrue(md.contains("MyWhoosh / Anime (possibile riscaldamento)"))
        assertTrue(md.contains("- ⚠ Blocco"))
    }

    @Test
    fun `stato dell'allenamento e livello palestra`() {
        val ts = trainingStatus(
            hrv = null, atl = 30.0, ctl = 50.0, ctlBefore = 50.0, acute7 = 123.0, vo2Today = 46.0, vo2Trend = 0, focus = null,
        )!!
        val md = exportMarkdown(summary(emptyList()).copy(trainingStatus = ts, strengthFitness = strengthFitness(14.0, null)), "x", today)
        assertTrue(md, md.contains("## Stato dell'allenamento (sport aerobici): Recupero"))
        assertTrue(md, md.contains("- VO2max: 46 = stabile"))
        assertTrue(md, md.contains("- Carico acuto: 123 (7 gg) — Basso, ATL/CTL 0,6"))
        assertTrue(md, md.contains("## Livello di forma palestra: 65/100"))
    }
}
