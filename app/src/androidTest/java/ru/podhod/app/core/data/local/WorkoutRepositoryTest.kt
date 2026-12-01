package ru.podhod.app.core.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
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
import ru.podhod.app.core.domain.SessionState

@RunWith(AndroidJUnit4::class)
class WorkoutRepositoryTest {
    @Test
    fun setIsSavedEditedAndRecoveredAfterDatabaseReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "g2-${UUID.randomUUID()}.db"
        var db = openDb(context, dbName)
        var repository = WorkoutRepository(db)
        val sessionId = repository.startFree(1_000)
        try {
            repository.startFree(1_000)
            throw AssertionError("a second open workout must be rejected")
        } catch (_: IllegalStateException) { }
        val exerciseId = repository.addExercise("Жим лёжа", sessionId, 1_001)
        val operationId = UUID.randomUUID().toString()

        repository.recordSet(exerciseId, operationId, 60_000, 8, 1_002)
        repository.recordSet(exerciseId, operationId, 60_000, 8, 1_003) // repeated UI operation is idempotent
        val otherWorkIds = (0..1).map { UUID.randomUUID().toString() }
        repository.recordSet(exerciseId, otherWorkIds[0], 55_000, 9, 1_003)
        repository.recordSet(exerciseId, otherWorkIds[1], 50_000, 10, 1_003)
        val warmupId = UUID.randomUUID().toString()
        repository.recordSet(exerciseId, warmupId, 40_000, 10, 1_004, kind = "WARMUP") // warm-up recorded after all work sets
        val savedSets = repository.exercises(sessionId).first().single().sets
        assertEquals(4, savedSets.size)
        assertEquals(listOf("WORK", "WORK", "WORK", "WARMUP"), savedSets.map { it.kind })
        repository.editSet(operationId, 62_500, 8, kind = "WARMUP")
        db.close()

