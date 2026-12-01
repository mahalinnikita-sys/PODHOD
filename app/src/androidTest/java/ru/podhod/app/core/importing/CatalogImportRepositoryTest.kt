package ru.podhod.app.core.importing

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.core.data.local.PodhodDatabase
import ru.podhod.app.core.data.local.ProgramRepository

@RunWith(AndroidJUnit4::class)
class CatalogImportRepositoryTest {
    @Test
    fun nineteenExercisesDoNotChangeTemplatesQueueOrHistory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PodhodDatabase::class.java).build()
        try {
            val programs = ProgramRepository(db)
            programs.ensureStarterPrograms()
            val template = db.backupDao().backupTemplates().first()
            val originalExercise = programs.createExercise("Исходное упражнение")
            programs.addExerciseToTemplate(template.templateId, originalExercise)
            programs.startTemplate(template.templateId, now = 1_000)

            val beforeTemplates = db.backupDao().backupTemplates()
            val beforeTemplateExercises = db.backupDao().backupTemplateExercises()
            val beforeSequences = db.backupDao().backupSequences()
            val beforeEntries = db.backupDao().backupSequenceEntries()
            val beforeSessions = db.backupDao().backupSessions()
            val beforeSessionExercises = db.backupDao().backupSessionExercises()

            val rows = (1..19).joinToString(",") { """{"name":"Упражнение $it","primaryMuscle":"Группа $it"}""" }
            val importer = CatalogImportRepository(db)
            val plan = importer.preview("""{"format":"PODHOD_EXERCISE_CATALOG","schemaVersion":1,"exercises":[$rows]}""")
            val result = importer.apply(plan, ImportConflictPolicy.SKIP)

            assertEquals(CatalogImportResult(19, 0, 0), result)
            assertEquals(beforeTemplates, db.backupDao().backupTemplates())
            assertEquals(beforeTemplateExercises, db.backupDao().backupTemplateExercises())
            assertEquals(beforeSequences, db.backupDao().backupSequences())
            assertEquals(beforeEntries, db.backupDao().backupSequenceEntries())
            assertEquals(beforeSessions, db.backupDao().backupSessions())
            assertEquals(beforeSessionExercises, db.backupDao().backupSessionExercises())
        } finally { db.close() }
    }

    @Test
    fun invalidLastRowLeavesDatabaseUntouched() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PodhodDatabase::class.java).build()
        try {
            val importer = CatalogImportRepository(db)
            val json = """{"format":"PODHOD_EXERCISE_CATALOG","schemaVersion":1,"exercises":[{"name":"Корректное"},{"name":"","defaultRestSec":-1}]}"""
            try { importer.preview(json); throw AssertionError("Invalid catalog must fail") } catch (_: CatalogImportException) { }
            assertEquals(emptyList<Any>(), db.exerciseDao().allNow())
        } finally { db.close() }
    }
}
