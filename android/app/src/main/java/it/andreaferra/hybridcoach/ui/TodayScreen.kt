package it.andreaferra.hybridcoach.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.andreaferra.hybridcoach.health.StageType
import it.andreaferra.hybridcoach.summary.ActivityItem
import it.andreaferra.hybridcoach.summary.IntensitySplit
import it.andreaferra.hybridcoach.summary.ActivityKind
import it.andreaferra.hybridcoach.summary.ActivitySource
import it.andreaferra.hybridcoach.summary.DaySummary
import it.andreaferra.hybridcoach.summary.FitnessScore
import it.andreaferra.hybridcoach.summary.TrainingState
import it.andreaferra.hybridcoach.summary.Summary
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val headerDate = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ITALIAN)

@Composable
fun TodayScreen(vm: TodayViewModel, exportVm: ExportViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val granted by vm.healthGranted.collectAsStateWithLifecycle()
    val update by vm.update.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { vm.onPermissionsChanged() }
    HandleExportResult(exportVm)

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        LocalDate.now().format(headerDate).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelLarge, color = HcColors.Muted,
                    )
                    Text("Oggi", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    (state as? SummaryState.Ready)?.let { r ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Aggiornato " + updatedLabel(r.updatedAtMillis),
                                style = MaterialTheme.typography.labelMedium, color = HcColors.Muted,
                            )
                            if (r.refreshing) {
                                Spacer(Modifier.width(8.dp))
                                CircularProgressIndicator(Modifier.size(12.dp), color = HcColors.Accent, strokeWidth = 2.dp)
                            }
                        }
                    }
                }
                // Esporta subito 14 giorni per un'AI; più opzioni in Impostazioni > Esporta per AI
                IconButton(onClick = { exportVm.export(14, "", share = true) }) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = "Esporta per AI", tint = HcColors.Accent)
                }
                IconButton(onClick = vm::refresh) { Icon(Icons.Filled.Refresh, contentDescription = "Aggiorna", tint = HcColors.Accent) }
            }
        }

        update?.let { u ->
            item {
                HcCard(title = "Aggiornamento disponibile", icon = Icons.Outlined.SystemUpdate) {
                    Text("È uscita la build ${u.buildNumber}. Si installa sopra quella attuale senza perdere i dati.")
                    Button(onClick = { uriHandler.openUri(u.url) }) { Text("Scarica") }
                }
            }
        }

        if (!vm.healthAvailable) {
            item { HcCard { Text("Health Connect non è disponibile su questo telefono (serve Android 14 o l'app Health Connect).") } }
        } else if (!granted) {
            item {
                HcCard(title = "Dati di recupero", icon = Icons.Outlined.FavoriteBorder) {
                    Text("Serve l'accesso a HRV, FC a riposo, sonno e allenamenti che Garmin Connect scrive in Health Connect.")
                    Button(onClick = { permissionLauncher.launch(vm.healthPermissions()) }) { Text("Concedi accesso") }
                }
            }
        }

        when (val s = state) {
            SummaryState.Loading -> item {
                Row(Modifier.fillMaxWidth().padding(32.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = HcColors.Accent)
                }
            }
            is SummaryState.Error -> item { HcCard { Text(s.message, color = MaterialTheme.colorScheme.error) } }
            is SummaryState.Ready -> {
                s.summary.readiness?.let { r -> item { ReadinessCard(r, s.summary.readinessHistory, s.summary.days.maxByOrNull { it.date }?.recovery?.deviceReadiness) } }
                if (s.summary.trainingStatus != null || s.summary.strengthFitness != null) item { FitnessCard(s.summary) }
                item { WeekCard(s.summary) }
                if (s.summary.load.isNotEmpty()) item { LoadCard(s.summary) }
                if (s.summary.zoneWeeks.any { it.split.totalSec > 0 }) item { ZonesCard(s.summary) }
                item { RecoveryCard(s.summary) }
                if (s.summary.lastNight != null || s.summary.days.any { it.recovery?.sleepStages != null }) item { SleepCard(s.summary) }
                if (s.summary.weight.size >= 2) item { WeightCard(s.summary) }
                if (s.summary.warnings.isNotEmpty()) {
                    item {
                        // Avvisi, non errori: l'app mostra comunque i dati delle altre fonti
                        HcCard(title = "Avvisi", icon = Icons.Outlined.WarningAmber) {
                            s.summary.warnings.forEach { w ->
                                Row(verticalAlignment = Alignment.Top) {
                                    Text("•", color = HcColors.Warning)
                                    Spacer(Modifier.width(8.dp))
                                    Text(w, style = MaterialTheme.typography.bodySmall, color = HcColors.Warning)
                                }
                            }
                        }
                    }
                }
                item { SectionTitle("Ultimi ${s.summary.days.size} giorni", help = Help.ACTIVITY_LEGEND) }
                items(s.summary.days, key = { it.date.toEpochDay() }) { DayCard(it, s.summary) }
                item { Spacer(Modifier.size(16.dp)) }
            }
        }
    }
}

