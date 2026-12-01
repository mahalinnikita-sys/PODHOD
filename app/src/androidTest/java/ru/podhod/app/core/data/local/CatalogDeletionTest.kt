package ru.podhod.app.core.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.core.backup.BackupCodec
import ru.podhod.app.core.backup.BackupRepository
import ru.podhod.app.core.backup.BackupSourceDeviceInfo

@RunWith(AndroidJUnit4::class)
class CatalogDeletionTest {
    @Test fun deletingExerciseDetachesItFromFuturePlansAndPreservesHistoryAcrossBackup() = runBlocking {
        database { db, programs ->
            val workouts = WorkoutRepository(db)
            val remove = programs.createExercise("Historical bench press")
            val keep = programs.createExercise("Row")
            val template = programs.createTemplate("Upper body")
            programs.addExerciseToTemplate(template, remove)
            programs.addExerciseToTemplate(template, keep)
            val session = programs.startTemplate(template)
            val recorded = db.workoutTransactionDao().exercises(session).first().sessionExerciseId
            workouts.recordMeasuredSet(recorded, UUID.randomUUID().toString(), 60_000, 8, null)

            programs.deleteExercise(remove)
            assertEquals(listOf(keep), programs.exercises().first().map { it.exerciseId })
            val planned = db.programDao().templateExercises(template).single().templateExercise
            assertEquals(keep, planned.exerciseId)
            assertEquals(0, planned.orderIndex)
            assertEquals("Historical bench press", db.workoutTransactionDao().exercises(session).first().snapshotName)
            workouts.completeExercise(recorded)
            workouts.end(session)

            val backups = BackupRepository(db)
            val snapshot = backups.snapshot(emptyMap(), BackupSourceDeviceInfo("test", 35))
            backups.replace(BackupCodec.decode(BackupCodec.encode(snapshot)))
            assertEquals(60_000, db.workoutTransactionDao().sets(recorded).single().weightGrams)
            assertEquals(remove, db.exerciseDao().observeHistoryCatalog("", 20, 0).first().single().exerciseId)
            assertFalse(programs.exercises().first().any { it.exerciseId == remove })
        }
    }

    @Test fun deletingNextTemplateWrapsQueueAndDoesNotModifyAnOpenSession() = runBlocking {
        database { db, programs ->
            val a = programs.createTemplate("A")
            val b = programs.createTemplate("B")
            val c = programs.createTemplate("C")
            val exercise = programs.createExercise("Press")
            programs.addExerciseToTemplate(c, exercise)
            val sequence = programs.createSequence("A to C", listOf(a, b, c))
            programs.activateSequence(sequence)
            db.programDao().setSequenceNextIndex(sequence, 2)
            val session = programs.startNextInSequence()

            programs.deleteTemplate(c)
            assertEquals(listOf(a, b), db.programDao().sequenceEntries(sequence).map { it.templateId })
            assertEquals(0, db.programDao().sequence(sequence)?.nextIndex)
            assertEquals(c, db.workoutSessionDao().getOpenSession()?.sourceTemplateId)
            assertEquals("Press", db.workoutTransactionDao().exercises(session).single().snapshotName)
            assertTrue(db.programDao().templateExercises(c).isEmpty())
        }
    }

    @Test fun archivedStarterIsNotRecreatedOnNextLaunch() = runBlocking {
        database { db, programs ->
            programs.ensureStarterPrograms()
            val active = checkNotNull(db.programDao().activeSequence())
            val starterA = db.programDao().sequenceEntries(active.sequenceId).first().templateId
            programs.deleteTemplate(starterA)
            programs.ensureStarterPrograms()
            assertEquals(2, db.programDao().sequenceEntries(active.sequenceId).size)
            assertFalse(programs.templates().first().any { it.templateId == starterA })
        }
    }

    @Test fun legacyArchiveLinksAreRemovedOnBackupRestore() = runBlocking {
        database { db, programs ->
            val active = programs.createTemplate("Active")
            val legacy = programs.createTemplate("Legacy")
            val sequence = programs.createSequence("Plan", listOf(legacy, active))
            val exercise = programs.createExercise("Legacy exercise")
            programs.addExerciseToTemplate(active, exercise)
            db.programDao().setTemplateArchived(legacy, true)
            db.exerciseDao().setArchived(exercise, true)

            val backups = BackupRepository(db)
            val snapshot = backups.snapshot(emptyMap(), BackupSourceDeviceInfo("test", 35))
            backups.replace(BackupCodec.decode(BackupCodec.encode(snapshot)))

            assertEquals(active, db.programDao().sequenceEntries(sequence).single().templateId)
            assertEquals(0, db.programDao().sequence(sequence)?.nextIndex)
            assertTrue(db.programDao().templateExercises(active).isEmpty())
            assertEquals(true, db.exerciseDao().findById(exercise)?.isArchived)
        }
    }

    private suspend fun database(test: suspend (PodhodDatabase, ProgramRepository) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PodhodDatabase::class.java).build()
        try {
            test(db, ProgramRepository(db))
        } finally {
            db.close()
        }
    }
}
