package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.health.StageMinutes
import it.andreaferra.hybridcoach.mywhoosh.MyWhooshParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import kotlin.math.sin

/** Correzioni emerse dal controllo dei calcoli (dicembre 2026): un test per ciascuna. */
class CalcFixesTest {

    @Test
    fun `prontezza - senza sonno, HRV o FC a riposo non si calcola`() {
        // Prima: tempo di recupero 0 h + nessuna palestra = 2 componenti → prontezza 100 senza un dato fisiologico
        assertNull(computeReadiness(ReadinessInput(recoveryHours = 0.0, strengthLoads = listOf(0.0, 0.0, 0.0))))
        assertNotNull(computeReadiness(ReadinessInput(sleepLastNight = SleepNightInput(7.5), recoveryHours = 0.0)))
    }

    @Test
    fun `sonno profondo 0 = dato mancante, come il REM`() {
        val noDeep = nightSleepScore(SleepNightInput(7.5, StageMinutes(deep = 0, light = 330, rem = 90, awake = 10)), 7.5).score
        val noStages = nightSleepScore(SleepNightInput(7.5, StageMinutes(deep = 0, light = 420, rem = 0, awake = 10)), 7.5).score
        // Senza profondo non c'è più il tetto "poco sonno profondo": la notte non crolla per un dato che l'orologio non ha
        assert(noDeep > CoachConfig.Sleep.DEEP_CAP_SCORE) { "profondo 0 → $noDeep" }
        assert(noStages > CoachConfig.Sleep.DEEP_CAP_SCORE) { "senza fasi → $noStages" }
    }

    @Test
    fun `recovery stile WHOOP - FC a riposo 0 scartata`() {
        val hrv = (0 until 31).map { 45.0 + 4 * sin(it * 1.3) }
        val rhr = (0 until 31).map { if (it == 30) 0.0 else 52.0 + 2 * sin(it * 1.3) }
        val r = whoopRecovery(hrv, rhr, 0.85)!!
        assertNull(r.rhrZ) // prima z enorme e negativo → recovery 99 verde
    }

    @Test
    fun `il sonnellino conta anche nel debito`() {
        val today = LocalDate.of(2026, 12, 30)
        fun run(nap: Double?) = whoopSummary(
            today = today, days = 1, baseNeedH = 7.5, ctl = 40.0, loadByDay = { 0.0 },
            sleepHByDay = { 6.5 }, napHByDay = { if (it == today.minusDays(1)) nap else null },
            hrvByDay = { 45.0 }, rhrByDay = { 52.0 }, wakeMin = null,
        ).today.sleepNeedTonight.debtMin
        // Ieri 6,5 h di notte + 1 h di sonnellino: per il debito ieri sono 7,5 h, non 6,5
        assertEquals(run(null) - 30, run(1.0))
    }

    @Test
    fun `MyWhoosh - distanza in km o in metri dalla velocita`() {
        assertEquals(35_700.0, MyWhooshParser.distanceMeters(35.7, 3600), 0.1) // 35,7 km in 1 h
        assertEquals(400.0, MyWhooshParser.distanceMeters(400.0, 900), 0.1)    // 400 m in 15', non 400 km
        assertEquals(28_000.0, MyWhooshParser.distanceMeters(28_000.0, 3600), 0.1)
        assertEquals(20_000.0, MyWhooshParser.distanceMeters(20.0, 0), 0.1)     // senza durata: km
    }
}
