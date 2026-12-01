package ru.podhod.app.feature.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutNumericStepTest {
    @Test
    fun decreaseKeepsAnEmptyDraftEmpty() {
        assertEquals("", adjustWeight("", -2_500))
        assertEquals("", adjustReps("", -1))
        assertEquals("", adjustDuration("", -15))
    }

    @Test
    fun increaseAppliesOneStepToAnEmptyDraft() {
        assertEquals("1.25", adjustWeight("", 1_250))
        assertEquals("1", adjustReps("", 1))
        assertEquals("15", adjustDuration("", 15))
    }

    @Test
    fun decrementFromExistingValuesKeepsTheirMinimums() {
        assertEquals("0", adjustWeight("2,5", -2_500))
        assertEquals("1", adjustReps("1", -1))
        assertEquals("1", adjustDuration("10", -15))
    }
}
