package it.andreaferra.hybridcoach.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.andreaferra.hybridcoach.summary.ActivityKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ITALIAN)

/** Scheda "Registra": attività inserite a mano e palestra, in due sottoschede. */
@Composable
fun GymScreen(vm: GymViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            "Registra",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
        )
        TabRow(
            selectedTabIndex = tab,
            containerColor = HcColors.Background,
            contentColor = HcColors.Accent,
            indicator = { pos -> TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(pos[tab]), color = HcColors.Accent) },
            divider = {},
        ) {
            listOf("Attività", "Palestra").forEachIndexed { i, label ->
                Tab(
                    selected = tab == i, onClick = { tab = i },
                    text = { Text(label, fontWeight = FontWeight.SemiBold) },
                    unselectedContentColor = HcColors.Muted,
                )
            }
        }
        Spacer(Modifier.size(12.dp))
        if (tab == 0) ManualActivitiesTab(vm) else GymTab(vm)
    }
}

// ── Attività manuali ──

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ManualActivitiesTab(vm: GymViewModel) {
    val list by vm.manual.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf(ActivityKind.RIDE) }
    var title by rememberSaveable { mutableStateOf("") }
    var epochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var time by rememberSaveable { mutableStateOf("") }
    var duration by rememberSaveable { mutableStateOf("") }
    var km by rememberSaveable { mutableStateOf("") }
    var rpe by rememberSaveable { mutableStateOf("") }
    var showPicker by rememberSaveable { mutableStateOf(false) }

    val date = LocalDate.ofEpochDay(epochDay)
    val durationN = duration.toIntOrNull()
    val startMinute = parseTime(time)
    val timeOk = time.isBlank() || startMinute != null
    val canAdd = durationN != null && durationN > 0 && timeOk

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            HcCard(title = "Nuova attività", icon = Icons.Outlined.AddCircleOutline, help = Help.MANUAL_ACTIVITY) {
                // FlowRow va a capo quando i tipi non stanno su una riga
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ActivityKind.entries.forEach { k -> HcChip(kindLabel(k), kind == k) { kind = k } }
                }
                OutlinedTextField(
                    title, { title = it }, label = { Text("Nome (facoltativo)") }, singleLine = true,
                    trailingIcon = { InfoButton(Help.MANUAL_NAME) }, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val today = LocalDate.now()
                    HcChip("Oggi", date == today) { epochDay = today.toEpochDay() }
                    HcChip("Ieri", date == today.minusDays(1)) { epochDay = today.minusDays(1).toEpochDay() }
                    HcChip(if (date.isBefore(today.minusDays(1))) date.format(dateFmt) else "Altra data…", date.isBefore(today.minusDays(1))) { showPicker = true }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        time, { time = it.filter { c -> c.isDigit() || c == ':' }.take(5) },
                        label = { Text("Ora (es. 18:30)") }, singleLine = true, isError = !timeOk,
                        trailingIcon = { InfoButton(Help.MANUAL_TIME) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    NumberField(duration, { duration = it }, "Durata min", Modifier.weight(1f), help = Help.MANUAL_DURATION)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(km, { km = it }, "Km", Modifier.weight(1f), decimal = true, help = Help.MANUAL_KM)
                    NumberField(rpe, { rpe = it }, "Fatica 1-10", Modifier.weight(1f), help = Help.RPE)
                }
                Text(
                    "L'ora serve a riconoscere un doppione se la stessa attività arriva anche da Intervals, MyWhoosh o Garmin. " +
                        "Con la fatica (RPE) l'app stima il carico.",
                    style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
                )
                Button(
                    enabled = canAdd,
                    onClick = {
                        if (durationN != null) {
                            vm.addManual(
                                kind = kind, title = title, date = date, startMinute = startMinute,
                                durationMin = durationN,
                                distanceKm = km.replace(',', '.').toDoubleOrNull(),
                                rpe = rpe.toIntOrNull()?.coerceIn(1, 10),
                            )
                            title = ""; time = ""; duration = ""; km = ""; rpe = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Aggiungi") }
            }
        }
        if (list.isNotEmpty()) item { SectionTitle("Inserite a mano") }
        items(list, key = { it.id }) { a ->
            HcCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.title, fontWeight = FontWeight.SemiBold)
                        val parts = listOfNotNull(
                            LocalDate.ofEpochDay(a.epochDay).format(dateFmt) + (a.startMinute?.let { " %02d:%02d".format(it / 60, it % 60) } ?: ""),
                            "${a.durationMin} min",
                            a.distanceKm?.let { "$it km" },
                            a.rpe?.let { "fatica $it" },
                        )
                        Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = HcColors.Muted)
                    }
                    IconButton(onClick = { vm.deleteManual(a) }) { Icon(Icons.Filled.Delete, contentDescription = "Elimina", tint = HcColors.Muted) }
                }
            }
        }
        item { Spacer(Modifier.size(16.dp)) }
    }

    if (showPicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
            selectableDates = object : androidx.compose.material3.SelectableDates {
                // Niente date future
                override fun isSelectableDate(utcTimeMillis: Long) =
                    utcTimeMillis <= LocalDate.now().atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
            },
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        epochDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                    }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Annulla") } },
        ) { DatePicker(state) }
    }
}

