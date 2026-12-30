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
    fun `tutto il carico nella fascia del beneficio principale, come Garmin`() {
        assertEquals(ZoneBand.LOW, primaryBand(IntensitySplit(3420, 180, 0)))       // 5% in Z3: Base
        assertEquals(ZoneBand.HIGH, primaryBand(IntensitySplit(2700, 900, 0)))      // 25% in Z3-4: Tempo
        assertEquals(ZoneBand.HIGH, primaryBand(IntensitySplit(2400, 1080, 120)))   // 2' sopra soglia: troppo poco per anaerobico
        assertEquals(ZoneBand.ANAEROBIC, primaryBand(IntensitySplit(2400, 600, 600))) // 10' sopra soglia (17%)
        assertEquals(ZoneBand.LOW, primaryBand(null))
        assertEquals(Triple(0.0, 100.0, 0.0), bandLoads(100.0, IntensitySplit(1800, 1800, 0)))
        assertEquals(Triple(70.0, 0.0, 0.0), bandLoads(70.0, null))
    }

    @Test
    fun `beneficio dalla FC, non dalla potenza - come Garmin`() {
        // Per i watt fondo (Z2), per il cuore medio: Garmin dice "Tempo", e così l'app
        val r = ride(1, 60, IntensitySplit(3600, 0, 0)).copy(hrZones = IntensitySplit(1800, 1800, 0))
        assertEquals(ZoneBand.HIGH, r.benefit)
        assertEquals(60, zoneTargets(listOf(r), today, 30.0)!!.bands[1].load)
        // Senza zone FC dalla fonte: stima dalla FC media (85% della FC max = alta)
        val est = withZones(ride(1, 60, IntensitySplit(3600, 0, 0)).copy(avgHr = 153), maxHr = 180, ftpW = null)
        assertEquals(ZoneBand.HIGH, est.benefit)
        assertEquals(ZoneBand.LOW, primaryBand(est.zones)) // le zone di potenza restano quelle
    }

    @Test
    fun `anaerobico dai watt - le ripetute brevi che la FC non vede`() {
        // 8×1' al 120% FTP: per i watt 8' sopra soglia (13%), per il cuore quasi nulla in Z5
        val r = ride(1, 70, IntensitySplit(2800, 320, 480)).copy(
            powerZones = IntensitySplit(2800, 320, 480),
            hrZones = IntensitySplit(2400, 1140, 60),
        )
        assertEquals(ZoneBand.ANAEROBIC, r.benefit)
        assertEquals(70, zoneTargets(listOf(r), today, 30.0)!!.bands[2].load)
        // Senza potenza decide la FC
        assertEquals(ZoneBand.HIGH, r.copy(powerZones = null, zones = r.hrZones).benefit)
    }

    @Test
    fun `tarato su Garmin 3-30 dicembre - palestra dentro, camminate fuori, alto da FC media 80 per cento`() {
        fun bike(d: Long, load: Int, hr: Int) = withZones(ride(d, load, null).copy(avgHr = hr), maxHr = 170, ftpW = 180)
        // Garmin: Tempo 11/12 (FC 138), 15/12 (140), 18/12 (136); Base 30/12 (134), MTB 16/12 (132); Recupero 22/12 (115)
        assertEquals(ZoneBand.HIGH, bike(1, 109, 138).benefit)
        assertEquals(ZoneBand.HIGH, bike(1, 74, 140).benefit)
        assertEquals(ZoneBand.HIGH, bike(1, 92, 136).benefit)
        assertEquals(ZoneBand.LOW, bike(1, 78, 134).benefit)
        assertEquals(ZoneBand.LOW, bike(1, 17, 115).benefit)
        // Palestra: Base, anaerobica se RPE ≥ 7 (20/12); camminata esclusa
        val gym = ride(2, 35, null).copy(kind = ActivityKind.STRENGTH, sessionRpe = 5.5)
        val hardGym = ride(3, 29, null).copy(kind = ActivityKind.STRENGTH, sessionRpe = 7.2)
        val walk = ride(4, 20, null).copy(kind = ActivityKind.WALK)
        val t = zoneTargets(listOf(bike(1, 92, 136), gym, hardGym, walk), today, 30.0)!!
        assertEquals(listOf(35, 92, 29), t.bands.map { it.load })
        assertEquals(156, t.total)
    }

    @Test
    fun `con la FC di soglia di Garmin (SAFC 158) - Tempo dall'85,5 per cento della soglia`() {
        fun bike(hr: Int) = withZones(ride(1, 70, null).copy(avgHr = hr), maxHr = 177, ftpW = 185, thresholdHr = 158).benefit
        assertEquals(ZoneBand.HIGH, bike(136)) // 18/12, Tempo per Garmin
        assertEquals(ZoneBand.HIGH, bike(140)) // 15/12
        assertEquals(ZoneBand.LOW, bike(134))  // 30/12, Base
        assertEquals(ZoneBand.LOW, bike(132))  // 16/12, Base
        // Con FC max 177 senza soglia l'80% (142) avrebbe messo tutto in Base: per questo serve la soglia
        assertEquals(ZoneBand.LOW, withZones(ride(1, 70, null).copy(avgHr = 138), maxHr = 177, ftpW = 185).benefit)
    }

    @Test
    fun `uscita senza carico della fonte - conta con la stima`() {
        val noLoad = ride(1, 0, null).copy(load = null) // 1 h di bici: 55 punti stimati
        val t = zoneTargets(listOf(noLoad), today, 30.0)!!
        assertEquals(55, t.bands[0].load)
    }

    @Test
    fun `range dalle 4 settimane e dalla forma - CTL 50`() {
        val t = zoneTargets(emptyList(), today, 50.0)!!
        // 4 settimane: 1400-1680 punti; bassa 20-55%, alta 45-75%, anaerobica 2-30%
        assertEquals(1400, t.totalMin)
        assertEquals(1680, t.totalMax)
        assertEquals(listOf(280 to 924, 630 to 1260, 28 to 504), t.bands.map { it.minLoad to it.maxLoad })
        // Mancano 630 punti di alta = 7 h 52 min a 80 punti all'ora
        assertEquals(630 * 3600 / 80, t.bands[1].missingSec)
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
    fun `tutto nel range, eccesso di anaerobica, camminata esclusa`() {
        // Range = quote del carico fatto (700): bassa 140-385, alta 315-525, anaerobica 21-210
        val ok = listOf(ride(1, 300, IntensitySplit(2880, 0, 0)), ride(3, 350, IntensitySplit(0, 3600, 0)), ride(5, 50, IntensitySplit(0, 0, 600)))
        val t = zoneTargets(ok + ride(2, 500, null, ActivityKind.WALK), today, 20.0)!!
        assertTrue(t.bands.all { it.reached })
        assertEquals("Allenamento equilibrato: tutte e tre le zone nel range.", t.message)
        val tooHard = zoneTargets(ok + ride(6, 400, IntensitySplit(0, 0, 3600)), today, 20.0)!!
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
