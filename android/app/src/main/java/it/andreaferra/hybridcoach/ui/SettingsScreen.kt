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
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MonitorHeart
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import it.andreaferra.hybridcoach.BuildConfig
import it.andreaferra.hybridcoach.integration.MyWhoosh2Garmin
import it.andreaferra.hybridcoach.update.RELEASES_PAGE
import java.time.LocalDate
import java.util.Locale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Ore per il campo di testo: 7.5 → "7,5", 8.0 → "8", null → vuoto. */
private fun Double?.toHoursText() = this?.let { "%.1f".format(Locale.ITALIAN, it).removeSuffix(",0") }.orEmpty()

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
    // Stesso permesso, ma chiesto dopo un ripristino: un rifiuto non deve spegnere la notifica appena ripristinata
    val restoredNotificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        confirm(
            if (granted) "Notifica del mattino ripristinata ✓"
            else "Notifica ripristinata, ma non comparirà finché non la autorizzi nelle impostazioni Android dell'app"
        )
    }
    var hevyKey by rememberSaveable { mutableStateOf("") } // vuota: la chiave salvata non si mostra mai
    var ftp by rememberSaveable { mutableStateOf("") }
    var maxHr by rememberSaveable { mutableStateOf("") }
    var sleepNeed by rememberSaveable { mutableStateOf("") }
    var lthr by rememberSaveable { mutableStateOf("") }
    var profileLoaded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(saved) {
        if (!loaded && (saved.intervalsAthleteId.isNotBlank() || saved.goal.isNotBlank() || saved.myWhooshEmail.isNotBlank())) {
            athleteId = saved.intervalsAthleteId; goal = saved.goal; mwEmail = saved.myWhooshEmail
            loaded = true
        }
        if (!profileLoaded && (saved.ftpW != null || saved.maxHr != null || saved.sleepNeedH != null || saved.lthr != null)) {
            ftp = saved.ftpW?.toString().orEmpty(); maxHr = saved.maxHr?.toString().orEmpty()
            lthr = saved.lthr?.toString().orEmpty()
            sleepNeed = saved.sleepNeedH.toHoursText()
            profileLoaded = true
        }
    }

    // Dopo un ripristino i campi si riempiono con i valori salvati: altrimenti il prossimo "Salva" riscriverebbe quelli vecchi (o vuoti)
    val restored by vm.restored.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(restored) {
        val r = restored ?: return@LaunchedEffect
        athleteId = r.intervalsAthleteId; goal = r.goal; mwEmail = r.myWhooshEmail
        loaded = true
        ftp = r.ftpW?.toString().orEmpty(); maxHr = r.maxHr?.toString().orEmpty(); lthr = r.lthr?.toString().orEmpty()
        sleepNeed = r.sleepNeedH.toHoursText()
        profileLoaded = true
        vm.restoredConsumed()
        // Dopo una reinstallazione Android ha tolto il permesso: senza, la notifica ripristinata non comparirebbe mai
        if (r.morningNotification && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) restoredNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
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
        HcCard(title = "MyWhoosh", icon = Icons.Outlined.DirectionsBike, help = Help.MYWHOOSH) {
            if (saved.myWhooshLoggedIn) {
                Text("Collegato come ${saved.myWhooshEmail}", fontWeight = FontWeight.SemiBold)
                SecureNote("Token salvato cifrato; la password non viene conservata")
                OutlinedButton(onClick = { vm.myWhooshLogout(); confirm("MyWhoosh scollegato") }) { Text("Scollega") }
            } else {
                if (saved.myWhooshExpired) {
                    Text("Sessione scaduta: rifai l'accesso, oppure scollega se non usi più MyWhoosh", color = HcColors.Warning)
                }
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = mwEmail.isNotBlank() && mwPassword.isNotBlank(),
                        onClick = { vm.myWhooshLogin(mwEmail, mwPassword); mwPassword = "" },
                    ) { Text("Accedi") }
                    if (saved.myWhooshExpired) {
                        TextButton(onClick = { vm.myWhooshLogout(); confirm("MyWhoosh scollegato") }) { Text("Scollega") }
                    }
                }
            }
            mwStatus?.let { StatusText(it) }
            MyWhoosh2GarminSync()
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
                Button(enabled = hevyKey.isNotBlank(), onClick = { vm.saveHevyKey(hevyKey); hevyKey = ""; confirm("Hevy collegato, chiave cifrata ✓") }) { Text("Salva") }
                if (saved.hevyConfigured) TextButton(onClick = { vm.clearHevyKey(); confirm("Chiave Hevy rimossa") }) { Text("Rimuovi chiave") }
            }
        }

        // ── Obiettivo ──
        HcCard(title = "Obiettivo", icon = Icons.Outlined.Flag, help = Help.GOAL) {
            OutlinedTextField(
                goal, { goal = it }, label = { Text("Es. granfondo a maggio, più forza nelle gambe") },
                trailingIcon = { InfoButton(Help.GOAL) }, modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { vm.save(athleteId, goal, ""); confirm("Obiettivo salvato ✓") }) { Text("Salva") }
            if (saved.goal.isNotBlank()) SavedNote("Salvato: ${saved.goal}")
        }

        // ── Notifica del mattino ──
        HcCard(title = "Notifica del mattino", icon = Icons.Outlined.NotificationsActive, help = Help.MORNING) {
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
        HcCard(title = "Backup", icon = Icons.Outlined.Backup, help = Help.BACKUP) {
            Text(
                "Palestra, attività manuali, schede e impostazioni esistono solo su questo telefono. Salvale su un file " +
                    "(anche su Google Drive) e ripristinale dopo un cambio di telefono. API key e token non vengono salvati. " +
                    "Il file non è cifrato: tienilo in un posto tuo.",
                style = MaterialTheme.typography.bodySmall, color = HcColors.Muted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { createBackup.launch("hybrid-coach-backup-${LocalDate.now()}.json") }) { Text("Salva backup") }
                OutlinedButton(onClick = { openBackup.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("Ripristina") }
            }
            backupStatus?.let { StatusText(it) }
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
            OutlinedTextField(
                lthr, { lthr = it.filter(Char::isDigit).take(3) }, label = { Text("FC di soglia (bpm, vuoto = stimata)") }, singleLine = true,
                trailingIcon = { InfoButton(Help.LTHR) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                sleepNeed, { sleepNeed = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(4) },
                label = { Text("Bisogno di sonno (ore, vuoto = 7,5)") }, singleLine = true,
                trailingIcon = { InfoButton(Help.SLEEP_NEED) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { vm.saveProfile(ftp, maxHr, sleepNeed, lthr); confirm("Profilo atleta salvato ✓") }) { Text("Salva") }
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
        // ── Aggiornamenti ──
        HcCard(title = "Aggiornamenti", icon = Icons.Outlined.SystemUpdate, help = Help.UPDATES) {
            Text("Versione installata: build ${BuildConfig.VERSION_CODE}", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { uriHandler.openUri(updateUrl ?: RELEASES_PAGE) }) { Text(if (updateUrl != null) "Scarica la nuova" else "Pagina download") }
                OutlinedButton(onClick = vm::checkUpdates) { Text("Controlla") }
            }
            updateStatus?.let { StatusText(it) }
            Text(
                "Il repo è pubblico: il controllo funziona senza token. Un token GitHub salvato (cifrato) si usa solo se valido; " +
                    "se è scaduto viene ignorato.",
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

/**
 * Tasto che chiede all'app MyWhoosh2Garmin di caricare subito le nuove uscite MyWhoosh su Garmin Connect.
 * Se l'app non c'è o è vecchia, il tasto porta al download (o la apre) invece di fallire.
 */
@Composable
private fun MyWhoosh2GarminSync() {
    val context = LocalContext.current
    val confirm = rememberConfirm()
    var outcome by remember { mutableStateOf<MyWhoosh2Garmin.Outcome?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = {
            outcome = MyWhoosh2Garmin.requestSync(context)
            if (outcome == MyWhoosh2Garmin.Outcome.STARTED) confirm("Sincronizzazione MyWhoosh → Garmin avviata")
        }) { Text("Sincronizza su Garmin") }
        InfoButton(Help.MYWHOOSH2GARMIN)
    }
    when (outcome) {
        MyWhoosh2Garmin.Outcome.NOT_INSTALLED -> {
            Text("MyWhoosh2Garmin non è installata.", style = MaterialTheme.typography.bodySmall, color = HcColors.Warning)
            TextButton(onClick = { MyWhoosh2Garmin.openDownload(context) }) { Text("Scarica MyWhoosh2Garmin") }
        }
        MyWhoosh2Garmin.Outcome.OLD_VERSION -> {
            Text("Aggiorna MyWhoosh2Garmin: questa versione non accetta richieste da altre app.", style = MaterialTheme.typography.bodySmall, color = HcColors.Warning)
            Row {
                TextButton(onClick = { MyWhoosh2Garmin.openDownload(context) }) { Text("Scarica") }
                TextButton(onClick = { MyWhoosh2Garmin.openApp(context) }) { Text("Apri l'app") }
            }
        }
        else -> Unit
    }
}
