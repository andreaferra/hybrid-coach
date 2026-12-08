package it.andreaferra.hybridcoach.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsBike
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SettingsScreen(vm: SettingsViewModel, exportVm: ExportViewModel) {
    val saved by vm.settings.collectAsStateWithLifecycle()
    val diagnostics by vm.diagnostics.collectAsStateWithLifecycle()
    val mwStatus by vm.myWhooshStatus.collectAsStateWithLifecycle()

    var athleteId by rememberSaveable { mutableStateOf("") }
    var apiKey by rememberSaveable { mutableStateOf("") } // vuota: la chiave salvata non si mostra mai
    var goal by rememberSaveable { mutableStateOf("") }
    var loaded by rememberSaveable { mutableStateOf(false) }
    var mwEmail by rememberSaveable { mutableStateOf("") }
    var mwPassword by rememberSaveable { mutableStateOf("") }
    var hevyKey by rememberSaveable { mutableStateOf("") } // vuota: la chiave salvata non si mostra mai
    var ftp by rememberSaveable { mutableStateOf("") }
    var maxHr by rememberSaveable { mutableStateOf("") }
    var profileLoaded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(saved) {
        if (!loaded && (saved.intervalsAthleteId.isNotBlank() || saved.goal.isNotBlank() || saved.myWhooshEmail.isNotBlank())) {
            athleteId = saved.intervalsAthleteId; goal = saved.goal; mwEmail = saved.myWhooshEmail
            loaded = true
        }
        if (!profileLoaded && (saved.ftpW != null || saved.maxHr != null)) {
            ftp = saved.ftpW?.toString().orEmpty(); maxHr = saved.maxHr?.toString().orEmpty()
            profileLoaded = true
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Impostazioni",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
        )

        // ── Intervals.icu ──
        HcCard(title = "Intervals.icu", icon = Icons.Outlined.ShowChart, help = Help.INTERVALS) {
            Text(
                "Uscite, HRV, fatica e forma. Su intervals.icu: Settings > Developer Settings. L'ID atleta inizia con \"i\".",
                style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
            )
            OutlinedTextField(athleteId, { athleteId = it }, label = { Text("ID atleta (es. i123456)") }, singleLine = true,
                trailingIcon = { InfoButton(Help.INTERVALS_ID) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                apiKey, { apiKey = it },
                label = { Text(if (saved.intervalsApiKey.isNotBlank()) "API key salvata: lascia vuoto per non cambiarla" else "API key") },
                singleLine = true,
                trailingIcon = { InfoButton(Help.INTERVALS_KEY) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            if (saved.intervalsApiKey.isNotBlank()) SecureNote("API key salvata cifrata sul telefono")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.save(athleteId, goal, apiKey); apiKey = "" }) { Text("Salva") }
                if (saved.intervalsApiKey.isNotBlank()) TextButton(onClick = vm::clearApiKey) { Text("Rimuovi chiave") }
            }
        }

        // ── MyWhoosh ──
        HcCard(title = "MyWhoosh", icon = Icons.Outlined.DirectionsBike, help = Help.MYWHOOSH) {
            if (saved.myWhooshLoggedIn) {
                Text("Collegato come ${saved.myWhooshEmail}", fontWeight = FontWeight.SemiBold)
                SecureNote("Token salvato cifrato; la password non viene conservata")
                OutlinedButton(onClick = vm::myWhooshLogout) { Text("Scollega") }
            } else {
                Text(
                    "Legge le uscite direttamente da MyWhoosh; quelle già presenti su Intervals o Garmin vengono scartate. " +
                        "Usa API non ufficiali: potrebbero smettere di funzionare.",
                    style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
                )
                OutlinedTextField(
                    mwEmail, { mwEmail = it }, label = { Text("Email MyWhoosh") }, singleLine = true,
                    trailingIcon = { InfoButton(Help.MYWHOOSH_EMAIL) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    mwPassword, { mwPassword = it }, label = { Text("Password") }, singleLine = true,
                    trailingIcon = { InfoButton(Help.MYWHOOSH_PASSWORD) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = mwEmail.isNotBlank() && mwPassword.isNotBlank(),
                    onClick = { vm.myWhooshLogin(mwEmail, mwPassword); mwPassword = "" },
                ) { Text("Accedi") }
            }
            mwStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (it.startsWith("Errore")) MaterialTheme.colorScheme.error else HcColors.Accent) }
        }

        // ── Hevy (palestra) ──
        HcCard(title = "Hevy", icon = Icons.Outlined.FitnessCenter, help = Help.HEVY) {
            Text(
                "Importa gli allenamenti di palestra con esercizi, serie e pesi. Serve Hevy Pro: " +
                    "su hevy.com > Settings > Developer crea la API key e incollala qui.",
                style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
            )
            OutlinedTextField(
                hevyKey, { hevyKey = it },
                label = { Text(if (saved.hevyConfigured) "API key salvata: lascia vuoto per non cambiarla" else "API key Hevy") },
                singleLine = true,
                trailingIcon = { InfoButton(Help.HEVY_KEY) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            if (saved.hevyConfigured) SecureNote("API key salvata cifrata sul telefono")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = hevyKey.isNotBlank(), onClick = { vm.saveHevyKey(hevyKey); hevyKey = "" }) { Text("Salva") }
                if (saved.hevyConfigured) TextButton(onClick = vm::clearHevyKey) { Text("Rimuovi chiave") }
            }
        }

        // ── Obiettivo ──
        HcCard(title = "Obiettivo", icon = Icons.Outlined.Flag, help = Help.GOAL) {
            OutlinedTextField(
                goal, { goal = it }, label = { Text("Es. granfondo a maggio, più forza nelle gambe") },
                trailingIcon = { InfoButton(Help.GOAL) }, modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { vm.save(athleteId, goal, "") }) { Text("Salva") }
        }

        // ── Profilo atleta: serve al calcolo del carico ──
        HcCard(title = "Profilo atleta", icon = Icons.Outlined.MonitorHeart, help = Help.PROFILE) {
            Text(
                "Carico: la bici usa la potenza (FTP), gli altri sport il cardio (FC massima; la FC a riposo è la tua media). " +
                    "Lascia vuoto per usare i valori di Intervals.icu.",
                style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    ftp, { ftp = it.filter(Char::isDigit).take(3) }, label = { Text("FTP (W)") }, singleLine = true,
                    trailingIcon = { InfoButton(Help.FTP) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    maxHr, { maxHr = it.filter(Char::isDigit).take(3) }, label = { Text("FC max (bpm)") }, singleLine = true,
                    trailingIcon = { InfoButton(Help.MAX_HR) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
                )
            }
            Button(onClick = { vm.saveProfile(ftp, maxHr) }) { Text("Salva") }
        }

        // ── Export per AI (usa l'obiettivo salvato) ──
        ExportCard(exportVm)

        // ── Verifica fonti ──
        HcCard(title = "Verifica fonti", icon = Icons.Outlined.Search, help = Help.CHECK_SOURCES) {
            Text(
                "Controlla cosa arriva da Health Connect, Intervals.icu, Hevy e MyWhoosh. Salva prima le credenziali.",
                style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
            )
            OutlinedButton(onClick = vm::checkSources, enabled = diagnostics?.isEmpty() != true) { Text("Verifica fonti") }
            // "val d" serve perché su una proprietà delegata ("by") Kotlin non fa lo smart cast dopo il controllo null
            val d = diagnostics
            when {
                d == null -> Unit
                d.isEmpty() -> CircularProgressIndicator(color = HcColors.Accent)
                else -> d.forEach { line ->
                    Text(
                        line,
                        style = if (line.startsWith("—")) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                        color = if (line.startsWith("—")) HcColors.Accent else HcColors.Text,
                    )
                }
            }
        }
        Spacer(Modifier.size(16.dp))
    }
}

@Composable
private fun SecureNote(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Lock, contentDescription = null, tint = HcColors.Accent, modifier = Modifier.size(14.dp))
        Text("  $text", style = MaterialTheme.typography.labelMedium, color = HcColors.Muted)
    }
}
