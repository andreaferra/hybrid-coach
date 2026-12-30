package it.andreaferra.hybridcoach.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import it.andreaferra.hybridcoach.AppContainer
import android.net.Uri
import it.andreaferra.hybridcoach.BuildConfig
import it.andreaferra.hybridcoach.data.GymEntry
import it.andreaferra.hybridcoach.data.TemplateItem
import it.andreaferra.hybridcoach.data.WorkoutTemplate
import it.andreaferra.hybridcoach.data.items
import it.andreaferra.hybridcoach.data.templateOf
import it.andreaferra.hybridcoach.update.ReleaseInfo
import it.andreaferra.hybridcoach.work.WorkScheduler
import it.andreaferra.hybridcoach.data.ManualActivity
import it.andreaferra.hybridcoach.summary.ActivityKind
import it.andreaferra.hybridcoach.summary.exportMarkdown
import it.andreaferra.hybridcoach.data.ProfileLimits
import it.andreaferra.hybridcoach.data.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import it.andreaferra.hybridcoach.summary.Summary
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

sealed interface SummaryState {
    data object Loading : SummaryState
    /** [updatedAtMillis]: quando sono stati scaricati i dati; [refreshing]: aggiornamento in corso. */
    data class Ready(val summary: Summary, val updatedAtMillis: Long, val refreshing: Boolean = false) : SummaryState
    data class Error(val message: String) : SummaryState
}

class TodayViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow<SummaryState>(SummaryState.Loading)
    val state: StateFlow<SummaryState> = _state.asStateFlow()

    private val _healthGranted = MutableStateFlow(false)
    val healthGranted: StateFlow<Boolean> = _healthGranted.asStateFlow()

    private val _update = MutableStateFlow<ReleaseInfo?>(null)
    /** Nuova versione disponibile su GitHub (solo con token impostato). */
    val update: StateFlow<ReleaseInfo?> = _update.asStateFlow()

    val healthAvailable: Boolean get() = c.health.isAvailable()
    fun healthPermissions(): Set<String> = c.health.permissionsToRequest()

    init {
        viewModelScope.launch {
            // Prima l'ultimo riepilogo salvato (immediato, anche offline), poi i dati nuovi
            c.refresher.cache.load()?.let { _state.value = SummaryState.Ready(it.summary, it.savedAtMillis, refreshing = true) }
            onPermissionsChanged()
            checkUpdate()
        }
    }

    /** Ricontrolla i permessi e ricarica il riepilogo (es. dopo averli concessi). */
    fun onPermissionsChanged() {
        viewModelScope.launch {
            _healthGranted.value = runCatching { c.health.hasAllPermissions() }.getOrDefault(false)
            load()
        }
    }

    fun refresh() {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        when (val current = _state.value) {
            is SummaryState.Ready -> _state.value = current.copy(refreshing = true)
            else -> _state.value = SummaryState.Loading
        }
        _state.value = runCatching { c.refresher.refresh() }.fold(
            { SummaryState.Ready(it, System.currentTimeMillis()) },
            { e ->
                // Se c'era un riepilogo in cache lo si tiene, segnalando l'errore tra gli avvisi
                (_state.value as? SummaryState.Ready)?.let { old ->
                    old.copy(refreshing = false, summary = old.summary.copy(warnings = old.summary.warnings + "Aggiornamento non riuscito: ${e.message}"))
                } ?: SummaryState.Error(e.message ?: "Errore sconosciuto")
            },
        )
    }

    private suspend fun checkUpdate() {
        val token = c.settings.current().githubToken
        _update.value = runCatching { c.updates.latest(token) }.getOrNull()?.takeIf { it.buildNumber > BuildConfig.VERSION_CODE }
    }
}

/** Esportazione dei dati in Markdown per un assistente AI. */
class ExportViewModel(private val c: AppContainer) : ViewModel() {
    sealed interface ExportState {
        data object Idle : ExportState
        data object Working : ExportState
        /** [text] pronto: la UI lo condivide o lo copia, poi chiama [consumed]. */
        data class Ready(val text: String, val share: Boolean) : ExportState
        data class Error(val message: String) : ExportState
        /** Obiettivo non impostato: la UI lo chiede e poi chiama [saveGoalAndExport] (o [consumed] per annullare). */
        data class NeedsGoal(val days: Int, val question: String, val share: Boolean) : ExportState
    }

    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state.asStateFlow()

