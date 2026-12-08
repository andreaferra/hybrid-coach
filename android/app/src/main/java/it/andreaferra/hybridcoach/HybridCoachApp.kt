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
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Contenitore delle dipendenze: niente Hilt, per tenere il progetto semplice. */
class AppContainer(context: Context) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    val settings = SettingsStore(context)
    private val db = GymDatabase.get(context)
    val gymDao = db.gymDao()
    val manualDao = db.manualActivityDao()
    val health = HealthRepository(context)
    val intervals = IntervalsClient(http)
    val myWhoosh = MyWhooshClient(http)
    val hevy = HevyClient(http)
    val summary = SummaryRepository(health, intervals, myWhoosh, hevy, gymDao, manualDao, settings)
}

class HybridCoachApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