        db = openDb(context, dbName)
        repository = WorkoutRepository(db)
        repository.recoverAfterProcessDeath(2_000)
        val restored = repository.openSession().first()
        assertNotNull(restored)
        assertEquals("PAUSED", restored?.state)
        val reopenedChronological = repository.exercises(sessionId).first().single().sets
        assertEquals(listOf("WARMUP", "WORK", "WORK", "WARMUP"), reopenedChronological.map { it.kind })
        assertEquals(listOf(0, 1, 2, 3), reopenedChronological.map { it.orderIndex })
        assertEquals(1_002L, reopenedChronological.first().createdAtEpochMs)
        assertEquals(62_500, reopenedChronological.first().weightGrams)
        repository.resume(sessionId, 3_000)
        assertEquals(SessionState.ENDED_EARLY, repository.end(sessionId, 4_000))
        assertEquals("ENDED_EARLY", db.workoutSessionDao().observeFinished().first().single().state)
        val finishedSets = repository.exercises(sessionId).first().single().sets
        assertEquals(4, finishedSets.size)
        assertEquals("WARMUP", finishedSets[0].kind)
        assertEquals(62_500, finishedSets[0].weightGrams)
        assertEquals("WORK", finishedSets[1].kind)
        assertEquals("WORK", finishedSets[2].kind)
        assertEquals("WARMUP", finishedSets[3].kind)
        assertEquals(40_000, finishedSets[3].weightGrams)
        try {
            repository.end(sessionId, 5_000)
            throw AssertionError("repeat completion should fail")
        } catch (_: IllegalStateException) { }
        db.close()
        context.deleteDatabase(dbName)
        Unit
    }

    @Test
    fun completedSkippedAndCancelledTransitionsAreConsistent() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "g2-state-${UUID.randomUUID()}.db"
        val db = openDb(context, name)
        val repo = WorkoutRepository(db)

        val completedSession = repo.startFree(10)
        val working = repo.addExercise("Тяга", completedSession, 11)
        repeat(4) { index -> repo.recordSet(working, UUID.randomUUID().toString(), 40_000, 10, 12L + index) }
        repo.completeExercise(working)
        val skipped = repo.addExercise("Планка", completedSession, 20)
        repo.skipExercise(skipped)
        assertEquals(SessionState.COMPLETED, repo.end(completedSession, 30))
        assertEquals("SKIPPED", db.workoutTransactionDao().sessionExercise(skipped)?.status)

        val cancelledSession = repo.startFree(40)
        assertEquals(SessionState.CANCELLED, repo.end(cancelledSession, 41))
        assertNull(db.workoutSessionDao().getSession(cancelledSession))

        val cannotCancel = repo.startFree(50)
        val item = repo.addExercise("Присед", cannotCancel, 51)
        repo.recordSet(item, UUID.randomUUID().toString(), 50_000, 5, 52)
        try {
            repo.cancel(cannotCancel)
            throw AssertionError("cancelling recorded workout should fail")
        } catch (_: IllegalStateException) { }
        assertNotNull(db.workoutSessionDao().getSession(cannotCancel))
        db.close()
        context.deleteDatabase(name)
        Unit
    }

    @Test
    fun sessionExerciseOrderIsAtomicAndSurvivesDatabaseReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "g2-order-${UUID.randomUUID()}.db"
        var db = openDb(context, name)
        var repo = WorkoutRepository(db)
        val sessionId = repo.startFree(100)
        val first = repo.addExercise("Жим", sessionId, 101)
        val second = repo.addExercise("Тяга", sessionId, 102)
        val third = repo.addExercise("Присед", sessionId, 103)

        repo.moveExercise(sessionId, third, -1)
        repo.moveExercise(sessionId, third, -1)
        assertEquals(
            listOf("Присед", "Жим", "Тяга"),
            repo.exercises(sessionId).first().map { it.exercise.snapshotName },
        )
        db.close()

        db = openDb(context, name)
        repo = WorkoutRepository(db)
        val restored = repo.exercises(sessionId).first().map { it.exercise }
        assertEquals(listOf("Присед", "Жим", "Тяга"), restored.map { it.snapshotName })
        assertEquals(listOf(0, 1, 2), restored.map { it.orderIndex })
        assertEquals(listOf(first, second, third).toSet(), restored.map { it.sessionExerciseId }.toSet())
        db.close()
        context.deleteDatabase(name)
        Unit
    }

    @Test
    fun schemaOneMigratesWithoutDeletingWorkoutData() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "g2-migration-${UUID.randomUUID()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val v1 = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE workout_session (sessionId TEXT NOT NULL PRIMARY KEY, state TEXT NOT NULL, startWallTimeEpochMs INTEGER NOT NULL)")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                }).build(),
        )
        v1.writableDatabase.execSQL("INSERT INTO workout_session (sessionId, state, startWallTimeEpochMs) VALUES ('session-v1', 'ACTIVE', 123)")
        v1.close()

        val v2 = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        check(oldVersion == 1 && newVersion == 2)
                        MIGRATION_1_2.migrate(db)
                    }
                }).build(),
        )
        v2.writableDatabase.query("SELECT state, startWallTimeEpochMs, openSlot FROM workout_session WHERE sessionId = 'session-v1'").use { cursor ->
            check(cursor.moveToFirst())
            assertEquals("ACTIVE", cursor.getString(0))
            assertEquals(123L, cursor.getLong(1))
            assertEquals(1, cursor.getInt(2))
        }
        v2.close()
        context.deleteDatabase(name)
    }

    @Test
    fun schemaTwoMigratesToThreeWithoutDeletingWorkoutData() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "g3-migration-${UUID.randomUUID()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val v2 = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE workout_template (templateId TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, description TEXT, isArchived INTEGER NOT NULL)")
                        db.execSQL("CREATE TABLE workout_session (sessionId TEXT NOT NULL PRIMARY KEY, sourceTemplateId TEXT, launchKind TEXT NOT NULL, state TEXT NOT NULL, startWallTimeEpochMs INTEGER NOT NULL, startElapsedRealtimeMs INTEGER, bootMarker TEXT, finishTimeEpochMs INTEGER, accumulatedPauseMs INTEGER NOT NULL, pausedAtWallTimeEpochMs INTEGER, note TEXT, openSlot INTEGER DEFAULT NULL)")
                        db.execSQL("CREATE TABLE session_exercise (sessionExerciseId TEXT NOT NULL PRIMARY KEY, sessionId TEXT NOT NULL, sourceExerciseId TEXT, sourceTemplateExerciseId TEXT, snapshotName TEXT NOT NULL, snapshotMeasurement TEXT NOT NULL, snapshotWeightMeaning TEXT NOT NULL, orderIndex INTEGER NOT NULL, status TEXT NOT NULL, targetWorkSets INTEGER, targetRepsMin INTEGER, targetRepsMax INTEGER, restSec INTEGER)")
                        db.execSQL("CREATE TABLE performed_set (setId TEXT NOT NULL PRIMARY KEY, sessionExerciseId TEXT NOT NULL, orderIndex INTEGER NOT NULL, kind TEXT NOT NULL, weightGrams INTEGER, reps INTEGER, durationSec INTEGER, sideMode TEXT NOT NULL, createdAtEpochMs INTEGER NOT NULL, revision INTEGER NOT NULL)")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                }).build(),
        )
        v2.writableDatabase.execSQL("INSERT INTO workout_template (templateId, name, description, isArchived) VALUES ('template-v2', 'A', NULL, 0)")
        v2.writableDatabase.execSQL("INSERT INTO workout_session (sessionId, sourceTemplateId, launchKind, state, startWallTimeEpochMs, accumulatedPauseMs, openSlot) VALUES ('session-v2', 'template-v2', 'MANUAL', 'COMPLETED', 123, 0, NULL)")
        v2.writableDatabase.execSQL("INSERT INTO session_exercise (sessionExerciseId, sessionId, snapshotName, snapshotMeasurement, snapshotWeightMeaning, orderIndex, status) VALUES ('exercise-v2', 'session-v2', 'Жим', 'WEIGHT_REPS', 'TOTAL_LOAD', 0, 'COMPLETED')")
        v2.writableDatabase.execSQL("INSERT INTO performed_set (setId, sessionExerciseId, orderIndex, kind, weightGrams, reps, durationSec, sideMode, createdAtEpochMs, revision) VALUES ('set-v2', 'exercise-v2', 0, 'WORK', 62500, 8, NULL, 'SINGLE', 124, 0)")
        v2.close()

        val migrated = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        check(oldVersion == 2 && newVersion == 3)
                        MIGRATION_2_3.migrate(db)
                    }
                }).build(),
        )
        val db = migrated.writableDatabase
        db.query("SELECT state, sourceSequenceId, sourceSequenceEntryId FROM workout_session WHERE sessionId = 'session-v2'").use { cursor ->
            check(cursor.moveToFirst())
            assertEquals("COMPLETED", cursor.getString(0))
            assertTrue(cursor.isNull(1))
            assertTrue(cursor.isNull(2))
        }
        db.query("SELECT snapshotName, targetWeightGrams, weightIncrementGrams FROM session_exercise WHERE sessionExerciseId = 'exercise-v2'").use { cursor ->
            check(cursor.moveToFirst())
            assertEquals("Жим", cursor.getString(0))
            assertTrue(cursor.isNull(1))
            assertTrue(cursor.isNull(2))
        }
        db.query("SELECT weightGrams, reps FROM performed_set WHERE setId = 'set-v2'").use { cursor ->
            check(cursor.moveToFirst())
            assertEquals(62_500, cursor.getInt(0))
            assertEquals(8, cursor.getInt(1))
        }
        assertEquals(0, db.query("SELECT COUNT(*) FROM template_sequence").use { cursor -> cursor.moveToFirst(); cursor.getInt(0) })
        migrated.close()
        context.deleteDatabase(name)
    }

    private fun openDb(context: Context, name: String): PodhodDatabase = Room.databaseBuilder(
        context, PodhodDatabase::class.java, name,
    ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
}
