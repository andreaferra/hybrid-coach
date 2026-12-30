package it.andreaferra.hybridcoach.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class TrainingStatusTest {

    private val today = LocalDate.of(2026, 12, 10)

    /** Stato HRV con una media 7 gg a [z] deviazioni standard dalla baseline. */
    private fun hrv(z: Double) = MarkerStatus(today = null, recent = kotlin.math.ln(45.0) + z * 0.1, baseline = Baseline(kotlin.math.ln(45.0), 0.1, 60), z = z, previous = null, trendZ = null)

    private fun status(hrvZ: Double? = 0.0, atl: Double = 50.0, ctl: Double = 50.0, ctlBefore: Double? = 50.0, vo2Trend: Int? = 0) =
        trainingStatus(hrvZ?.let { hrv(it) }, atl, ctl, ctlBefore, acute7 = atl * 7, vo2Today = 46.0, vo2Trend = vo2Trend, focus = null)!!

    @Test
    fun `caso reale 10 dicembre - carico basso e HRV bassa = Sbilanciato come Garmin`() {
        val s = status(hrvZ = -1.7, atl = 18.0, ctl = 30.0) // HRV "Bassa" sotto −1,5 DS settimanali
        assertEquals(TrainingState.STRAINED, s.state)
        assertTrue(s.reason.startsWith("Il carico recente è stato leggero"))
        assertTrue(s.factors.first { it.first == "Stato HRV" }.second.endsWith("Bassa"))
        assertTrue(s.factors.first { it.first == "Carico acuto" }.second.contains("Basso"))
    }

    @Test
    fun `stati in base a carico e VO2max`() {
        assertEquals(TrainingState.OVERREACHING, status(atl = 80.0).state)
        assertEquals(TrainingState.RECOVERY, status(atl = 35.0).state)
        assertEquals(TrainingState.DETRAINING, status(atl = 25.0, ctl = 35.0, ctlBefore = 50.0).state)
        assertEquals(TrainingState.PEAKING, status(atl = 45.0, ctl = 50.0, ctlBefore = 45.0).state)
        assertEquals(TrainingState.PRODUCTIVE, status(vo2Trend = 1).state)
        assertEquals(TrainingState.UNPRODUCTIVE, status(vo2Trend = -1).state)
        assertEquals(TrainingState.MAINTAINING, status(vo2Trend = 0).state)
        val noVo2 = status(vo2Trend = null)
        assertEquals(TrainingState.MAINTAINING, noVo2.state)
        assertTrue(noVo2.withoutVo2max)
    }

    @Test
    fun `stato HRV e carico acuto`() {
        assertEquals("Bassa", hrvStatusLabel(-1.7))
        assertEquals("Sbilanciata", hrvStatusLabel(-1.2))
        assertEquals("Sbilanciata", hrvStatusLabel(1.7))
        assertEquals("Bilanciata", hrvStatusLabel(1.0)) // 37 ms in un range 31-37: Garmin "Bilanciato"
        assertEquals("Bilanciata", hrvStatusLabel(-0.7))
        assertEquals("Bilanciata", hrvStatusLabel(0.2))
        assertEquals("Basso", acuteLoadLabel(0.6))
        assertEquals("Ottimale", acuteLoadLabel(1.0))
        assertEquals("Alto", acuteLoadLabel(1.4))
        assertEquals("Molto alto", acuteLoadLabel(1.6))
        assertNull(trainingStatus(null, 2.0, 3.0, null, 10.0, null, null, null)) // forma troppo bassa
    }

    @Test
    fun `trend VO2max - ultimi 7 giorni contro 4-5 settimane fa`() {
        val byDay = mapOf(today to 47.0, today.minusDays(3) to 47.0, today.minusDays(30) to 45.0)
        assertEquals(1, vo2maxTrend(byDay, today))
        assertEquals(0, vo2maxTrend(mapOf(today to 46.0, today.minusDays(29) to 46.0), today))
        assertEquals(-1, vo2maxTrend(mapOf(today to 44.0, today.minusDays(29) to 46.0), today))
        assertNull(vo2maxTrend(mapOf(today to 46.0), today))
    }

    private fun ride(daysAgo: Long, load: Int, zones: IntensitySplit?) = ActivityItem(
        ActivitySource.INTERVALS, ActivityKind.RIDE, today.minusDays(daysAgo), LocalDateTime.of(today.minusDays(daysAgo), java.time.LocalTime.of(7, 0)),
        "Uscita", 3600, load = load, zones = zones,
    )

    @Test
    fun `load focus - mancanza di aerobico alto come Garmin`() {
        // Solo uscite tranquille (5% del tempo in Z3): beneficio "Base", tutto aerobico basso come Garmin
        val f = loadFocus(listOf(ride(2, 60, IntensitySplit(3420, 180, 0)), ride(9, 60, IntensitySplit(3420, 180, 0))), today)!!
        assertEquals(1.0, f.low, 0.001)
        assertEquals("Mancanza di aerobico alto", f.message)
        assertEquals(120, f.totalLoad)
    }

    @Test
    fun `load focus - bilanciato, senza zone tutto basso, fuori finestra escluso`() {
        // Un fondo (40), un medio (50) e delle ripetute (10): 40/50/10 dentro i range di Garmin (20-55 / 45-75 / 3-30)
        val balanced = loadFocus(listOf(
            ride(1, 40, IntensitySplit(3600, 0, 0)),
            ride(2, 50, IntensitySplit(1800, 1800, 0)),
            ride(3, 10, IntensitySplit(2400, 600, 600)),
        ), today)!!
        assertEquals("Bilanciato", balanced.message)
        val noZones = loadFocus(listOf(ride(1, 50, null), ride(40, 500, IntensitySplit(0, 3600, 0))), today)!!
        assertEquals(1.0, noZones.low, 0.0)
        assertNull(loadFocus(emptyList(), today))
    }

    @Test
    fun `VO2max Garmin - vale l'ultimo valore noto, trend solo con due letture diverse`() {
        val byDay = mapOf(today.minusDays(12) to 46.0)
        assertEquals(today.minusDays(12) to 46.0, lastKnownVo2max(byDay, today))
        assertNull(lastKnownVo2max(mapOf(today.minusDays(91) to 46.0), today)) // troppo vecchio
        // una sola lettura: oggi e 28 giorni fa "vedono" la stessa → trend non valutabile, non "stabile"
        assertNull(garminVo2Trend(mapOf(today.minusDays(40) to 46.0), today))
        assertEquals(1, garminVo2Trend(mapOf(today.minusDays(50) to 45.0, today.minusDays(3) to 46.0), today))
        assertEquals(0, garminVo2Trend(mapOf(today.minusDays(50) to 46.0, today.minusDays(3) to 46.0), today))
    }

    private fun steadyRide(daysAgo: Long, watts: Int, hr: Int) = ActivityItem(
        ActivitySource.MYWHOOSH, ActivityKind.RIDE, today.minusDays(daysAgo), LocalDateTime.of(today.minusDays(daysAgo), java.time.LocalTime.of(6, 30)),
        "MyWhoosh", 3600, avgW = watts, normalizedW = watts + 5, avgHr = hr,
    )

    @Test
    fun `VO2max da FC e potenza di un'uscita regolare`() {
        // 86 kg, 160 W → VO2 27,1; FC 130 con riposo 55 e max 185 → %HRR 0,577 → VO2max ≈ 44,4
        assertEquals(44.4, vo2maxFromRide(steadyRide(1, 160, 130), 86.0, 185, 55)!!, 0.1)
        assertNull(vo2maxFromRide(steadyRide(1, 160, 70), 86.0, 185, 55)) // FC troppo bassa: relazione non affidabile
        assertNull(vo2maxFromRide(steadyRide(1, 160, 130).copy(durationSec = 600), 86.0, 185, 55)) // troppo corta
        assertNull(vo2maxFromRide(steadyRide(1, 160, 130).copy(normalizedW = 220), 86.0, 185, 55)) // troppo irregolare
        assertNull(vo2maxFromRide(steadyRide(1, 160, 130), null, 185, 55))
    }

    @Test
    fun `trend stimato - mediana 4 settimane contro le 4 prima, robusto a un'uscita anomala`() {
        val rides = listOf(
            steadyRide(40, 160, 132), steadyRide(35, 160, 131), steadyRide(30, 160, 133), // prima: FC più alta a parità di watt
            steadyRide(10, 160, 124), steadyRide(6, 160, 125), steadyRide(2, 160, 90), // dopo: FC più bassa; l'ultima anomala
        )
        val (now, trend) = estimatedVo2Trend(rides, today, 86.0, 185, 55)!!
        assertTrue("stima $now", now in 45.0..60.0)
        assertEquals(1, trend)
        assertNull(estimatedVo2Trend(rides.take(1), today, 86.0, 185, 55)) // una sola uscita: niente stima
    }

    @Test
    fun `VO2max - etichetta con data Garmin o trend stimato`() {
        val s = trainingStatus(hrv(0.0), 50.0, 50.0, 50.0, 350.0, vo2Today = 46.0, vo2Trend = 1, focus = null, vo2Estimated = true, vo2Date = today.minusDays(12))!!
        assertEquals(TrainingState.PRODUCTIVE, s.state)
        assertEquals("46 ▲ in aumento (Garmin, 28/11) (trend stimato da FC e potenza)", s.factors.first { it.first == "VO2max" }.second)
    }
}
