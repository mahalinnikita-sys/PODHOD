package ru.podhod.app.core.importing

import androidx.room.withTransaction
import java.text.Normalizer
import java.util.Locale
import java.util.UUID
import org.json.JSONException
import org.json.JSONObject
import ru.podhod.app.core.data.local.ExerciseEntity
import ru.podhod.app.core.data.local.PodhodDatabase

enum class ImportConflictPolicy { SKIP, UPDATE, CREATE_NEW }
data class CatalogExerciseInput(val id: String?, val name: String, val muscle: String?, val equipment: String?, val mode: String, val increment: Int, val rest: Int, val weightMeaning: String, val unilateralMode: String)
data class CatalogImportItem(val input: CatalogExerciseInput, val existingId: String?)
data class CatalogImportPlan(val items: List<CatalogImportItem>) {
    val newCount get() = items.count { it.existingId == null }
    val conflictCount get() = items.size - newCount
}
data class CatalogImportResult(val added: Int, val updated: Int, val skipped: Int)
class CatalogImportException(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause)

/** A dedicated catalog format. It is never routed through full-backup restore. */
object CatalogImportCodec {
    const val FORMAT = "PODHOD_EXERCISE_CATALOG"
    const val VERSION = 1
    fun decode(json: String): List<CatalogExerciseInput> = try {
        if (json.length > 4 * 1024 * 1024) fail("Файл каталога слишком большой.")
        val root = JSONObject(json)
        if (root.optString("format") != FORMAT) fail("Это не файл каталога упражнений ПОДХОД.")
        if (root.optInt("schemaVersion", -1) != VERSION) fail("Версия формата каталога не поддерживается.")
        val rows = root.optJSONArray("exercises") ?: fail("В файле отсутствует массив exercises.")
        if (rows.length() !in 1..5_000) fail("Каталог должен содержать от 1 до 5000 упражнений.")
        List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            val name = row.optString("name").trim()
            if (name.isEmpty() || name.length > 240) fail("Некорректное название в exercises[$index].")
            val id = row.optString("id").trim().takeIf(String::isNotEmpty)?.also { try { UUID.fromString(it) } catch (_: Exception) { fail("Некорректный id в exercises[$index].") } }
            val mode = row.optString("measureMode", "WEIGHT_REPS")
            val increment = row.optInt("defaultIncrementGrams", 2_500)
            val rest = if (!row.has("defaultRestSec") || row.isNull("defaultRestSec")) 0 else row.optInt("defaultRestSec", -1)
            if (mode !in setOf("WEIGHT_REPS", "REPS", "DURATION") || increment !in 1..2_000_000 || rest !in 0..86_400) fail("Некорректные параметры в exercises[$index].")
            val weight = row.optString("weightMeaning", "TOTAL_LOAD")
            val unilateral = row.optString("unilateralMode", "SINGLE")
            if (weight !in WEIGHTS || unilateral !in SIDES) fail("Некорректная схема веса в exercises[$index].")
            fun optional(key: String) = row.optString(key).trim().takeIf(String::isNotEmpty)
            CatalogExerciseInput(id, name, optional("primaryMuscle"), optional("equipment"), mode, increment, rest, weight, unilateral)
        }.also { parsed -> val ids = parsed.mapNotNull { it.id }; if (ids.size != ids.toSet().size) fail("В файле повторяется id упражнения.") }
    } catch (e: CatalogImportException) { throw e } catch (e: JSONException) { throw CatalogImportException("Некорректный JSON каталога упражнений.", e) }

    private fun fail(message: String): Nothing = throw CatalogImportException(message)
    private val WEIGHTS = setOf("TOTAL_LOAD", "SINGLE", "PER_SIDE", "BILATERAL_PAIR")
    private val SIDES = setOf("SINGLE", "PER_SIDE", "BILATERAL_PAIR")
}

class CatalogImportRepository(private val db: PodhodDatabase) {
    suspend fun preview(json: String): CatalogImportPlan {
        val existing = db.exerciseDao().allNow().filterNot { it.isArchived }
        val byId = existing.associateBy { it.exerciseId }
        val byName = existing.groupBy { normalize(it.name) }
        return CatalogImportPlan(CatalogImportCodec.decode(json).map { input -> CatalogImportItem(input, input.id?.let(byId::get)?.exerciseId ?: byName[normalize(input.name)]?.firstOrNull()?.exerciseId) })
    }

    suspend fun apply(plan: CatalogImportPlan, policy: ImportConflictPolicy): CatalogImportResult = db.withTransaction {
        val dao = db.exerciseDao(); var added = 0; var updated = 0; var skipped = 0
        plan.items.forEach { item ->
            val x = item.input
            when {
                item.existingId != null && policy == ImportConflictPolicy.SKIP -> skipped++
                item.existingId != null && policy == ImportConflictPolicy.UPDATE -> { check(dao.updateDefinition(item.existingId, x.name, x.muscle, x.equipment, x.mode, x.increment, x.rest, x.weightMeaning, x.unilateralMode) == 1); updated++ }
                else -> { val id = x.id?.takeIf { item.existingId == null && dao.findById(it) == null } ?: UUID.randomUUID().toString(); dao.insert(ExerciseEntity(id, x.name, x.muscle, x.equipment, x.mode, x.increment, x.rest, x.weightMeaning, x.unilateralMode)); added++ }
            }
        }
        CatalogImportResult(added, updated, skipped)
    }

    private fun normalize(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace('ё', 'е').trim().replace(Regex("[\\s\\u00a0]+"), " ")
}
