package it.andreaferra.hybridcoach.summary

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/*
 * Export dei dati in Markdown, pensato per essere incollato in un assistente AI (Claude, ChatGPT…).
 * Tabelle compatte: un'AI le legge bene e restano leggibili anche per una persona.
 * Dati mancanti = "n.d.", mai una cella vuota o uno 0: così l'AI non scambia un dato assente per un valore zero.
 * Funzione pura: testata in ExportFormatterTest.
 */

private val dateFmt = DateTimeFormatter.ofPattern("EEE dd/MM/yyyy", Locale.ITALIAN)

/** Etichetta dei dati mancanti nelle tabelle. */
const val MISSING = "n.d."

private fun fmt1(v: Double) = "%.1f".format(Locale.ITALIAN, v)
private fun fmt2(v: Double) = "%.2f".format(Locale.ITALIAN, v)

/** Valore o "n.d.": distingue il dato mancante dallo zero misurato. */
private fun Any?.orNd(): String = this?.toString() ?: MISSING

/** Avviso se l'ultimo peso manca o è più vecchio di CoachConfig.Export.WEIGHT_STALE_DAYS giorni; null se è recente. */
fun weightWarning(weight: List<WeightPoint>, today: LocalDate): String? {
    val last = weight.maxByOrNull { it.date } ?: return "Nessun peso registrato nelle ultime 8 settimane."
    val age = ChronoUnit.DAYS.between(last.date, today)
    return if (age > CoachConfig.Export.WEIGHT_STALE_DAYS) "Ultimo peso di $age giorni fa (${last.date.format(dateFmt)}): potrebbe non essere attuale." else null
}

