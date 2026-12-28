package it.andreaferra.hybridcoach.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ZoneTargetsTest {
    // Mercoledì: da lunedì sono passati 3 giorni, ne restano 5 (oggi compreso)
    private val today = LocalDate.of(2026, 12, 30)

    private fun ride(date: LocalDate, sec: Int, zones: IntensitySplit?, load: Int = 60) = ActivityItem(
        ActivitySource.INTERVALS, ActivityKind.RIDE, date, LocalDateTime.of(date, LocalTime.of(7, 0)),
        "Uscita", sec, load = load, zones = zones,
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
    fun `obiettivi in ore dalla forma - CTL 50`() {
        val t = zoneTargets(emptyList(), today, 50.0, null)!!
        // Settimana: 350-420 punti. Bassa 55-75% a 50/h = 3 h 51 – 6 h 18
        assertEquals(350, t.weekLoadMin)
        assertEquals(420, t.weekLoadMax)
        val low = t.bands.first { it.band == ZoneBand.LOW }
        assertEquals(350 * 0.55 / 50 * 3600, low.weekMinSec.toDouble(), 1.0)
        assertEquals(420 * 0.75 / 50 * 3600, low.weekMaxSec.toDouble(), 1.0)
        // Anaerobica 5-15% a 120/h = 9 – 32 min
        val ana = t.bands.first { it.band == ZoneBand.ANAEROBIC }
        assertEquals(525, ana.weekMinSec)
        assertEquals(1890, ana.weekMaxSec)
        assertEquals(5, t.daysLeft)
    }

    @Test
    fun `conta solo da lunedi e dice cosa manca`() {
        val acts = listOf(
            ride(today.minusDays(1), 3600, IntensitySplit(3000, 600, 0)), // martedì
            ride(today.minusDays(3), 7200, IntensitySplit(7200, 0, 0)), // domenica scorsa: esclusa
            ride(today, 1800, null), // senza zone: tutto basso
        )
        val t = zoneTargets(acts, today, 50.0, null)!!
        val low = t.bands.first { it.band == ZoneBand.LOW }
        assertEquals(4800, low.weekSec)
        assertEquals(600, t.bands.first { it.band == ZoneBand.HIGH }.weekSec)
        assertEquals(120, t.weekLoad)
        assertTrue(t.message, t.message.startsWith("Ti mancano"))
        assertTrue(t.message, "aerobica bassa" in t.message && "aerobica alta" in t.message && "anaerobica" in t.message)
    }

    @Test
    fun `troppo anaerobico si segnala, obiettivi raggiunti`() {
        val acts = listOf(ride(today, 6 * 3600, IntensitySplit(4 * 3600, 3600, 3600)))
        val t = zoneTargets(acts, today, 30.0, null)!!
        assertTrue(t.message, t.message.startsWith("Obiettivi minimi della settimana raggiunti"))
        assertTrue(t.message, "Anaerobica già oltre il consigliato" in t.message)
    }

    @Test
    fun `senza forma aerobica nessun obiettivo, palestra esclusa`() {
        assertNull(zoneTargets(emptyList(), today, 5.0, null))
        val gym = ride(today, 3600, null).copy(kind = ActivityKind.STRENGTH)
        assertEquals(0, zoneTargets(listOf(gym), today, 40.0, null)!!.bands.sumOf { it.weekSec })
    }

    @Test
    fun `durate leggibili`() {
        assertEquals("45 min", formatDuration(45 * 60))
        assertEquals("2 h", formatDuration(7200))
        assertEquals("1 h 30 min", formatDuration(5400))
    }
}
