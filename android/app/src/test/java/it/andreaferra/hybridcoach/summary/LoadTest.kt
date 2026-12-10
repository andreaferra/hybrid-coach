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
    fun `IF della bici e FC di soglia usate`() {
        val a = withComputedLoad(item(ActivityKind.RIDE, np = 200), profile)
        assertEquals(0.8, a.intensityFactor!!, 0.001) // 200 / 250
        assertNull(withComputedLoad(item(ActivityKind.RIDE, hr = 140), profile).intensityFactor) // da cardio: niente IF
        assertEquals(166, thresholdHr(185, 55)) // 55 + 0,85 × 130 = 165,5
    }

    // ── Forza: session-RPE ──

    @Test
    fun `session RPE - 60 minuti a RPE 7 tra 45 e 50, come un'ora in Z2`() {
        val l = sessionRpeLoad(60.0, 7.0)
        assertTrue(l in 45.0..50.0)
        // 1 h in Z2 in bici (IF 0,7) per confronto
        assertEquals(49, powerLoad(3600, 175, 250))
    }

    @Test
    fun `caso reale - 52 minuti di palestra non valgono piu 10 punti`() {
        // Intervals dava 10 (calcolo da FC): ora si ignora e si usa minuti × RPE × k
        val a = withComputedLoad(item(ActivityKind.STRENGTH, dur = 52 * 60, hr = 110, load = 10).copy(rpe = 7), profile)
        assertEquals(LoadBasis.SESSION_RPE, a.loadBasis)
        assertEquals(41, a.load) // 52 × 7 × 0,113 = 41,1
        assertEquals(false, a.rpeEstimated)
    }

    @Test
    fun `RPE stimato dalla FC in percentuale della riserva`() {
        // HRR = (122 − 55) / (185 − 55) = 0,515 → tra 6 (0,40) e 8 (0,55): 7,5
        assertEquals(7.54, estimateStrengthRpe(122, 185, 55, null)!!, 0.01)
        assertEquals(4.0, estimateStrengthRpe(60, 185, 55, null)!!, 0.01) // sotto il primo punto
        assertNull(estimateStrengthRpe(122, null, 55, null))
    }

    @Test
    fun `RPE stimato dal numero di serie e combinato con la FC`() {
        assertEquals(6.5, estimateStrengthRpe(null, null, null, 15)!!, 0.01)
        assertEquals(8.0, estimateStrengthRpe(null, null, null, 40)!!, 0.01)
        // FC → 7,54, serie 15 → 6,5: 0,6 × 7,54 + 0,4 × 6,5 = 7,12
        assertEquals(7.12, estimateStrengthRpe(122, 185, 55, 15)!!, 0.01)
        assertNull(estimateStrengthRpe(null, null, null, null))
    }

    @Test
    fun `forza senza RPE usa la stima, segnata come stimata`() {
        val a = withComputedLoad(item(ActivityKind.STRENGTH, dur = 52 * 60, hr = 122, load = 10), profile)
        assertEquals(LoadBasis.SESSION_RPE, a.loadBasis)
        assertEquals(7.54, a.sessionRpe!!, 0.01)
        assertTrue(a.rpeEstimated && a.loadEstimated)
        assertEquals(44, a.load) // 52 × 7,54 × 0,113
    }

    @Test
    fun `forza senza alcun dato usa l'RPE di riserva`() {
        val a = withComputedLoad(item(ActivityKind.STRENGTH, dur = 3600), LoadProfile())
        assertEquals(CoachConfig.Gym.FALLBACK_RPE, a.sessionRpe!!, 0.0)
        assertEquals(41, a.load) // 60 × 6 × 0,113 = 40,7
    }
}
