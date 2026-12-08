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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun TodayScreen(vm: TodayViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val granted by vm.healthGranted.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { vm.refreshPermissions() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Oggi", style = MaterialTheme.typography.headlineMedium)

        if (!vm.healthAvailable) {
            InfoCard("Health Connect non è disponibile su questo telefono (serve Android 14 o l'app Health Connect).")
        } else if (!granted) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Collega i dati di recupero", fontWeight = FontWeight.Bold)
                    Text("Serve l'accesso a HRV, FC a riposo, sonno e allenamenti che Garmin Connect scrive in Health Connect.")
                    Button(onClick = { permissionLauncher.launch(vm.healthPermissions) }) { Text("Concedi accesso") }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Il consiglio del coach", style = MaterialTheme.typography.titleMedium)
                when (val s = state) {
                    CoachState.Idle -> Text("Configura Supabase (vedi README) e premi \"Genera\".")
                    CoachState.Loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Sto analizzando gli ultimi 14 giorni…")
                    }
                    is CoachState.Ready -> {
                        if (!s.generatedToday) {
                            Text("Consiglio di un giorno precedente", style = MaterialTheme.typography.labelMedium)
                        }
                        Text(simpleMarkdown(s.advice))
                        s.warnings.forEach {
                            Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    is CoachState.Error -> Text(s.message, color = MaterialTheme.colorScheme.error)
                }
                OutlinedButton(onClick = vm::generate, enabled = state !is CoachState.Loading) {
                    Text(if (state is CoachState.Ready) "Rigenera" else "Genera")
                }
                Text(
                    "Indicazioni di allenamento, non consigli medici.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun InfoCard(text: String) {
    Card(Modifier.fillMaxWidth()) { Text(text, Modifier.padding(16.dp)) }
}

/** Interpreta solo il grassetto **...** e i punti elenco "- ": basta per le risposte del coach. */
private fun simpleMarkdown(md: String): AnnotatedString = buildAnnotatedString {
    md.lines().forEachIndexed { i, rawLine ->
        if (i > 0) append("\n")
        val line = if (rawLine.trimStart().startsWith("- ")) "• " + rawLine.trimStart().removePrefix("- ") else rawLine
        val parts = line.split("**")
        parts.forEachIndexed { idx, part ->
            if (idx % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
        }
    }
}
