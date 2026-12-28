package it.andreaferra.hybridcoach.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ZoneTargetsTest {
    private val today = LocalDate.of(2026, 12, 30)

    private fun ride(daysAgo: Long, load: Int, zones: IntensitySplit?, kind: ActivityKind = ActivityKind.RIDE) = ActivityItem(
        ActivitySource.INTERVALS, kind, today.minusDays(daysAgo), LocalDateTime.of(today.minusDays(daysAgo), LocalTime.of(7, 0)),
        "Uscita", 3600, load = load, zones = zones,
    )

    @Test
    fun `carico diviso per tempo e intensita`() {
        val (l, h, a) = bandLoads(100.0, IntensitySplit(1800, 1800, 0))
        assertEquals(100 * 50.0 / 130, l, 0.01) // stesso tempo, ma il medio pesa 80 contro 50
        assertEquals(100 * 80.0 / 130, h, 0.01)
        assertEquals(0.0, a, 0.0)
        assertEquals(Triple(70.0, 0.0, 0.0), bandLoads(70.0, null))
    }

    @Test
    fun `range dalle 4 settimane e dalla forma - CTL 50`() {
        val t = zoneTargets(emptyList(), today, 50.0)!!
        // 4 settimane: 1400-1680 punti; bassa 55-75%, alta 20-35%, anaerobica 5-15%
        assertEquals(1400, t.totalMin)
        assertEquals(1680, t.totalMax)
        assertEquals(listOf(770 to 1260, 280 to 588, 70 to 252), t.bands.map { it.minLoad to it.maxLoad })
        // Mancano 280 punti di alta = 3 h 30 min a 80 punti all'ora
        assertEquals(280 * 3600 / 80, t.bands[1].missingSec)
    }

    @Test
    fun `finestra mobile di 28 giorni, non la settimana`() {
        val acts = listOf(
            ride(0, 300, IntensitySplit(3600, 0, 0)),
            ride(20, 500, IntensitySplit(3600, 0, 0)), // 3 settimane fa: conta
            ride(28, 900, IntensitySplit(3600, 0, 0)), // fuori finestra
        )
        val t = zoneTargets(acts, today, 30.0)!!
        assertEquals(800, t.bands[0].load)
        assertEquals(800, t.total)
    }

    @Test
    fun `manca una zona - messaggio con il tempo`() {
        // Solo fondo: bassa nel range, alta e anaerobica mancano
        val acts = (0 until 10).map { ride(it * 2L, 100, IntensitySplit(3600, 0, 0)) }
        val t = zoneTargets(acts, today, 40.0)!! // bassa 616-1008
        assertTrue(t.bands[0].reached)
        assertFalse(t.bands[1].reached)
        assertTrue(t.message, t.message.startsWith("Manca aerobica alta e anaerobica"))
    }

    @Test
    fun `tutto nel range, eccesso di anaerobica, palestra esclusa`() {
        // CTL 20: totale 560-672; bassa 308-504, alta 112-235, anaerobica 28-101
        val ok = listOf(ride(1, 400, IntensitySplit(2880, 0, 0)), ride(3, 160, IntensitySplit(0, 3600, 0)), ride(5, 50, IntensitySplit(0, 0, 600)))
        val t = zoneTargets(ok + ride(2, 500, null, ActivityKind.STRENGTH), today, 20.0)!!
        assertTrue(t.bands.all { it.reached })
        assertEquals("Allenamento equilibrato: tutte e tre le zone nel range.", t.message)
        val tooHard = zoneTargets(ok + ride(6, 200, IntensitySplit(0, 0, 3600)), today, 20.0)!!
        assertTrue(tooHard.message, "Anaerobica in eccesso" in tooHard.message)
        assertNull(zoneTargets(ok, today, 5.0))
    }

    @Test
    fun `durate leggibili`() {
        assertEquals("45 min", formatDuration(45 * 60))
        assertEquals("2 h", formatDuration(7200))
        assertEquals("1 h 30 min", formatDuration(5400))
    }
}