@Composable
private fun WeekCard(summary: Summary) {
    val total = summary.weeklyEndurance + summary.weeklyGymSessions
    HcCard(title = "Ultimi 7 giorni", icon = Icons.Outlined.CalendarMonth) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("$total", "allenamenti", Modifier.weight(1f), valueColor = HcColors.Accent, help = Help.WEEK_TOTAL)
            StatTile("${summary.weeklyEndurance}", "aerobici", Modifier.weight(1f), help = Help.WEEK_ENDURANCE)
            StatTile("${summary.weeklyGymSessions}", "forza", Modifier.weight(1f), help = Help.WEEK_STRENGTH)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("${summary.weeklyLoad}", "carico aerobico", Modifier.weight(1f), help = Help.WEEK_LOAD)
        }
        // Ripartizione del carico per sport, solo se ce n'è più di uno
        if (summary.weeklyLoadByKind.size > 1) {
            Text(
                summary.weeklyLoadByKind.entries.sortedByDescending { it.value }.joinToString("  ·  ") { "${it.key.label} ${it.value}" },
                style = MaterialTheme.typography.labelMedium, color = HcColors.Muted,
            )
        }
    }
}

/**
 * Stato di forma: per gli sport aerobici lo stato dell'allenamento come Garmin (etichetta + fattori),
 * per la palestra il livello 0-100. Diverso dalla prontezza, che dice quanto sei riposato oggi.
 */
@Composable
private fun FitnessCard(summary: Summary) {
    HcCard(title = "Stato di forma", icon = Icons.Outlined.EmojiEvents, help = Help.FITNESS_CARD) {
        summary.trainingStatus?.let { ts ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ts.state.label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = trainingStateColor(ts.state))
                Spacer(Modifier.width(6.dp))
                InfoButton(Help.TRAINING_STATUS)
            }
            Text(ts.reason, style = MaterialTheme.typography.bodyMedium)
            Text(ts.state.advice, style = MaterialTheme.typography.bodySmall, color = HcColors.Muted)
            ts.factors.forEach { (name, value) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(name, style = MaterialTheme.typography.bodySmall, color = HcColors.Muted, modifier = Modifier.weight(0.35f))
                    Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.65f))
                }
            }
        }
        summary.strengthFitness?.let { f ->
            FitnessTile(f, "palestra", HcColors.Accent2, Help.FITNESS_STRENGTH, Modifier.fillMaxWidth())
            f.components.forEach { c -> Text("${c.name} ${c.score}: ${c.detail}", style = MaterialTheme.typography.bodySmall, color = HcColors.Muted) }
        }
    }
}

/** Colori degli stati come in Garmin Connect. */
private fun trainingStateColor(s: TrainingState): Color = when (s) {
    TrainingState.PEAKING -> Color(0xFF9B6BFF)
    TrainingState.PRODUCTIVE -> Color(0xFF3CC46B)
    TrainingState.MAINTAINING -> Color(0xFFF2C744)
    TrainingState.RECOVERY -> Color(0xFF3D8BFF)
    TrainingState.UNPRODUCTIVE -> Color(0xFFE67E22)
    TrainingState.STRAINED -> Color(0xFFD63AC4)
    TrainingState.DETRAINING -> Color(0xFF9AA0A6)
    TrainingState.OVERREACHING -> Color(0xFFFF6B5E)
}

/** Punteggio 0-100 con l'andamento a 4 settimane sotto ("+5 in 4 sett."). */
@Composable
private fun FitnessTile(f: FitnessScore, label: String, color: Color, help: HelpText, modifier: Modifier) {
    val trend = f.trend?.let { t -> (if (t > 0) "▲ +$t" else if (t < 0) "▼ $t" else "= 0") + " in 4 sett." }
    StatTile("${f.score}", label, modifier, valueColor = color, sub = trend, help = help)
}

