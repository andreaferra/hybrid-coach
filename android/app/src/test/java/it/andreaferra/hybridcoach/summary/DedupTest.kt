package it.andreaferra.hybridcoach.summary

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class DedupTest {

    private data class S(val name: String, val start: LocalDateTime?, val dur: Int?, val score: Int = 0)

    private fun t(h: Int, m: Int) = LocalDateTime.of(2026, 12, 5, h, m)

    @Test
    fun `stessa uscita caricata due volte e riconosciuta`() {
        assertTrue(isSameSession(t(18, 0), 3360, t(18, 1), 3355))
    }

    @Test
    fun `uscite lontane nel tempo non sono doppioni`() {
        assertFalse(isSameSession(t(8, 0), 3600, t(18, 0), 3600))
    }

    @Test
    fun `stessa ora ma durata molto diversa non e un doppione`() {
        assertFalse(isSameSession(t(18, 0), 1200, t(18, 2), 5400))
    }

    @Test
    fun `dedupe tiene una copia e preferisce lo score piu alto`() {
        val items = listOf(
            S("Kanuma City Ciclismo virtuale", t(18, 0), 3360, score = 1),
            S("MyWhoosh - Anime and Origami", t(18, 1), 3360, score = 2),
            S("Pesi", t(7, 0), 3120),
        )
        val out = dedupeSessions(items, { it.start }, { it.dur }, { it.score })
        assertEquals(listOf("Pesi", "MyWhoosh - Anime and Origami"), out.map { it.name })
    }

    @Test
    fun `elementi senza orario restano`() {
        val items = listOf(S("a", null, 100), S("b", null, 100))
        assertEquals(2, dedupeSessions(items, { it.start }, { it.dur }).size)
    }

    @Test
    fun `removeMatching toglie la seduta gia presente in Intervals`() {
        val health = listOf(S("Forza", t(7, 2), 3120), S("Corsa", t(12, 0), 1800))
        val intervals = listOf(S("Pesi", t(7, 0), 3120))
        val out = removeMatching(health, { it.start!! }, { it.dur }, intervals, { it.start }, { it.dur })
        assertEquals(listOf("Corsa"), out.map { it.name })
    }
}
