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
        val s = status(hrvZ = -1.4, atl = 18.0, ctl = 30.0)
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
        assertEquals("Bassa", hrvStatusLabel(-1.2))
        assertEquals("Sbilanciata", hrvStatusLabel(-0.7))
        assertEquals("Sbilanciata", hrvStatusLabel(1.3))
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
        // Solo uscite tranquille: 95% basso, 5% alto
        val f = loadFocus(listOf(ride(2, 60, IntensitySplit(3420, 180, 0)), ride(9, 60, IntensitySplit(3420, 180, 0))), today)!!
        assertEquals(0.95, f.low, 0.001)
        assertEquals("Mancanza di aerobico alto", f.message)
        assertEquals(120, f.totalLoad)
    }

    @Test
    fun `load focus - bilanciato, senza zone tutto basso, fuori finestra escluso`() {
        val balanced = loadFocus(listOf(ride(1, 100, IntensitySplit(2340, 1080, 180))), today)!! // 65/30/5
        assertEquals("Bilanciato", balanced.message)
        val noZones = loadFocus(listOf(ride(1, 50, null), ride(40, 500, IntensitySplit(0, 3600, 0))), today)!!
        assertEquals(1.0, noZones.low, 0.0)
        assertNull(loadFocus(emptyList(), today))
    }

    @Test
    fun `VO2max stimato dalla potenza - trend e etichetta`() {
        assertEquals(1, vo2Change(46.2, 45.0))
        assertEquals(0, vo2Change(45.5, 45.0))
        assertEquals(-1, vo2Change(43.9, 45.0))
        val s = trainingStatus(hrv(0.0), 50.0, 50.0, 50.0, 350.0, vo2Today = 44.67, vo2Trend = 1, focus = null, vo2Estimated = true)!!
        assertEquals(TrainingState.PRODUCTIVE, s.state)
        assertEquals("≈44,7 ▲ in aumento (stima dalla potenza sui 5')", s.factors.first { it.first == "VO2max" }.second)
        assertTrue(s.vo2Estimated)
    }
}
