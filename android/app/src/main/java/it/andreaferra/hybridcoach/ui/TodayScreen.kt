package it.andreaferra.hybridcoach.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.andreaferra.hybridcoach.summary.ActivityItem
import it.andreaferra.hybridcoach.summary.ActivityKind
import it.andreaferra.hybridcoach.summary.ActivitySource
import it.andreaferra.hybridcoach.summary.DaySummary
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
                s.summary.readiness?.let { r -> item { ReadinessCard(r, s.summary.readinessHistory) } }
                item { WeekCard(s.summary) }
                if (s.summary.load.isNotEmpty()) item { LoadCard(s.summary) }
                item { RecoveryCard(s.summary) }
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
    }.joinToString(" · ")
    ActivityLine(icon, color, a.title, metrics, a.source.short())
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
