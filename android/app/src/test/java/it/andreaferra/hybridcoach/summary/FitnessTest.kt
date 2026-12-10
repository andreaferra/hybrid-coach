package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.data.GymEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FitnessTest {

    private val today = LocalDate.of(2026, 12, 10)

    // ── Palestra ──

    private fun entry(daysAgo: Long, exercise: String, kg: Double?, reps: Int) =
        GymEntry(epochDay = today.minusDays(daysAgo).toEpochDay(), exercise = exercise, sets = 4, reps = reps, weightKg = kg)

    @Test
    fun `1RM stimati solo con peso e al massimo 12 ripetizioni`() {
        val samples = liftSamplesFromGym(listOf(entry(1, "Squat", 100.0, 6), entry(1, "Plank", null, 1), entry(1, "Curl", 10.0, 20)))
        assertEquals(1, samples.size)
        assertEquals(120.0, samples[0].e1rmKg, 0.01) // 100 × (1 + 6/30)
    }

    @Test
    fun `progressi - miglior 1RM delle ultime 4 settimane contro le 4 prima, in media`() {
        val samples = liftSamplesFromGym(
            listOf(
                entry(40, "Squat", 100.0, 5), entry(5, "squat ", 105.0, 5), // +5%
                entry(35, "Panca", 80.0, 5), entry(3, "Panca", 80.0, 5), // 0%
                entry(2, "Stacco", 140.0, 3), // solo nella finestra recente: non conta
                entry(70, "Rematore", 60.0, 8), // fuori da entrambe le finestre
            )
        )
        val p = strengthProgress(samples, today)!!
        assertEquals(2, p.exercises)
        assertEquals(0.025, p.change, 0.0001)
        assertEquals("Squat", p.bestExercise)
        assertEquals(0.05, p.bestChange, 0.0001)
        assertNull(strengthProgress(liftSamplesFromGym(listOf(entry(2, "Stacco", 140.0, 3))), today))
    }

    @Test
    fun `palestra - costanza e progressi`() {
        assertEquals(65.0, strengthCtlScore(14.0), 0.01) // due sedute standard a settimana
        assertEquals(60.0, progressScore(0.0), 0.01)
        assertEquals(80.0, progressScore(0.05), 0.01)
        // 0,6 × 65 + 0,4 × 80 = 71
        val f = strengthFitness(14.0, StrengthProgress(0.05, 3, "Squat", 0.08))
        assertEquals(71, f.score)
        assertTrue(f.components[1].detail, f.components[1].detail.contains("+5% su 3 esercizi (meglio: Squat +8%)"))
        // senza progressi misurabili conta solo la costanza
        assertEquals(65, strengthFitness(14.0, null).score)
        assertEquals(-20, strengthFitness(8.0, null, ctlBefore = 14.0).trend) // 45 − 65
    }

    // ── CTL per disciplina ──

    @Test
    fun `CTL aerobica e di forza separate nella serie del carico`() {
        val d = today.minusDays(1)
        val daily = mapOf(d to DayLoad(d, 80.0, 40.0))
        val p = loadSeries(daily, d, d, seedEnduranceCtl = 30.0, seedStrengthCtl = 10.0).single()
        val k = 1 - kotlin.math.exp(-1 / 42.0)
        assertEquals(30 + (80 - 30) * k, p.enduranceCtl, 0.001)
        assertEquals(10 + (40 - 10) * k, p.strengthCtl, 0.001)
    }

    @Test
    fun `punto di partenza della CTL = media giornaliera del periodo`() {
        val from = today.minusDays(9)
        val daily = mapOf(today.minusDays(2) to DayLoad(today.minusDays(2), 50.0, 30.0), today to DayLoad(today, 50.0, 0.0))
        assertEquals(10.0, steadyCtlSeed(daily, from, today) { it.endurance }, 0.001) // 100 / 10 giorni
        assertEquals(3.0, steadyCtlSeed(daily, from, today) { it.strength }, 0.001)
    }
}