/** "18:30" o "1830" → minuti dalla mezzanotte; null se non valida. */
private fun parseTime(s: String): Int? {
    val digits = s.replace(":", "")
    if (digits.length !in 3..4) return null
    val h = digits.dropLast(2).toIntOrNull() ?: return null
    val m = digits.takeLast(2).toIntOrNull() ?: return null
    return if (h in 0..23 && m in 0..59) h * 60 + m else null
}

// ── Palestra ──

@Composable
private fun GymTab(vm: GymViewModel) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    var exercise by rememberSaveable { mutableStateOf("") }
    var sets by rememberSaveable { mutableStateOf("") }
    var reps by rememberSaveable { mutableStateOf("") }
    var weight by rememberSaveable { mutableStateOf("") }
    var rpe by rememberSaveable { mutableStateOf("") }

    val setsN = sets.toIntOrNull()
    val repsN = reps.toIntOrNull()
    val canAdd = exercise.isNotBlank() && setsN != null && setsN > 0 && repsN != null && repsN > 0

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            HcCard(title = "Esercizio di oggi", icon = Icons.Outlined.FitnessCenter) {
                OutlinedTextField(
                    exercise, { exercise = it }, label = { Text("Esercizio (es. Squat)") }, singleLine = true,
                    trailingIcon = { InfoButton(Help.GYM_EXERCISE) }, modifier = Modifier.fillMaxWidth(),
                )
                // Due campi per riga: con l'icona ⓘ quattro in fila sarebbero troppo stretti
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(sets, { sets = it }, "Serie", Modifier.weight(1f), help = Help.GYM_SETS)
                    NumberField(reps, { reps = it }, "Rip.", Modifier.weight(1f), help = Help.GYM_REPS)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(weight, { weight = it }, "Kg", Modifier.weight(1f), decimal = true, help = Help.GYM_KG)
                    NumberField(rpe, { rpe = it }, "RPE", Modifier.weight(1f), help = Help.GYM_RPE)
                }
                Button(
                    enabled = canAdd,
                    onClick = {
                        if (setsN != null && repsN != null) {
                            vm.add(
                                exercise = exercise, sets = setsN, reps = repsN,
                                weightKg = weight.replace(',', '.').toDoubleOrNull(),
                                rpe = rpe.toIntOrNull()?.coerceIn(1, 10),
                            )
                            // Lascia l'esercizio compilato: spesso si registrano più blocchi dello stesso
                            sets = ""; reps = ""; weight = ""; rpe = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Aggiungi a oggi") }
            }
        }
        // Storico raggruppato per giorno, un riquadro per giorno
        val byDay = entries.groupBy { it.epochDay }
        if (byDay.isNotEmpty()) item { SectionTitle("Storico") }
        byDay.forEach { (day, list) ->
            item(key = "gym-$day") {
                HcCard(title = LocalDate.ofEpochDay(day).format(dateFmt), icon = Icons.Outlined.History) {
                    list.forEach { e ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${e.exercise}  ${e.sets}×${e.reps}" + (e.weightKg?.let { " @ $it kg" } ?: "") + (e.rpe?.let { " · RPE $it" } ?: ""),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { vm.delete(e) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Filled.Delete, contentDescription = "Elimina", tint = HcColors.Muted)
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.size(16.dp)) }
    }
}

// ── Componenti comuni ──

@Composable
private fun HcChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = HcColors.Accent,
            selectedLabelColor = Color.Black,
            labelColor = HcColors.Text,
        ),
    )
}

@Composable
private fun NumberField(
    value: String, onChange: (String) -> Unit, label: String, modifier: Modifier,
    decimal: Boolean = false, help: HelpText? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> if (v.all { it.isDigit() || (decimal && (it == '.' || it == ',')) }) onChange(v) },
        label = { Text(label) },
        singleLine = true,
        // "if" con la lambda dentro: così Kotlin capisce che è una funzione @Composable
        trailingIcon = if (help != null) { { InfoButton(help) } } else null,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier,
    )
}
