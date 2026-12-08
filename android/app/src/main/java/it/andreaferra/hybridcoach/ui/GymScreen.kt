package it.andreaferra.hybridcoach.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun GymScreen(vm: GymViewModel) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    var exercise by rememberSaveable { mutableStateOf("") }
    var sets by rememberSaveable { mutableStateOf("") }
    var reps by rememberSaveable { mutableStateOf("") }
    var weight by rememberSaveable { mutableStateOf("") }
    var rpe by rememberSaveable { mutableStateOf("") }

    val setsN = sets.toIntOrNull()
    val repsN = reps.toIntOrNull()
    val canAdd = exercise.isNotBlank() && setsN != null && setsN > 0 && repsN != null && repsN > 0
    val dateFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ITALIAN)

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Palestra", style = MaterialTheme.typography.headlineMedium)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(exercise, { exercise = it }, label = { Text("Esercizio (es. Squat)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(sets, { sets = it }, "Serie", Modifier.weight(1f))
                    NumberField(reps, { reps = it }, "Rip.", Modifier.weight(1f))
                    NumberField(weight, { weight = it }, "Kg", Modifier.weight(1f), decimal = true)
                    NumberField(rpe, { rpe = it }, "RPE", Modifier.weight(1f))
                }
                Button(
                    enabled = canAdd,
                    onClick = {
                        if (setsN != null && repsN != null) {
                            vm.add(
                                exercise = exercise,
                                sets = setsN,
                                reps = repsN,
                                weightKg = weight.replace(',', '.').toDoubleOrNull(),
                                rpe = rpe.toIntOrNull()?.coerceIn(1, 10),
                            )
                            // Lascia l'esercizio compilato: spesso si registrano più blocchi dello stesso
                            sets = ""; reps = ""; weight = ""; rpe = ""
                        }
                    },
                ) { Text("Aggiungi a oggi") }
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(entries, key = { it.id }) { e ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${e.exercise} ${e.sets}x${e.reps}" + (e.weightKg?.let { " @ $it kg" } ?: "") + (e.rpe?.let { " · RPE $it" } ?: ""),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(LocalDate.ofEpochDay(e.epochDay).format(dateFmt), style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { vm.delete(e) }) { Icon(Icons.Filled.Delete, contentDescription = "Elimina") }
                }
            }
        }
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier, decimal: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> if (v.all { it.isDigit() || (decimal && (it == '.' || it == ',')) }) onChange(v) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier,
    )
}
