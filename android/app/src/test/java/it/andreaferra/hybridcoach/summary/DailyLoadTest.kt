package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.data.GymEntry
import org.junit.Assert.assertEquals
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
        assertEquals(36.0, activityLoad(act(ActivityKind.STRENGTH, 60)), 0.01) // RPE 6 → 0,36 × 100
    }

    @Test
    fun `palestra dell'app stimata dalle serie`() {
        val gym = listOf(
            GymEntry(epochDay = d.toEpochDay(), exercise = "Squat", sets = 4, reps = 6, weightKg = 100.0, rpe = 8),
            GymEntry(epochDay = d.toEpochDay(), exercise = "Stacco", sets = 4, reps = 5, weightKg = 120.0, rpe = 8),
        )
        // 8 serie × 3 min = 24 min a RPE 8 → 0,4 h × 0,64 × 100 = 25,6 → 26
        assertEquals(26.0, gymLoad(gym), 0.01)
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
}
