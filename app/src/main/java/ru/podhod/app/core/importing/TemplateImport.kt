package ru.podhod.app.core.importing

import androidx.room.withTransaction
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import org.json.JSONException
import org.json.JSONObject
import ru.podhod.app.core.data.local.ExerciseEntity
import ru.podhod.app.core.data.local.PodhodDatabase
import ru.podhod.app.core.data.local.TemplateExerciseEntity
import ru.podhod.app.core.data.local.WorkoutTemplateEntity

enum class TemplateConflictPolicy { COPY, UPDATE }

data class TemplateExerciseInput(
    val exercise: CatalogExerciseInput,
    val targetWorkSets: Int,
    val targetRepsMin: Int?,
    val targetRepsMax: Int?,
    val defaultWeightGrams: Int?,
    val restSec: Int?,
    val incrementGrams: Int?,
)

data class WorkoutTemplateInput(val id: String?, val name: String, val description: String?, val exercises: List<TemplateExerciseInput>)
data class TemplateImportItem(val input: WorkoutTemplateInput, val existingTemplateId: String?)
data class TemplateImportPlan(val items: List<TemplateImportItem>, val reusedExerciseCount: Int, val newExerciseCount: Int) {
    val conflictCount get() = items.count { it.existingTemplateId != null }
}
data class TemplateImportResult(val createdTemplates: Int, val updatedTemplates: Int, val createdExercises: Int, val reusedExercises: Int)

/** Separate from both catalog import and full backup. Queue membership is not part of this format. */
object TemplateImportCodec {
    const val FORMAT = "PODHOD_WORKOUT_TEMPLATES"
    const val VERSION = 1

    fun decode(json: String): List<WorkoutTemplateInput> = try {
        if (json.length > 8 * 1024 * 1024) fail("Файл шаблонов слишком большой.")
        val root = JSONObject(json)
        if (root.optString("format") != FORMAT) fail("Это не файл шаблонов ПОДХОД.")
        if (root.optInt("schemaVersion", -1) != VERSION) fail("Версия формата шаблонов не поддерживается.")
        val rows = root.optJSONArray("templates") ?: fail("В файле отсутствует массив templates.")
        if (rows.length() !in 1..500) fail("Файл должен содержать от 1 до 500 шаблонов.")
        List(rows.length()) { templateIndex ->
            val row = rows.getJSONObject(templateIndex)
            val name = requiredName(row, "name", "templates[$templateIndex]")
            val id = optionalUuid(row, "id", "templates[$templateIndex]")
            val exercises = row.optJSONArray("exercises") ?: fail("В templates[$templateIndex] отсутствует exercises.")
            if (exercises.length() !in 1..500) fail("Шаблон $name должен содержать от 1 до 500 упражнений.")
            WorkoutTemplateInput(id, name, row.optString("description").trim().takeIf(String::isNotEmpty), List(exercises.length()) { exerciseIndex ->
                val item = exercises.getJSONObject(exerciseIndex)
                val definition = item.optJSONObject("exercise") ?: fail("В templates[$templateIndex].exercises[$exerciseIndex] отсутствует exercise.")
                val exerciseName = requiredName(definition, "name", "exercise")
                val mode = definition.optString("measureMode", "WEIGHT_REPS")
                val increment = definition.optInt("defaultIncrementGrams", 2_500)
                val defaultRest = if (!definition.has("defaultRestSec") || definition.isNull("defaultRestSec")) 0 else definition.optInt("defaultRestSec", -1)
                if (mode !in setOf("WEIGHT_REPS", "REPS", "DURATION") || increment !in 1..2_000_000 || defaultRest !in 0..86_400) fail("Некорректные параметры упражнения $exerciseName.")
                val exercise = CatalogExerciseInput(
                    optionalUuid(definition, "id", "exercise"), exerciseName,
                    definition.optString("primaryMuscle").trim().takeIf(String::isNotEmpty),
                    definition.optString("equipment").trim().takeIf(String::isNotEmpty),
                    mode, increment, defaultRest,
                    definition.optString("weightMeaning", "TOTAL_LOAD"), definition.optString("unilateralMode", "SINGLE"),
                )
                if (exercise.weightMeaning !in setOf("TOTAL_LOAD", "SINGLE", "PER_SIDE", "BILATERAL_PAIR") || exercise.unilateralMode !in setOf("SINGLE", "PER_SIDE", "BILATERAL_PAIR")) fail("Некорректная схема веса упражнения $exerciseName.")
                val sets = item.optInt("targetWorkSets", 0)
                val repsMin = item.nullableInt("targetRepsMin")
                val repsMax = item.nullableInt("targetRepsMax")
                val weight = item.nullableInt("defaultWeightGrams")
                val rest = item.nullableInt("restSec")
                val step = item.nullableInt("incrementGrams")
                if (sets !in 1..100 || repsMin?.let { it !in 1..10_000 } == true || repsMax?.let { it !in 1..10_000 } == true || (repsMin != null && repsMax != null && repsMin > repsMax) || weight?.let { it !in 0..2_000_000 } == true || rest?.let { it !in 0..86_400 } == true || step?.let { it !in 1..2_000_000 } == true) fail("Некорректный план упражнения $exerciseName.")
                TemplateExerciseInput(exercise, sets, repsMin, repsMax, weight, rest, step)
            })
        }
    } catch (e: CatalogImportException) { throw e } catch (e: JSONException) { throw CatalogImportException("Некорректный JSON шаблонов.", e) }

