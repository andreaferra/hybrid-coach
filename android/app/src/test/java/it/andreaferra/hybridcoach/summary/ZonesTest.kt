package it.andreaferra.hybridcoach.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ZonesTest {

    @Test
    fun `zone Intervals a 7 e a 5 zone`() {
        assertEquals(IntensitySplit(600, 300, 70), splitFromZoneSeconds(listOf(100, 500, 200, 100, 50, 15, 5)))
        assertEquals(IntensitySplit(600, 300, 50), splitFromZoneSeconds(listOf(100, 500, 200, 100, 50)))
        assertNull(splitFromZoneSeconds(listOf(0, 0, 0)))
    }

    @Test
    fun `campioni di FC divisi per fascia, buchi limitati a 60 secondi`() {
        // FC max 180: 140 = 78% (bassa), 150 = 83% (alta), 170 = 94% (anaerobica)
        val samples = listOf(0L to 140, 10L to 150, 20L to 170, 30L to 140, 600L to 140)
        val s = splitFromHrSamples(samples, 180)!!
        assertEquals(10 + 60, s.lowSec) // 0-10 e il buco 30-600 limitato a 60
        assertEquals(10, s.highSec)
        assertEquals(10, s.anaerobicSec)
    }

    @Test
    fun `stime da intensita media e da RPE`() {
        assertEquals(IntensitySplit(highSec = 3600, estimated = true), splitFromAverage(3600, 0.85, POWER_HIGH_PCT, POWER_ANAEROBIC_PCT))
        assertEquals(IntensitySplit(lowSec = 3600, estimated = true), splitFromAverage(3600, 0.65, POWER_HIGH_PCT, POWER_ANAEROBIC_PCT))
        assertEquals(IntensitySplit(anaerobicSec = 1200, estimated = true), splitFromRpe(1200, 9))
        assertEquals(IntensitySplit(highSec = 1200, estimated = true), splitFromRpe(1200, 6))
    }

    @Test
    fun `settimane da lunedi a domenica`() {
        val today = LocalDate.of(2026, 12, 9) // mercoledì
        val weeks = zoneWeeks(
            listOf(
                LocalDate.of(2026, 12, 7) to IntensitySplit(lowSec = 100),
                LocalDate.of(2026, 12, 6) to IntensitySplit(highSec = 50),
                LocalDate.of(2026, 12, 1) to IntensitySplit(anaerobicSec = 10),
            ),
            today, weeks = 2,
        )
        assertEquals(LocalDate.of(2026, 11, 30), weeks[0].weekStart)
        assertEquals(IntensitySplit(highSec = 50, anaerobicSec = 10), weeks[0].split)
        assertEquals(IntensitySplit(lowSec = 100), weeks[1].split)
        assertTrue(weeks.all { it.split.totalSec > 0 })
    }
}
