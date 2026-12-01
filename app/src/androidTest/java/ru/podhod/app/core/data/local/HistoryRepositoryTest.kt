package ru.podhod.app.core.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryRepositoryTest {
    @Test
    fun finishedSessionCanBeNotedCorrectedPagedAndDeletedAtomically() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "g4-history-${UUID.randomUUID()}.db"
        val db = openDb(context, name)
        try {
            val workouts = WorkoutRepository(db)
            val history = HistoryRepository(db)
            val sessionId = workouts.startFree(1_000)
            val sessionExerciseId = workouts.addExercise("Жим лёжа", sessionId, 1_001)
            val setIds = listOf(UUID.randomUUID().toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString())
            workouts.recordSet(sessionExerciseId, setIds[0], 60_000, 10, 1_002)
            workouts.recordSet(sessionExerciseId, setIds[1], 60_000, 8, 1_003)
            workouts.recordSet(sessionExerciseId, setIds[2], 55_000, 12, 1_004)
            workouts.completeExercise(sessionExerciseId)
            workouts.end(sessionId, 1_100)

            history.updateFinishedNote(sessionId, "  хорошая тренировка  ")
            history.editFinishedSet(setIds[1], 62_500, 8, null)
            history.deleteFinishedSet(setIds[0])

            val detail = history.observeFinishedDetails(sessionId).first()
            assertNotNull(detail)
            assertEquals("хорошая тренировка", detail?.session?.note)
            val remaining = detail?.exercises?.single()?.sets.orEmpty()
            assertEquals(listOf(setIds[1], setIds[2]), remaining.map(PerformedSetEntity::setId))
            assertEquals(listOf(0, 1), remaining.map(PerformedSetEntity::orderIndex))
            assertEquals(1, remaining.first().revision)
            assertEquals(62_500, remaining.first().weightGrams)

            val page = history.observeFinishedPage(limit = 10, offset = 0).first()
            assertEquals(sessionId, page.single().session.sessionId)
            assertEquals(2, page.single().workSetCount)
            assertEquals(1, page.single().exerciseCount)
            assertEquals(1, history.observeFinishedCount().first())

            val exerciseId = db.workoutTransactionDao().sessionExercise(sessionExerciseId)?.sourceExerciseId
            assertNotNull(exerciseId)
            val catalog = history.observeExerciseCatalog().first()
            assertEquals(exerciseId, catalog.single().exerciseId)
            assertEquals(1, catalog.single().workoutCount)
            val exerciseHistory = history.observeExercisePage(exerciseId!!).first()
            assertEquals(sessionId, exerciseHistory.single().session.sessionId)
            assertEquals("Жим лёжа", exerciseHistory.single().exercise.snapshotName)

            history.deleteFinishedSession(sessionId)
            assertNull(history.observeFinishedDetails(sessionId).first())
            assertTrue(history.observeFinishedPage().first().isEmpty())
            assertTrue(history.observeExercisePage(exerciseId).first().isEmpty())
            assertNull(db.workoutSessionDao().getSession(sessionId))
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun historicalWritesRejectOpenSessionsAndRepeatedDelete() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "g4-history-guard-${UUID.randomUUID()}.db"
        val db = openDb(context, name)
        try {
            val workouts = WorkoutRepository(db)
            val history = HistoryRepository(db)
            val sessionId = workouts.startFree(10)
            val itemId = workouts.addExercise("Присед", sessionId, 11)
            val setId = UUID.randomUUID().toString()
            workouts.recordSet(itemId, setId, 80_000, 6, 12)

            assertIllegalState { history.updateFinishedNote(sessionId, "note") }
            assertIllegalState { history.editFinishedSet(setId, 82_500, 6, null) }
            assertIllegalState { history.deleteFinishedSet(setId) }
            assertIllegalState { history.deleteFinishedSession(sessionId) }
            assertNotNull(db.workoutTransactionDao().setById(setId))
            assertEquals("ACTIVE", db.workoutSessionDao().getSession(sessionId)?.state)

            workouts.end(sessionId, 20)
            history.deleteFinishedSession(sessionId)
            assertIllegalState { history.deleteFinishedSession(sessionId) }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun suggestionsMatchSetIndexWithinWorkAndWarmupGroups() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "g4-history-suggestion-${UUID.randomUUID()}.db"
        val db = openDb(context, name)
        try {
            val workouts = WorkoutRepository(db)
            val previousSessionId = workouts.startFree(100)
            val previousExerciseId = workouts.addExercise("Тяга", previousSessionId, 101)
            val setFacts = listOf(
                "WORK" to (60_000 to 10),
                "WARMUP" to (30_000 to 12),
                "WORK" to (65_000 to 8),
                "WARMUP" to (35_000 to 10),
            )
            setFacts.forEachIndexed { index, (kind, fact) ->
                workouts.recordSet(previousExerciseId, "set-$index", fact.first, fact.second, 102L + index, kind)
            }
            workouts.end(previousSessionId, 110)

            val currentSessionId = workouts.startFree(200)
            val currentExerciseId = workouts.addExercise("Тяга", currentSessionId, 201)

            val previousSourceId = db.workoutTransactionDao().sessionExercise(previousExerciseId)?.sourceExerciseId
            val currentSourceId = db.workoutTransactionDao().sessionExercise(currentExerciseId)?.sourceExerciseId
            assertEquals(previousSourceId, currentSourceId)
            assertEquals(60_000, workouts.suggestedSet(currentExerciseId, currentSessionId, "WORK", 0)?.weightGrams)
            assertEquals(65_000, workouts.suggestedSet(currentExerciseId, currentSessionId, "WORK", 1)?.weightGrams)
            assertEquals(30_000, workouts.suggestedSet(currentExerciseId, currentSessionId, "WARMUP", 0)?.weightGrams)
            assertEquals(35_000, workouts.suggestedSet(currentExerciseId, currentSessionId, "WARMUP", 1)?.weightGrams)
            assertNull(workouts.suggestedSet(currentExerciseId, currentSessionId, "WORK", 2))
            assertNull(workouts.suggestedSet(currentExerciseId, currentSessionId, "OTHER", 0))
            assertTrue(previousExerciseId != currentExerciseId)

            workouts.recordSet(currentExerciseId, "latest-one-set", 70_000, 6, 220)
            workouts.end(currentSessionId, 230)
            val followingSessionId = workouts.startFree(300)
            val followingExerciseId = workouts.addExercise("Тяга", followingSessionId, 301)
            assertEquals(70_000, workouts.suggestedSet(followingExerciseId, followingSessionId, "WORK", 0)?.weightGrams)
            // Do not fall back to the older session's second set when the latest has only one.
            assertNull(workouts.suggestedSet(followingExerciseId, followingSessionId, "WORK", 1))
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun finishedHistoryUsesStablePagesExclusiveEndAndBoundedPeriodAggregates() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "g4-history-period-${UUID.randomUUID()}.db"
        val db = openDb(context, name)
        try {
            val workouts = WorkoutRepository(db)
            val history = HistoryRepository(db)
            val firstSessionId = finishOneSetWorkout(workouts, "Жим лёжа", 1_000)
            val secondSessionId = finishOneSetWorkout(workouts, "Становая тяга", 2_000)
            finishOneSetWorkout(workouts, "Жим лёжа", 3_000)

            val firstPage = history.observeFinishedPage(limit = 2, offset = 0).first()
            val secondPage = history.observeFinishedPage(limit = 2, offset = 2).first()
            assertEquals(listOf(3_000L, 2_000L), firstPage.map { it.session.startWallTimeEpochMs })
            assertEquals(listOf(1_000L), secondPage.map { it.session.startWallTimeEpochMs })

            val range = history.observeFinishedPage(
                query = "Становая",
                startInclusiveEpochMs = 2_000,
                endExclusiveEpochMs = 3_000,
            ).first()
            assertEquals(listOf(secondSessionId), range.map { it.session.sessionId })
            assertEquals(1, history.observeFinishedCount("Жим", 1_000, 2_000).first())

            val dayCounts = history.observeWorkoutDayCounts(0, 86_400_000).first()
            assertEquals(1, dayCounts.size)
            assertEquals(3, dayCounts.single().workoutCount)
            val overview = history.observeOverview(0, 86_400_000).first()
            assertEquals(3, overview.finishedWorkoutCount)
            assertEquals(1, overview.workoutDayCount)
            assertEquals(3, overview.workSetCount)

            val firstExerciseId = db.workoutTransactionDao().sessionExercise(
                history.observeFinishedDetails(firstSessionId).first()!!.exercises.single().exercise.sessionExerciseId,
            )?.sourceExerciseId
            assertNotNull(firstExerciseId)
            val progress = history.observeExerciseProgress(firstExerciseId!!).first()
            assertEquals(2, progress.pointsNewestFirst.size)
            assertEquals(3_000L, progress.pointsNewestFirst.first().startWallTimeEpochMs)
            assertTrue(progress.pointsNewestFirst.last().recordChanges.isBaseline)
            assertEquals(50_000, progress.personalRecords.maxWorkingWeightGrams)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    private suspend fun finishOneSetWorkout(repository: WorkoutRepository, name: String, startedAt: Long): String {
        val sessionId = repository.startFree(startedAt)
        val exerciseId = repository.addExercise(name, sessionId, startedAt + 1)
        repository.recordSet(exerciseId, "set-$startedAt", 50_000, 10, startedAt + 2)
        repository.completeExercise(exerciseId)
        repository.end(sessionId, startedAt + 100)
        return sessionId
    }

    private suspend fun assertIllegalState(block: suspend () -> Unit) {
        try {
            block()
            throw AssertionError("Expected invalid history operation to be rejected")
        } catch (_: IllegalStateException) {
            // expected
        }
    }

    private fun openDb(context: Context, name: String): PodhodDatabase = Room.databaseBuilder(
        context,
        PodhodDatabase::class.java,
        name,
    ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
}