/** Carico totale sport aerobici + palestra: fatica (7 gg), forma (42 gg), freschezza = forma − fatica. */
@Composable
private fun LoadCard(summary: Summary) {
    val today = summary.load.last()
    val tsb = today.tsb.roundToInt()
    HcCard(title = "Carico totale", icon = Icons.Outlined.ShowChart, help = Help.LOAD_CARD) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("${today.atl.roundToInt()}", "fatica", Modifier.weight(1f), valueColor = HcColors.Accent2, help = Help.ATL)
            StatTile("${today.ctl.roundToInt()}", "forma", Modifier.weight(1f), valueColor = HcColors.Accent, help = Help.CTL)
            StatTile(
                (if (tsb > 0) "+" else "") + tsb, "freschezza", Modifier.weight(1f), help = Help.TSB,
                valueColor = when {
                    tsb < -25 -> Color(0xFFFF6B5E)
                    tsb < -10 -> Color(0xFFE67E22)
                    else -> HcColors.Text
                },
            )
            StatTile("${today.muscleAtl.roundToInt()}", "fatica musc.", Modifier.weight(1f), valueColor = HcColors.Accent2, help = Help.MUSCLE_ATL)
        }
        Text(
            "Settimana: ${summary.weeklyTotalLoad} di carico (aerobico ${summary.weeklyLoad}, forza ${summary.weeklyStrengthLoad}). " +
                "Freschezza molto negativa = accumulo di fatica.",
            style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
        )
        LineChart(
            listOf(
                ChartSeries("Fatica", HcColors.Accent2, summary.load.map { it.date to it.atl }),
                ChartSeries("Forma", HcColors.Accent, summary.load.map { it.date to it.ctl }),
            ),
        )
    }
}

// ── Zone di allenamento ──

private val ZoneLow = Color(0xFF4DD0E1)
private val ZoneHigh = Color(0xFFF5B041)
private val ZoneAnaerobic = Color(0xFFE056A0)

/** Tempo negli sport aerobici diviso in aerobica bassa, aerobica alta e anaerobica (ultime 4 settimane). */
@Composable
private fun ZonesCard(summary: Summary) {
    val total = summary.zoneWeeks.fold(IntensitySplit()) { acc, w -> acc + w.split }
    val sum = total.totalSec.coerceAtLeast(1)
    HcCard(title = "Zone di allenamento", icon = Icons.Outlined.Speed, help = Help.ZONES) {
        Text("Ultime 4 settimane, solo sport aerobici", style = MaterialTheme.typography.labelMedium, color = HcColors.Muted)
        listOf(
            Triple("Aerobica bassa", total.lowSec, ZoneLow),
            Triple("Aerobica alta", total.highSec, ZoneHigh),
            Triple("Anaerobica", total.anaerobicSec, ZoneAnaerobic),
        ).forEach { (name, sec, color) ->
            val pct = sec * 100 / sum
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row {
                    Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text("${formatHm(sec)} · $pct%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                LinearProgressIndicator(
                    progress = { sec.toFloat() / sum }, color = color, trackColor = HcColors.Tile,
                    modifier = Modifier.fillMaxWidth().height(8.dp), strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {},
                )
            }
        }
        val weekLabel = DateTimeFormatter.ofPattern("d/M")
        StackedBarChart(
            summary.zoneWeeks.map { w -> w.weekStart.format(weekLabel) to listOf(w.split.lowSec / 3600.0, w.split.highSec / 3600.0, w.split.anaerobicSec / 3600.0) },
            listOf(ZoneLow, ZoneHigh, ZoneAnaerobic),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LegendDot("bassa", ZoneLow); LegendDot("alta", ZoneHigh); LegendDot("anaerobica", ZoneAnaerobic)
        }
        if (total.estimated) {
            Text(
                "Alcune attività non hanno il dettaglio per zona: sono stimate dall'intensità media o dalla fatica percepita.",
                style = MaterialTheme.typography.labelSmall, color = HcColors.Muted,
            )
        }
    }
}

private fun formatHm(sec: Int): String = if (sec >= 3600) "${sec / 3600} h ${(sec % 3600) / 60} min" else "${sec / 60} min"

// ── Sonno ──

private val SleepDeep = Color(0xFF3949AB)
private val SleepLight = Color(0xFF64B5F6)
private val SleepRem = Color(0xFFBA68C8)
private val SleepAwake = Color(0xFFF5B041)
private val SleepOther = Color(0xFF78909C)

