package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.health.StageMinutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

class ReadinessTest {

    /** 61 giorni (60 di baseline + oggi) che alternano due valori: media [mean], scarto ±[delta]. */
    private fun steady(mean: Double, delta: Double, days: Int = 61): List<Double?> =
        (0 until days).map { if (it % 2 == 0) mean - delta else mean + delta }

    /** Sostituisce gli ultimi [n] giorni con [value]. */
    private fun List<Double?>.withLast(n: Int, value: Double) = dropLast(n) + List(n) { value }

    private val hrvNormal = steady(50.0, 5.0)
    private val rhrNormal = steady(55.0, 1.5)

    // ── Baseline e z-score ──

    @Test
    fun `baseline - media e deviazione standard, minimo di valori`() {
        val b = baselineOf(listOf(1.0, 2.0, 3.0, 4.0), minValues = 4, minSd = 0.0)!!
        assertEquals(2.5, b.mean, 1e-9)
        assertEquals(1.291, b.sd, 0.001)
        assertNull(baselineOf(listOf(1.0, 2.0), minValues = 4, minSd = 0.0))
        assertEquals(0.5, baselineOf(listOf(3.0, 3.0, 3.0), 3, 0.5)!!.sd, 0.0) // DS minima
    }

    @Test
    fun `hrv su scala logaritmica - media 7 gg contro baseline 60 gg`() {
        val s = hrvStatus(hrvNormal)!!
        // baseline = media di ln(45) e ln(55), non ln(50)
        assertEquals((ln(45.0) + ln(55.0)) / 2, s.baseline.mean, 0.01)
        assertEquals(60, s.baseline.n)
        assertEquals(0.0, s.z, 0.3) // oscillazione normale
    }

    @Test
    fun `punteggio in base alle deviazioni standard, non al valore grezzo`() {
        assertEquals(75.0, zScoreToPoints(0.0), 0.01)
        assertEquals(40.0, zScoreToPoints(-1.0), 0.01)
        assertEquals(10.0, zScoreToPoints(-3.0), 0.01)
        assertEquals(95.0, zScoreToPoints(1.0), 0.01)
        // Stesso calo del 10% in ms: pesa di più per chi ha un HRV molto stabile
        val stable = hrvStatus(steady(50.0, 1.0).withLast(7, 45.0))!!
        val noisy = hrvStatus(steady(50.0, 8.0).withLast(7, 45.0))!!
        assertTrue(hrvScore(stable) < hrvScore(noisy))
    }

    @Test
    fun `fc a riposo invertita - piu alta della baseline abbassa il punteggio`() {
        val high = restingHrStatus(rhrNormal.withLast(7, 58.0))!!
        assertTrue(high.z > 1)
        assertTrue(restingHrScore(high) < 40)
        val low = restingHrStatus(rhrNormal.withLast(7, 53.0))!!
        assertTrue(restingHrScore(low) > 75)
    }

    @Test
    fun `senza baseline sufficiente o pochi giorni recenti niente punteggio`() {
        assertNull(hrvStatus(steady(50.0, 5.0, days = 10)))
        assertNull(hrvStatus(hrvNormal.dropLast(7) + List(7) { null }))
    }

    // ── Trend ──

    @Test
    fun `trend - calo progressivo pesa anche se oggi il valore e nella norma`() {
        // Ultimi 7 giorni a 44 ms (oggi compreso), i 28 prima intorno a 50
        val falling = hrvStatus(hrvNormal.withLast(7, 44.0))!!
        assertTrue(falling.trendZ!! < -0.5)
        assertTrue(trendScore(falling, null)!! < 60)
        // Stabile: trend ~80
        assertEquals(80.0, trendScore(hrvStatus(hrvNormal), restingHrStatus(rhrNormal))!!, 10.0)
        // FC che sale = trend negativo
        assertTrue(trendScore(null, restingHrStatus(rhrNormal.withLast(7, 57.5)))!! < 50)
        assertNull(trendScore(null, null))
    }

    // ── Sonno ──

    @Test
    fun `sonno - durata rispetto al bisogno configurabile`() {
        assertEquals(100.0, sleepDurationScore(7.5, 7.5), 0.01)
        assertEquals(50.0, sleepDurationScore(6.0, 7.5), 0.01) // 80%
        assertEquals(0.0, sleepDurationScore(4.0, 7.5), 0.01)
        assertEquals(50.0, sleepDurationScore(6.4, 8.0), 0.01) // bisogno 8 h
    }

