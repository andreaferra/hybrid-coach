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

    /**
     * HRV di 181 giorni che oscilla con un ciclo di 14 giorni (le medie settimanali variano, come nella realtà);
     * gli ultimi 7 giorni valgono [last] (null = continua l'oscillazione).
     */
    private fun wavy(mean: Double, last: Double? = null): List<Double?> =
        (0 until 181).map { i ->
            if (last != null && i >= 174) last
            // variazione nella settimana (si annulla su 7 giorni) + variazione lenta delle medie settimanali,
            // centrata sull'ultima settimana (giorno 177) così la media degli ultimi 7 giorni resta [mean]
            else mean + 3 * kotlin.math.sin(2 * Math.PI * i / 7) + 2 * kotlin.math.sin(2 * Math.PI * (i - 177) / 30)
        }

    /** Serie [wavy] con gli ultimi 7 giorni scelti per ottenere uno z vicino a [target]. */
    private fun wavyWithZ(target: Double): List<Double?> =
        generateSequence(45.0) { it - 0.1 }.take(200).map { wavy(45.0, it) }.first { (hrvStatus(it)?.z ?: 0.0) <= target }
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
        assertEquals(0.0, hrvStatus(wavy(45.0))!!.z, 0.3) // oscillazione normale
    }

    @Test
    fun `HRV - deviazione standard delle medie settimanali, piu stretta di quella giornaliera`() {
        val ln = wavy(45.0).map { kotlin.math.ln(it!!) }
        val daily = markerStatus(ln, 0.0, 180)!!
        val weekly = markerStatus(ln, 0.0, 180, weeklySd = true)!!
        assertTrue("giornaliera ${daily.baseline.sd}, settimanale ${weekly.baseline.sd}", weekly.baseline.sd < daily.baseline.sd * 0.6)
        assertEquals(daily.baseline.mean, weekly.baseline.mean, 0.0)
    }

    @Test
    fun `punteggio in base alle deviazioni standard, non al valore grezzo`() {
        assertEquals(75.0, zScoreToPoints(0.0), 0.01)
        assertEquals(40.0, zScoreToPoints(-1.0), 0.01)
        assertEquals(10.0, zScoreToPoints(-3.0), 0.01)
        assertEquals(95.0, zScoreToPoints(1.0), 0.01)
        // Stesso aumento di 3 bpm: pesa di più per chi ha una FC a riposo molto stabile
        val stable = restingHrStatus(steady(55.0, 0.5).withLast(7, 58.0))!!
        val noisy = restingHrStatus(steady(55.0, 3.0).withLast(7, 58.0))!!
        assertTrue(restingHrScore(stable) < restingHrScore(noisy))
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
    fun `giornata riposata - nessuna penalita, punteggio alto`() {
        val r = computeReadiness(
            ReadinessInput(
                sleepLastNight = goodNight, sleepLast3 = listOf(goodNight, goodNight, goodNight),
                hrvSeries = hrvNormal, rhrSeries = rhrNormal, atl = 35.0, ctl = 50.0, recoveryHours = 0.0,
            )
        )!!
        assertTrue("punteggio ${r.score}", r.score >= 85)
        assertEquals(listOf("Sonno stanotte", "Sonno 3 notti", "Tempo di recupero", "HRV", "FC a riposo", "Trend", "Carico", "Forza"), r.components.map { it.name })
    }

    @Test
    fun `penalita - sonno, recupero, HRV e carico`() {
        assertEquals(24.25, sleepPenalty(57.0), 0.01) // 0,97 × 25
        assertEquals(0.0, sleepPenalty(85.0), 0.0)
        assertEquals(6.0, sleep3Penalty(75.0), 0.01) // 0,6 × 10
        assertEquals(7.0, recoveryPenalty(20.0), 0.01)
        assertEquals(40.0, recoveryPenalty(200.0), 0.0) // massimo
        assertEquals(0.0, loadPenalty(60.0, 50.0), 0.0) // 1,2: nessuna penalità
        assertEquals(10.0, loadPenalty(75.0, 50.0), 0.01) // 1,5
        assertEquals(0.0, hrvPenalty(hrvStatus(wavy(45.0))!!), 3.0)
        val low = hrvStatus(wavyWithZ(-1.5))!!
        assertEquals(-1.5, low.z, 0.1)
        assertEquals(34.0, hrvPenalty(low), 2.0) // HRV "bassa" di Garmin
    }

    @Test
    fun `un fattore cattivo non si compensa - la media pesata lo faceva`() {
        // Sonno 42 e HRV bassa con tutto il resto perfetto: la media pesata dava ≈ 65, Garmin 17
        val bad = SleepNightInput(5.5, deviceScore = 42.0)
        val r = computeReadiness(ReadinessInput(sleepLastNight = bad, hrvSeries = wavyWithZ(-1.5), rhrSeries = rhrNormal, atl = 35.0, ctl = 50.0, recoveryHours = 0.0))!!
        assertTrue("punteggio ${r.score}", r.score < 35)
        assertTrue(r.notes.first().startsWith("Pesa di più: sonno stanotte"))
    }

    @Test
    fun `carico basso ma HRV bassa - avviso`() {
        val r = computeReadiness(ReadinessInput(hrvSeries = steady(45.0, 4.0).withLast(7, 37.0), rhrSeries = rhrNormal, atl = 30.0, ctl = 50.0))!!
        assertTrue(r.notes.any { it.startsWith("Carico basso ma recupero incompleto") })
    }

    @Test
    fun `i dati mancanti non tolgono punti`() {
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
    fun `dettaglio hrv in ms con range normale e penalita`() {
        val r = computeReadiness(ReadinessInput(hrvSeries = steady(45.0, 4.0).withLast(7, 39.0), atl = 40.0, ctl = 50.0))!!
        val c = r.components.first { it.name == "HRV" }
        assertTrue(c.detail, c.detail.contains("normale") && c.detail.endsWith("(−${c.penalty})"))
    }

    // ── Tempo di recupero ──

    private fun session(day: Int, h: Int, m: Int, min: Int, load: Int, hr: Int, kind: ActivityKind = ActivityKind.RIDE) = ActivityItem(
        ActivitySource.INTERVALS, kind, java.time.LocalDate.of(2026, 12, day), java.time.LocalDateTime.of(2026, 12, day, h, m),
        "x", min * 60, load = load, avgHr = hr,
    )

    @Test
    fun `tempo di recupero - caso reale 11-12 dicembre come Garmin`() {
        // 11/12: MyWhoosh 10:31 per 119' (carico 98, FC 138) + camminate (FC 92-101, escluse). Garmin il 12 alle 6: 28 h
        val acts = listOf(session(11, 10, 31, 119, 98, 138), session(11, 15, 17, 28, 9, 92, ActivityKind.WALK), session(11, 23, 50, 30, 7, 92, ActivityKind.WALK))
        val h = recoveryHours(acts, java.time.LocalDateTime.of(2026, 12, 12, 6, 0), 170, 55)
        assertEquals(98 * 0.45 - 17.5, h, 0.1) // ≈ 26,6
        // 24 ore dopo: ancora un paio d'ore, poi zero
        assertEquals(2.6, recoveryHours(acts, java.time.LocalDateTime.of(2026, 12, 13, 6, 0), 170, 55), 0.1)
        assertEquals(0.0, recoveryHours(acts, java.time.LocalDateTime.of(2026, 12, 14, 6, 0), 170, 55), 0.0)
    }

    @Test
    fun `tempo di recupero - le sedute si sommano, le attivita future non contano`() {
        val acts = listOf(session(15, 13, 9, 61, 67, 140), session(16, 12, 37, 53, 50, 132))
        val h = recoveryHours(acts, java.time.LocalDateTime.of(2026, 12, 17, 6, 0), 170, 55)
        // 15/12 14:10 → 30,15 h; al 16/12 13:30 ne restano 6,8 + 22,5 = 29,3; alle 6 del 17 ≈ 12,8
        assertEquals(12.8, h, 0.3)
        assertEquals(0.0, recoveryHours(acts, java.time.LocalDateTime.of(2026, 12, 15, 6, 0), 170, 55), 0.0)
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

    /**
     * Confronto reale 12-24/12 (HRV "bassa" per Garmin tutti i giorni) e 27/12/2026 (HRV bilanciata):
     * Garmin Training Readiness, punteggio del sonno, tempo di recupero. Con la media pesata l'app stava in media
     * 22 punti sopra; con la prima taratura il 27 dava 45 invece di 61 (sonno troppo severo).
     */
    @Test
    fun `confronto con Garmin su 14 giorni - errore medio sotto 8, giorni brutti bassi, notte storta non affossa`() {
        // giorno → (Garmin, sonno Garmin, ore di recupero Garmin)
        val g = mapOf(
            10 to Triple(30, 52, 1), 11 to Triple(17, 42, 4), 12 to Triple(1, 40, 28), 13 to Triple(35, 67, 5), 14 to Triple(49, 82, 0),
            15 to Triple(62, 73, 0), 16 to Triple(46, 76, 12), 17 to Triple(33, 63, 8), 18 to Triple(10, 48, 2), 19 to Triple(12, 63, 21),
            20 to Triple(37, 73, 0), 21 to Triple(45, 70, 0), 22 to Triple(53, 75, 0), 23 to Triple(62, 82, 0), 24 to Triple(63, 76, 6),
        )
        val hrvLow = wavyWithZ(-1.5)
        fun app(sleep: Double, sleep3: List<Double>, rec: Double, hrv: List<Double?>) = computeReadiness(
            ReadinessInput(
                sleepLastNight = SleepNightInput(7.0, deviceScore = sleep),
                sleepLast3 = sleep3.map { SleepNightInput(7.0, deviceScore = it) },
                hrvSeries = hrv, rhrSeries = rhrNormal, atl = 47.0, ctl = 42.0, recoveryHours = rec,
            )
        )!!.score
        val errors = (12..24).map { d ->
            val (garmin, sleep, rec) = g.getValue(d)
            val score = app(sleep.toDouble(), (0..2).map { g.getValue(d - it).second.toDouble() }, rec.toDouble(), hrvLow)
            if (garmin < 20) assertTrue("giorno $d: app $score, Garmin $garmin", score < 25)
            (score - garmin).toDouble()
        }.toMutableList()
        // 27/12: sonno 57 ("scarso"), 3 notti ≈ 63, recupero 5 h, HRV bilanciata → Garmin 61
        val today = app(57.0, listOf(57.0, 66.0, 66.0), 5.0, wavy(45.0))
        assertTrue("27/12: app $today, Garmin 61", today in 54..68)
        errors += (today - 61).toDouble()
        val mae = errors.map { kotlin.math.abs(it) }.average()
        assertTrue("errore medio $mae, scarti $errors", mae < 8)
        assertTrue("nessuno spostamento sistematico: media ${errors.average()}", kotlin.math.abs(errors.average()) < 5)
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
