package ru.podhod.app.core.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.core.domain.SessionState

@RunWith(AndroidJUnit4::class)
class ProgramRepositoryTest {
    @Test
    fun queuedTemplateSnapshotAndCompletionAdvanceAreTransactional() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "g3-queue-${UUID.randomUUID()}.db"
        val db = openDb(context, dbName)
        try {
            val programs = ProgramRepository(db)
            val workouts = WorkoutRepository(db)
            programs.ensureStarterPrograms()

            val templates = programs.templates().first()
            assertEquals(3, templates.size)
            assertTrue(templates.all { programs.templateExercises(it.templateId).first().isEmpty() })
            val templateA = templates.single { it.name.startsWith("A ·") }
            try {
                programs.startTemplate(templateA.templateId, now = 999)
                throw AssertionError("An empty template must not start a workout")
            } catch (expected: ProgramFailure) {
                // Empty templates remain editable but cannot create a cancelled session.
            }
            val exerciseId = programs.createExercise("Жим лёжа")
            val templateExerciseId = programs.addExerciseToTemplate(
                templateId = templateA.templateId,
                exerciseId = exerciseId,
                targetWorkSets = 4,
                targetRepsMin = 6,
                targetRepsMax = 8,
                defaultWeightGrams = 60_000,
                restSec = 90,
                incrementGrams = 1_250,
            )

            val queuedSessionId = programs.startNextInSequence(now = 1_000)
            val session = db.workoutSessionDao().getSession(queuedSessionId)!!
            assertEquals("SEQUENCE", session.launchKind)
            assertTrue(session.sourceSequenceId != null)
            assertTrue(session.sourceSequenceEntryId != null)

            val sessionItem = workouts.exercises(queuedSessionId).first().single().exercise
            assertEquals("Жим лёжа", sessionItem.snapshotName)
            assertEquals(4, sessionItem.targetWorkSets)
            assertEquals(60_000, sessionItem.targetWeightGrams)
            assertEquals(90, sessionItem.restSec)
            assertEquals(1_250, workouts.incrementForExercise(sessionItem.sessionExerciseId))

            programs.updateExercise(
                exerciseId = exerciseId,
                name = "Жим лёжа на наклонной",
                measureMode = ProgramRepository.MEASURE_WEIGHT_REPS,
                primaryMuscle = null,
                equipment = null,
                incrementGrams = 2_500,
                restSec = 60,
            )
            programs.updateTemplateExercise(
                templateExerciseId = templateExerciseId,
                targetWorkSets = 2,
                targetRepsMin = null,
                targetRepsMax = null,
                defaultWeightGrams = null,
                restSec = null,
                incrementGrams = null,
            )
            assertEquals("Жим лёжа", workouts.exercises(queuedSessionId).first().single().exercise.snapshotName)
            assertEquals(4, workouts.exercises(queuedSessionId).first().single().exercise.targetWorkSets)

            workouts.recordSet(sessionItem.sessionExerciseId, UUID.randomUUID().toString(), 60_000, 8, now = 1_010)
            workouts.completeExercise(sessionItem.sessionExerciseId)
            assertEquals(SessionState.COMPLETED, workouts.end(queuedSessionId, now = 1_020))
            val activeSequence = programs.activeSequence().first()!!
            assertEquals(1, activeSequence.nextIndex)

            try {
                programs.startNextInSequence(now = 2_000)
                throw AssertionError("An empty queued template must not start a workout")
            } catch (expected: ProgramFailure) {
                // The sequence position stays on the empty template until it is configured.
            }
            assertEquals(1, programs.activeSequence().first()!!.nextIndex)
            assertFalse(db.workoutSessionDao().observeOpenSession().first() != null)
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun repeatCreatesIndependentSessionAndNeverAdvancesProgramQueue() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "g3-repeat-${UUID.randomUUID()}.db"
        val db = openDb(context, dbName)
        try {
            val programs = ProgramRepository(db)
            val workouts = WorkoutRepository(db)
            programs.ensureStarterPrograms()
            val templateA = programs.templates().first().single { it.name.startsWith("A ·") }
            val exerciseId = programs.createExercise("Присед")
            programs.addExerciseToTemplate(templateA.templateId, exerciseId)

            val manualId = programs.startTemplate(templateA.templateId, now = 10)
            val manualItem = workouts.exercises(manualId).first().single().exercise
            workouts.recordSet(manualItem.sessionExerciseId, UUID.randomUUID().toString(), 80_000, 5, now = 11)
            assertEquals(SessionState.ENDED_EARLY, workouts.end(manualId, now = 12))
            assertEquals(0, programs.activeSequence().first()!!.nextIndex)

            val repeatedId = workouts.repeatSession(manualId, now = 20)
            val repeated = db.workoutSessionDao().getSession(repeatedId)!!
            assertEquals("REPEAT", repeated.launchKind)
            assertEquals(templateA.templateId, repeated.sourceTemplateId)
            val repeatedItem = workouts.exercises(repeatedId).first().single()
            assertNotEquals(manualItem.sessionExerciseId, repeatedItem.exercise.sessionExerciseId)
            assertTrue(repeatedItem.sets.isEmpty())
            assertEquals(1, workouts.exercises(manualId).first().single().sets.size)
            assertEquals(0, programs.activeSequence().first()!!.nextIndex)
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun sequenceEditsDuringOpenSessionFollowLaunchEntryAndDeletedEntryDoesNotAdvance() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "g3-sequence-edit-${UUID.randomUUID()}.db"
        val db = openDb(context, dbName)
        try {
            val programs = ProgramRepository(db)
            val workouts = WorkoutRepository(db)
            programs.ensureStarterPrograms()
            val templates = programs.templates().first()
            val templateA = templates.single { it.name.startsWith("A ·") }
            val templateB = templates.single { it.name.startsWith("B ·") }
            val exerciseA = programs.createExercise("Очередь A")
            val exerciseB = programs.createExercise("Очередь B")
            programs.addExerciseToTemplate(templateA.templateId, exerciseA)
            programs.addExerciseToTemplate(templateB.templateId, exerciseB)
            val sequenceId = programs.createSequence("Очередь для проверки", listOf(templateA.templateId, templateB.templateId))
            programs.activateSequence(sequenceId)
            val entryA = db.programDao().sequenceEntries(sequenceId).first()

            val sessionA = programs.startNextInSequence(now = 100)
            val exerciseAInSession = workouts.exercises(sessionA).first().single().exercise
            programs.reorderSequenceEntry(sequenceId, entryA.sequenceEntryId, direction = 1)
            workouts.recordSet(exerciseAInSession.sessionExerciseId, UUID.randomUUID().toString(), 50_000, 8, now = 101)
            workouts.completeExercise(exerciseAInSession.sessionExerciseId)
            workouts.end(sessionA, now = 102)
            assertEquals(0, programs.activeSequence().first()!!.nextIndex)
            assertEquals(templateB.templateId, db.programDao().sequenceEntries(sequenceId)[0].templateId)

            val sessionB = programs.startNextInSequence(now = 200)
            val exerciseBInSession = workouts.exercises(sessionB).first().single().exercise
            val entryB = db.programDao().sequenceEntries(sequenceId).single { it.templateId == templateB.templateId }
            programs.removeTemplateFromSequence(sequenceId, entryB.sequenceEntryId)
            workouts.recordSet(exerciseBInSession.sessionExerciseId, UUID.randomUUID().toString(), 30_000, 10, now = 201)
            workouts.completeExercise(exerciseBInSession.sessionExerciseId)
            workouts.end(sessionB, now = 202)
            assertEquals(0, programs.activeSequence().first()!!.nextIndex)
            assertEquals(templateA.templateId, db.programDao().sequenceEntries(sequenceId).single().templateId)
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun restTimerAdjustsAndKeepsItsDeadlineAfterProcessDeath() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "g3-rest-${UUID.randomUUID()}.db"
        val db = openDb(context, dbName)
        try {
            val programs = ProgramRepository(db)
            val workouts = WorkoutRepository(db)
            val templateId = programs.createTemplate("Timer QA")
            val exerciseId = programs.createExercise("Timer press", restSec = 90)
            programs.addExerciseToTemplate(templateId, exerciseId)
            val sessionId = programs.startTemplate(templateId, now = 100)
            val itemId = workouts.exercises(sessionId).first().single().exercise.sessionExerciseId

            workouts.recordMeasuredSet(
                sessionExerciseId = itemId,
                setId = UUID.randomUUID().toString(),
                weightGrams = 20_000,
                reps = 8,
                durationSec = null,
                now = 101,
                elapsedRealtimeMs = 1_000,
            )
            assertEquals(90, db.restTimerDao().getForSession(sessionId)?.remainingSec)

            workouts.adjustRestTimer(sessionId, 30, nowWall = 110, nowElapsed = 6_000)
            assertEquals(115, db.restTimerDao().getForSession(sessionId)?.remainingSec)
            val adjustedTimer = db.restTimerDao().getForSession(sessionId)!!
            assertEquals(121_000L, adjustedTimer.deadlineElapsedRealtimeMs)
            workouts.recoverAfterProcessDeath(now = 120, elapsedRealtimeMs = 11_000)
            assertEquals("ACTIVE", db.workoutSessionDao().getSession(sessionId)?.state)
            assertEquals("RUNNING", adjustedTimer.status)
            assertEquals(adjustedTimer, db.restTimerDao().getForSession(sessionId))
            workouts.recoverAfterProcessDeath(now = 125, elapsedRealtimeMs = 16_000)
            assertEquals(adjustedTimer, db.restTimerDao().getForSession(sessionId))

            workouts.pause(sessionId, now = 125, elapsedRealtimeMs = 16_000)
            workouts.resume(sessionId, now = 130, elapsedRealtimeMs = 17_000)
            val resumedTimer = db.restTimerDao().getForSession(sessionId)!!
            assertEquals("RUNNING", resumedTimer.status)
            assertEquals(105, resumedTimer.remainingSec)

            workouts.skipRestTimer(sessionId)
            assertEquals(null, db.restTimerDao().getForSession(sessionId))
            workouts.completeExercise(itemId)
            assertEquals(SessionState.COMPLETED, workouts.end(sessionId, now = 140))
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun restTimerRecoveryAfterElapsedRealtimeResetUsesWallDeadlineAndClampsDuration() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "g3-rest-reboot-${UUID.randomUUID()}.db"
        val db = openDb(context, dbName)
        try {
            val programs = ProgramRepository(db)
            val workouts = WorkoutRepository(db)
            val templateId = programs.createTemplate("Reboot timer QA")
            val exerciseId = programs.createExercise("Reboot timer press", restSec = 90)
            programs.addExerciseToTemplate(templateId, exerciseId)
            val sessionId = programs.startTemplate(templateId, now = 1_000_000)
            val itemId = workouts.exercises(sessionId).first().single().exercise.sessionExerciseId

            workouts.recordMeasuredSet(
                sessionExerciseId = itemId,
                setId = UUID.randomUUID().toString(),
                weightGrams = 20_000,
                reps = 8,
                durationSec = null,
                now = 1_000_000,
                elapsedRealtimeMs = 2_000_000,
            )

            // Simulate device reboot: wall time advances, but elapsedRealtime starts near zero.
            workouts.recoverAfterProcessDeath(now = 1_030_000, elapsedRealtimeMs = 1_000)
            val recoveredTimer = db.restTimerDao().getForSession(sessionId)!!
            assertEquals("PAUSED", recoveredTimer.status)
            assertEquals(60, recoveredTimer.remainingSec)
            assertEquals("PAUSED", db.workoutSessionDao().getSession(sessionId)?.state)

            // A second recovery must leave the timer paused and must not inflate it to 90 sec.
            workouts.recoverAfterProcessDeath(now = 1_040_000, elapsedRealtimeMs = 11_000)
            assertEquals(60, db.restTimerDao().getForSession(sessionId)?.remainingSec)
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }

    private fun openDb(context: android.content.Context, name: String): PodhodDatabase = Room.databaseBuilder(
        context.applicationContext,
        PodhodDatabase::class.java,
        name,
    ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
}