/** Testo da incollare nella chat dell'AI. [question] facoltativa: la richiesta finale per l'AI. */
fun exportMarkdown(summary: Summary, goal: String, generatedOn: LocalDate, question: String? = null): String = buildString {
    val days = summary.days.sortedBy { it.date } // dal più vecchio al più recente: più naturale da leggere
    val from = days.firstOrNull()?.date
    val to = days.lastOrNull()?.date

    appendLine("# Dati di allenamento – Hybrid Coach")
    appendLine()
    appendLine("Sono uno sportivo amatoriale che fa sport aerobici (bici, corsa, nuoto, camminata…) e palestra (forza). Qui sotto i miei dati degli ultimi ${days.size} giorni" +
        (if (from != null && to != null) " (${from.format(dateFmt)} – ${to.format(dateFmt)})" else "") + ", esportati il ${generatedOn.format(dateFmt)}.")
    appendLine()
    appendLine("Legenda: **$MISSING** = dato non disponibile (non registrato o non misurato); **0** = valore misurato pari a zero.")
    appendLine()

    appendLine("## Obiettivo")
    appendLine(goal.trim().ifBlank { "Non indicato." })
    appendLine()

    summary.params?.let { p ->
        appendLine("## Parametri usati nei calcoli")
        appendLine("- FTP: ${p.ftpW?.let { "$it W (" + (if (p.ftpFromProfile) "profilo" else "Intervals.icu") + ")" } ?: MISSING}")
        appendLine("- FC massima: ${p.maxHr?.let { "$it bpm (" + (if (p.maxHrFromProfile) "profilo" else "Intervals.icu") + ")" } ?: MISSING}")
        appendLine("- FC a riposo (media personale): ${p.restHr?.let { "$it bpm" } ?: MISSING}")
        appendLine("- FC di soglia (riposo + 85% della riserva, usata per l'hrTSS): ${p.thresholdHr?.let { "$it bpm" } ?: MISSING}")
        appendLine("- Bisogno di sonno: ${fmt1(p.sleepNeedH)} h")
        appendLine()
    }

    appendLine("## Ultimi 7 giorni")
    appendLine("- Allenamenti: ${summary.weeklyEndurance + summary.weeklyGymSessions} (aerobici ${summary.weeklyEndurance}, giorni di forza ${summary.weeklyGymSessions})")
    appendLine("- Carico aerobico (scala tipo TSS, 1 h alla soglia ≈ 100): ${summary.weeklyLoad}" +
        summary.weeklyLoadByKind.takeIf { it.isNotEmpty() }
            ?.entries?.sortedByDescending { it.value }?.joinToString(", ", " (", ")") { "${it.key.label.lowercase()} ${it.value}" }.orEmpty())
    summary.hrvAvg?.let { appendLine("- HRV media del periodo: $it ms") }
    summary.restingHrAvg?.let { appendLine("- FC a riposo media del periodo: $it bpm") }
    summary.load.lastOrNull()?.let { l ->
        appendLine("- Carico totale (aerobico + palestra) della settimana: ${summary.weeklyTotalLoad} (forza ${summary.weeklyStrengthLoad})")
        appendLine("- Oggi: fatica (ATL 7 gg) ${l.atl.roundToInt()}, forma (CTL 42 gg) ${l.ctl.roundToInt()}, freschezza (TSB) ${l.tsb.roundToInt()}, " +
            "fatica muscolare (solo forza, 3,5 gg) ${l.muscleAtl.roundToInt()}")
    }
    appendLine()

    summary.trainingStatus?.let { ts ->
        appendLine("## Stato dell'allenamento (sport aerobici): ${ts.state.label}")
        appendLine("Calcolato dall'app con la logica del Training Status di Garmin. ${ts.reason}")
        appendLine()
        ts.factors.forEach { (name, value) -> appendLine("- $name: $value") }
        if (ts.withoutVo2max) appendLine("- Nota: VO2max non disponibile, stato stimato solo da HRV e carico.")
        appendLine()
    }

    summary.strengthFitness?.let { f ->
        appendLine("## Livello di forma palestra: ${f.score}/100" + (f.trend?.let { " (${if (it > 0) "+$it" else "$it"} in 4 settimane)" } ?: ""))
        f.components.forEach { appendLine("- ${it.name} ${it.score}: ${it.detail}") }
        appendLine()
    }

    if (summary.hrvBaseline != null || summary.rhrBaseline != null) {
        appendLine("## Baseline personali (60 giorni) e trend")
        appendLine("Range normale = media ± 1 deviazione standard. Trend = media degli ultimi 7 giorni contro i 28 precedenti.")
        appendLine()
        appendLine("| Indicatore | Media 60 gg | Range normale | Oggi | Media 7 gg | Media 28 gg prec. | Trend |")
        appendLine("|---|---|---|---|---|---|---|")
        summary.hrvBaseline?.let { b ->
            appendLine("| HRV (ms, scala log) | ${b.mean.roundToInt()} | ${b.low.roundToInt()}-${b.high.roundToInt()} | ${b.today?.roundToInt().orNd()} | " +
                "${b.recent7.roundToInt()} | ${b.previous28?.roundToInt().orNd()} | ${b.previous28?.let { pct(b.recent7 / it - 1) } ?: MISSING} |")
        }
        summary.rhrBaseline?.let { b ->
            appendLine("| FC a riposo (bpm) | ${b.mean.roundToInt()} | ${b.low.roundToInt()}-${b.high.roundToInt()} | ${b.today?.roundToInt().orNd()} | " +
                "${fmt1(b.recent7)} | ${b.previous28?.let { fmt1(it) }.orNd()} | ${b.previous28?.let { signed(b.recent7 - it) + " bpm" } ?: MISSING} |")
        }
        appendLine()
    }

    summary.readiness?.let { r ->
        appendLine("## Prontezza di oggi: ${r.score}/100 (${r.level})")
        appendLine("Punteggio calcolato dall'app con la logica del Training Readiness di Garmin: 100 meno le penalità dei componenti.")
        appendLine()
        appendLine("| Componente | Punteggio | Penalità | Dato |")
        appendLine("|---|---|---|---|")
        r.components.forEach { c -> appendLine("| ${c.name} | ${c.score} | ${if (c.penalty > 0) "−${c.penalty}" else "0"} | ${c.detail.cell()} |") }
        if (r.notes.isNotEmpty()) {
            appendLine()
            r.notes.forEach { appendLine("- ⚠ $it") }
        }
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
        appendLine("| Data | Ora | Tipo | Nome | Durata min | Km | Carico | Calcolo | IF | NP W | Pot. media W | FC media | Beneficio | Fonte |")
        appendLine("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|")
        activities.forEach { a ->
            val load = a.load?.let { if (a.loadEstimated) "≈$it" else "$it" } ?: MISSING
            val basis = if (a.load != null) a.loadBasis?.label ?: MISSING else MISSING
            // IF solo per la bici: per gli altri sport non si calcola (non è "mancante")
            val intensity = if (a.kind == ActivityKind.RIDE) a.intensityFactor?.let { fmt2(it) } ?: MISSING else "–"
            val power = if (a.kind == ActivityKind.RIDE) a.normalizedW.orNd() to a.avgW.orNd() else "–" to "–"
            appendLine(
                "| ${a.date.format(dateFmt)} | ${a.start?.let { "%02d:%02d".format(it.hour, it.minute) } ?: MISSING} | ${a.kind.label} | " +
                    "${a.title.cell()}${if (a.possibleWarmup) " (possibile riscaldamento)" else ""} | " +
                    "${a.durationSec?.let { it / 60 }.orNd()} | ${a.distanceM?.let { fmt1(it / 1000) }.orNd()} | $load | $basis | $intensity | " +
                    "${power.first} | ${power.second} | ${a.avgHr.orNd()} | ${a.benefit?.benefit ?: "–"} | ${a.source.label} |"
            )
        }
        appendLine("\nCalcolo del carico: potenza = TSS da NP/FTP (solo bici, IF = NP/FTP); cardio = hrTSS dalla FC media; " +
            "RPE = stima da durata e fatica percepita (≈); RPE seduta = forza, minuti × RPE × 0,113; fonte = valore di Intervals.icu. " +
            "\"–\" = non si applica a quel tipo di attività.")
    }
    appendLine()

    val gymRows = gymSessionRows(days)
    val gymDays = days.filter { it.gym.isNotEmpty() }
    if (gymRows.isNotEmpty() || gymDays.isNotEmpty()) {
        appendLine("## Palestra")
        if (gymRows.isNotEmpty()) {
            appendLine("| Data | Seduta | Durata min | RPE | Serie | Volume kg×rip | Carico | Fonte |")
            appendLine("|---|---|---|---|---|---|---|---|")
            gymRows.forEach { appendLine(it) }
            appendLine("\nRPE con \"≈\" = stimato da FC media e numero di serie (non indicato). Volume = somma di kg × ripetizioni delle serie allenanti.")
            appendLine()
        }
        if (gymDays.isNotEmpty()) {
            appendLine("Esercizi:")
            gymDays.forEach { d -> appendLine("- ${d.date.format(dateFmt)}: ${d.gym.joinToString("; ")}") }
        }
        appendLine()
    }

    appendLine("## Recupero giornaliero")
    appendLine("| Data | HRV ms | FC riposo | Sonno h (dormito) | Punteggio sonno Garmin | Prontezza app | Training Readiness Garmin |")
    appendLine("|---|---|---|---|---|---|---|")
    val appReadiness = summary.readinessHistory.associate { it.date to it.score }
    days.forEach { d ->
        val r = d.recovery
        appendLine(
            "| ${d.date.format(dateFmt)} | ${r?.hrvMs?.roundToInt().orNd()} | ${r?.restingHr.orNd()} | ${r?.sleepHours?.let { fmt1(it) }.orNd()} | " +
                "${r?.deviceSleepScore?.roundToInt().orNd()} | ${appReadiness[d.date].orNd()} | ${r?.deviceReadiness.orNd()} |"
        )
    }
    appendLine()

    if (summary.load.isNotEmpty()) {
        appendLine("## Carico giornaliero (sport aerobici + palestra)")
        appendLine("Calcolato dall'app sommando tutte le fonti; la palestra con session-RPE. Fatica muscolare = solo forza, costante 3,5 giorni.")
        appendLine()
        appendLine("| Data | Carico | di cui forza | Fatica (ATL) | Forma (CTL) | Freschezza (TSB) | Fatica muscolare |")
        appendLine("|---|---|---|---|---|---|---|")
        summary.load.forEach { l ->
            appendLine("| ${l.date.format(dateFmt)} | ${l.load.roundToInt()} | ${l.strength.roundToInt()} | ${l.atl.roundToInt()} | ${l.ctl.roundToInt()} | " +
                "${l.tsb.roundToInt()} | ${l.muscleAtl.roundToInt()} |")
        }
        appendLine()
    }

    summary.whoop?.let { w ->
        val t = w.today
        fun d1(v: Double) = "%.1f".format(java.util.Locale.ITALIAN, v)
        appendLine("## Recovery e strain (stile WHOOP, calcolati dall'app)")
        appendLine("Strain 0-21 dal carico del giorno (logaritmico); recovery % da HRV di stanotte vs media 30 gg, FC a riposo e prestazione del sonno.")
        appendLine()
        appendLine("- Recovery oggi: " + (t.recovery?.let { "${it.pct}% (${it.color.label.lowercase()})" } ?: "n.d."))
        appendLine("- Strain oggi: ${d1(t.strain)} (${strainBand(t.strain).label.lowercase()})" +
            (if (t.targetMin != null && t.targetMax != null) "; target ${d1(t.targetMin)}-${d1(t.targetMax)}" else ""))
        val n = t.sleepNeedTonight
        appendLine("- Bisogno di sonno stanotte: ${formatDuration(n.totalMin * 60)} (base ${n.baseMin} min, sforzo +${n.strainMin}, debito +${n.debtMin}, sonnellini −${n.napMin})")
        appendLine()
        appendLine("| Data | Strain | Recovery % | Prestazione sonno |")
        appendLine("|---|---|---|---|")
        w.history.forEach { p ->
            appendLine("| ${p.date.format(dateFmt)} | ${d1(p.strain)} | ${p.recoveryPct ?: "n.d."} | ${p.sleepPerformance?.let { "${(it * 100).roundToInt()}%" } ?: "n.d."} |")
        }
        appendLine()
    }

    summary.zoneTargets?.let { t ->
        appendLine("## Obiettivi per zona (Load Focus, ultime 4 settimane)")
        appendLine("Carico delle 4 settimane: ${t.total} (sport aerobici e palestra, camminate escluse, come il Load Focus di Garmin); range = quote di questo carico.")
        appendLine()
        appendLine("| Zona | Carico 4 sett. | Range ottimale | Stato |")
        appendLine("|---|---|---|---|")
        t.bands.forEach { b ->
            val state = when {
                b.reached -> "ok"
                b.missingLoad > 0 -> "manca ${b.missingLoad} (≈ ${formatDuration(b.missingSec)})"
                else -> "in eccesso"
            }
            appendLine("| ${b.band.label} | ${b.load} | ${b.minLoad}-${b.maxLoad} | $state |")
        }
        appendLine()
        appendLine(t.message)
        appendLine()
    }

    if (summary.zoneWeeks.any { it.split.totalSec > 0 }) {
        appendLine("## Zone di allenamento (sport aerobici, minuti per settimana)")
        appendLine("Aerobica bassa = zone 1-2, aerobica alta = zone 3-4, anaerobica = zona 5 e oltre.")
        appendLine()
        appendLine("| Settimana dal | Aerobica bassa | Aerobica alta | Anaerobica |")
        appendLine("|---|---|---|---|")
        summary.zoneWeeks.forEach { w ->
            appendLine("| ${w.weekStart.format(dateFmt)} | ${w.split.lowSec / 60} | ${w.split.highSec / 60} | ${w.split.anaerobicSec / 60} |")
        }
        if (summary.zoneWeeks.any { it.split.estimated }) appendLine("\nAlcune attività senza dettaglio per zona sono stimate dall'intensità media.")
        appendLine()
    }

    val nightsWithStages = days.filter { it.recovery?.sleepStages != null }
    if (nightsWithStages.isNotEmpty()) {
        appendLine("## Fasi del sonno (minuti)")
        appendLine("Senza fasi distinte (o REM pari a 0, cioè non rilevato) le colonne sono $MISSING.")
        appendLine()
        appendLine("| Notte che finisce il | Dormito | Profondo | Leggero | REM | Sveglio |")
        appendLine("|---|---|---|---|---|---|")
        nightsWithStages.forEach { d ->
            val st = d.recovery!!.sleepStages!!
            val staged = st.deep + st.light + st.rem > 0
            fun stage(v: Int) = if (staged) "$v" else MISSING
            appendLine("| ${d.date.format(dateFmt)} | ${st.asleep} | ${stage(st.deep)} | ${stage(st.light)} | " +
                "${if (staged && st.rem > 0) "${st.rem}" else MISSING} | ${stage(st.awake)} |")
        }
        appendLine()
    }

    appendLine("## Peso")
    if (summary.weight.isNotEmpty()) {
        appendLine(summary.weight.joinToString(" · ") { "${it.date.dayOfMonth}/${it.date.monthValue}: ${fmt1(it.kg)} kg" })
    }
    weightWarning(summary.weight, generatedOn)?.let { appendLine("⚠ $it") }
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
            "tra sport aerobici e palestra, e cosa mi consigli per i prossimi 7 giorni?"
    )
}

