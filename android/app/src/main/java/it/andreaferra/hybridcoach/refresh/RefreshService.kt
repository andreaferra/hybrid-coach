package it.andreaferra.hybridcoach.refresh

import android.content.Context
import androidx.glance.appwidget.updateAll
import it.andreaferra.hybridcoach.summary.Summary
import it.andreaferra.hybridcoach.summary.SummaryCache
import it.andreaferra.hybridcoach.summary.SummaryRepository
import it.andreaferra.hybridcoach.widget.ReadinessWidget
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Un solo punto che scarica il riepilogo, lo salva in cache e aggiorna il widget (app e lavoro in background). */
class RefreshService(
    private val context: Context,
    private val repository: SummaryRepository,
    val cache: SummaryCache,
) {
    private val mutex = Mutex()

    suspend fun refresh(): Summary = mutex.withLock {
        val summary = repository.build()
        cache.save(summary)
        runCatching { ReadinessWidget().updateAll(context) }
        summary
    }
}
