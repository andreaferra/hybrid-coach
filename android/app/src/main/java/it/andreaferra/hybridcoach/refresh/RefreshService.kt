package it.andreaferra.hybridcoach.refresh

import android.content.Context
import androidx.glance.appwidget.updateAll
import it.andreaferra.hybridcoach.summary.Summary
import it.andreaferra.hybridcoach.summary.SummaryCache
import it.andreaferra.hybridcoach.summary.SummaryRepository
import it.andreaferra.hybridcoach.summary.shouldReplaceCache
import it.andreaferra.hybridcoach.widget.ReadinessWidget
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Un solo punto che scarica il riepilogo, lo salva in cache e aggiorna il widget (app e lavoro in background). */
class RefreshService(
    private val context: Context,
    private val repository: SummaryRepository,
    val cache: SummaryCache,
) {
    private val mutex = Mutex()

    suspend fun refresh(): Summary = mutex.withLock {
        val summary = repository.build()
        // Un riepilogo parziale non cancella quello più completo di oggi: chi chiama riceve comunque i dati nuovi con gli avvisi
        val old = cache.load()
        val oldDay = old?.let { Instant.ofEpochMilli(it.savedAtMillis).atZone(ZoneId.systemDefault()).toLocalDate() }
        if (shouldReplaceCache(oldDay, old?.summary?.failedSources.orEmpty(), LocalDate.now(), summary.failedSources)) {
            cache.save(summary)
        }
        runCatching { ReadinessWidget().updateAll(context) }
        summary
    }
}
