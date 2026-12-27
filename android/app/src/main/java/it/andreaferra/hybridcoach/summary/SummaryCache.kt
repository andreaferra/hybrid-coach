package it.andreaferra.hybridcoach.summary

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** [formulaVersion]: versione delle formule con cui è stato calcolato [summary] (assente nelle cache vecchie = 0). */
@Serializable
data class CachedSummary(val savedAtMillis: Long, val summary: Summary, val formulaVersion: Int = 0)

/** Migrazione: una cache calcolata con formule diverse da quelle attuali non va mostrata. */
fun isCacheCurrent(cached: CachedSummary): Boolean = cached.formulaVersion == CoachConfig.FORMULA_VERSION

/**
 * Ultimo riepilogo salvato su file: l'app lo mostra subito all'apertura (anche offline)
 * mentre scarica i dati nuovi, e il widget lo usa senza andare in rete.
 */
class SummaryCache(context: Context) {
    private val file = File(context.filesDir, "summary_cache.json")
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(): CachedSummary? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        // Se il formato o le formule sono cambiati con un aggiornamento, la cache vecchia si cancella:
        // il prossimo aggiornamento ricalcola tutto lo storico con le regole nuove (vedi CoachConfig.FORMULA_VERSION)
        val cached = runCatching { json.decodeFromString<CachedSummary>(file.readText()) }.getOrNull()
        if (cached == null || !isCacheCurrent(cached)) {
            file.delete()
            null
        } else cached
    }

    suspend fun save(summary: Summary) = withContext(Dispatchers.IO) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(CachedSummary(System.currentTimeMillis(), summary, CoachConfig.FORMULA_VERSION)))
        tmp.renameTo(file) // scrittura atomica: il widget non legge mai un file a metà
    }
}