/**
 * Righe della tabella palestra: ogni seduta di forza (orologio, Hevy, manuale) con RPE, serie, volume e carico;
 * più i giorni con palestra registrata solo nell'app (nessuna seduta di forza da altre fonti).
 */
internal fun gymSessionRows(days: List<DaySummary>): List<String> = days.flatMap { d ->
    val strength = d.activities.filter { it.kind == ActivityKind.STRENGTH }
    val date = d.date.format(dateFmt)
    if (strength.isNotEmpty()) {
        strength.map { a ->
            val rpe = a.sessionRpe?.let { (if (a.rpeEstimated) "≈" else "") + fmt1(it) } ?: MISSING
            "| $date | ${a.title.cell()} | ${a.durationSec?.let { it / 60 }.orNd()} | $rpe | ${(a.sets ?: d.appGym?.sets).orNd()} | " +
                "${(a.volumeKg ?: d.appGym?.volumeKg)?.roundToInt().orNd()} | ${a.load?.let { if (a.loadEstimated) "≈$it" else "$it" } ?: MISSING} | ${a.source.label} |"
        }
    } else {
        listOfNotNull(d.appGym?.let { g ->
            "| $date | Palestra (app) | ≈${g.durationMin} | ${(if (g.rpeEstimated) "≈" else "") + fmt1(g.rpe)} | ${g.sets} | " +
                "${g.volumeKg?.roundToInt().orNd()} | ≈${g.load.roundToInt()} | App |"
        })
    }
}

private fun pct(v: Double) = (if (v >= 0) "+" else "−") + "${(kotlin.math.abs(v) * 100).roundToInt()}%"
private fun signed(v: Double) = (if (v >= 0) "+" else "−") + fmt1(kotlin.math.abs(v))

/** Evita che un nome con "|" o a capo rompa la tabella Markdown. */
private fun String.cell() = replace("|", "/").replace("\n", " ").trim()
