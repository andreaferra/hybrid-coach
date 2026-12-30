package it.andreaferra.hybridcoach.backup

import it.andreaferra.hybridcoach.data.GymEntry
import it.andreaferra.hybridcoach.data.ManualActivity
import it.andreaferra.hybridcoach.data.ProfileLimits
import it.andreaferra.hybridcoach.data.WorkoutTemplate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.LocalDate

/*
 * Formato del file di backup (JSON). Contiene solo i dati che esistono SOLO sul telefono:
 * palestra, attività manuali, schede e impostazioni non segrete.
 * API key e token NON ci sono: dopo un ripristino vanno reinseriti.
 * Il file NON è cifrato: chi lo apre legge email, profilo e allenamenti.
 * Funzioni pure: testate in BackupTest.
 */

/** Un backup vero è di pochi KB per mese: oltre 10 MB è il file sbagliato e leggerlo tutto esaurirebbe la memoria. */
const val MAX_BACKUP_BYTES = 10 * 1024 * 1024

/** Legge tutto lo stream, ma si ferma con un errore leggibile oltre [max] byte. */
fun readLimited(input: InputStream, max: Int = MAX_BACKUP_BYTES): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) return out.toByteArray()
        require(out.size() + n <= max) { "File troppo grande per essere un backup di Hybrid Coach" }
        out.write(buffer, 0, n)
    }
}

@Serializable
data class BackupFile(
    val format: String = "hybrid-coach-backup",
    val version: Int = 1,
    val exportedAt: String,
    val settings: BackupSettings,
    val gym: List<GymRow> = emptyList(),
    val manual: List<ManualRow> = emptyList(),
    val templates: List<TemplateRow> = emptyList(),
)

@Serializable
data class BackupSettings(
    val intervalsAthleteId: String = "", val goal: String = "", val myWhooshEmail: String = "",
    val ftpW: Int? = null, val maxHr: Int? = null,
    // Aggiunti dopo: null nei backup vecchi. La versione resta 1 perché chi non li conosce li ignora
    val lthr: Int? = null, val sleepNeedMin: Int? = null,
    val morningNotification: Boolean? = null, val morningMinute: Int? = null,
)

@Serializable
data class GymRow(val epochDay: Long, val exercise: String, val sets: Int, val reps: Int, val weightKg: Double? = null, val rpe: Int? = null)

@Serializable
data class ManualRow(
    val epochDay: Long, val startMinute: Int? = null, val kind: String, val title: String,
    val durationMin: Int, val distanceKm: Double? = null, val rpe: Int? = null,
)

@Serializable
data class TemplateRow(val name: String, val itemsJson: String)

fun GymEntry.toRow() = GymRow(epochDay, exercise, sets, reps, weightKg, rpe)
fun GymRow.toEntity() = GymEntry(epochDay = epochDay, exercise = exercise, sets = sets, reps = reps, weightKg = weightKg, rpe = rpe)
fun ManualActivity.toRow() = ManualRow(epochDay, startMinute, kind, title, durationMin, distanceKm, rpe)
fun ManualRow.toEntity() = ManualActivity(
    epochDay = epochDay, startMinute = startMinute, kind = kind, title = title,
    durationMin = durationMin, distanceKm = distanceKm, rpe = rpe,
)
fun WorkoutTemplate.toRow() = TemplateRow(name, itemsJson)
fun TemplateRow.toEntity() = WorkoutTemplate(name = name, itemsJson = itemsJson)

private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

fun encodeBackup(b: BackupFile): String = json.encodeToString(b)

/** Errore leggibile se il file non è un backup dell'app. */
fun decodeBackup(text: String): BackupFile {
    val b = runCatching { json.decodeFromString<BackupFile>(text) }
        .getOrElse { throw IllegalArgumentException("Il file non è un backup di Hybrid Coach") }
    require(b.format == "hybrid-coach-backup") { "Il file non è un backup di Hybrid Coach" }
    require(b.version <= 1) { "Backup creato da una versione più nuova dell'app: aggiornala prima" }
    return b
}