@Composable
private fun SleepCard(summary: Summary) {
    val todayStages = summary.days.firstOrNull()?.recovery?.sleepStages
    HcCard(title = "Sonno di stanotte", icon = Icons.Outlined.Bedtime, help = Help.SLEEP_STAGES) {
        todayStages?.let { st ->
            Text(
                "Dormito ${formatHm(st.asleep * 60)}" + (if (st.awake > 0) " · sveglio ${st.awake} min" else ""),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("${st.deep}", "profondo min", Modifier.weight(1f), valueColor = SleepDeep)
                StatTile("${st.light}", "leggero min", Modifier.weight(1f), valueColor = SleepLight)
                StatTile("${st.rem}", "REM min", Modifier.weight(1f), valueColor = SleepRem)
            }
        }
        summary.lastNight?.let { n ->
            Hypnogram(
                startMs = n.startMs, endMs = n.endMs,
                stages = n.stages.map { Triple(it.startMs, it.endMs, it.type) },
                levels = mapOf(
                    StageType.AWAKE to (0 to SleepAwake), StageType.AWAKE_IN_BED to (0 to SleepAwake), StageType.OUT_OF_BED to (0 to SleepAwake),
                    StageType.REM to (1 to SleepRem),
                    StageType.LIGHT to (2 to SleepLight), StageType.SLEEPING to (2 to SleepOther), StageType.UNKNOWN to (2 to SleepOther),
                    StageType.DEEP to (3 to SleepDeep),
                ),
                rowLabels = listOf("Sveglio", "REM", "Leggero", "Profondo"),
            )
        }
        val nights = summary.days.reversed().filter { it.recovery?.sleepStages != null }
        if (nights.size >= 2) {
            Text("Ultime notti (ore)", style = MaterialTheme.typography.labelMedium, color = HcColors.Muted)
            StackedBarChart(
                nights.map { d ->
                    val st = d.recovery!!.sleepStages!!
                    "${d.date.dayOfMonth}" to listOf(st.deep / 60.0, st.light / 60.0, st.rem / 60.0, st.other / 60.0)
                },
                listOf(SleepDeep, SleepLight, SleepRem, SleepOther),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LegendDot("profondo", SleepDeep); LegendDot("leggero", SleepLight); LegendDot("REM", SleepRem)
            }
        }
    }
}

@Composable
private fun WeightCard(summary: Summary) {
    val last = summary.weight.last()
    val first = summary.weight.first()
    val diff = last.kg - first.kg
    HcCard(title = "Peso", icon = Icons.Outlined.MonitorWeight, help = Help.WEIGHT) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("%.1f".format(Locale.ITALIAN, last.kg), "kg", Modifier.weight(1f))
            StatTile(
                (if (diff > 0) "+" else "") + "%.1f".format(Locale.ITALIAN, diff), "kg da ${first.date.format(shortDay)}",
                Modifier.weight(1f),
            )
        }
        LineChart(listOf(ChartSeries("Peso", HcColors.Accent, summary.weight.map { it.date to it.kg })), decimals = 1)
    }
}

private val shortDay = DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN)
private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

/** "alle 07:30" se oggi, altrimenti "il 7 dic alle 21:10". */
private fun updatedLabel(millis: Long): String {
    val t = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    return if (t.toLocalDate() == LocalDate.now()) "alle ${t.format(timeFmt)}" else "il ${t.format(shortDay)} alle ${t.format(timeFmt)}"
}

@Composable
private fun RecoveryCard(summary: Summary) {
    val today = summary.days.firstOrNull()?.recovery
    HcCard(title = "Recupero di oggi", icon = Icons.Outlined.FavoriteBorder) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                today?.hrvMs?.roundToInt()?.toString() ?: "–", "HRV ms", Modifier.weight(1f),
                sub = summary.hrvAvg?.let { "media $it" }, help = Help.HRV,
            )
            StatTile(
                today?.restingHr?.toString() ?: "–", "FC riposo", Modifier.weight(1f),
                sub = summary.restingHrAvg?.let { "media $it" }, help = Help.RESTING_HR,
            )
            StatTile(
                today?.sleepHours?.let { "%.1f".format(Locale.ITALIAN, it) } ?: "–", "ore sonno", Modifier.weight(1f), help = Help.SLEEP,
            )
        }
    }
}

