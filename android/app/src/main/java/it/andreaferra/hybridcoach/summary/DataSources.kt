package it.andreaferra.hybridcoach.summary

import java.time.LocalDate

/*
 * Aggiornamenti parziali: cosa fare quando una fonte configurata non risponde.
 * Il riepilogo mostra comunque le altre fonti, ma non deve prendere il posto di uno migliore già in cache
 * né arrivare a widget e notifica come se fosse completo. Funzioni pure, testate in DataSourcesTest.
 */

/**
 * Fonti scaricate a ogni aggiornamento. [label] è il nome mostrato all'utente; [network] = fonte in rete,
 * per cui ha senso riprovare dopo poco (Health Connect senza permesso in background fallirebbe sempre).
 */
enum class DataSource(val label: String, val network: Boolean) {
    INTERVALS_ACTIVITIES("Intervals.icu", true),
    INTERVALS_WELLNESS("Intervals.icu", true),
    MYWHOOSH("MyWhoosh", true),
    HEVY("Hevy", true),
    HEALTH_RECOVERY("Health Connect", false),
    HEALTH_WORKOUTS("Health Connect", false),
}

/**
 * True se il riepilogo nuovo va salvato al posto di quello in cache. Si tiene il vecchio solo se è di oggi
 * e al nuovo manca una fonte che nel vecchio c'era; uno di ieri si sostituisce sempre, perché la prontezza vale per il giorno.
 */
fun shouldReplaceCache(
    cachedDay: LocalDate?,
    cachedFailed: Set<DataSource>,
    today: LocalDate,
    newFailed: Set<DataSource>,
): Boolean = cachedDay != today || cachedFailed.containsAll(newFailed)

/** Le bici di Health Connect sono doppioni di Intervals solo se Intervals ha risposto: altrimenti sono l'unica copia. */
fun skipHealthRides(intervalsConfigured: Boolean, failed: Set<DataSource>): Boolean =
    intervalsConfigured && DataSource.INTERVALS_ACTIVITIES !in failed

/**
 * MyWhoosh era collegato ma non c'è più una sessione utilizzabile (scaduta, o token salvato illeggibile): va contato
 * tra le fonti mancanti a ogni aggiornamento, non solo al primo 401. Mai collegato o scollegato dall'utente = non manca.
 */
fun myWhooshNeedsLogin(sessionAvailable: Boolean, tokenSaved: Boolean, expired: Boolean): Boolean =
    !sessionAvailable && (tokenSaved || expired)

/** Notifica del mattino: con una fonte in rete giù conviene riprovare, ma solo per pochi tentativi. */
fun shouldRetryNotification(failed: Set<DataSource>, attempt: Int): Boolean =
    attempt < CoachConfig.Refresh.NOTIFY_MAX_RETRIES && failed.any { it.network }

/** Avviso per widget e notifica, es. "Dati incompleti: manca Hevy"; null se hanno risposto tutte le fonti. */
fun partialDataNote(failed: Set<DataSource>): String? {
    val names = failed.sorted().map { it.label }.distinct()
    if (names.isEmpty()) return null
    return "Dati incompleti: " + (if (names.size == 1) "manca " else "mancano ") + names.joinToString(", ")
}