    /** [days]: periodo da esportare; [share] true = condividi, false = copia negli appunti. */
    fun export(days: Int, question: String, share: Boolean) {
        if (_state.value is ExportState.Working) return
        _state.value = ExportState.Working
        viewModelScope.launch {
            // Senza obiettivo l'analisi dell'AI è generica: prima si chiede all'utente
            if (c.settings.current().goal.isBlank()) {
                _state.value = ExportState.NeedsGoal(days, question, share)
                return@launch
            }
            _state.value = runCatching {
                val summary = c.summary.build(days)
                exportMarkdown(summary, c.settings.current().goal, LocalDate.now(), question)
            }.fold({ ExportState.Ready(it, share) }, { ExportState.Error(it.message ?: "Errore durante l'esportazione") })
        }
    }

    fun consumed() {
        _state.value = ExportState.Idle
    }

    /** Salva l'obiettivo inserito nella finestra e riprende l'export interrotto. */
    fun saveGoalAndExport(goal: String) {
        val pending = _state.value as? ExportState.NeedsGoal ?: return
        if (goal.isBlank()) return
        viewModelScope.launch {
            c.settings.saveGoal(goal)
            _state.value = ExportState.Idle
            export(pending.days, pending.question, pending.share)
        }
    }
}

class GymViewModel(private val c: AppContainer) : ViewModel() {
    val entries: StateFlow<List<GymEntry>> =
        c.gymDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun add(exercise: String, sets: Int, reps: Int, weightKg: Double?, rpe: Int?, date: LocalDate = LocalDate.now()) {
        viewModelScope.launch {
            c.gymDao.insert(GymEntry(epochDay = date.toEpochDay(), exercise = exercise.trim(), sets = sets, reps = reps, weightKg = weightKg, rpe = rpe))
        }
    }

    fun delete(entry: GymEntry) {
        viewModelScope.launch { c.gymDao.delete(entry) }
    }

    // ── Attività inserite a mano ──

    val manual: StateFlow<List<ManualActivity>> =
        c.manualDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addManual(
        kind: ActivityKind, title: String, date: LocalDate, startMinute: Int?,
        durationMin: Int, distanceKm: Double?, rpe: Int?,
    ) {
        viewModelScope.launch {
            c.manualDao.insert(
                ManualActivity(
                    epochDay = date.toEpochDay(),
                    startMinute = startMinute,
                    kind = kind.name,
                    title = title.trim().ifBlank { kindLabel(kind) },
                    durationMin = durationMin,
                    distanceKm = distanceKm,
                    rpe = rpe,
                )
            )
        }
    }

    fun deleteManual(a: ManualActivity) {
        viewModelScope.launch { c.manualDao.delete(a) }
    }

    // ── Schede di palestra ──

    val templates: StateFlow<List<WorkoutTemplate>> =
        c.templateDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Salva gli esercizi di oggi come scheda riutilizzabile. */
    fun saveTodayAsTemplate(name: String) {
        viewModelScope.launch {
            val today = LocalDate.now().toEpochDay()
            val items = entries.value.filter { it.epochDay == today }.reversed()
                .map { TemplateItem(it.exercise, it.sets, it.reps, it.weightKg) }
            if (items.isNotEmpty() && name.isNotBlank()) c.templateDao.insert(templateOf(name, items))
        }
    }

    /** Registra tutti gli esercizi della scheda come fatti oggi. */
    fun applyTemplate(t: WorkoutTemplate) {
        viewModelScope.launch {
            val today = LocalDate.now().toEpochDay()
            c.gymDao.insertAll(t.items().map { GymEntry(epochDay = today, exercise = it.exercise, sets = it.sets, reps = it.reps, weightKg = it.weightKg) })
        }
    }

    fun deleteTemplate(t: WorkoutTemplate) {
        viewModelScope.launch { c.templateDao.delete(t) }
    }
}

