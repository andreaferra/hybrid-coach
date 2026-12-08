package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.mywhoosh.MyWhooshParser
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class ActivitiesTest {

    private fun t(h: Int, m: Int) = LocalDateTime.of(2026, 12, 5, h, m)

    private fun item(source: ActivitySource, kind: ActivityKind, start: LocalDateTime?, dur: Int?, title: String, load: Int? = null, np: Int? = null) =
        ActivityItem(source, kind, (start ?: t(0, 0)).toLocalDate(), start, title, dur, load = load, normalizedW = np)

    @Test
    fun `stessa uscita da Intervals, MyWhoosh e Health Connect resta una sola, quella di Intervals`() {
        val out = mergeActivities(
            listOf(
                item(ActivitySource.MYWHOOSH, ActivityKind.RIDE, t(18, 1), 3360, "Anime and Origami"),
                item(ActivitySource.INTERVALS, ActivityKind.RIDE, t(18, 0), 3355, "MyWhoosh - Anime and Origami", load = 63, np = 147),
                item(ActivitySource.HEALTH_CONNECT, ActivityKind.RIDE, t(18, 0), 3360, "Bici"),
            )
        )
        assertEquals(1, out.size)
        assertEquals(ActivitySource.INTERVALS, out[0].source)
    }

    @Test
    fun `senza Intervals resta la copia MyWhoosh`() {
        val out = mergeActivities(
            listOf(
                item(ActivitySource.HEALTH_CONNECT, ActivityKind.RIDE, t(18, 0), 3360, "Bici"),
                ActivityItem(ActivitySource.MYWHOOSH, ActivityKind.RIDE, t(18, 1).toLocalDate(), t(18, 1), "Anime", 3360, distanceM = 19000.0, avgW = 140),
            )
        )
        assertEquals(listOf(ActivitySource.MYWHOOSH), out.map { it.source })
    }

    @Test
    fun `stessa ora ma tipo diverso non e un doppione`() {
        val out = mergeActivities(
            listOf(
                item(ActivitySource.INTERVALS, ActivityKind.RIDE, t(18, 0), 3600, "Uscita"),
                item(ActivitySource.MANUAL, ActivityKind.STRENGTH, t(18, 0), 3600, "Pesi"),
            )
        )
        assertEquals(2, out.size)
    }

    @Test
    fun `attivita manuale senza ora non viene mai scartata`() {
        val out = mergeActivities(
            listOf(
                item(ActivitySource.INTERVALS, ActivityKind.RIDE, t(18, 0), 3600, "Uscita"),
                item(ActivitySource.MANUAL, ActivityKind.RIDE, null, 3600, "Uscita a mano"),
            )
        )
        assertEquals(2, out.size)
    }

    @Test
    fun `carico stimato da RPE`() {
        assertEquals(100, estimatedLoad(60, 10))
        assertEquals(49, estimatedLoad(60, 7))
        assertEquals(0, estimatedLoad(0, 8))
    }

    @Test
    fun `parser MyWhoosh legge la lista annidata`() {
        val root = Json.parseToJsonElement(
            """{"data":{"results":[
                {"id":"a1","title":"Anime and Origami","startDatetime":"2026-12-05T17:01:00Z","duration":3360,"distance":19.2,"avgPower":140},
                {"id":"a2","name":"Winding Roads","startTime":1733331180000,"rideDuration":"00:53:10","distance":16100}
            ]}}"""
        )
        val list = MyWhooshParser.parse(root)
        assertEquals(listOf("a1", "a2"), list.map { it.id })
        assertEquals(19200.0, list[0].distanceM, 0.1) // km → m
        assertEquals(3190, list[1].durationSec)
        assertEquals(1733331180L, list[1].startEpochSec) // ms → s
        assertEquals(140, list[0].avgPowerW)
    }
}
