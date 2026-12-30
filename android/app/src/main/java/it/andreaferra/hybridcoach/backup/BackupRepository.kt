package it.andreaferra.hybridcoach.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import it.andreaferra.hybridcoach.data.GymDatabase
import it.andreaferra.hybridcoach.data.SettingsStore
import it.andreaferra.hybridcoach.data.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * Scrive e legge il backup su un file scelto dall'utente (Storage Access Framework):
 * può essere nella memoria del telefono o direttamente su Google Drive.
 */
class BackupRepository(
    private val context: Context,
    private val db: GymDatabase,
    private val settings: SettingsStore,
) {
    /** Salva e rilegge il file: prima di disinstallare l'app bisogna sapere che il backup c'è davvero. */
    suspend fun export(uri: Uri): ExportResult = withContext(Dispatchers.IO) {
        val s = settings.current()
        val b = BackupFile(
            exportedAt = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).toString(),
            settings = BackupSettings(
                s.intervalsAthleteId, s.goal, s.myWhooshEmail, s.ftpW, s.maxHr,
                lthr = s.lthr, sleepNeedMin = s.sleepNeedH?.let { (it * 60).roundToInt() },
                morningNotification = s.morningNotification, morningMinute = s.morningTimeMinute,
            ),
            gym = db.gymDao().all().map { it.toRow() },
            manual = db.manualActivityDao().all().map { it.toRow() },
            templates = db.templateDao().all().map { it.toRow() },
        )
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(encodeBackup(b).toByteArray()) }
            ?: error("Impossibile scrivere il file")
        ExportResult(b.gym.size + b.manual.size + b.templates.size, verified = runCatching { read(uri) == b }.getOrDefault(false))
    }

    /** Aggiunge le righe mancanti; le impostazioni si ripristinano solo se vuote. */
    suspend fun restore(uri: Uri): RestoreResult = withContext(Dispatchers.IO) {
        val b = read(uri)
        // Transazione: se qualcosa fallisce a metà non resta un ripristino parziale
        val plan = db.withTransaction {
            planRestore(
                b,
                existingGym = db.gymDao().all().map { it.toRow() },
                existingManual = db.manualActivityDao().all().map { it.toRow() },
                existingTemplates = db.templateDao().all().map { it.toRow() },
            ).also { plan ->
                db.gymDao().insertAll(plan.gym.map { it.toEntity() })
                db.manualActivityDao().insertAll(plan.manual.map { it.toEntity() })
                db.templateDao().insertAll(plan.templates.map { it.toEntity() })
            }
        }
        // Le impostazioni stanno in DataStore, fuori dalla transazione: se falliscono basta ripetere il ripristino
        val before = settings.current()
        val s = b.settings.sanitized()
        settings.restoreIfEmpty(
            s.intervalsAthleteId, s.goal, s.myWhooshEmail, s.ftpW, s.maxHr, s.lthr, s.sleepNeedMin, s.morningNotification, s.morningMinute,
        )
        val after = settings.current()
        RestoreResult(plan.total, plan.invalid, settingsChanged = after != before, settings = after)
    }

    private fun read(uri: Uri): BackupFile {
        val bytes = context.contentResolver.openInputStream(uri)?.use { readLimited(it) } ?: error("Impossibile leggere il file")
        return decodeBackup(bytes.decodeToString())
    }
}

/** [verified]: il file riletto è identico a quello scritto. */
data class ExportResult(val rows: Int, val verified: Boolean)

/** Esito del ripristino; [settings] = impostazioni dopo il ripristino. */
data class RestoreResult(val rows: Int, val invalid: Int, val settingsChanged: Boolean, val settings: UserSettings)
