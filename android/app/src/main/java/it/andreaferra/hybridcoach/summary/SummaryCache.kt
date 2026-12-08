package it.andreaferra.hybridcoach.summary

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class CachedSummary(val savedAtMillis: Long, val summary: Summary)

/**
 * Ultimo riepilogo salvato su file: l'app lo mostra subito all'apertura (anche offline)
 * mentre scarica i dati nuovi, e il widget lo usa senza andare in rete.
 */
class SummaryCache(context: Context) {
    private val file = File(context.filesDir, "summary_cache.json")
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(): CachedSummary? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        // Se il formato è cambiato con un aggiornamento, la cache vecchia si ignora
        runCatching { json.decodeFromString<CachedSummary>(file.readText()) }.getOrNull()
    }

    suspend fun save(summary: Summary) = withContext(Dispatchers.IO) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(CachedSummary(System.currentTimeMillis(), summary)))
        tmp.renameTo(file) // scrittura atomica: il widget non legge mai un file a metà
    }
}
