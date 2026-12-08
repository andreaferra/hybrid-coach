package it.andreaferra.hybridcoach.backup

import android.content.Context
import android.net.Uri
import it.andreaferra.hybridcoach.data.GymDao
import it.andreaferra.hybridcoach.data.ManualActivityDao
import it.andreaferra.hybridcoach.data.SettingsStore
import it.andreaferra.hybridcoach.data.TemplateDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Scrive e legge il backup su un file scelto dall'utente (Storage Access Framework):
 * può essere nella memoria del telefono o direttamente su Google Drive.
 */
class BackupRepository(
    private val context: Context,
    private val gymDao: GymDao,
    private val manualDao: ManualActivityDao,
    private val templateDao: TemplateDao,
    private val settings: SettingsStore,
) {
    /** Ritorna quante righe ha salvato. */
    suspend fun export(uri: Uri): Int = withContext(Dispatchers.IO) {
        val s = settings.current()
        val b = BackupFile(
            exportedAt = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).toString(),
            settings = BackupSettings(s.intervalsAthleteId, s.goal, s.myWhooshEmail, s.ftpW, s.maxHr),
            gym = gymDao.all().map { it.toRow() },
            manual = manualDao.all().map { it.toRow() },
            templates = templateDao.all().map { it.toRow() },
        )
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(encodeBackup(b).toByteArray()) }
            ?: error("Impossibile scrivere il file")
        b.gym.size + b.manual.size + b.templates.size
    }

    /** Aggiunge le righe mancanti; le impostazioni si ripristinano solo se vuote. Ritorna quante righe ha aggiunto. */
    suspend fun restore(uri: Uri): Int = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: error("Impossibile leggere il file")
        val b = decodeBackup(text)
        val plan = planRestore(
            b,
            existingGym = gymDao.all().map { it.toRow() },
            existingManual = manualDao.all().map { it.toRow() },
            existingTemplates = templateDao.all().map { it.toRow() },
        )
        gymDao.insertAll(plan.gym.map { it.toEntity() })
        manualDao.insertAll(plan.manual.map { it.toEntity() })
        templateDao.insertAll(plan.templates.map { it.toEntity() })
        settings.restoreIfEmpty(b.settings.intervalsAthleteId, b.settings.goal, b.settings.myWhooshEmail, b.settings.ftpW, b.settings.maxHr)
        plan.total
    }
}
