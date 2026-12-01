package ru.podhod.app.core.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutRulesTest {
    @Test fun parsesExactWeightsToGrams() {
        assertEquals(62_500, WorkoutRules.weightKgToGrams("62,5"))
        assertEquals(0, WorkoutRules.weightKgToGrams("0"))
        assertEquals(null, WorkoutRules.weightKgToGrams("-1"))
        assertEquals(null, WorkoutRules.weightKgToGrams("1.2345"))
        assertEquals(null, WorkoutRules.weightKgToGrams("не число"))
    }

    @Test fun validatesRepetitions() {
        assertEquals(8, WorkoutRules.validReps("8"))
        assertEquals(null, WorkoutRules.validReps("0"))
        assertEquals(null, WorkoutRules.validReps("-2"))
        assertEquals(null, WorkoutRules.validReps("8.5"))
    }

    @Test fun classifiesSessionFromExplicitExerciseOutcomes() {
        assertEquals(SessionState.CANCELLED, WorkoutRules.finalState(emptyList()))
        assertEquals(SessionState.COMPLETED, WorkoutRules.finalState(listOf(ExerciseState.COMPLETED, ExerciseState.SKIPPED)))
        assertEquals(SessionState.ENDED_EARLY, WorkoutRules.finalState(listOf(ExerciseState.COMPLETED, ExerciseState.PLANNED)))
    }
}
