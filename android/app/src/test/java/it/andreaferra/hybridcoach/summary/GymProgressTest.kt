package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.data.GymEntry
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class GymProgressTest {

    private val d = LocalDate.of(2026, 12, 8) // martedì

    private fun e(daysAgo: Long, name: String, sets: Int, reps: Int, kg: Double?) =
        GymEntry(epochDay = d.minusDays(daysAgo).toEpochDay(), exercise = name, sets = sets, reps = reps, weightKg = kg)

    @Test
    fun `massimale stimato con Epley`() {
        assertEquals(100.0, estimated1Rm(100.0, 1), 0.01)
        assertEquals(120.0, estimated1Rm(100.0, 6), 0.01)
    }

    @Test
    fun `nomi esercizi senza doppioni di maiuscole, dal piu recente`() {
        val names = exerciseNames(listOf(e(10, "squat", 4, 6, 90.0), e(1, "Squat ", 4, 6, 100.0), e(3, "Stacco", 3, 5, 120.0)))
        assertEquals(listOf("Squat", "Stacco"), names)
    }

    @Test
    fun `progressi per giorno con massimo, 1RM e volume`() {
        val entries = listOf(
            e(7, "Squat", 4, 6, 90.0),
            e(0, "Squat", 3, 5, 100.0),
            e(0, "squat", 1, 3, 105.0),
            e(0, "Panca", 3, 8, 60.0),
            e(0, "Squat", 3, 10, null), // corpo libero: escluso
        )
        val p = exerciseProgress(entries, "SQUAT")
        assertEquals(2, p.size)
        assertEquals(d.minusDays(7), p[0].date)
        assertEquals(105.0, p[1].maxWeightKg, 0.01)
        assertEquals(116.67, p[1].best1RmKg, 0.01) // 100 × (1 + 5/30)
        assertEquals(3 * 5 * 100.0 + 1 * 3 * 105.0, p[1].volumeKg, 0.01)
    }

    @Test
    fun `volume settimanale da lunedi a domenica`() {
        val v = weeklyVolume(listOf(e(1, "Squat", 1, 10, 100.0), e(2, "Squat", 1, 10, 50.0)), d, weeks = 2)
        // d è martedì: ieri (lunedì) in questa settimana, l'altro ieri (domenica) nella precedente
        assertEquals(listOf(500.0, 1000.0), v.map { it.second })
        assertEquals(LocalDate.of(2026, 12, 7), v[1].first)
    }
}