    @Test
    fun `sonno - fasi mancanti o REM zero sono dati mancanti, non zero`() {
        val noStages = nightSleepScore(SleepNightInput(7.5), 7.5)
        assertEquals(100.0, noStages.score, 0.01)
        assertNull(noStages.deep)
        // Solo sonno "generico" (other): come senza fasi
        assertNull(nightSleepScore(SleepNightInput(7.5, StageMinutes(other = 450)), 7.5).deep)
        // REM = 0: escluso, non conta come 0
        val noRem = nightSleepScore(SleepNightInput(7.5, StageMinutes(deep = 80, light = 370, awake = 20)), 7.5)
        assertNull(noRem.rem)
        assertNotNull(noRem.deep)
        assertTrue(noRem.score > 90)
    }

    @Test
    fun `sonno - profondo sotto i 40 minuti penalizza forte`() {
        val good = nightSleepScore(SleepNightInput(7.5, StageMinutes(deep = 80, light = 260, rem = 110, awake = 20)), 7.5)
        val lowDeep = nightSleepScore(SleepNightInput(7.5, StageMinutes(deep = 25, light = 315, rem = 110, awake = 20)), 7.5)
        assertTrue(good.score > 95)
        assertTrue("profondo 25': ${lowDeep.score}", lowDeep.score <= CoachConfig.Sleep.DEEP_CAP_SCORE)
    }

    @Test
    fun `sonno - efficienza e REM entrano nel punteggio`() {
        val restless = nightSleepScore(SleepNightInput(7.5, StageMinutes(deep = 70, light = 300, rem = 80, awake = 110)), 7.5)
        assertTrue(restless.efficiency!! < 50) // 450 / 560 = 80%
        assertTrue(restless.score < 90)
    }

    // ── Forza ──

    @Test
    fun `forza - giorni consecutivi e carico della seduta`() {
        val std = CoachConfig.Readiness.STRENGTH_REFERENCE_LOAD // 60' a RPE 7
        assertEquals(100.0, strengthScore(emptyList()), 0.01)
        assertEquals(55.0, strengthScore(listOf(std)), 0.5) // −15 −30
        assertEquals(85.0, strengthScore(listOf(0.0, std)), 0.5) // solo l'altro ieri: −15 di carico
        assertTrue(strengthScore(listOf(std / 3)) > strengthScore(listOf(std))) // seduta leggera pesa meno
        assertEquals(3, strengthStreak(listOf(std, std, std, 0.0, std)))
        assertTrue("3 giorni di fila", strengthScore(listOf(std, std, std)) <= 15)
    }

    // ── Punteggio complessivo e regole ──

    private val goodNight = SleepNightInput(8.0, StageMinutes(deep = 85, light = 270, rem = 110, awake = 15))

    @Test
    fun `giornata riposata da punteggio alto`() {
        val r = computeReadiness(
            ReadinessInput(
                sleepLastNight = goodNight, sleepLast3 = listOf(goodNight, goodNight, goodNight),
                hrvSeries = hrvNormal, rhrSeries = rhrNormal, atl = 35.0, ctl = 50.0,
            )
        )!!
        assertTrue("punteggio ${r.score}", r.score >= 75)
        assertTrue(r.notes.isEmpty())
        assertEquals(listOf("Sonno stanotte", "Sonno 3 notti", "HRV", "FC a riposo", "Trend", "Carico", "Forza"), r.components.map { it.name })
    }

    @Test
    fun `regola di blocco - hrv sotto e fc sopra la baseline limitano a 55 anche con carico fresco`() {
        val r = computeReadiness(
            ReadinessInput(
                sleepLastNight = goodNight, sleepLast3 = listOf(goodNight, goodNight),
                hrvSeries = hrvNormal.withLast(1, 38.0), rhrSeries = rhrNormal.withLast(1, 60.0),
                atl = 20.0, ctl = 50.0, // TSB +30: carico molto fresco
            )
        )!!
        assertTrue(isRecoveryBlocked(hrvStatus(hrvNormal.withLast(1, 38.0)), restingHrStatus(rhrNormal.withLast(1, 60.0))))
        assertEquals(55, r.score)
        assertTrue(r.capped)
        assertTrue(r.notes.first().contains("55"))
    }

    @Test
    fun `niente blocco se solo uno dei due e fuori norma`() {
        assertFalse(isRecoveryBlocked(hrvStatus(hrvNormal.withLast(1, 38.0)), restingHrStatus(rhrNormal)))
    }

    @Test
    fun `carico fresco ma fisiologia scarsa - avviso e Carico ridotto`() {
        val r = computeReadiness(
            ReadinessInput(
                hrvSeries = hrvNormal.withLast(7, 40.0), rhrSeries = rhrNormal.withLast(7, 58.0),
                atl = 30.0, ctl = 50.0, // rapporto 0,6 → 100 di carico
            )
        )!!
        val load = r.components.first { it.name == "Carico" }
        assertTrue("carico ${load.score}", load.score < 70)
        assertTrue(load.detail.contains("ridotto da 100"))
        assertTrue(r.notes.any { it.startsWith("Carico basso ma recupero incompleto") })
    }

