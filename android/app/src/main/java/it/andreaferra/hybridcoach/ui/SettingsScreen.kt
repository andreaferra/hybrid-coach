package it.andreaferra.hybridcoach.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.andreaferra.hybridcoach.data.UserSettings

@Composable
fun SettingsScreen(vm: SettingsViewModel) {
    val saved by vm.settings.collectAsStateWithLifecycle()
    var athleteId by rememberSaveable { mutableStateOf("") }
    var apiKey by rememberSaveable { mutableStateOf("") }
    var goal by rememberSaveable { mutableStateOf("") }
    var loaded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(saved) {
        if (!loaded && saved != UserSettings()) {
            athleteId = saved.intervalsAthleteId; apiKey = saved.intervalsApiKey; goal = saved.goal
            loaded = true
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Impostazioni", style = MaterialTheme.typography.headlineMedium)

        Text("Intervals.icu", style = MaterialTheme.typography.titleMedium)
        Text(
            "Su intervals.icu: Impostazioni > Developer Settings. L'ID atleta inizia con \"i\".",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(athleteId, { athleteId = it }, label = { Text("ID atleta (es. i123456)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            apiKey, { apiKey = it }, label = { Text("API key") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
        )

        Text("Obiettivo", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(goal, { goal = it }, label = { Text("Es. granfondo a maggio, più forza nelle gambe") }, modifier = Modifier.fillMaxWidth())

        Button(onClick = { vm.save(UserSettings(athleteId, apiKey, goal)) }) { Text("Salva") }

        Text(
            if (vm.supabaseConfigured) "Coach: Supabase configurato ✓"
            else "Coach: Supabase non configurato (aggiungi supabase.url e supabase.anonKey in local.properties)",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
