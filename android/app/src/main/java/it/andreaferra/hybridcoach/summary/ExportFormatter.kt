package it.andreaferra.hybridcoach.summary

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/*
 * Export dei dati in Markdown, pensato per essere incollato in un assistente AI (Claude, ChatGPT…).
 * Tabelle compatte: un'AI le legge bene e restano leggibili anche per una persona.
 * Funzione pura: testata in ExportFormatterTest.
 */

private val dateFmt = DateTimeFormatter.ofPattern("EEE dd/MM/yyyy", Locale.ITALIAN)

private fun fmt1(v: Double) = "%.1f".format(Locale.ITALIAN, v)

/** Testo da incollare nella chat dell'AI. [question] facoltativa: la richiesta finale per l'AI. */
fun exportMarkdown(summary: Summary, goal: String, generatedOn: LocalDate, question: String? = null): String = buildString {
    val days = summary.days.sortedBy { it.date } // dal più vecchio al più recente: più naturale da leggere
    val from = days.firstOrNull()?.date
    val to = days.lastOrNull()?.date

    appendLine("# Dati di allenamento – Hybrid Coach")
    appendLine()
    appendLine("Sono un ciclista amatoriale che fa anche palestra (forza). Qui sotto i miei dati degli ultimi ${days.size} giorni" +
        (if (from != null && to != null) " (${from.format(dateFmt)} – ${to.format(dateFmt)})" else "") + ", esportati il ${generatedOn.format(dateFmt)}.")
    appendLine()

    appendLine("## Obiettivo")
    appendLine(goal.trim().ifBlank { "Non indicato." })
    appendLine()

    appendLine("## Ultimi 7 giorni")
    appendLine("- Allenamenti: ${summary.weeklyRides + summary.weeklyGymSessions + summary.weeklyOther} (bici ${summary.weeklyRides}, giorni di forza ${summary.weeklyGymSessions}, altro ${summary.weeklyOther})")
    appendLine("- Carico bici (TSS/training load): ${summary.weeklyLoad}")
    summary.hrvAvg?.let { appendLine("- HRV media del periodo: $it ms") }
    summary.restingHrAvg?.let { appendLine("- FC a riposo media del periodo: $it bpm") }
    appendLine()

    summary.readiness?.let { r ->
        appendLine("## Prontezza di oggi: ${r.score}/100 (${r.level})")
        appendLine("Punteggio calcolato dall'app (non è il Training Readiness di Garmin): media pesata dei componenti 0-100.")
        appendLine()
        appendLine("| Componente | Punteggio | Peso | Dato |")
        appendLine("|---|---|---|---|")
        r.components.forEach { c -> appendLine("| ${c.name} | ${c.score} | ${(c.weight * 100).roundToInt()}% | ${c.detail} |") }
        appendLine()
    }

    val history = summary.readinessHistory.filter { it.score != null }
    if (history.isNotEmpty()) {
        appendLine("## Prontezza giorno per giorno")
        appendLine(history.joinToString(" · ") { "${it.date.dayOfMonth}/${it.date.monthValue}: ${it.score}" })
        appendLine()
    }

    appendLine("## Attività")
    val activities = days.flatMap { d -> d.activities }
    if (activities.isEmpty()) {
        appendLine("Nessuna attività registrata.")
    } else {
        appendLine("| Data | Ora | Tipo | Nome | Durata min | Km | Carico | NP W | Pot. media W | FC media | Fonte |")
        appendLine("|---|---|---|---|---|---|---|---|---|---|---|")
        activities.forEach { a ->
            val kind = when (a.kind) {
                ActivityKind.RIDE -> "Bici"
                ActivityKind.STRENGTH -> "Forza"
                ActivityKind.OTHER -> "Altro"
            }
            val load = a.load?.let { if (a.loadEstimated) "≈$it" else "$it" } ?: ""
            appendLine(
                "| ${a.date.format(dateFmt)} | ${a.start?.let { "%02d:%02d".format(it.hour, it.minute) } ?: ""} | $kind | ${a.title.cell()} | " +
                    "${a.durationSec?.let { it / 60 } ?: ""} | ${a.distanceM?.takeIf { it > 0 }?.let { fmt1(it / 1000) } ?: ""} | $load | " +
                    "${a.normalizedW ?: ""} | ${a.avgW ?: ""} | ${a.avgHr ?: ""} | ${a.source.label} |"
            )
        }
        if (activities.any { it.loadEstimated }) appendLine("\n≈ = carico stimato da durata e fatica percepita (RPE).")
    }
    appendLine()

    val gymDays = days.filter { it.gym.isNotEmpty() }
    if (gymDays.isNotEmpty()) {
        appendLine("## Palestra (esercizi registrati)")
        gymDays.forEach { d -> appendLine("- ${d.date.format(dateFmt)}: ${d.gym.joinToString("; ")}") }
        appendLine()
    }

    appendLine("## Recupero giornaliero")
    appendLine("| Data | HRV ms | FC riposo | Sonno h |")
    appendLine("|---|---|---|---|")
    days.forEach { d ->
        val r = d.recovery
        appendLine("| ${d.date.format(dateFmt)} | ${r?.hrvMs?.roundToInt() ?: ""} | ${r?.restingHr ?: ""} | ${r?.sleepHours?.let { fmt1(it) } ?: ""} |")
    }
    appendLine()

    if (summary.warnings.isNotEmpty()) {
        appendLine("## Note sui dati")
        summary.warnings.forEach { appendLine("- $it") }
        appendLine()
    }

    appendLine("## Richiesta")
    appendLine(
        question?.takeIf { it.isNotBlank() }
            ?: "Analizza questi dati rispetto al mio obiettivo: com'è andato il periodo, carico e recupero sono equilibrati " +
            "tra bici e palestra, e cosa mi consigli per i prossimi 7 giorni?"
    )
}

/** Evita che un nome con "|" o a capo rompa la tabella Markdown. */
private fun String.cell() = replace("|", "/").replace("\n", " ").trim()
