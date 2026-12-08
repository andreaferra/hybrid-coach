package it.andreaferra.hybridcoach.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import it.andreaferra.hybridcoach.AppContainer
import it.andreaferra.hybridcoach.data.GymEntry
import it.andreaferra.hybridcoach.data.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

sealed interface CoachState {
    data object Idle : CoachState
    data object Loading : CoachState
    data class Ready(val advice: String, val generatedToday: Boolean, val warnings: List<String>) : CoachState
    data class Error(val message: String) : CoachState
}

class TodayViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow<CoachState>(CoachState.Idle)
    val state: StateFlow<CoachState> = _state.asStateFlow()

    private val _healthGranted = MutableStateFlow(false)
    val healthGranted: StateFlow<Boolean> = _healthGranted.asStateFlow()

    val healthAvailable: Boolean get() = c.health.isAvailable()
    val healthPermissions: Set<String> get() = c.health.permissions

    init {
        viewModelScope.launch {
            refreshPermissions()
            // Un consiglio al giorno: si rigenera solo se è vecchio o su richiesta
            val cached = c.settings.cachedAdvice.first()
            if (cached != null && cached.epochDay == LocalDate.now().toEpochDay()) {
                _state.value = CoachState.Ready(cached.text, generatedToday = true, warnings = emptyList())
            } else {
                cached?.let { _state.value = CoachState.Ready(it.text, generatedToday = false, warnings = emptyList()) }
                if (c.coach.isConfigured()) generate()
            }
        }
    }

    fun refreshPermissions() {
        viewModelScope.launch {
            _healthGranted.value = runCatching { c.health.hasAllPermissions() }.getOrDefault(false)
        }
    }

    fun generate() {
        if (_state.value is CoachState.Loading) return
        _state.value = CoachState.Loading
        viewModelScope.launch {
            runCatching {
                val (context, warnings) = c.contextBuilder.build()
                c.coach.advice(context) to warnings
            }.onSuccess { (advice, warnings) ->
                c.settings.saveAdvice(advice, LocalDate.now().toEpochDay())
                _state.value = CoachState.Ready(advice, generatedToday = true, warnings = warnings)
            }.onFailure {
                _state.value = CoachState.Error(it.message ?: "Errore sconosciuto")
            }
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
}

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<UserSettings> =
        c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    val supabaseConfigured: Boolean get() = c.coach.isConfigured()

    fun save(s: UserSettings) {
        viewModelScope.launch { c.settings.saveSettings(s) }
    }
}

fun appViewModelFactory(c: AppContainer): ViewModelProvider.Factory = viewModelFactory {
    initializer { TodayViewModel(c) }
    initializer { GymViewModel(c) }
    initializer { SettingsViewModel(c) }
}
