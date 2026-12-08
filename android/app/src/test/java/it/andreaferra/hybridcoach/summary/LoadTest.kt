package it.andreaferra.hybridcoach.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class LoadTest {

    private val day = LocalDate.of(2026, 12, 8)

    private fun item(
        kind: ActivityKind, dur: Int = 3600, np: Int? = null, avgW: Int? = null, hr: Int? = null,
        load: Int? = null, estimated: Boolean = false, source: ActivitySource = ActivitySource.INTERVALS,
        ftp: Int? = null, maxHr: Int? = null,
    ) = ActivityItem(
        source, kind, day, LocalDateTime.of(2026, 12, 8, 18, 0), "x", dur,
        load = load, normalizedW = np, avgW = avgW, avgHr = hr, loadEstimated = estimated,
        ftpW = ftp, athleteMaxHr = maxHr,
    )

    private val profile = LoadProfile(ftpW = 250, maxHr = 185, restHr = 55)

    @Test
    fun `un'ora alla FTP vale 100`() {
        assertEquals(100, powerLoad(3600, 250, 250))
    }

    @Test
    fun `un'ora alla soglia cardio vale 100`() {
        // soglia = 85% della riserva: 55 + 0,85 × 130 = 165,5
        val load = hrLoad(3600, 166, 185, 55)!!
        assertTrue("carico $load", load in 98..103)
    }

    @Test
    fun `FC sotto il riposo o dati incoerenti danno null`() {
        assertNull(hrLoad(3600, 50, 185, 55))
        assertNull(hrLoad(3600, 140, 55, 60))
    }

    @Test
    fun `bici con potenza usa la potenza anche se c'e il cardio`() {
        val a = withComputedLoad(item(ActivityKind.RIDE, np = 200, hr = 150), profile)
        assertEquals(LoadBasis.POWER, a.loadBasis)
        assertEquals(64, a.load) // (200/250)² × 100
    }

    @Test
    fun `bici senza potenza usa il cardio`() {
        val a = withComputedLoad(item(ActivityKind.RIDE, hr = 150), profile)
        assertEquals(LoadBasis.HR, a.loadBasis)
    }

    @Test
    fun `corsa usa solo il cardio, mai la potenza`() {
        val a = withComputedLoad(item(ActivityKind.RUN, avgW = 300, hr = 155), profile)
        assertEquals(LoadBasis.HR, a.loadBasis)
    }

    @Test
    fun `FTP e FC max di Intervals se mancano nel profilo`() {
        val restOnly = LoadProfile(restHr = 55)
        assertEquals(LoadBasis.POWER, withComputedLoad(item(ActivityKind.RIDE, np = 200, ftp = 250), restOnly).loadBasis)
        assertEquals(LoadBasis.HR, withComputedLoad(item(ActivityKind.SWIM, hr = 140, maxHr = 185), restOnly).loadBasis)
    }

    @Test
    fun `senza dati si tiene il carico della fonte o l'RPE`() {
        val fromIntervals = withComputedLoad(item(ActivityKind.RUN, load = 45), LoadProfile())
        assertEquals(45, fromIntervals.load)
        assertEquals(LoadBasis.SOURCE, fromIntervals.loadBasis)

        val manual = withComputedLoad(item(ActivityKind.WALK, load = 30, estimated = true, source = ActivitySource.MANUAL), LoadProfile())
        assertEquals(LoadBasis.RPE, manual.loadBasis)
    }

    @Test
    fun `la forza non usa il cardio`() {
        val a = withComputedLoad(item(ActivityKind.STRENGTH, hr = 130, load = 40, estimated = true, source = ActivitySource.MANUAL), profile)
        assertEquals(40, a.load)
        assertEquals(LoadBasis.RPE, a.loadBasis)
    }
}