private val weekdayShort = DateTimeFormatter.ofPattern("EEE", Locale.ITALIAN)
private val monthShort = DateTimeFormatter.ofPattern("MMM", Locale.ITALIAN)

@Composable
private fun DayCard(day: DaySummary, summary: Summary) {
    val empty = day.activities.isEmpty() && day.gym.isEmpty()
    HcCard {
        Row {
            // Colonna data: giorno grande, settimana e mese piccoli
            Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(day.date.format(weekdayShort).uppercase(), style = MaterialTheme.typography.labelSmall, color = HcColors.Muted)
                Text(
                    "${day.date.dayOfMonth}",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (day.date == LocalDate.now()) HcColors.Accent else HcColors.Text,
                )
                Text(day.date.format(monthShort), style = MaterialTheme.typography.labelSmall, color = HcColors.Muted)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                day.activities.forEach { ActivityRow(it) }
                if (day.gym.isNotEmpty()) {
                    ActivityLine(Icons.Filled.FitnessCenter, HcColors.Accent2, "Palestra", day.gym.joinToString(", "), "App")
                }
                if (empty) Text("Riposo", style = MaterialTheme.typography.bodyMedium, color = HcColors.Muted)
                day.recovery?.let { r ->
                    val parts = listOfNotNull(
                        r.hrvMs?.let { v ->
                            val arrow = summary.hrvAvg?.let { a -> if (v < a * 0.9) " ↓" else if (v > a * 1.1) " ↑" else "" } ?: ""
                            "HRV ${v.roundToInt()}$arrow"
                        },
                        r.restingHr?.let { "FC $it" },
                        r.sleepHours?.let { "sonno %.1f h".format(Locale.ITALIAN, it) },
                    )
                    if (parts.isNotEmpty()) Text(parts.joinToString("  ·  "), style = MaterialTheme.typography.labelMedium, color = HcColors.Muted)
                }
            }
        }
    }
}

@Composable
private fun ActivityRow(a: ActivityItem) {
    val (icon, color) = when (a.kind) {
        ActivityKind.RIDE -> Icons.Filled.DirectionsBike to HcColors.Accent
        ActivityKind.RUN -> Icons.Filled.DirectionsRun to HcColors.Accent
        ActivityKind.SWIM -> Icons.Filled.Pool to HcColors.Accent
        ActivityKind.WALK -> Icons.Filled.DirectionsWalk to HcColors.Accent
        ActivityKind.STRENGTH -> Icons.Filled.FitnessCenter to HcColors.Accent2
        ActivityKind.OTHER -> Icons.Filled.DirectionsRun to HcColors.Muted
    }
    val metrics = buildList {
        a.durationSec?.let { add("${it / 60} min") }
        a.distanceM?.takeIf { it > 0 }?.let { add("${(it / 1000).roundToInt()} km") }
        a.load?.let { add(loadText(a, it)) }
        (a.normalizedW?.let { "NP $it W" } ?: a.avgW?.let { "$it W medi" })?.let { add(it) }
        a.avgHr?.let { add("FC $it") }
        a.sessionRpe?.let { add((if (a.rpeEstimated) "RPE ≈" else "RPE ") + "%.1f".format(Locale.ITALIAN, it).removeSuffix(",0")) }
        a.sets?.let { add("$it serie") }
    }.joinToString(" · ")
    ActivityLine(icon, color, if (a.possibleWarmup) "${a.title} (riscaldamento?)" else a.title, metrics, a.source.short())
}

/** "carico 63 (potenza)", "carico ≈40 (RPE)": si vede sempre da dove arriva il numero. */
private fun loadText(a: ActivityItem, load: Int): String {
    val value = if (a.loadEstimated) "≈$load" else "$load"
    return "carico $value" + (a.loadBasis?.let { " (${it.label})" } ?: "")
}

private fun ActivitySource.short() = when (this) {
    ActivitySource.INTERVALS -> "Intervals"
    ActivitySource.MYWHOOSH -> "MyWhoosh"
    ActivitySource.HEALTH_CONNECT -> "Garmin/HC"
    ActivitySource.HEVY -> "Hevy"
    ActivitySource.MANUAL -> "Manuale"
}

@Composable
private fun ActivityLine(icon: ImageVector, color: Color, title: String, detail: String, source: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp).padding(top = 2.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                Text("  $source", style = MaterialTheme.typography.labelSmall, color = HcColors.Muted)
            }
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = HcColors.Muted)
        }
    }
}
