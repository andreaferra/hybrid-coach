package it.andreaferra.hybridcoach.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.andreaferra.hybridcoach.summary.DaySummary
import it.andreaferra.hybridcoach.summary.Summary
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TodayScreen(vm: TodayViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val granted by vm.healthGranted.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { vm.onPermissionsChanged() }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Riepilogo", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = vm::refresh) { Icon(Icons.Filled.Refresh, contentDescription = "Aggiorna") }
            }
        }

        if (!vm.healthAvailable) {
            item { InfoCard("Health Connect non è disponibile su questo telefono (serve Android 14 o l'app Health Connect).") }
        } else if (!granted) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Collega i dati di recupero", fontWeight = FontWeight.Bold)
                        Text("Serve l'accesso a HRV, FC a riposo, sonno e allenamenti che Garmin Connect scrive in Health Connect.")
                        Button(onClick = { permissionLauncher.launch(vm.healthPermissions) }) { Text("Concedi accesso") }
                    }
                }
            }
        }

        when (val s = state) {
            SummaryState.Loading -> item {
                Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator()
                }
            }
            is SummaryState.Error -> item { InfoCard(s.message) }
            is SummaryState.Ready -> {
                s.summary.readiness?.let { r -> item { ReadinessCard(r, s.summary.readinessHistory) } }
                item { WeekCard(s.summary) }
                s.summary.warnings.forEach { w ->
                    item { Text("⚠ $w", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
                items(s.summary.days, key = { it.date.toEpochDay() }) { DayCard(it, s.summary) }
            }
        }
    }
}

@Composable
private fun WeekCard(summary: Summary) {
    val today = summary.days.firstOrNull()?.recovery
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Ultimi 7 giorni", style = MaterialTheme.typography.titleMedium)
            val total = summary.weeklyRides + summary.weeklyGymSessions + summary.weeklyOther
            Text("Allenamenti: $total", style = MaterialTheme.typography.headlineSmall)
            Text(
                "🚴 ${summary.weeklyRides} bici · 🏋 ${summary.weeklyGymSessions} forza" +
                    (if (summary.weeklyOther > 0) " · ${summary.weeklyOther} altro" else "")
            )
            Text("Carico bici: ${summary.weeklyLoad}", style = MaterialTheme.typography.bodySmall)
            Text("Oggi", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            Text(
                listOfNotNull(
                    today?.hrvMs?.let { "HRV ${it.roundToInt()} ms" + (summary.hrvAvg?.let { a -> " (media $a)" } ?: "") },
                    today?.restingHr?.let { "FC riposo $it" + (summary.restingHrAvg?.let { a -> " (media $a)" } ?: "") },
                    today?.sleepHours?.let { "Sonno %.1f h".format(Locale.ITALIAN, it) },
                ).ifEmpty { listOf("Nessun dato di recupero per oggi") }.joinToString("\n")
            )
        }
    }
}

private val dayFmt = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ITALIAN)

@Composable
private fun DayCard(day: DaySummary, summary: Summary) {
    val empty = day.rides.isEmpty() && day.gym.isEmpty() && day.other.isEmpty()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(day.date.format(dayFmt).replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.Bold)
            day.rides.forEach { Text("🚴 $it") }
            if (day.gym.isNotEmpty()) Text("🏋 " + day.gym.joinToString(", "))
            day.other.forEach { Text("• $it") }
            if (empty) Text("Riposo", style = MaterialTheme.typography.bodySmall)
            day.recovery?.let { r ->
                val parts = listOfNotNull(
                    r.hrvMs?.let { v ->
                        val arrow = summary.hrvAvg?.let { a -> if (v < a * 0.9) " ↓" else if (v > a * 1.1) " ↑" else "" } ?: ""
                        "HRV ${v.roundToInt()}$arrow"
                    },
                    r.restingHr?.let { "FC $it" },
                    r.sleepHours?.let { "sonno %.1f h".format(Locale.ITALIAN, it) },
                )
                if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun InfoCard(text: String) {
    Card(Modifier.fillMaxWidth()) { Text(text, Modifier.padding(16.dp)) }
}
