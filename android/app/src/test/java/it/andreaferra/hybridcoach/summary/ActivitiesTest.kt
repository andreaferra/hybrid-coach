package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.mywhoosh.MyWhooshParser
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class ActivitiesTest {

    private fun t(h: Int, m: Int) = LocalDateTime.of(2026, 12, 5, h, m)

    // FC 120 di default: un'attività senza alcun dato verrebbe scartata
    private fun item(source: ActivitySource, kind: ActivityKind, start: LocalDateTime?, dur: Int?, title: String, load: Int? = null, np: Int? = null, hr: Int? = 120) =
        ActivityItem(source, kind, (start ?: t(0, 0)).toLocalDate(), start, title, dur, load = load, normalizedW = np, avgHr = hr)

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
    fun `scarta durata 0 e attivita senza FC ne potenza`() {
        val r = mergeActivitiesReport(
            listOf(
                item(ActivitySource.HEALTH_CONNECT, ActivityKind.RIDE, t(6, 0), 0, "Durata zero"),
                item(ActivitySource.HEALTH_CONNECT, ActivityKind.RUN, t(7, 0), 1800, "Corsa vuota", hr = 0), // FC 0 = mancante
                item(ActivitySource.INTERVALS, ActivityKind.RIDE, t(18, 0), 3600, "Uscita vera"),
                item(ActivitySource.MANUAL, ActivityKind.SWIM, null, 1800, "Nuoto a mano", hr = null),
                item(ActivitySource.HEVY, ActivityKind.STRENGTH, t(12, 0), 3000, "Hevy", hr = null),
            )
        )
        assertEquals(listOf("Nuoto a mano", "Hevy", "Uscita vera"), r.activities.map { it.title })
        assertEquals(setOf("Durata zero", "Corsa vuota"), r.discarded.map { it.title }.toSet())
    }

    @Test
    fun `tra doppioni sovrapposti vince la potenza sulla FC e si tiene la FC dell'altra`() {
        val out = mergeActivities(
            listOf(
                item(ActivitySource.INTERVALS, ActivityKind.RIDE, t(6, 25), 3700, "Indoor orologio", hr = 135),
                ActivityItem(ActivitySource.MYWHOOSH, ActivityKind.RIDE, t(6, 30).toLocalDate(), t(6, 30), "MyWhoosh", 3600, avgW = 160),
            )
        )
        assertEquals(1, out.size)
        assertEquals("MyWhoosh", out[0].title)
        assertEquals(135, out[0].avgHr)
        assertEquals(2, dataLevel(out[0]))
    }

    @Test
    fun `caso reale - indoor 06_13 senza potenza e MyWhoosh 06_30 restano due, la prima come riscaldamento`() {
        val r = mergeActivitiesReport(
            listOf(
                item(ActivitySource.HEALTH_CONNECT, ActivityKind.RIDE, t(6, 13), 21 * 60, "Indoor", hr = 110),
                ActivityItem(ActivitySource.MYWHOOSH, ActivityKind.RIDE, t(6, 30).toLocalDate(), t(6, 30), "MyWhoosh", 3600, avgW = 160),
            )
        )
        assertEquals(listOf("Indoor", "MyWhoosh"), r.activities.map { it.title })
        assertEquals(listOf(true, false), r.activities.map { it.possibleWarmup })
        assertEquals(1, r.warmups)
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
