package it.andreaferra.hybridcoach.ui

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Riquadro "Esporta per AI": periodo, domanda facoltativa, condividi o copia. */
@Composable
fun ExportCard(vm: ExportViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var days by rememberSaveable { mutableIntStateOf(14) }
    var question by rememberSaveable { mutableStateOf("") }
    val working = state is ExportViewModel.ExportState.Working

    HcCard(title = "Esporta per AI", icon = Icons.Outlined.AutoAwesome, help = Help.EXPORT) {
        Text(
            "Crea un testo con obiettivo, prontezza, attività, palestra e recupero, da incollare in Claude, ChatGPT o un'altra AI. " +
                "Le credenziali non sono incluse.",
            style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7, 14, 28).forEach { d ->
                FilterChip(
                    selected = days == d, onClick = { days = d }, label = { Text("$d giorni") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = HcColors.Accent, selectedLabelColor = Color.Black, labelColor = HcColors.Text,
                    ),
                )
            }
        }
        OutlinedTextField(
            question, { question = it },
            label = { Text("Domanda per l'AI (facoltativa)") },
            placeholder = { Text("Es. preparami il piano della prossima settimana") },
            trailingIcon = { InfoButton(Help.EXPORT_QUESTION) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.export(days, question, share = true) }, enabled = !working) {
                Icon(Icons.Outlined.Share, contentDescription = null)
                Text("  Condividi")
            }
            OutlinedButton(onClick = { vm.export(days, question, share = false) }, enabled = !working) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                Text("  Copia")
            }
        }
        if (working) CircularProgressIndicator(color = HcColors.Accent)
        (state as? ExportViewModel.ExportState.Error)?.let { Text(it.message, color = MaterialTheme.colorScheme.error) }
    }
    HandleExportResult(vm)
}

/**
 * Quando il testo è pronto: apre il menù di condivisione di Android (si sceglie l'app dell'AI)
 * oppure lo copia negli appunti. Va messo in ogni schermata che avvia un export.
 */
@Composable
fun HandleExportResult(vm: ExportViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(state) {
        val ready = state as? ExportViewModel.ExportState.Ready ?: return@LaunchedEffect
        if (ready.share) {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Dati di allenamento – Hybrid Coach")
                putExtra(Intent.EXTRA_TEXT, ready.text)
            }
            context.startActivity(Intent.createChooser(send, "Esporta i dati"))
        } else {
            clipboard.setText(AnnotatedString(ready.text))
            Toast.makeText(context, "Copiato: incollalo nella chat dell'AI", Toast.LENGTH_SHORT).show()
        }
        vm.consumed()
    }

    // Obiettivo mancante: lo si chiede prima di esportare (AlertDialog = finestra sopra la schermata)
    if (state is ExportViewModel.ExportState.NeedsGoal) {
        var goal by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { vm.consumed() },
            containerColor = HcColors.Card,
            title = { Text("Qual è il tuo obiettivo?") },
            text = {
                OutlinedTextField(
                    goal, { goal = it },
                    label = { Text("Obiettivo") },
                    placeholder = { Text("Es. granfondo a maggio, più forza nelle gambe") },
                    trailingIcon = { InfoButton(Help.EXPORT_GOAL) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = { TextButton(onClick = { vm.saveGoalAndExport(goal) }, enabled = goal.isNotBlank()) { Text("Salva ed esporta") } },
            dismissButton = { TextButton(onClick = { vm.consumed() }) { Text("Annulla") } },
        )
    }
}