// Limiti larghi di proposito: fermano solo valori impossibili (file rovinato o modificato), non un dato strano scritto dall'utente
private const val MAX_COUNT = 100_000
private const val MAX_TEXT = 1_000
private const val MAX_TEMPLATE_TEXT = 100_000
private val VALID_DAYS = LocalDate.of(2000, 1, 1).toEpochDay()..LocalDate.of(2100, 1, 1).toEpochDay()

private fun validNumber(v: Double?) = v == null || (v.isFinite() && v in 0.0..MAX_COUNT.toDouble())
private fun validRpe(v: Int?) = v == null || v in 1..10

fun GymRow.isValid() = epochDay in VALID_DAYS && exercise.isNotBlank() && exercise.length <= MAX_TEXT &&
    sets in 1..MAX_COUNT && reps in 1..MAX_COUNT && validNumber(weightKg) && validRpe(rpe)

fun ManualRow.isValid() = epochDay in VALID_DAYS && (startMinute == null || startMinute in ProfileLimits.MINUTE_OF_DAY) &&
    kind.length <= MAX_TEXT && title.length <= MAX_TEXT && durationMin in 1..MAX_COUNT && validNumber(distanceKm) && validRpe(rpe)

fun TemplateRow.isValid() = name.isNotBlank() && name.length <= MAX_TEXT && itemsJson.length <= MAX_TEMPLATE_TEXT

/** Impostazioni fuori dagli intervalli del Profilo atleta = non presenti. */
fun BackupSettings.sanitized() = copy(
    ftpW = ftpW?.takeIf { it in ProfileLimits.FTP_W },
    maxHr = maxHr?.takeIf { it in ProfileLimits.MAX_HR },
    lthr = lthr?.takeIf { it in ProfileLimits.LTHR },
    sleepNeedMin = sleepNeedMin?.takeIf { it in ProfileLimits.SLEEP_NEED_MIN },
    morningMinute = morningMinute?.takeIf { it in ProfileLimits.MINUTE_OF_DAY },
)

/**
 * Cosa aggiungere per ripristinare: solo le righe che non ci sono già (così il ripristino si può ripetere).
 * [invalid]: righe del file scartate perché impossibili.
 */
data class RestorePlan(val gym: List<GymRow>, val manual: List<ManualRow>, val templates: List<TemplateRow>, val invalid: Int = 0) {
    val total get() = gym.size + manual.size + templates.size
}

/**
 * Righe del backup che mancano, **contando le ripetizioni**: tre blocchi uguali di squat nello stesso giorno sono tre righe
 * identiche e devono tornare tutte e tre (un semplice distinct ne teneva una sola).
 */
fun <T> missingRows(backup: List<T>, existing: List<T>): List<T> {
    val left = existing.groupingBy { it }.eachCount().toMutableMap()
    return backup.filter { row ->
        val n = left[row] ?: 0
        if (n > 0) left[row] = n - 1
        n == 0
    }
}

fun planRestore(backup: BackupFile, existingGym: List<GymRow>, existingManual: List<ManualRow>, existingTemplates: List<TemplateRow>) =
    RestorePlan(
        gym = missingRows(backup.gym.filter { it.isValid() }, existingGym),
        manual = missingRows(backup.manual.filter { it.isValid() }, existingManual),
        // Le schede già sul telefono si riconoscono dal nome e non si sovrascrivono; due schede diverse con lo stesso nome tornano entrambe
        templates = backup.templates.filter { it.isValid() }.distinct()
            .filter { t -> existingTemplates.none { it.name.equals(t.name, ignoreCase = true) } },
        invalid = backup.gym.count { !it.isValid() } + backup.manual.count { !it.isValid() } + backup.templates.count { !it.isValid() },
    )
