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
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.DirectionsBike
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import it.andreaferra.hybridcoach.BuildConfig
import it.andreaferra.hybridcoach.update.RELEASES_PAGE
import java.time.LocalDate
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
    var githubToken by rememberSaveable { mutableStateOf("") }
    val backupStatus by vm.backupStatus.collectAsStateWithLifecycle()
    val updateStatus by vm.updateStatus.collectAsStateWithLifecycle()
    val updateUrl by vm.updateUrl.collectAsStateWithLifecycle()
    val confirm = rememberConfirm()
    val uriHandler = LocalUriHandler.current

    // Selettori di file di sistema (Storage Access Framework): il file può stare anche su Google Drive
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(vm::exportBackup)
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::restoreBackup)
    }
    // Android 13+: la notifica va autorizzata dall'utente
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.setMorningNotification(granted, saved.morningTimeMinute)
        confirm(if (granted) "Notifica del mattino attivata ✓" else "Senza permesso non posso mandare la notifica")
    }

    LaunchedEffect(saved) {
        if (!loaded && (saved.intervalsAthleteId.isNotBlank() || saved.goal.isNotBlank() || saved.myWhooshEmail.isNotBlank())) {
            athleteId = saved.intervalsAthleteId; goal = saved.goal; mwEmail = saved.myWhooshEmail
            loaded = true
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
        HcCard(title = "Intervals.icu", icon = Icons.Outlined.ShowChart) {
            Text(
                "Uscite, HRV, fatica e forma. Su intervals.icu: Settings > Developer Settings. L'ID atleta inizia con \"i\".",
                style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
            )
            OutlinedTextField(athleteId, { athleteId = it }, label = { Text("ID atleta (es. i123456)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                apiKey, { apiKey = it },
                label = { Text(if (saved.intervalsApiKey.isNotBlank()) "API key salvata: lascia vuoto per non cambiarla" else "API key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            if (saved.intervalsApiKey.isNotBlank()) SecureNote("API key salvata cifrata sul telefono")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    vm.save(athleteId, goal, apiKey)
                    confirm(if (apiKey.isNotBlank()) "Intervals salvato, chiave cifrata ✓" else "Intervals salvato ✓")
                    apiKey = ""
                }) { Text("Salva") }
                if (saved.intervalsApiKey.isNotBlank()) {
                    TextButton(onClick = { vm.clearApiKey(); confirm("Chiave rimossa") }) { Text("Rimuovi chiave") }
                }
            }
        }

        // ── MyWhoosh ──
        HcCard(title = "MyWhoosh", icon = Icons.Outlined.DirectionsBike) {
            if (saved.myWhooshLoggedIn) {
                Text("Collegato come ${saved.myWhooshEmail}", fontWeight = FontWeight.SemiBold)
                SecureNote("Token salvato cifrato; la password non viene conservata")
                OutlinedButton(onClick = { vm.myWhooshLogout(); confirm("MyWhoosh scollegato") }) { Text("Scollega") }
            } else {
                Text(
                    "Legge le uscite direttamente da MyWhoosh; quelle già presenti su Intervals o Garmin vengono scartate. " +
                        "Usa API non ufficiali: potrebbero smettere di funzionare.",
                    style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
                )
                OutlinedTextField(
                    mwEmail, { mwEmail = it }, label = { Text("Email MyWhoosh") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    mwPassword, { mwPassword = it }, label = { Text("Password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = mwEmail.isNotBlank() && mwPassword.isNotBlank(),
                    onClick = { vm.myWhooshLogin(mwEmail, mwPassword); mwPassword = "" },
                ) { Text("Accedi") }
            }
            mwStatus?.let { StatusText(it) }
        }

        // ── Obiettivo ──
        HcCard(title = "Obiettivo", icon = Icons.Outlined.Flag) {
            OutlinedTextField(goal, { goal = it }, label = { Text("Es. granfondo a maggio, più forza nelle gambe") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { vm.save(athleteId, goal, ""); confirm("Obiettivo salvato ✓") }) { Text("Salva") }
            if (saved.goal.isNotBlank()) SavedNote("Salvato: ${saved.goal}")
        }

        // ── Notifica del mattino ──
        HcCard(title = "Notifica del mattino", icon = Icons.Outlined.NotificationsActive) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Prontezza e consiglio ogni mattina", modifier = Modifier.weight(1f))
                Switch(
                    checked = saved.morningNotification,
                    onCheckedChange = { on ->
                        if (on && Build.VERSION.SDK_INT >= 33) {
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            vm.setMorningNotification(on, saved.morningTimeMinute)
                            confirm(if (on) "Notifica del mattino attivata ✓" else "Notifica disattivata")
                        }
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = HcColors.Accent, checkedThumbColor = Color.Black),
                )
            }
            if (saved.morningNotification) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(6 * 60 + 30, 7 * 60 + 30, 8 * 60 + 30).forEach { m ->
                        FilterChip(
                            selected = saved.morningTimeMinute == m,
                            onClick = { vm.setMorningNotification(true, m); confirm("Notifica alle %d:%02d ✓".format(m / 60, m % 60)) },
                            label = { Text("%d:%02d".format(m / 60, m % 60)) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = HcColors.Accent, selectedLabelColor = Color.Black, labelColor = HcColors.Text),
                        )
                    }
                }
            }
            Text(
                "Il widget e la notifica si aggiornano in background ogni 3 ore. Per leggere Health Connect in background " +
                    "concedi anche \"Accesso in background\" quando l'app chiede i permessi (se il telefono lo prevede).",
                style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
            )
        }

        // ── Backup ──
        HcCard(title = "Backup", icon = Icons.Outlined.Backup) {
            Text(
                "Palestra, attività manuali, schede e impostazioni esistono solo su questo telefono. Salvale su un file " +
                    "(anche su Google Drive) e ripristinale dopo un cambio di telefono. API key e token non vengono salvati.",
                style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { createBackup.launch("hybrid-coach-backup-${LocalDate.now()}.json") }) { Text("Salva backup") }
                OutlinedButton(onClick = { openBackup.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("Ripristina") }
            }
            backupStatus?.let { StatusText(it) }
        }

        // ── Export per AI (usa l'obiettivo salvato) ──
        ExportCard(exportVm)

        // ── Verifica fonti ──
        HcCard(title = "Verifica fonti", icon = Icons.Outlined.Search) {
            Text(
                "Controlla cosa arriva da Health Connect, Intervals.icu e MyWhoosh. Salva prima le credenziali.",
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
        // ── Aggiornamenti ──
        HcCard(title = "Aggiornamenti", icon = Icons.Outlined.SystemUpdate) {
            Text("Versione installata: build ${BuildConfig.VERSION_CODE}", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { uriHandler.openUri(updateUrl ?: RELEASES_PAGE) }) { Text(if (updateUrl != null) "Scarica la nuova" else "Pagina download") }
                OutlinedButton(onClick = vm::checkUpdates) { Text("Controlla") }
            }
            updateStatus?.let { StatusText(it) }
            Text(
                "Il repo è privato: per il controllo automatico serve un token GitHub (github.com > Settings > Developer settings > " +
                    "Fine-grained tokens, solo repo hybrid-coach, permesso Contents: sola lettura). Viene salvato cifrato.",
                style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
            )
            OutlinedTextField(
                githubToken, { githubToken = it },
                label = { Text(if (saved.githubToken.isNotBlank()) "Token salvato: lascia vuoto per non cambiarlo" else "Token GitHub (facoltativo)") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = githubToken.isNotBlank(), onClick = { vm.saveGithubToken(githubToken); githubToken = ""; confirm("Token salvato cifrato ✓") }) { Text("Salva token") }
                if (saved.githubToken.isNotBlank()) TextButton(onClick = { vm.saveGithubToken(""); confirm("Token rimosso") }) { Text("Rimuovi") }
            }
            if (saved.githubToken.isNotBlank()) SecureNote("Token salvato cifrato sul telefono")
        }
        Spacer(Modifier.size(16.dp))
    }
}

/** Stato di un'operazione: rosso se errore, verde se riuscita, grigio se in corso. */
@Composable
private fun StatusText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = when {
            text.startsWith("Errore") -> HcColors.Error
            text.endsWith("…") -> HcColors.Muted
            else -> HcColors.Accent
        },
    )
}

@Composable
private fun SavedNote(text: String) {
    Text("✓ $text", style = MaterialTheme.typography.labelMedium, color = HcColors.Accent)
}

@Composable
private fun SecureNote(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Lock, contentDescription = null, tint = HcColors.Accent, modifier = Modifier.size(14.dp))
        Text("  $text", style = MaterialTheme.typography.labelMedium, color = HcColors.Muted)
    }
}
