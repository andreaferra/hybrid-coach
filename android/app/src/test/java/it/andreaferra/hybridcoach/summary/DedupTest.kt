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
    fun `vecchia regola - stessa ora ma durata molto diversa non e un doppione`() {
        assertFalse(isSameSession(t(18, 0), 1200, t(18, 2), 5400))
    }

    // ── Sovrapposizione (sessionRelation) ──

    @Test
    fun `sovrapposte per piu di 5 minuti sono la stessa seduta anche con durate diverse`() {
        // 18:00-18:20 e 18:02-19:32: 18 minuti in comune
        assertEquals(SessionRelation.SAME, sessionRelation(t(18, 0), 1200, t(18, 2), 5400))
    }

    @Test
    fun `caso reale - indoor 06_13 per 21 minuti e MyWhoosh 06_30 sono consecutive, non doppioni`() {
        // fine indoor 06:34: 4 minuti di sovrapposizione, entro la tolleranza di 5
        assertEquals(SessionRelation.CONSECUTIVE, sessionRelation(t(6, 13), 21 * 60, t(6, 30), 3600))
        assertEquals(SessionRelation.CONSECUTIVE, sessionRelation(t(6, 30), 3600, t(6, 13), 21 * 60)) // ordine indifferente
    }

    @Test
    fun `sovrapposizione di 6 minuti supera la tolleranza`() {
        // 06:13 + 23' = 06:36: 6 minuti in comune con l'uscita delle 06:30
        assertEquals(SessionRelation.SAME, sessionRelation(t(6, 13), 23 * 60, t(6, 30), 3600))
    }

    @Test
    fun `pausa fino a 10 minuti = consecutive, oltre = separate`() {
        assertEquals(SessionRelation.CONSECUTIVE, sessionRelation(t(6, 0), 1200, t(6, 30), 3600)) // pausa 10'
        assertEquals(SessionRelation.SEPARATE, sessionRelation(t(6, 0), 1200, t(6, 31), 3600)) // pausa 11'
    }

    @Test
    fun `sedute brevi interamente sovrapposte sono la stessa anche sotto i 5 minuti`() {
        assertEquals(SessionRelation.SAME, sessionRelation(t(7, 0), 240, t(7, 0), 240))
    }

    @Test
    fun `senza durata vale l'orario di inizio entro 10 minuti`() {
        assertEquals(SessionRelation.SAME, sessionRelation(t(7, 0), null, t(7, 9), 3600))
        assertEquals(SessionRelation.SEPARATE, sessionRelation(t(7, 0), null, t(7, 11), 3600))
    }

    @Test
    fun `combine riceve vincitore e scartato`() {
        val items = listOf(S("a", t(7, 0), 3600, score = 1), S("b", t(7, 1), 3600, score = 2))
        val out = dedupeSessions(items, { it.start }, { it.dur }, { it.score }) { w, o -> w.copy(name = w.name + "+" + o.name) }
        assertEquals(listOf("b+a"), out.map { it.name })
    }

    @Test
    fun `consecutivePairs trova riscaldamento e seduta`() {
        val items = listOf(S("indoor", t(6, 13), 21 * 60), S("mywhoosh", t(6, 30), 3600), S("sera", t(18, 0), 3600))
        assertEquals(listOf("indoor" to "mywhoosh"), consecutivePairs(items, { it.start }, { it.dur }).map { it.first.name to it.second.name })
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