    private fun JSONObject.nullableInt(key: String): Int? = if (!has(key) || isNull(key)) null else optInt(key, Int.MIN_VALUE).also { if (it == Int.MIN_VALUE) fail("Поле $key должно быть целым числом.") }
    private fun requiredName(row: JSONObject, key: String, path: String) = row.optString(key).trim().also { if (it.isEmpty() || it.length > 240) fail("Некорректное поле $key в $path.") }
    private fun optionalUuid(row: JSONObject, key: String, path: String) = row.optString(key).trim().takeIf(String::isNotEmpty)?.also { try { UUID.fromString(it) } catch (_: Exception) { fail("Некорректный $key в $path.") } }
    private fun fail(message: String): Nothing = throw CatalogImportException(message)
}

class TemplateImportRepository(private val db: PodhodDatabase) {
    suspend fun preview(json: String): TemplateImportPlan {
        val inputs = TemplateImportCodec.decode(json)
        val templates = db.programDao().allTemplatesNow().filterNot { it.isArchived }
        val exercises = db.exerciseDao().allNow().filterNot { it.isArchived }
        val templateById = templates.associateBy { it.templateId }
        val templateByName = templates.groupBy { normalize(it.name) }
        val exerciseById = exercises.associateBy { it.exerciseId }
        val exerciseByName = exercises.groupBy { normalize(it.name) }
        val definitions = inputs.flatMap { it.exercises }.map { it.exercise }
        val reused = definitions.count { it.id?.let(exerciseById::containsKey) == true || exerciseByName.containsKey(normalize(it.name)) }
        return TemplateImportPlan(inputs.map { input -> TemplateImportItem(input, input.id?.let(templateById::get)?.templateId ?: templateByName[normalize(input.name)]?.firstOrNull()?.templateId) }, reused, definitions.size - reused)
    }

    suspend fun apply(plan: TemplateImportPlan, policy: TemplateConflictPolicy): TemplateImportResult = db.withTransaction {
        val exerciseDao = db.exerciseDao(); val programDao = db.programDao()
        var createdTemplates = 0; var updatedTemplates = 0; var createdExercises = 0; var reusedExercises = 0
        val exerciseCache = exerciseDao.allNow().filterNot { it.isArchived }.toMutableList()
        plan.items.forEach { item ->
            val targetTemplateId = if (item.existingTemplateId != null && policy == TemplateConflictPolicy.UPDATE) {
                check(programDao.updateTemplate(item.existingTemplateId, item.input.name, item.input.description) == 1)
                programDao.removeAllTemplateExercises(item.existingTemplateId); updatedTemplates++; item.existingTemplateId
            } else {
                val template = WorkoutTemplateEntity(name = item.input.name, description = item.input.description)
                programDao.insertTemplate(template); createdTemplates++; template.templateId
            }
            item.input.exercises.forEachIndexed { index, planned ->
                val source = planned.exercise
                val existing = source.id?.let { id -> exerciseCache.firstOrNull { it.exerciseId == id } } ?: exerciseCache.firstOrNull { normalize(it.name) == normalize(source.name) }
                val exerciseId = existing?.exerciseId ?: UUID.randomUUID().toString().also { id ->
                    val entity = ExerciseEntity(id, source.name, source.muscle, source.equipment, source.mode, source.increment, source.rest, source.weightMeaning, source.unilateralMode)
                    exerciseDao.insert(entity); exerciseCache += entity; createdExercises++
                }
                if (existing != null) reusedExercises++
                programDao.insertTemplateExercise(TemplateExerciseEntity(templateId = targetTemplateId, exerciseId = exerciseId, orderIndex = index, targetWorkSets = planned.targetWorkSets, targetRepsMin = planned.targetRepsMin, targetRepsMax = planned.targetRepsMax, defaultWeightGrams = planned.defaultWeightGrams, restSec = planned.restSec, perExerciseIncrementGrams = planned.incrementGrams))
            }
        }
        TemplateImportResult(createdTemplates, updatedTemplates, createdExercises, reusedExercises)
    }

    private fun normalize(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace('ё', 'е').trim().replace(Regex("[\\s\\u00a0]+"), " ")
}
