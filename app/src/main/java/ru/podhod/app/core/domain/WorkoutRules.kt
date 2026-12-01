package ru.podhod.app.core.domain

enum class SessionState { ACTIVE, PAUSED, COMPLETED, ENDED_EARLY, CANCELLED }
enum class ExerciseState { PLANNED, COMPLETED, SKIPPED }

object WorkoutRules {
    fun weightKgToGrams(text: String): Int? {
        val normalized = text.trim().replace(',', '.')
        val kg = normalized.toBigDecimalOrNull() ?: return null
        if (kg < java.math.BigDecimal.ZERO || kg > java.math.BigDecimal("1000")) return null
        return try { kg.multiply(java.math.BigDecimal("1000")).intValueExact() } catch (_: ArithmeticException) { null }
    }

    fun validReps(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..1000 }

    fun finalState(exerciseStates: List<ExerciseState>): SessionState = when {
        exerciseStates.isEmpty() -> SessionState.CANCELLED
        exerciseStates.all { it == ExerciseState.COMPLETED || it == ExerciseState.SKIPPED } -> SessionState.COMPLETED
        else -> SessionState.ENDED_EARLY
    }
}
