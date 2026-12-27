package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.data.GymEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class DailyLoadTest {

    private val d = LocalDate.of(2026, 12, 8)

    private fun act(kind: ActivityKind, min: Int, load: Int? = null) =
        ActivityItem(ActivitySource.INTERVALS, kind, d, LocalDateTime.of(2026, 12, 8, 18, 0), "x", min * 60, load = load)

    @Test
    fun `carico misurato o stimato`() {
        assertEquals(63.0, activityLoad(act(ActivityKind.RIDE, 56, load = 63)), 0.01)
        assertEquals(55.0, activityLoad(act(ActivityKind.RIDE, 60)), 0.01)
        assertEquals(40.68, activityLoad(act(ActivityKind.STRENGTH, 60)), 0.01) // 60 × RPE 6 × 0,113
    }

    @Test
    fun `palestra dell'app stimata dalle serie`() {
        val gym = listOf(
            GymEntry(epochDay = d.toEpochDay(), exercise = "Squat", sets = 4, reps = 6, weightKg = 100.0, rpe = 8),
            GymEntry(epochDay = d.toEpochDay(), exercise = "Stacco", sets = 4, reps = 5, weightKg = 120.0, rpe = 8),
        )
        // 8 serie × 3 min = 24 min a RPE 8 → 24 × 8 × 0,113 = 21,7
        assertEquals(21.7, gymLoad(gym), 0.01)
        val s = appGymSession(gym)!!
        assertEquals(8, s.sets)
        assertEquals(4 * 6 * 100.0 + 4 * 5 * 120.0, s.volumeKg!!, 0.01)
    }

    @Test
    fun `palestra dell'app senza RPE stima dalle serie`() {
        val gym = listOf(GymEntry(epochDay = d.toEpochDay(), exercise = "Panca", sets = 15, reps = 8, weightKg = null))
        // 45 min, 15 serie → RPE 6,5: 45 × 6,5 × 0,113 = 33,05
        assertEquals(33.05, gymLoad(gym), 0.01)
        assertNull(appGymSession(gym)!!.volumeKg)
    }

    @Test
    fun `la forza dell'orologio prende RPE, serie e volume dalla palestra dell'app`() {
        val gym = listOf(GymEntry(epochDay = d.toEpochDay(), exercise = "Squat", sets = 4, reps = 6, weightKg = 100.0, rpe = 8))
        val watch = act(ActivityKind.STRENGTH, 52)
        val other = act(ActivityKind.RIDE, 60).copy(start = LocalDateTime.of(2026, 12, 8, 7, 0))
        val out = enrichStrengthWithAppGym(listOf(other, watch), gym)
        assertEquals(other, out[0])
        assertEquals(8, out[1].rpe)
        assertEquals(4, out[1].sets)
        assertEquals(2400.0, out[1].volumeKg!!, 0.01)
        // RPE dell'utente già presente: non si tocca
        assertEquals(6, enrichStrengthWithAppGym(listOf(watch.copy(rpe = 6)), gym)[0].rpe)
    }

    @Test
    fun `forza Garmin e palestra dell'app nello stesso giorno non si sommano`() {
        val gym = listOf(GymEntry(epochDay = d.toEpochDay(), exercise = "Squat", sets = 4, reps = 6, weightKg = 100.0, rpe = 8))
        val loads = dailyLoads(listOf(act(ActivityKind.STRENGTH, 52, load = 30), act(ActivityKind.RIDE, 60, load = 50)), gym)
        assertEquals(30.0, loads.getValue(d).strength, 0.01)
        assertEquals(50.0, loads.getValue(d).endurance, 0.01)
        assertEquals(80.0, loads.getValue(d).total, 0.01)
    }

    @Test
    fun `fatica sale piu in fretta della forma e il riposo la fa scendere`() {
        val daily = (0L..6L).associate { i -> d.plusDays(i).let { it to DayLoad(it, 80.0, 0.0) } }
        val series = loadSeries(daily, d, d.plusDays(13), seedAtl = 40.0, seedCtl = 40.0)
        val endOfBlock = series[6]
        assertTrue(endOfBlock.atl > endOfBlock.ctl)
        assertTrue(endOfBlock.tsb < 0)
        val afterRest = series.last()
        assertTrue(afterRest.atl < endOfBlock.atl)
        assertTrue(afterRest.tsb > endOfBlock.tsb)
        assertEquals(14, series.size)
    }

    @Test
    fun `fatica muscolare solo dalla forza, piu veloce della fatica aerobica`() {
        // Tre giorni di fila con un'ora a RPE 7 (≈ 47), poi riposo; nessuna attività aerobica
        val session = sessionRpeLoad(60.0, 7.0)
        val daily = (0L..2L).associate { i -> d.plusDays(i).let { it to DayLoad(it, 0.0, session) } }
        val series = loadSeries(daily, d, d.plusDays(6))
        assertEquals(session * (1 - kotlin.math.exp(-1 / 3.5)), series[0].muscleAtl, 0.01) // ≈ 11,8
        assertTrue(series[2].muscleAtl > 25)
        assertTrue(series[2].muscleAtl > series[2].atl) // costante 3,5 gg contro 7
        assertTrue(series[6].muscleAtl / series[2].muscleAtl < series[6].atl / series[2].atl) // scende più in fretta
        assertEquals(session, series[1].strength, 0.01)

        // Solo bici: fatica muscolare zero
        val rides = mapOf(d to DayLoad(d, 80.0, 0.0))
        assertEquals(0.0, loadSeries(rides, d, d.plusDays(1)).last().muscleAtl, 0.0)
    }
}
