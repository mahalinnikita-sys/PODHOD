package ru.podhod.app.core.data.local

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import ru.podhod.app.R

class ProgramFailure(val messageRes: Int) : IllegalStateException()

/** Local catalog and program operations. Room remains the source of truth. */
class ProgramRepository(private val db: PodhodDatabase) {
    private val programs = db.programDao()
    private val exercises = db.exerciseDao()

    fun templates(): Flow<List<WorkoutTemplateEntity>> = programs.observeTemplates()
    fun allTemplates(): Flow<List<WorkoutTemplateEntity>> = programs.observeAllTemplates()
    fun exercises(): Flow<List<ExerciseEntity>> = exercises.observeActiveExercises()
    fun activeSequence(): Flow<TemplateSequenceEntity?> = programs.observeActiveSequence()
    fun sequences(): Flow<List<TemplateSequenceEntity>> = programs.observeSequences()
    fun sequenceRows(): Flow<List<ProgramSequenceRow>> = programs.observeSequenceRows()
    fun templateExercises(templateId: String): Flow<List<TemplateExerciseWithDefinition>> =
        programs.observeTemplateExercises(templateId)

    /** Creates only empty editable A/B/C templates; no unapproved exercise list is invented. */
    suspend fun ensureStarterPrograms() = db.withTransaction {
        val defaults = listOf(
            STARTER_A to "A · Грудь · Бицепс · Пресс",
            STARTER_B to "B · Ноги · Плечи · Пресс",
            STARTER_C to "C · Спина · Трицепс · Пресс",
        )
        defaults.forEach { (id, name) ->
            if (programs.template(id) == null) {
                programs.insertTemplate(WorkoutTemplateEntity(templateId = id, name = name, description = null))
            }
        }
        if (programs.sequence(DEFAULT_SEQUENCE_ID) == null) {
            programs.insertSequence(
                TemplateSequenceEntity(
                    sequenceId = DEFAULT_SEQUENCE_ID,
                    title = "A → B → C",
                    isActive = true,
                    nextIndex = 0,
                ),
            )
            defaults.forEachIndexed { index, (templateId, _) ->
                programs.insertSequenceEntry(
                    SequenceEntryEntity(
                        sequenceEntryId = starterEntryId(index),
                        sequenceId = DEFAULT_SEQUENCE_ID,
                        templateId = templateId,
                        orderIndex = index,
                    ),
                )
            }
        } else {
            val sequence = programs.sequence(DEFAULT_SEQUENCE_ID) ?: return@withTransaction
            val entries = programs.sequenceEntries(DEFAULT_SEQUENCE_ID)
            if (programs.template(STARTER_A)?.isArchived == false && entries.none { it.templateId == STARTER_A }) {
                val nextEntryId = entries.getOrNull(sequence.nextIndex)?.sequenceEntryId
                entries.forEach { entry -> programs.setSequenceEntryOrder(entry.sequenceEntryId, -entry.orderIndex - 1) }
                programs.insertSequenceEntry(
                    SequenceEntryEntity(
                        sequenceEntryId = starterEntryId(0),
                        sequenceId = DEFAULT_SEQUENCE_ID,
                        templateId = STARTER_A,
                        orderIndex = 0,
                    ),
                )
                entries.forEachIndexed { index, entry ->
                    programs.setSequenceEntryOrder(entry.sequenceEntryId, index + 1)
                }
                val restoredNextIndex = entries.indexOfFirst { it.sequenceEntryId == nextEntryId }
                    .takeIf { it >= 0 }
                    ?.plus(1)
                    ?: 0
                programs.setSequenceNextIndex(DEFAULT_SEQUENCE_ID, restoredNextIndex)
            }
        }
    }

    suspend fun createTemplate(name: String, description: String? = null): String {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Название программы не может быть пустым" }
        val template = WorkoutTemplateEntity(name = cleanName, description = description?.trim()?.takeIf(String::isNotEmpty))
        programs.insertTemplate(template)
        return template.templateId
    }

