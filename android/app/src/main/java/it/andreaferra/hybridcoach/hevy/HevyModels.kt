package it.andreaferra.hybridcoach.hevy

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/* Modelli dell'API Hevy (senza Android né rete: si usano nei test). */

// I numeri sono "number" nello schema dell'API: si leggono come Double per non fallire su "8.0"
@Serializable
data class HevySet(
    val index: Double? = null,
    /** "normal", "warmup", "dropset", "failure". */
    val type: String? = null,
    @SerialName("weight_kg") val weightKg: Double? = null,
    val reps: Double? = null,
    @SerialName("distance_meters") val distanceM: Double? = null,
    @SerialName("duration_seconds") val durationSec: Double? = null,
    val rpe: Double? = null,
)

@Serializable
data class HevyExercise(
    val index: Double? = null,
    val title: String = "",
    val sets: List<HevySet> = emptyList(),
)

@Serializable
data class HevyWorkout(
    val id: String,
    val title: String? = null,
    /** ISO 8601, es. "2026-12-08T17:30:00Z". */
    @SerialName("start_time") val startTime: String? = null,
    @SerialName("end_time") val endTime: String? = null,
    val exercises: List<HevyExercise> = emptyList(),
)
