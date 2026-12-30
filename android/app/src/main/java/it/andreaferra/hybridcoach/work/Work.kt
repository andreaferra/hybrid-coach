package it.andreaferra.hybridcoach.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import it.andreaferra.hybridcoach.HybridCoachApp
import it.andreaferra.hybridcoach.R
import it.andreaferra.hybridcoach.summary.partialDataNote
import it.andreaferra.hybridcoach.summary.readinessBand
import it.andreaferra.hybridcoach.summary.shouldRetryNotification
import it.andreaferra.hybridcoach.ui.MainActivity
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/*
 * Lavori in background con WorkManager (sopravvive a riavvii e chiusura dell'app):
 *  - "refresh": ogni 3 ore aggiorna cache e widget;
 *  - "morning": una volta al giorno all'ora scelta aggiorna e manda la notifica con la prontezza.
 */

const val CHANNEL_READINESS = "readiness"
private const val KEY_NOTIFY = "notify"

class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as HybridCoachApp).container
        val summary = runCatching { container.refresher.refresh() }.getOrElse { return Result.retry() }
        if (inputData.getBoolean(KEY_NOTIFY, false) && container.settings.current().morningNotification) {
            // Fonte in rete giù: si riprova tra poco (attesa crescente di WorkManager), poi si notifica dicendo cosa manca
            if (shouldRetryNotification(summary.failedSources, runAttemptCount)) return Result.retry()
            summary.readiness?.let { r ->
                val text = listOfNotNull(partialDataNote(summary.failedSources), readinessBand(r.score).advice).joinToString("\n")
                notifyReadiness(applicationContext, r.score, r.level, text)
            }
        }
        return Result.success()
    }
}

object WorkScheduler {
    /** Da chiamare all'avvio dell'app e quando cambia l'impostazione della notifica. */
    fun schedule(context: Context, morningEnabled: Boolean, morningMinute: Int) {
        val wm = WorkManager.getInstance(context)
        val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        wm.enqueueUniquePeriodicWork(
            "refresh",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(3, TimeUnit.HOURS).setConstraints(online).build(),
        )

        if (morningEnabled) {
            wm.enqueueUniquePeriodicWork(
                "morning",
                ExistingPeriodicWorkPolicy.UPDATE, // ricalcola l'ora se l'utente la cambia
                PeriodicWorkRequestBuilder<RefreshWorker>(24, TimeUnit.HOURS)
                    .setInitialDelay(delayUntil(morningMinute).toMinutes(), TimeUnit.MINUTES)
                    .setInputData(workDataOf(KEY_NOTIFY to true))
                    .setConstraints(online)
                    .build(),
            )
        } else {
            wm.cancelUniqueWork("morning")
        }
    }

    /** Tempo fino alla prossima occorrenza dell'ora indicata (oggi o domani). */
    fun delayUntil(minuteOfDay: Int, now: LocalDateTime = LocalDateTime.now()): Duration {
        var next = now.toLocalDate().atStartOfDay().plusMinutes(minuteOfDay.toLong())
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }
}

fun createNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel = NotificationChannel(CHANNEL_READINESS, "Prontezza del mattino", NotificationManager.IMPORTANCE_DEFAULT)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}

private fun notifyReadiness(context: Context, score: Int, level: String, advice: String) {
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return
    val open = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val n = NotificationCompat.Builder(context, CHANNEL_READINESS)
        .setSmallIcon(R.drawable.ic_stat_readiness)
        .setContentTitle("Prontezza $score/100 · $level")
        .setContentText(advice)
        .setStyle(NotificationCompat.BigTextStyle().bigText(advice))
        .setContentIntent(open)
        .setAutoCancel(true)
        .build()
    NotificationManagerCompat.from(context).notify(1, n)
}