fun kindLabel(kind: ActivityKind) = kind.label

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<UserSettings> =
        c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    /** [newApiKey] vuota = mantiene quella già salvata (cifrata). */
    fun save(athleteId: String, goal: String, newApiKey: String) {
        viewModelScope.launch { c.settings.saveSettings(athleteId, goal, newApiKey) }
    }

    /** Valori fuori da intervalli plausibili si scartano (= non impostati). */
    fun saveProfile(ftp: String, maxHr: String, sleepNeedH: String = "", lthr: String = "") {
        viewModelScope.launch {
            c.settings.saveProfile(
                ftpW = ftp.trim().toIntOrNull()?.takeIf { it in ProfileLimits.FTP_W },
                maxHr = maxHr.trim().toIntOrNull()?.takeIf { it in ProfileLimits.MAX_HR },
                // "7,5" o "7.5" ore → minuti; tra 5 e 11 ore
                sleepNeedMin = sleepNeedH.trim().replace(',', '.').toDoubleOrNull()?.let { (it * 60).roundToInt() }?.takeIf { it in ProfileLimits.SLEEP_NEED_MIN },
                lthr = lthr.trim().toIntOrNull()?.takeIf { it in ProfileLimits.LTHR },
            )
        }
    }

    fun saveHevyKey(key: String) {
        viewModelScope.launch { c.settings.saveHevyApiKey(key) }
    }

    fun clearHevyKey() {
        viewModelScope.launch { c.settings.clearHevyApiKey() }
    }

    fun clearApiKey() {
        viewModelScope.launch { c.settings.clearIntervalsApiKey() }
    }

    // ── Notifica del mattino ──

    fun setMorningNotification(enabled: Boolean, minuteOfDay: Int) {
        viewModelScope.launch {
            c.settings.saveMorningNotification(enabled, minuteOfDay)
            WorkScheduler.schedule(c.context, enabled, minuteOfDay)
        }
    }

    // ── Aggiornamenti ──

    private val _updateStatus = MutableStateFlow<String?>(null)
    val updateStatus: StateFlow<String?> = _updateStatus.asStateFlow()
    private val _updateUrl = MutableStateFlow<String?>(null)
    /** Pagina della nuova release, se ce n'è una più recente. */
    val updateUrl: StateFlow<String?> = _updateUrl.asStateFlow()

    fun saveGithubToken(token: String) {
        viewModelScope.launch {
            c.settings.saveGithubToken(token)
            if (token.isNotBlank()) checkUpdates()
        }
    }

    fun checkUpdates() {
        _updateStatus.value = "Controllo in corso…"
        _updateUrl.value = null
        viewModelScope.launch {
            val token = c.settings.current().githubToken
            _updateStatus.value = runCatching { c.updates.latest(token) }.fold(
                { r ->
                    when {
                        r == null -> "Nessuna release trovata"
                        r.buildNumber > BuildConfig.VERSION_CODE -> { _updateUrl.value = r.url; "Nuova versione: build ${r.buildNumber}" }
                        else -> "Hai già l'ultima versione (build ${BuildConfig.VERSION_CODE})"
                    }
                },
                { "Errore: ${it.message}" },
            )
        }
    }

    // ── Backup ──

    private val _backupStatus = MutableStateFlow<String?>(null)
    val backupStatus: StateFlow<String?> = _backupStatus.asStateFlow()

    fun exportBackup(uri: Uri) {
        _backupStatus.value = "Salvataggio…"
        viewModelScope.launch {
            _backupStatus.value = runCatching { c.backup.export(uri) }
                .fold({
                    if (it.verified) "Backup salvato e verificato: ${it.rows} elementi e le impostazioni"
                    else "Backup scritto (${it.rows} elementi), ma non sono riuscito a rileggerlo: controlla il file prima di disinstallare l'app"
                }, { "Errore: ${it.message}" })
        }
    }

    private val _restored = MutableStateFlow<UserSettings?>(null)
    /** Impostazioni dopo un ripristino: la schermata riempie i campi e chiede il permesso per la notifica, poi chiama [restoredConsumed]. */
    val restored: StateFlow<UserSettings?> = _restored.asStateFlow()

    fun restoredConsumed() {
        _restored.value = null
    }

    fun restoreBackup(uri: Uri) {
        _backupStatus.value = "Ripristino…"
        viewModelScope.launch {
            _backupStatus.value = runCatching { c.backup.restore(uri) }.fold({ r ->
                if (r.settingsChanged) {
                    WorkScheduler.schedule(c.context, r.settings.morningNotification, r.settings.morningTimeMinute)
                    _restored.value = r.settings
                }
                val done = listOfNotNull("${r.rows} elementi".takeIf { r.rows > 0 }, "le impostazioni mancanti".takeIf { r.settingsChanged })
                (if (done.isEmpty()) "Niente da aggiungere: i dati c'erano già" else "Ripristinati ${done.joinToString(" e ")}") +
                    (if (r.invalid > 0) ". Righe non valide scartate: ${r.invalid}" else "") +
                    (if (r.settingsChanged) ". Reinserisci API key e accesso a MyWhoosh se mancano" else "")
            }, { "Errore: ${it.message}" })
        }
    }

    private val _myWhooshStatus = MutableStateFlow<String?>(null)
    /** Esito dell'ultimo tentativo di accesso a MyWhoosh (null = nessun messaggio). */
    val myWhooshStatus: StateFlow<String?> = _myWhooshStatus.asStateFlow()

    /** La password serve solo per il login: si salva soltanto il token, cifrato. */
    fun myWhooshLogin(email: String, password: String) {
        _myWhooshStatus.value = "Accesso in corso…"
        viewModelScope.launch {
            _myWhooshStatus.value = runCatching {
                val session = c.myWhoosh.login(email, password, c.settings.myWhooshDeviceId())
                c.settings.saveMyWhooshSession(email, session)
            }.fold({ "Collegato ✓" }, { "Errore: ${it.message}" })
        }
    }

    fun myWhooshLogout() {
        viewModelScope.launch {
            c.settings.clearMyWhoosh()
            _myWhooshStatus.value = null
        }
    }

    private val _diagnostics = MutableStateFlow<List<String>?>(null)
    /** Righe di testo della verifica fonti; null = non ancora eseguita, lista vuota = in corso. */
    val diagnostics: StateFlow<List<String>?> = _diagnostics.asStateFlow()

    /** Controlla ogni fonte dati e dice cosa arriva e da dove: serve a capire perché mancano dati. */
    fun checkSources() {
        _diagnostics.value = emptyList()
        viewModelScope.launch {
            val days = 14
            val lines = mutableListOf<String>()

            lines += "— Health Connect (ultimi $days giorni) —"
            if (!c.health.isAvailable()) {
                lines += "Non disponibile su questo telefono"
            } else {
                c.health.diagnostics(days).forEach { d ->
                    lines += when {
                        !d.granted -> "${d.label}: permesso NON concesso"
                        d.error != null -> "${d.label}: errore ${d.error}"
                        d.count == 0 -> "${d.label}: 0 dati"
                        else -> "${d.label}: ${d.count} dati da ${d.sources.joinToString { it.substringAfterLast('.') }}"
                    }
                }
            }

            if (c.health.historyReadAvailable()) {
                val history = runCatching { c.health.historyGranted() }.getOrDefault(false)
                lines += "Dati passati (oltre 30 giorni): " +
                    if (history) "permesso concesso" else "permesso NON concesso, attivalo in Health Connect > Autorizzazioni app"
            }

            lines += "— Intervals.icu (ultimi $days giorni) —"
            val s = c.settings.current()
            if (!s.intervalsConfigured) {
                lines += "Non configurato"
            } else {
                val today = LocalDate.now()
                lines += runCatching {
                    c.intervals.activities(s.intervalsAthleteId, s.intervalsApiKey, today.minusDays(days - 1L), today)
                }.fold(
                    { "${it.size} attività" + (it.firstOrNull()?.let { a -> ", ultima: ${a.startDateLocal?.take(10)} ${a.name ?: ""}" } ?: "") },
                    { "Errore: ${it.message}" },
                )
                lines += runCatching {
                    c.intervals.wellness(s.intervalsAthleteId, s.intervalsApiKey, today.minusDays(days - 1L), today)
                }.fold(
                    { w ->
                        "Benessere: HRV ${w.count { it.hrv != null }} giorni, sonno ${w.count { it.sleepSecs != null }}, " +
                            "FC riposo ${w.count { it.restingHR != null }}, fatica/forma ${w.count { it.atl != null && it.ctl != null }}"
                    },
                    { "Benessere: errore ${it.message}" },
                )
            }
            lines += "— Hevy (ultimi $days giorni) —"
            if (!s.hevyConfigured) {
                lines += "Non configurato"
            } else {
                val from = LocalDate.now().minusDays(days - 1L).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()
                lines += runCatching { c.hevy.workoutsSince(s.hevyApiKey, from) }.fold(
                    { "${it.size} allenamenti" + (it.firstOrNull()?.let { w -> ", ultimo: ${w.startTime?.take(10)} ${w.title ?: ""}" } ?: "") },
                    { "Errore: ${it.message}" },
                )
            }
            lines += "— MyWhoosh (ultimi $days giorni) —"
            val mw = c.settings.myWhooshSession()
            if (mw == null) {
                lines += "Non collegato"
            } else {
                val from = LocalDate.now().minusDays(days - 1L).atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond()
                lines += runCatching { c.myWhoosh.activitiesSince(mw, from) }.fold(
                    { "${it.size} attività" + (it.firstOrNull()?.let { a -> ", ultima: ${a.name}" } ?: "") },
                    { "Errore: ${it.message}" },
                )
            }
            _diagnostics.value = lines
        }
    }
}

fun appViewModelFactory(c: AppContainer): ViewModelProvider.Factory = viewModelFactory {
    initializer { TodayViewModel(c) }
    initializer { GymViewModel(c) }
    initializer { SettingsViewModel(c) }
    initializer { ExportViewModel(c) }
}
