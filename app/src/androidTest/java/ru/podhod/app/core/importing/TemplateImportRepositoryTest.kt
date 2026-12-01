package ru.podhod.app.core.importing

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.core.data.local.PodhodDatabase
import ru.podhod.app.core.data.local.ProgramRepository

@RunWith(AndroidJUnit4::class)
class TemplateImportRepositoryTest {
    @Test
    fun createReusesExercisePreservesOrderParametersAndQueue() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, PodhodDatabase::class.java).build()
        try {
            val programs = ProgramRepository(db); programs.ensureStarterPrograms()
            val benchId = programs.createExercise("Жим штанги лёжа")
            val beforeSequences = db.backupDao().backupSequences()
            val beforeEntries = db.backupDao().backupSequenceEntries()
            val importer = TemplateImportRepository(db)
            val result = importer.apply(importer.preview(document("Новая A")), TemplateConflictPolicy.COPY)

            assertEquals(TemplateImportResult(1, 0, 1, 1), result)
            val imported = db.programDao().allTemplatesNow().single { it.name == "Новая A" }
            val links = db.programDao().templateExercises(imported.templateId)
            assertEquals(listOf("Жим штанги лёжа", "Присед"), links.map { it.exercise.name })
            assertEquals(listOf(0, 1), links.map { it.templateExercise.orderIndex })
            assertEquals(benchId, links[0].exercise.exerciseId)
            assertEquals(4, links[0].templateExercise.targetWorkSets)
            assertEquals(6, links[0].templateExercise.targetRepsMin)
            assertEquals(10, links[0].templateExercise.targetRepsMax)
            assertEquals(60_000, links[0].templateExercise.defaultWeightGrams)
            assertEquals(120, links[0].templateExercise.restSec)
            assertEquals(2_500, links[0].templateExercise.perExerciseIncrementGrams)
            assertEquals(beforeSequences, db.backupDao().backupSequences())
            assertEquals(beforeEntries, db.backupDao().backupSequenceEntries())
        } finally { db.close() }
    }

    @Test
    fun conflictCanUpdateSameIdOrCreateIndependentCopyWithoutQueueMutation() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, PodhodDatabase::class.java).build()
        try {
            val programs = ProgramRepository(db); programs.ensureStarterPrograms()
            val originalId = programs.createTemplate("Конфликт")
            val queueBefore = db.backupDao().backupSequenceEntries()
            val importer = TemplateImportRepository(db)
            val update = importer.apply(importer.preview(document("Конфликт")), TemplateConflictPolicy.UPDATE)
            assertEquals(TemplateImportResult(0, 1, 2, 0), update)
            assertEquals(2, db.programDao().templateExercises(originalId).size)

            val copy = importer.apply(importer.preview(document("Конфликт")), TemplateConflictPolicy.COPY)
            assertEquals(1, copy.createdTemplates)
            val copies = db.programDao().allTemplatesNow().filter { it.name == "Конфликт" }
            assertEquals(2, copies.size)
            assertNotEquals(copies[0].templateId, copies[1].templateId)
            assertEquals(queueBefore, db.backupDao().backupSequenceEntries())
        } finally { db.close() }
    }

    @Test
    fun duplicateTemplateCopiesPlanButDoesNotCopyQueueMembership() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, PodhodDatabase::class.java).build()
        try {
            val programs = ProgramRepository(db); programs.ensureStarterPrograms()
            val source = db.programDao().allTemplatesNow().first()
            val exerciseId = programs.createExercise("Тяга")
            programs.addExerciseToTemplate(source.templateId, exerciseId, targetWorkSets = 5, targetRepsMin = 4, targetRepsMax = 6, defaultWeightGrams = 80_000, restSec = 120, incrementGrams = 2_500)
            val queueBefore = db.backupDao().backupSequenceEntries()
            val copyId = programs.duplicateTemplate(source.templateId)
            val copy = db.programDao().templateExercises(copyId).single().templateExercise
            assertEquals(5, copy.targetWorkSets)
            assertEquals(4, copy.targetRepsMin)
            assertEquals(6, copy.targetRepsMax)
            assertEquals(80_000, copy.defaultWeightGrams)
            assertEquals(120, copy.restSec)
            assertEquals(2_500, copy.perExerciseIncrementGrams)
            assertEquals(queueBefore, db.backupDao().backupSequenceEntries())
        } finally { db.close() }
    }

    private fun document(name: String) = """{
      "format":"PODHOD_WORKOUT_TEMPLATES","schemaVersion":1,
      "templates":[{"name":"$name","exercises":[
        {"exercise":{"name":"Жим  штанги лёжа","measureMode":"WEIGHT_REPS"},"targetWorkSets":4,"targetRepsMin":6,"targetRepsMax":10,"defaultWeightGrams":60000,"restSec":120,"incrementGrams":2500},
        {"exercise":{"name":"Присед","primaryMuscle":"Ноги"},"targetWorkSets":3,"targetRepsMin":8,"targetRepsMax":12}
      ]}]
    }"""
}
