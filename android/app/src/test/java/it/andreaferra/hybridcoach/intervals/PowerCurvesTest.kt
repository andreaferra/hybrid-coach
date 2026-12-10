package it.andreaferra.hybridcoach.intervals

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PowerCurvesTest {

    private val curve = IntervalsCurve(secs = listOf(5, 60, 300, 1200), values = listOf(900, 420, 300, 250), weight = 86.0)

    @Test
    fun `miglior potenza sui 5 minuti`() {
        assertEquals(300, curve.best5MinWatts())
        assertNull(IntervalsCurve(secs = listOf(5, 60), values = listOf(900, 420)).best5MinWatts())
        assertNull(IntervalsCurve().best5MinWatts())
    }

    @Test
    fun `VO2max - quello di Intervals se c'e, altrimenti 10,8 per W-kg piu 7`() {
        assertEquals(48.5, curve.copy(vo2max5m = 48.5).estimatedVo2max(null)!!, 0.0)
        // 300 W / 86 kg = 3,49 W/kg → 10,8 × 3,49 + 7 = 44,7
        assertEquals(44.67, curve.estimatedVo2max(null)!!, 0.01)
        // senza peso nella curva si usa quello dell'app
        assertEquals(10.8 * 300 / 80.0 + 7, curve.copy(weight = null).estimatedVo2max(80.0)!!, 0.001)
        assertNull(curve.copy(weight = null).estimatedVo2max(null))
    }

    @Test
    fun `tra bici all'aperto e virtuale vince la stima piu alta`() {
        val virtual = IntervalsCurve(secs = listOf(300), values = listOf(320), weight = 86.0)
        assertEquals(virtual.estimatedVo2max(null)!!, bestVo2max(listOf(curve, virtual, IntervalsCurve()), null)!!, 0.0)
        assertNull(bestVo2max(emptyList(), 86.0))
    }

    @Test
    fun `json delle curve di Intervals con campi in piu`() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val body = """{"list":[{"id":"28d","label":"28 days","secs":[5,300],"values":[880,305],"watts_per_kg":[10.2,3.5],
            "weight":86.0,"vo2max_5m":47.3,"powerModels":[],"mapPlot":null}],"activities":{}}"""
        val c = json.decodeFromString<IntervalsCurveSet>(body).list.single()
        assertEquals(305, c.best5MinWatts())
        assertEquals(47.3, c.estimatedVo2max(null)!!, 0.0)
        assertEquals(0, json.decodeFromString<IntervalsCurveSet>("""{"list":null}""").list.size)
    }
}
