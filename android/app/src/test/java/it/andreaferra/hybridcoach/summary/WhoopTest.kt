package it.andreaferra.hybridcoach.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.sin

class WhoopTest {
    private val today = LocalDate.of(2026, 12, 28)

    @Test
    fun `strain logaritmico con le fasce di WHOOP`() {
        assertEquals(0.0, strainFromLoad(0.0), 0.0)
        assertEquals(StrainBand.LIGHT, strainBand(strainFromLoad(20.0)))      // 30' facili ≈ 7,5
        assertEquals(11.1, strainFromLoad(50.0), 0.1)                          // 1 h in Z2
        assertEquals(StrainBand.MODERATE, strainBand(strainFromLoad(50.0)))
        assertEquals(StrainBand.HIGH, strainBand(strainFromLoad(120.0)))       // ≈ 15
        assertEquals(StrainBand.ALL_OUT, strainBand(strainFromLoad(250.0)))    // ≈ 18,3
        assertEquals(21.0, strainFromLoad(5000.0), 0.0)
        // Raddoppiare il carico non raddoppia lo strain
        assertTrue(strainFromLoad(200.0) < 1.5 * strainFromLoad(100.0))
        assertEquals(120.0, loadForStrain(strainFromLoad(120.0)), 0.01)
    }

    @Test
    fun `colori della recovery come WHOOP`() {
        assertEquals(RecoveryColor.GREEN, recoveryColor(67))
        assertEquals(RecoveryColor.YELLOW, recoveryColor(66))
        assertEquals(RecoveryColor.YELLOW, recoveryColor(34))
        assertEquals(RecoveryColor.RED, recoveryColor(33))
        assertEquals(0.5, normalCdf(0.0), 1e-7)
        assertEquals(0.8413, normalCdf(1.0), 1e-4)
        assertEquals(0.1587, normalCdf(-1.0), 1e-4)
    }

    @Test
    fun `bisogno di sonno - base, strain e debito`() {
        val rested = sleepNeed(7.5, 8.0, listOf(8.0, 7.5, 8.0))
        assertEquals(450, rested.totalMin)
        // Strain 18: +32 min; tre notti da 6 h: 4,5 h in meno → metà = 135, massimo 90
        val tired = sleepNeed(7.5, 18.0, listOf(6.0, 6.0, 6.0))
        assertEquals(32, tired.strainMin)
        assertEquals(90, tired.debtMin)
        // Una sola notte corta da 6,5 h: 30 min di debito
        assertEquals(30, sleepNeed(7.5, null, listOf(6.5, null, 7.5)).debtMin)
        assertEquals(0.8, sleepPerformance(6.0, rested), 0.001)
        assertEquals(1.0, sleepPerformance(9.0, rested), 0.0)
    }

    private fun wavy(mean: Double, amp: Double, last: Double?) = (0 until 31).map { i ->
        if (i == 30) last else mean + amp * sin(i * 1.3)
    }

    @Test
    fun `recovery - HRV di stanotte contro la media di 30 giorni`() {
        val rhr = wavy(52.0, 2.0, 52.0)
        val normal = whoopRecovery(wavy(45.0, 4.0, 45.0), rhr, 0.85)!!
        assertTrue("normale ${normal.pct}", normal.pct in 50..70) // come la media dei membri WHOOP (~58%)
        val high = whoopRecovery(wavy(45.0, 4.0, 55.0), rhr, 0.95)!!
        assertEquals(RecoveryColor.GREEN, high.color)
        val low = whoopRecovery(wavy(45.0, 4.0, 33.0), wavy(52.0, 2.0, 57.0), 0.6)!!
        assertEquals(RecoveryColor.RED, low.color)
        // Senza HRV di stanotte niente recovery
        assertNull(whoopRecovery(wavy(45.0, 4.0, null), rhr, 0.9))
    }

    @Test
    fun `strain target dalla recovery e dalla forma`() {
        val green = strainTarget(80, 60.0)
        assertEquals(strainFromLoad(60.0), green.start, 0.001)
        assertEquals(strainFromLoad(90.0), green.endInclusive, 0.001)
        val red = strainTarget(20, 60.0)
        assertEquals(0.0, red.start, 0.0)
        assertTrue(red.endInclusive < green.start)
        // Forma bassa: si usa comunque un minimo
        assertEquals(strainFromLoad(15.0), strainTarget(80, 3.0).start, 0.001)
    }

    @Test
    fun `riepilogo - storico, ora per andare a letto, minuti al target`() {
        val loads = mapOf(today to 30.0, today.minusDays(1) to 200.0)
        val w = whoopSummary(
            today = today, days = 14, baseNeedH = 7.5, ctl = 60.0,
            loadByDay = { loads[it] ?: 0.0 },
            sleepHByDay = { 7.0 },
            hrvByDay = { d -> 45.0 + 4 * sin(d.toEpochDay() * 1.3) },
            rhrByDay = { 52.0 },
            wakeMin = 6 * 60 + 30,
        )
        assertEquals(14, w.history.size)
        assertEquals(today, w.history.last().date)
        assertNotNull(w.today.recovery)
        // La notte scorsa dopo strain ~17 serviva più sonno
        assertTrue(w.today.lastNightNeed!!.strainMin > 0)
        // Debito: 3 notti da 7 h con bisogno 7,5 → 90 min in meno, metà = 45
        assertEquals(45, w.today.sleepNeedTonight.debtMin)
        assertEquals(bedtime(390, w.today.sleepNeedTonight), w.today.bedtimeMin)
        assertEquals(22 * 60 + 22, bedtime(390, SleepNeed(450, 0, 23))) // 6:30 − 7 h 53 − 15 min
        assertNotNull(w.today.minutesToTarget)
    }
}