    suspend fun duplicateTemplate(templateId: String): String = db.withTransaction {
        val source = programs.template(templateId) ?: error("Программа не найдена")
        val copy = WorkoutTemplateEntity(name = "${source.name} · копия", description = source.description)
        programs.insertTemplate(copy)
        programs.templateExercises(templateId).forEachIndexed { index, row ->
            programs.insertTemplateExercise(row.templateExercise.copy(templateExerciseId = UUID.randomUUID().toString(), templateId = copy.templateId, orderIndex = index))
        }
        copy.templateId
    }

    suspend fun renameTemplate(templateId: String, name: String, description: String?) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Название программы не может быть пустым" }
        check(programs.updateTemplate(templateId, cleanName, description?.trim()?.takeIf(String::isNotEmpty) ) == 1)
    }

    suspend fun deleteTemplate(templateId: String) = db.withTransaction {
        check(programs.template(templateId)?.isArchived == false)
        check(programs.setTemplateArchived(templateId, true) == 1)
        pruneDeletedCatalogLinks()
    }

    suspend fun deleteExercise(exerciseId: String) = db.withTransaction {
        check(exercises.findById(exerciseId)?.isArchived == false)
        check(exercises.setArchived(exerciseId, true) == 1)
        pruneDeletedCatalogLinks()
    }

    /** Keeps historical IDs and snapshots, while normalizing old archives and backup data. */
    internal suspend fun pruneDeletedCatalogLinks() = db.withTransaction {
        programs.templatesWithDeletedLinks().forEach { templateId ->
            programs.removeDeletedExerciseLinks(templateId)
            programs.templateExercises(templateId).forEachIndexed { index, row ->
                val item = row.templateExercise
                if (item.orderIndex != index) programs.setTemplateExerciseOrder(item.templateExerciseId, index)
            }
        }
        programs.sequencesWithDeletedTemplates().forEach { id ->
            val sequence = checkNotNull(programs.sequence(id))
            val before = programs.sequenceEntries(id)
            programs.removeDeletedTemplateLinks(id)
            val remaining = programs.sequenceEntries(id)
            val remainingIds = remaining.mapTo(HashSet()) { it.sequenceEntryId }
            val start = sequence.nextIndex.mod(before.size)
            val nextId = (before.drop(start) + before.take(start))
                .firstOrNull { it.sequenceEntryId in remainingIds }?.sequenceEntryId
            remaining.forEachIndexed { index, entry ->
                if (index != entry.orderIndex) programs.setSequenceEntryOrder(entry.sequenceEntryId, index)
            }
            programs.setSequenceNextIndex(id, remaining.indexOfFirst { it.sequenceEntryId == nextId }.coerceAtLeast(0))
        }
    }

    suspend fun createExercise(
        name: String,
        measureMode: String = MEASURE_WEIGHT_REPS,
        primaryMuscle: String? = null,
        equipment: String? = null,
        incrementGrams: Int = DEFAULT_INCREMENT_GRAMS,
        restSec: Int = 0,
        weightMeaning: String = "TOTAL_LOAD",
        unilateralMode: String = "SINGLE",
    ): String {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Название упражнения не может быть пустым" }
        require(measureMode in MEASURE_MODES)
        require(weightMeaning in WEIGHT_MEANINGS && unilateralMode in UNILATERAL_MODES)
        require(incrementGrams > 0 && restSec >= 0)
        val exercise = ExerciseEntity(
            name = cleanName,
            primaryMuscle = primaryMuscle?.trim()?.takeIf(String::isNotEmpty),
            equipment = equipment?.trim()?.takeIf(String::isNotEmpty),
            measureMode = measureMode,
            defaultIncrementGrams = incrementGrams,
            defaultRestSec = restSec,
            weightMeaning = weightMeaning,
            unilateralMode = unilateralMode,
        )
        exercises.insert(exercise)
        return exercise.exerciseId
    }

    suspend fun updateExercise(
        exerciseId: String,
        name: String,
        measureMode: String,
        primaryMuscle: String?,
        equipment: String?,
        incrementGrams: Int,
        restSec: Int,
        weightMeaning: String = "TOTAL_LOAD",
        unilateralMode: String = "SINGLE",
    ) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Название упражнения не может быть пустым" }
        require(measureMode in MEASURE_MODES && incrementGrams > 0 && restSec >= 0)
        require(weightMeaning in WEIGHT_MEANINGS && unilateralMode in UNILATERAL_MODES)
        check(
            exercises.updateDefinition(
                exerciseId,
                cleanName,
                primaryMuscle?.trim()?.takeIf(String::isNotEmpty),
                equipment?.trim()?.takeIf(String::isNotEmpty),
                measureMode,
                incrementGrams,
                restSec,
                weightMeaning,
                unilateralMode,
            ) == 1,
        )
    }

    suspend fun addExerciseToTemplate(
        templateId: String,
        exerciseId: String,
        targetWorkSets: Int = 3,
        targetRepsMin: Int? = null,
        targetRepsMax: Int? = null,
        defaultWeightGrams: Int? = null,
        restSec: Int? = null,
        incrementGrams: Int? = null,
    ): String = db.withTransaction {
        require(programs.template(templateId)?.isArchived == false)
        require(exercises.findById(exerciseId)?.isArchived == false)
        require(targetWorkSets in 1..100)
        require(targetRepsMin == null || targetRepsMin > 0)
        require(targetRepsMax == null || targetRepsMax > 0)
        require(targetRepsMin == null || targetRepsMax == null || targetRepsMin <= targetRepsMax)
        require(defaultWeightGrams == null || defaultWeightGrams >= 0)
        require(restSec == null || restSec >= 0)
        require(incrementGrams == null || incrementGrams > 0)
        val existing = programs.templateExercises(templateId)
        val item = TemplateExerciseEntity(
            templateId = templateId,
            exerciseId = exerciseId,
            orderIndex = existing.size,
            targetWorkSets = targetWorkSets,
            targetRepsMin = targetRepsMin,
            targetRepsMax = targetRepsMax,
            defaultWeightGrams = defaultWeightGrams,
            restSec = restSec,
            perExerciseIncrementGrams = incrementGrams,
        )
        programs.insertTemplateExercise(item)
        item.templateExerciseId
    }

    suspend fun updateTemplateExercise(
        templateExerciseId: String,
        targetWorkSets: Int,
        targetRepsMin: Int?,
        targetRepsMax: Int?,
        defaultWeightGrams: Int?,
        restSec: Int?,
        incrementGrams: Int?,
    ) {
        require(targetWorkSets in 1..100)
        require(targetRepsMin == null || targetRepsMin > 0)
        require(targetRepsMax == null || targetRepsMax > 0)
        require(targetRepsMin == null || targetRepsMax == null || targetRepsMin <= targetRepsMax)
        require(defaultWeightGrams == null || defaultWeightGrams >= 0)
        require(restSec == null || restSec >= 0)
        require(incrementGrams == null || incrementGrams > 0)
        check(
            programs.updateTemplateExercise(
                templateExerciseId,
                targetWorkSets,
                targetRepsMin,
                targetRepsMax,
                defaultWeightGrams,
                restSec,
                incrementGrams,
            ) == 1,
        )
    }

    suspend fun removeExerciseFromTemplate(templateExerciseId: String) = db.withTransaction {
        check(programs.removeTemplateExercise(templateExerciseId) == 1)
    }

    suspend fun reorderTemplateExercise(templateId: String, templateExerciseId: String, direction: Int) = db.withTransaction {
        require(direction == -1 || direction == 1)
        val items = programs.templateExercises(templateId)
        val index = items.indexOfFirst { it.templateExercise.templateExerciseId == templateExerciseId }
        require(index >= 0)
        val target = index + direction
        if (target in items.indices) {
            programs.setTemplateExerciseOrder(items[index].templateExercise.templateExerciseId, -1)
            programs.setTemplateExerciseOrder(items[target].templateExercise.templateExerciseId, items[index].templateExercise.orderIndex)
            programs.setTemplateExerciseOrder(items[index].templateExercise.templateExerciseId, items[target].templateExercise.orderIndex)
        }
    }

    suspend fun activateSequence(sequenceId: String) = db.withTransaction {
        require(programs.sequence(sequenceId) != null)
        programs.deactivateSequences()
        check(programs.activateSequence(sequenceId) == 1)
    }

    suspend fun createSequence(title: String, templateIds: List<String>): String = db.withTransaction {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty())
        require(templateIds.isNotEmpty())
        templateIds.forEach { id -> require(programs.template(id)?.isArchived == false) }
        val sequence = TemplateSequenceEntity(title = cleanTitle)
        programs.insertSequence(sequence)
        templateIds.forEachIndexed { index, templateId ->
            programs.insertSequenceEntry(SequenceEntryEntity(sequenceId = sequence.sequenceId, templateId = templateId, orderIndex = index))
        }
        sequence.sequenceId
    }

    suspend fun startNextInSequence(now: Long = System.currentTimeMillis()): String = db.withTransaction {
        val tx = db.workoutTransactionDao()
        check(tx.openSession() == null) { "Сначала заверши или продолжи текущую тренировку" }
        val sequence = programs.activeSequence() ?: error("Нет активной очереди программ")
        val entries = programs.sequenceEntries(sequence.sequenceId)
        require(entries.isNotEmpty()) { "В очереди пока нет программ" }
        var candidate: Pair<Int, SequenceEntryEntity>? = null
        for (offset in entries.indices) {
            val index = (sequence.nextIndex + offset) % entries.size
            val entry = entries[index]
            if (programs.template(entry.templateId)?.isArchived == false) {
                candidate = index to entry
                break
            }
        }
        val (_, entry) = candidate ?: error("В очереди нет доступных программ")
        startTemplateInTransaction(entry.templateId, "SEQUENCE", sequence.sequenceId, entry.sequenceEntryId, now)
    }

    suspend fun skipNextInSequence() = db.withTransaction {
        val sequence = programs.activeSequence() ?: error("Нет активной очереди программ")
        val entries = programs.sequenceEntries(sequence.sequenceId)
        require(entries.isNotEmpty()) { "В очереди пока нет программ" }
        programs.setSequenceNextIndex(sequence.sequenceId, (sequence.nextIndex + 1) % entries.size)
    }

    suspend fun renameSequence(sequenceId: String, title: String) {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty())
        val current = programs.sequence(sequenceId) ?: error("Последовательность не найдена")
        check(programs.updateSequence(sequenceId, cleanTitle, current.nextIndex) == 1)
    }

    suspend fun addTemplateToSequence(sequenceId: String, templateId: String) = db.withTransaction {
        require(programs.sequence(sequenceId) != null)
        require(programs.template(templateId)?.isArchived == false)
        val entries = programs.sequenceEntries(sequenceId)
        programs.insertSequenceEntry(
            SequenceEntryEntity(sequenceId = sequenceId, templateId = templateId, orderIndex = entries.size),
        )
    }

    suspend fun removeTemplateFromSequence(sequenceId: String, sequenceEntryId: String) = db.withTransaction {
        val sequence = programs.sequence(sequenceId) ?: error("Последовательность не найдена")
        val entries = programs.sequenceEntries(sequenceId)
        val removedIndex = entries.indexOfFirst { it.sequenceEntryId == sequenceEntryId }
        require(removedIndex >= 0)
        val nextEntryId = entries.getOrNull(sequence.nextIndex)?.sequenceEntryId
        check(programs.removeSequenceEntry(sequenceEntryId) == 1)
        val remaining = programs.sequenceEntries(sequenceId)
        remaining.forEachIndexed { index, entry ->
            if (entry.orderIndex != index) programs.setSequenceEntryOrder(entry.sequenceEntryId, index)
        }
        val nextIndex = when {
            remaining.isEmpty() -> 0
            nextEntryId == sequenceEntryId -> removedIndex.coerceAtMost(remaining.lastIndex)
            else -> remaining.indexOfFirst { it.sequenceEntryId == nextEntryId }.takeIf { it >= 0 }
                ?: sequence.nextIndex.coerceAtMost(remaining.lastIndex)
        }
        programs.setSequenceNextIndex(sequenceId, nextIndex)
    }

    suspend fun reorderSequenceEntry(sequenceId: String, sequenceEntryId: String, direction: Int) = db.withTransaction {
        require(direction == -1 || direction == 1)
        val sequence = programs.sequence(sequenceId) ?: error("Последовательность не найдена")
        val entries = programs.sequenceEntries(sequenceId)
        val index = entries.indexOfFirst { it.sequenceEntryId == sequenceEntryId }
        require(index >= 0)
        val target = index + direction
        if (target !in entries.indices) return@withTransaction
        val nextEntryId = entries.getOrNull(sequence.nextIndex)?.sequenceEntryId
        val current = entries[index]
        val other = entries[target]
        programs.setSequenceEntryOrder(current.sequenceEntryId, -1)
        programs.setSequenceEntryOrder(other.sequenceEntryId, current.orderIndex)
        programs.setSequenceEntryOrder(current.sequenceEntryId, other.orderIndex)
        val reordered = programs.sequenceEntries(sequenceId)
        val nextIndex = reordered.indexOfFirst { it.sequenceEntryId == nextEntryId }.coerceAtLeast(0)
        programs.setSequenceNextIndex(sequenceId, nextIndex)
    }

    suspend fun startTemplate(templateId: String, now: Long = System.currentTimeMillis()): String =
        db.withTransaction { startTemplateInTransaction(templateId, "MANUAL", null, null, now) }

    private suspend fun startTemplateInTransaction(
        templateId: String,
        launchKind: String,
        sequenceId: String?,
        sequenceEntryId: String?,
        now: Long,
    ): String {
        val tx = db.workoutTransactionDao()
        check(tx.openSession() == null) { "Сначала заверши или продолжи текущую тренировку" }
        val template = programs.template(templateId) ?: error("Программа не найдена")
        require(!template.isArchived)
        if (programs.templateExercises(templateId).isEmpty()) {
            throw ProgramFailure(R.string.program_empty_template_start_error)
        }
        val session = WorkoutSessionEntity(
            sourceTemplateId = templateId,
            sourceSequenceId = sequenceId,
            sourceSequenceEntryId = sequenceEntryId,
            launchKind = launchKind,
            state = "ACTIVE",
            startWallTimeEpochMs = now,
            startElapsedRealtimeMs = null,
            bootMarker = null,
            finishTimeEpochMs = null,
            pausedAtWallTimeEpochMs = null,
            note = null,
            openSlot = 1,
        )
        tx.insertSession(session)
        tx.templateExercises(templateId).forEachIndexed { index, plan ->
            val definition = tx.exerciseDefinition(plan.exerciseId) ?: error("Упражнение программы не найдено")
            tx.insertSessionExercise(
                SessionExerciseEntity(
                    sessionId = session.sessionId,
                    sourceExerciseId = definition.exerciseId,
                    sourceTemplateExerciseId = plan.templateExerciseId,
                    snapshotName = definition.name,
                    snapshotMeasurement = definition.measureMode,
                    snapshotWeightMeaning = definition.weightMeaning,
                    orderIndex = index,
                    status = "PLANNED",
                    targetWorkSets = plan.targetWorkSets,
                    targetRepsMin = plan.targetRepsMin,
                    targetRepsMax = plan.targetRepsMax,
                    restSec = plan.restSec ?: definition.defaultRestSec,
                    weightIncrementGrams = plan.perExerciseIncrementGrams ?: definition.defaultIncrementGrams,
                    targetWeightGrams = plan.defaultWeightGrams,
                ),
            )
        }
        return session.sessionId
    }

    companion object {
        const val DEFAULT_INCREMENT_GRAMS = 2_500
        const val MEASURE_WEIGHT_REPS = "WEIGHT_REPS"
        val MEASURE_MODES = setOf(MEASURE_WEIGHT_REPS, "REPS", "DURATION")
        private val WEIGHT_MEANINGS = setOf("TOTAL_LOAD", "SINGLE", "PER_SIDE", "BILATERAL_PAIR")
        private val UNILATERAL_MODES = setOf("SINGLE", "PER_SIDE", "BILATERAL_PAIR")
        private const val DEFAULT_SEQUENCE_ID = "48b83f25-9fc4-4c6b-b089-94a82c33e9cc"
        private const val STARTER_A = "a0e6f5e0-e13a-46f1-8c31-2ec9cb6d15aa"
        private const val STARTER_B = "d222699a-5155-4d8e-b20b-3c88ceaf2348"
        private const val STARTER_C = "76b9f287-b364-4763-8dcf-7d62b20f70fb"
        private fun starterEntryId(index: Int) = "7a1ceaf1-1141-4af3-9dd1-${index.toString().padStart(12, '0')}"
    }
}
