package it.andreaferra.hybridcoach.health

import it.andreaferra.hybridcoach.summary.sleepNeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class NapTest {
    private val zone = ZoneId.of("Europe/Rome")
    private fun session(from: LocalDateTime, to: LocalDateTime) =
        SleepSession(from.atZone(zone).toInstant().toEpochMilli(), to.atZone(zone).toInstant().toEpochMilli(), emptyList(), "garmin")

    @Test
    fun `sonnellino solo di giorno e breve`() {
        val d = LocalDateTime.of(2026, 12, 28, 0, 0)
        assertTrue(isNap(session(d.withHour(14), d.withHour(14).plusMinutes(25)), zone))
        assertFalse(isNap(session(d.minusHours(1), d.withHour(6).plusMinutes(30)), zone)) // la notte
        assertFalse(isNap(session(d.withHour(8), d.withHour(9)), zone)) // prima delle 10: fine della notte
        assertFalse(isNap(session(d.withHour(21), d.withHour(22)), zone)) // la sera: inizio della notte
        assertFalse(isNap(session(d.withHour(11), d.withHour(15)), zone)) // 4 ore: non è un sonnellino
    }

    @Test
    fun `il sonnellino si toglie per intero dal bisogno`() {
        val n = sleepNeed(7.5, 8.0, listOf(7.5, 7.5, 7.5), napH = 25 / 60.0)
        assertEquals(25, n.napMin)
        assertEquals(450 - 25, n.totalMin)
    }
}
