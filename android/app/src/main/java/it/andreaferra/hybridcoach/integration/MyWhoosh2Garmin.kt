package it.andreaferra.hybridcoach.integration

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Collegamento con l'altra app, MyWhoosh2Garmin (andreaferra/mywhoosh2garmin), che carica le uscite MyWhoosh
 * su Garmin Connect. Hybrid Coach non fa la sincronizzazione: chiede all'altra app di farla subito, con
 * l'azione SYNC_NOW (l'altra app avvia il suo Worker e mostra l'esito in notifica).
 *
 * Su Android 11+ per sapere se un'altra app è installata serve dichiararla in <queries> nel manifest.
 */
object MyWhoosh2Garmin {
    const val PACKAGE = "com.mywhoosh2garmin"
    const val ACTION_SYNC_NOW = "com.mywhoosh2garmin.action.SYNC_NOW"
    const val DOWNLOAD_URL = "https://github.com/andreaferra/mywhoosh2garmin/releases/tag/apk-latest"

    enum class Outcome { STARTED, OLD_VERSION, NOT_INSTALLED }

    fun isInstalled(context: Context): Boolean = context.packageManager.getLaunchIntentForPackage(PACKAGE) != null

    /** Chiede la sincronizzazione MyWhoosh → Garmin; se l'app manca o è vecchia lo dice, senza errori. */
    fun requestSync(context: Context): Outcome {
        val intent = Intent(ACTION_SYNC_NOW).setPackage(PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            Outcome.STARTED
        } catch (e: ActivityNotFoundException) {
            // Installata ma senza l'azione SYNC_NOW: versione precedente al collegamento
            if (isInstalled(context)) Outcome.OLD_VERSION else Outcome.NOT_INSTALLED
        }
    }

    fun openApp(context: Context) {
        context.packageManager.getLaunchIntentForPackage(PACKAGE)?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun openDownload(context: Context) {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DOWNLOAD_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
