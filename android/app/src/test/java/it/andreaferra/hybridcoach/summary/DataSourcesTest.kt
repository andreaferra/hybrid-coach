package it.andreaferra.hybridcoach.summary

import it.andreaferra.hybridcoach.summary.DataSource.HEALTH_RECOVERY
import it.andreaferra.hybridcoach.summary.DataSource.HEALTH_WORKOUTS
import it.andreaferra.hybridcoach.summary.DataSource.HEVY
import it.andreaferra.hybridcoach.summary.DataSource.INTERVALS_ACTIVITIES
import it.andreaferra.hybridcoach.summary.DataSource.INTERVALS_WELLNESS
import it.andreaferra.hybridcoach.summary.DataSource.MYWHOOSH
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Aggiornamenti parziali: cache, bici di Health Connect, notifica e avviso quando una fonte non risponde. */
class DataSourcesTest {
    private val today = LocalDate.of(2026, 12, 30)

    @Test
    fun `un riepilogo parziale non sostituisce quello completo di oggi`() {
        assertFalse(shouldReplaceCache(today, emptySet(), today, setOf(INTERVALS_ACTIVITIES)))
    }

    @Test
    fun `un riepilogo completo sostituisce sempre`() {
        assertTrue(shouldReplaceCache(today, emptySet(), today, emptySet()))
        assertTrue(shouldReplaceCache(today, setOf(HEVY), today, emptySet()))
    }

    @Test
    fun `senza cache o con cache di ieri si salva anche il parziale`() {
        assertTrue(shouldReplaceCache(null, emptySet(), today, setOf(HEVY)))
        assertTrue(shouldReplaceCache(today.minusDays(1), emptySet(), today, setOf(HEVY)))
    }

    @Test
    fun `tra due parziali di oggi vince il nuovo solo se non perde altre fonti`() {
        assertTrue(shouldReplaceCache(today, setOf(HEVY), today, setOf(HEVY)))
        assertTrue(shouldReplaceCache(today, setOf(HEVY, INTERVALS_ACTIVITIES), today, setOf(HEVY)))
        assertFalse(shouldReplaceCache(today, setOf(HEVY), today, setOf(INTERVALS_ACTIVITIES)))
    }

    @Test
    fun `le bici di Health Connect si scartano solo se Intervals ha risposto`() {
        assertTrue(skipHealthRides(true, emptySet()))
        assertTrue(skipHealthRides(true, setOf(INTERVALS_WELLNESS, HEVY)))
        assertFalse(skipHealthRides(true, setOf(INTERVALS_ACTIVITIES)))
        assertFalse(skipHealthRides(false, emptySet()))
    }

    @Test
    fun `MyWhoosh con sessione scaduta resta mancante anche ai tentativi dopo`() {
        // Al primo 401 il token è stato cancellato: resta solo il segno "scaduta"
        assertTrue(myWhooshNeedsLogin(sessionAvailable = false, tokenSaved = false, expired = true))
        assertFalse(shouldReplaceCache(today, emptySet(), today, setOf(MYWHOOSH)))
        // Token salvato ma illeggibile
        assertTrue(myWhooshNeedsLogin(sessionAvailable = false, tokenSaved = true, expired = false))
    }

    @Test
    fun `MyWhoosh collegato, scollegato o mai usato non richiede l'accesso`() {
        assertFalse(myWhooshNeedsLogin(sessionAvailable = true, tokenSaved = true, expired = false))
        assertFalse(myWhooshNeedsLogin(sessionAvailable = false, tokenSaved = false, expired = false))
        // Accesso rifatto mentre l'aggiornamento era già partito
        assertFalse(myWhooshNeedsLogin(sessionAvailable = true, tokenSaved = false, expired = true))
    }

    @Test
    fun `la notifica riprova solo per fonti in rete e non all'infinito`() {
        val max = CoachConfig.Refresh.NOTIFY_MAX_RETRIES
        assertTrue(shouldRetryNotification(setOf(INTERVALS_WELLNESS), 0))
        assertFalse(shouldRetryNotification(setOf(INTERVALS_WELLNESS), max))
        assertFalse(shouldRetryNotification(setOf(HEALTH_RECOVERY, HEALTH_WORKOUTS), 0))
        assertFalse(shouldRetryNotification(emptySet(), 0))
    }

    @Test
    fun `l'avviso elenca ogni fonte una volta sola`() {
        assertNull(partialDataNote(emptySet()))
        assertEquals("Dati incompleti: manca Intervals.icu", partialDataNote(setOf(INTERVALS_WELLNESS, INTERVALS_ACTIVITIES)))
        assertEquals("Dati incompleti: mancano Intervals.icu, Hevy", partialDataNote(setOf(HEVY, INTERVALS_ACTIVITIES)))
    }
}
