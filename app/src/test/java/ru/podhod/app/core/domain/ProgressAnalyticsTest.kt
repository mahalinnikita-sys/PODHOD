package ru.podhod.app.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressAnalyticsTest {
    @Test
    fun firstWorkoutIsBaselineAndWarmupsDoNotCreateRecordsOrVolume() {
        val first = workout(
            "first",
            set("warmup", "WARMUP", 80_000, 12),
            set("work", "WORK", 100_000, 8),
        )

        val metrics = ProgressAnalytics.summarizeWorkout(first)
        val changes = ProgressAnalytics.recordChanges(first, emptyList())

        assertEquals(1, metrics.workingSetCount)
        assertEquals(800_000L, metrics.workingVolumeGramReps)
        assertEquals(100_000, metrics.bestWorkingSet?.weightGrams)
        assertTrue(changes.isBaseline)
        assertFalse(changes.hasNewRecord)
    }

    @Test
    fun recordsRequireStrictImprovementOverEarlierActualHistory() {
        val earlier = workout(
            "earlier",
            set("old-heavy", "WORK", 100_000, 8),
            set("old-reps", "WORK", 80_000, 12),
        )
        val equal = workout("equal", set("equal", "WORK", 100_000, 8), set("equal-reps", "WORK", 80_000, 12))
        val improved = workout("improved", set("improved", "WORK", 102_500, 8), set("improved-reps", "WORK", 80_000, 13))

        val equalChanges = ProgressAnalytics.recordChanges(equal, listOf(earlier))
        val improvedChanges = ProgressAnalytics.recordChanges(improved, listOf(earlier))

        assertFalse(equalChanges.isBaseline)
        assertFalse(equalChanges.hasNewRecord)
        assertTrue(improvedChanges.maxWorkingWeightImproved)
        assertEquals(listOf(RepetitionsAtWeight(80_000, 13)), improvedChanges.repetitionsImprovedAtWeights)

        val timeline = ProgressAnalytics.recordTimeline(listOf(earlier, equal, improved))
        assertTrue(timeline[0].isBaseline)
        assertFalse(timeline[1].hasNewRecord)
        assertTrue(timeline[2].hasNewRecord)
    }

    @Test
    fun bilateralPairDoublesVolumeOnceAndPerSideDoesNotDoubleRepetitions() {
        val pair = workout("pair", set("pair-set", "WORK", 20_000, 10, weightMeaning = "BILATERAL_PAIR"))
        val perSide = workout("per-side", set("per-side-set", "WORK", 20_000, 10, sideMode = "PER_SIDE"))

        assertEquals(400_000L, ProgressAnalytics.summarizeWorkout(pair).workingVolumeGramReps)
        assertEquals(200_000L, ProgressAnalytics.summarizeWorkout(perSide).workingVolumeGramReps)
    }

    @Test
    fun comparisonReturnsFactsWithoutJudgmentAndRejectsDifferentExerciseIds() {
        val previous = workout("previous", set("p1", "WORK", 60_000, 10), set("p2", "WORK", 60_000, 8))
        val current = workout("current", set("c1", "WORK", 57_500, 12))

        val comparison = ProgressAnalytics.compareExerciseWorkouts(previous, current)
        assertEquals(-2_500, comparison?.bestWorkingWeightDeltaGrams)
        assertEquals(-1, comparison?.workingSetCountDelta)
        assertEquals(-390_000L, comparison?.workingVolumeDeltaGramReps)
        assertTrue(comparison?.repetitionsAtSharedWeights?.isEmpty() == true)
        assertNull(ProgressAnalytics.compareExerciseWorkouts(previous, current.copy(exerciseId = "another")))

        val sameLoad = ProgressAnalytics.compareExerciseWorkouts(
            previous,
            workout("same-load", set("same-load", "WORK", 60_000, 12)),
        )
        assertEquals(2, sameLoad?.repetitionsAtSharedWeights?.single()?.delta)
    }

    @Test
    fun unsupportedWeightMeaningDoesNotPretendVolumeIsZero() {
        val unknown = workout("unknown", set("unknown", "WORK", 50_000, 10, weightMeaning = "UNKNOWN"))
        val metrics = ProgressAnalytics.summarizeWorkout(unknown)

        assertNull(metrics.workingVolumeGramReps)
        assertEquals(1, metrics.workingSetCount)
    }

    private fun workout(sessionId: String, vararg sets: ProgressSetFact) = ExerciseWorkoutFact(
        sessionId = sessionId,
        exerciseId = "exercise-stable-id",
        measureMode = "WEIGHT_REPS",
        startWallTimeEpochMs = sessionId.hashCode().toLong(),
        sets = sets.toList(),
    )

    private fun set(
        id: String,
        kind: String,
        weight: Int?,
        reps: Int?,
        weightMeaning: String = "TOTAL_LOAD",
        sideMode: String = "SINGLE",
    ) = ProgressSetFact(id, kind, weight, reps, null, weightMeaning, sideMode)
}
