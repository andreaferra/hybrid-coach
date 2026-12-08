package it.andreaferra.hybridcoach.backup

import it.andreaferra.hybridcoach.data.GymEntry
import it.andreaferra.hybridcoach.data.ManualActivity
import it.andreaferra.hybridcoach.data.WorkoutTemplate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/*
 * Formato del file di backup (JSON). Contiene solo i dati che esistono SOLO sul telefono:
 * palestra, attività manuali, schede e impostazioni non segrete.
 * API key e token NON ci sono: dopo un ripristino vanno reinseriti.
 * Funzioni pure: testate in BackupTest.
 */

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

/** Cosa aggiungere per ripristinare: solo le righe che non ci sono già (così il ripristino si può ripetere). */
data class RestorePlan(val gym: List<GymRow>, val manual: List<ManualRow>, val templates: List<TemplateRow>) {
    val total get() = gym.size + manual.size + templates.size
}

fun planRestore(backup: BackupFile, existingGym: List<GymRow>, existingManual: List<ManualRow>, existingTemplates: List<TemplateRow>) =
    RestorePlan(
        gym = backup.gym.distinct().filter { it !in existingGym.toSet() },
        manual = backup.manual.distinct().filter { it !in existingManual.toSet() },
        // Le schede si riconoscono dal nome: una scheda con lo stesso nome non viene sovrascritta
        templates = backup.templates.distinctBy { it.name.lowercase() }
            .filter { t -> existingTemplates.none { it.name.equals(t.name, ignoreCase = true) } },
    )
