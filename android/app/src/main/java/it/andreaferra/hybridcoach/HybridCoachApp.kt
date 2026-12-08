package it.andreaferra.hybridcoach

import android.app.Application
import android.content.Context
import it.andreaferra.hybridcoach.data.GymDatabase
import it.andreaferra.hybridcoach.data.SettingsStore
import it.andreaferra.hybridcoach.health.HealthRepository
import it.andreaferra.hybridcoach.hevy.HevyClient
import it.andreaferra.hybridcoach.intervals.IntervalsClient
import it.andreaferra.hybridcoach.mywhoosh.MyWhooshClient
import it.andreaferra.hybridcoach.summary.SummaryRepository
import it.andreaferra.hybridcoach.summary.SummaryCache
import it.andreaferra.hybridcoach.refresh.RefreshService
import it.andreaferra.hybridcoach.backup.BackupRepository
import it.andreaferra.hybridcoach.update.UpdateChecker
import it.andreaferra.hybridcoach.work.WorkScheduler
import it.andreaferra.hybridcoach.work.createNotificationChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Contenitore delle dipendenze: niente Hilt, per tenere il progetto semplice. */
class AppContainer(val context: Context) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    val settings = SettingsStore(context)
    private val db = GymDatabase.get(context)
    val gymDao = db.gymDao()
    val manualDao = db.manualActivityDao()
    val templateDao = db.templateDao()
    val health = HealthRepository(context)
    val intervals = IntervalsClient(http)
    val myWhoosh = MyWhooshClient(http)
    val hevy = HevyClient(http)
    val summary = SummaryRepository(health, intervals, myWhoosh, hevy, gymDao, manualDao, settings)
    val refresher = RefreshService(context, summary, SummaryCache(context))
    val backup = BackupRepository(context, gymDao, manualDao, templateDao, settings)
    val updates = UpdateChecker(http)
}

class HybridCoachApp : Application() {
    lateinit var container: AppContainer
        private set

    /** Per lavori che devono finire anche se si chiude la schermata (es. pianificazione). */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannel(this)
        appScope.launch {
            val s = container.settings.current()
            WorkScheduler.schedule(this@HybridCoachApp, s.morningNotification, s.morningTimeMinute)
        }
    }
}