    @Test
    fun `carico e fatica - rapporto ATL su CTL`() {
        assertEquals(100.0, loadScore(30.0, 50.0)!!, 0.01)
        assertEquals(80.0, loadScore(50.0, 50.0)!!, 0.01)
        assertEquals(40.0, loadScore(65.0, 50.0)!!, 0.01)
        assertNull(loadScore(3.0, 2.0))
    }

    @Test
    fun `i dati mancanti non contano e i pesi si ridistribuiscono`() {
        val r = computeReadiness(ReadinessInput(sleepLastNight = SleepNightInput(8.0), atl = 40.0, ctl = 50.0))!!
        assertEquals(listOf("Sonno stanotte", "Carico", "Forza"), r.components.map { it.name })
        assertEquals(100, r.score)
    }

    @Test
    fun `con un solo dato non c'e punteggio`() {
        assertNull(computeReadiness(ReadinessInput(strengthLoads = listOf(40.0))))
        assertNull(computeReadiness(ReadinessInput()))
    }

    @Test
    fun `dettaglio hrv in ms con range normale`() {
        val r = computeReadiness(ReadinessInput(hrvSeries = hrvNormal, atl = 40.0, ctl = 50.0))!!
        val d = r.components.first { it.name == "HRV" }.detail
        assertTrue(d, d.contains("base ${exp((ln(45.0) + ln(55.0)) / 2).roundToInt()}") && d.contains("normale"))
    }

    @Test
    fun `fasce come Garmin`() {
        assertEquals("Ottima", readinessLevel(96))
        assertEquals("Alta", readinessLevel(80))
        assertEquals("Moderata", readinessLevel(60))
        assertEquals("Bassa", readinessLevel(30))
        assertEquals("Scarsa", readinessLevel(10))
        assertEquals("Scarsa", readinessLevel(0))
        assertEquals("Ottima", readinessLevel(100))
    }

    @Test
    fun `le fasce coprono 0-100 senza buchi`() {
        (0..100).forEach { readinessBand(it) }
        READINESS_BANDS.zipWithNext().forEach { (a, b) -> assertEquals(a.max + 1, b.min) }
    }

    // ── Allineamento con Garmin ──

    @Test
    fun `sonno - se c'e il punteggio dell'orologio si usa quello`() {
        val n = SleepNightInput(7.5, StageMinutes(deep = 80, light = 260, rem = 110, awake = 20), deviceScore = 52.0)
        assertEquals(52.0, nightSleepScore(n, 7.5).score, 0.0)
    }

    @Test
    fun `fattori limitanti - tetto dal peggiore, meno 15 per ogni altro rosso`() {
        fun comp(name: String, score: Int) = ReadinessComponent(name, score, 0.1, "")
        assertNull(limitingCap(listOf(comp("HRV", 60), comp("Carico", 10)))) // il carico non limita
        assertEquals(45, limitingCap(listOf(comp("HRV", 25), comp("Sonno stanotte", 70)))!!.first)
        assertEquals(30, limitingCap(listOf(comp("HRV", 25), comp("Sonno stanotte", 52)))!!.first)
    }

    @Test
    fun `caso reale 10 dicembre - sonno Garmin 52 e HRV bassa con carico basso danno circa 29 come Garmin`() {
        val night = SleepNightInput(6.8, deviceScore = 52.0)
        val hrv = steady(45.0, 4.0).withLast(7, 39.0)
        val r = computeReadiness(
            ReadinessInput(
                sleepLastNight = night, sleepLast3 = listOf(night, SleepNightInput(7.0, deviceScore = 65.0), SleepNightInput(7.2, deviceScore = 70.0)),
                hrvSeries = hrv, rhrSeries = rhrNormal, atl = 30.0, ctl = 50.0, // carico acuto basso
            )
        )!!
        val hrvScore = r.components.first { it.name == "HRV" }.score
        assertTrue("HRV $hrvScore", hrvScore < 40)
        assertTrue("prontezza ${r.score}", r.score in 20..35) // Garmin: 29
        assertTrue(r.notes.any { it.startsWith("Limitata a") })
    }

    @Test
    fun `HRV da una sola fonte - Intervals se basta, altrimenti Health Connect, mai mescolate`() {
        val d0 = java.time.LocalDate.of(2026, 12, 1)
        val intervals = (0L until 20L).associate { d0.plusDays(it) to 40.0 }
        val hc = (0L until 30L).associate { d0.plusDays(it) to 80.0 }
        assertEquals(intervals, singleSourceHrv(intervals, hc)) // i giorni senza Intervals restano vuoti, non presi da HC
        assertEquals(hc, singleSourceHrv(intervals.entries.take(5).associate { it.toPair() }, hc))
        assertEquals(intervals, singleSourceHrv(intervals, emptyMap()))
    }
}
