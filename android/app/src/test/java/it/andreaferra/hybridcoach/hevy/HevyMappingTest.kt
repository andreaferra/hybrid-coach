package it.andreaferra.hybridcoach.hevy

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class HevyMappingTest {

    private fun set(reps: Double? = null, kg: Double? = null, type: String = "normal", secs: Double? = null, rpe: Double? = null) =
        HevySet(type = type, reps = reps, weightKg = kg, durationSec = secs, rpe = rpe)

    @Test
    fun `serie uguali senza riscaldamento`() {
        val ex = HevyExercise(
            title = "Squat (Barbell)",
            sets = listOf(set(10.0, 60.0, "warmup")) + List(4) { set(6.0, 100.0) },
        )
        assertEquals("Squat (Barbell) 4x6 @ 100 kg", ex.summaryLine())
    }

    @Test
    fun `ripetizioni diverse e peso decimale`() {
        val ex = HevyExercise(title = "Panca", sets = listOf(set(10.0, 75.0), set(8.0, 80.0), set(6.0, 82.5)))
        assertEquals("Panca 3 serie (10/8/6) @ 82,5 kg", ex.summaryLine())
    }

    @Test
    fun `esercizi a tempo e a corpo libero`() {
        assertEquals("Plank 3x45 s", HevyExercise(title = "Plank", sets = List(3) { set(secs = 45.0) }).summaryLine())
        assertEquals("Trazioni 3x8", HevyExercise(title = "Trazioni", sets = List(3) { set(8.0, 0.0) }).summaryLine())
    }

    @Test
    fun `durata, RPE medio e date`() {
        val w = HevyWorkout(
            id = "x", title = "Gambe", startTime = "2026-12-08T17:30:00Z", endTime = "2026-12-08T18:30:00+00:00",
            exercises = listOf(HevyExercise(title = "Squat", sets = listOf(set(5.0, 100.0, rpe = 8.0), set(5.0, 100.0, rpe = 9.0)))),
        )
        assertEquals(3600, w.durationSec())
        assertEquals(9, w.averageRpe()) // 8,5 arrotondato
        assertEquals(Instant.parse("2026-12-08T17:30:00Z"), parseInstant("2026-12-08T17:30:00.000Z"))
        assertNull(HevyWorkout(id = "y").averageRpe())
    }

    @Test
    fun `serie allenanti e volume senza riscaldamento`() {
        val w = HevyWorkout(
            id = "v",
            exercises = listOf(
                HevyExercise(title = "Squat", sets = listOf(set(10.0, 60.0, type = "warmup"), set(6.0, 100.0), set(6.0, 100.0))),
                HevyExercise(title = "Plank", sets = listOf(set(secs = 45.0), set(secs = 45.0))),
            ),
        )
        assertEquals(4, w.workingSetCount())
        assertEquals(1200.0, w.volumeKg()!!, 0.01) // 2 × 6 × 100, riscaldamento e plank esclusi
        assertNull(HevyWorkout(id = "z").volumeKg())
    }

    @Test
    fun `miglior 1RM stimato per esercizio, senza riscaldamento e serie lunghe`() {
        val w = HevyWorkout(
            id = "r",
            exercises = listOf(
                HevyExercise(title = "Squat", sets = listOf(set(5.0, 140.0, type = "warmup"), set(5.0, 100.0), set(3.0, 110.0))),
                HevyExercise(title = "Curl", sets = listOf(set(15.0, 12.0))), // oltre 12 ripetizioni: escluso
            ),
        )
        val best = w.best1Rms()
        assertEquals(listOf("Squat"), best.map { it.first })
        assertEquals(121.0, best[0].second, 0.01) // 110 × (1 + 3/30); il riscaldamento da 140 non conta
    }

    @Test
    fun `json dell'API con numeri decimali e campi in piu`() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val w = json.decodeFromString<HevyWorkout>(
            """{"id":"a","title":"Push","start_time":"2026-12-08T17:30:00Z","end_time":"2026-12-08T18:10:00Z","media":[],
               "exercises":[{"index":0,"title":"Panca","superset_id":null,"sets":[{"index":0,"type":"normal","weight_kg":80,"reps":8.0,"rpe":null}]}]}"""
        )
        assertEquals("Panca 1x8 @ 80 kg", w.exercises.single().summaryLine())
    }
}
