package it.andreaferra.hybridcoach.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadinessTest {

    private val hrvHist = listOf(50.0, 52.0, 48.0, 51.0, 49.0, 50.0)
    private val rhrHist = listOf(55.0, 56.0, 54.0, 55.0, 55.0)

    @Test
    fun `sonno lineare tra 5 e 8 ore`() {
        assertEquals(0.0, sleepScore(4.0), 0.01)
        assertEquals(50.0, sleepScore(6.5), 0.01)
        assertEquals(100.0, sleepScore(9.0), 0.01)
    }

    @Test
    fun `hrv alla media vale 75, molto sotto scende`() {
        assertEquals(75.0, hrvScore(50.0, hrvHist)!!, 0.5)
        assertTrue(hrvScore(40.0, hrvHist)!! < 10)
        assertNull(hrvScore(50.0, listOf(50.0, 51.0))) // storico troppo corto
    }

    @Test
    fun `fc a riposo alta penalizza`() {
        assertEquals(85.0, restingHrScore(55.0, rhrHist)!!, 0.5)
        assertEquals(55.0, restingHrScore(58.0, rhrHist)!!, 0.5)
    }

    @Test
    fun `carico fresco alto, carico in salita basso`() {
        assertEquals(100.0, loadScore(30.0, 50.0)!!, 0.01)
        assertEquals(80.0, loadScore(50.0, 50.0)!!, 0.01)
        assertEquals(40.0, loadScore(65.0, 50.0)!!, 0.01)
        assertNull(loadScore(3.0, 2.0))
    }

    @Test
    fun `giornata riposata da punteggio alto`() {
        val r = computeReadiness(
            ReadinessInput(
                sleepLastNightH = 8.2, sleepLast3H = listOf(8.2, 7.8, 8.0),
                hrvToday = 52.0, hrvHistory = hrvHist,
                restingHrToday = 54.0, restingHrHistory = rhrHist,
                atl = 35.0, ctl = 50.0,
            )
        )
        assertNotNull(r)
        assertTrue("punteggio ${r!!.score}", r.score >= 75)
    }

    @Test
    fun `dopo poco sonno, hrv basso e palestra ieri il punteggio e basso`() {
        val r = computeReadiness(
            ReadinessInput(
                sleepLastNightH = 5.5, sleepLast3H = listOf(5.5, 6.0, 6.2),
                hrvToday = 42.0, hrvHistory = hrvHist,
                restingHrToday = 59.0, restingHrHistory = rhrHist,
                atl = 70.0, ctl = 50.0,
                strengthYesterday = true,
            )
        )
        assertTrue("punteggio ${r!!.score}", r.score < 25)
    }

    @Test
    fun `i dati mancanti non contano e i pesi si ridistribuiscono`() {
        val r = computeReadiness(ReadinessInput(sleepLastNightH = 8.0, atl = 40.0, ctl = 50.0))!!
        assertEquals(listOf("Sonno stanotte", "Carico", "Forza"), r.components.map { it.name })
        assertEquals(100, r.score) // 100, 100, 100
    }

    @Test
    fun `con un solo dato non c'e punteggio`() {
        assertNull(computeReadiness(ReadinessInput(strengthYesterday = true)))
        assertNull(computeReadiness(ReadinessInput()))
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
        (0..100).forEach { readinessBand(it) } // non deve lanciare eccezioni
        READINESS_BANDS.zipWithNext().forEach { (a, b) -> assertEquals(a.max + 1, b.min) }
    }
}
