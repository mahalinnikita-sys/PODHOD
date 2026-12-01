package ru.podhod.app.core.backup

import java.time.Instant
import java.util.UUID
import ru.podhod.app.core.data.local.ExerciseEntity
import ru.podhod.app.core.data.local.PerformedSetEntity
import ru.podhod.app.core.data.local.RestTimerEntity
import ru.podhod.app.core.data.local.SequenceEntryEntity
import ru.podhod.app.core.data.local.SessionExerciseEntity
import ru.podhod.app.core.data.local.TemplateExerciseEntity
import ru.podhod.app.core.data.local.TemplateSequenceEntity
import ru.podhod.app.core.data.local.WorkoutSessionEntity
import ru.podhod.app.core.data.local.WorkoutTemplateEntity

data class BackupSourceDeviceInfo(val appVersion: String, val androidSdk: Int)

/** Portable format v1. Android permission grants and hardware identifiers are deliberately absent. */
data class BackupDocument(
    val app: String,
    val backupFormatVersion: Int,
    val schemaVersion: Int,
    val exportedAt: String,
    val sourceDeviceInfo: BackupSourceDeviceInfo,
    val workoutSessions: List<WorkoutSessionEntity>,
    val sessionExercises: List<SessionExerciseEntity>,
    val performedSets: List<PerformedSetEntity>,
    val exercises: List<ExerciseEntity>,
    val templates: List<WorkoutTemplateEntity>,
    val templateExercises: List<TemplateExerciseEntity>,
    val sequences: List<TemplateSequenceEntity>,
    val sequenceEntries: List<SequenceEntryEntity>,
    val restTimers: List<RestTimerEntity>,
    /** Schema v1 reserves this array as empty until body-weight storage is implemented. */
    val bodyWeightEntries: List<Nothing> = emptyList(),
    val settings: Map<String, String> = emptyMap(),
)

data class BackupPreview(
    val workoutCount: Int,
    val exerciseCount: Int,
    val templateCount: Int,
    val performedSetCount: Int,
    val latestWorkoutAtEpochMs: Long?,
)

class BackupImportPlan internal constructor(
    val document: BackupDocument,
    val preview: BackupPreview,
)

class BackupFormatException(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause)

/** Versioned JSON codec with strict parsing and full referential validation before import. */
object BackupCodec {
    const val APP_MARKER = "PODHOD"
    const val FORMAT_VERSION = 1
    const val ROOM_SCHEMA_VERSION = 3
    const val MAX_BACKUP_CHARS = 32 * 1024 * 1024
    private const val MAX_ROWS_PER_TABLE = 200_000
    private const val MAX_STRING_LENGTH = 1_000_000

    fun encode(document: BackupDocument): String {
        validate(document)
        return Json.stringify(document.toJson())
    }

    fun decode(json: String): BackupImportPlan {
        if (json.length > MAX_BACKUP_CHARS) fail("Файл резервной копии слишком большой.")
        val root = Json.parse(json).asObject("Корень JSON должен быть объектом.")
        root.onlyKeys(
            "app", "backupFormatVersion", "schemaVersion", "exportedAt", "sourceDeviceInfo",
            "workoutSessions", "sessionExercises", "performedSets", "exercises", "templates",
            "templateExercises", "sequences", "sequenceEntries", "restTimers", "bodyWeightEntries", "settings",
        )
        val bodyWeight = root.array("bodyWeightEntries")
        if (bodyWeight.isNotEmpty()) fail("В этой версии приложения восстановление записей массы тела не поддерживается; данные не импортированы.")

        val source = root.obj("sourceDeviceInfo")
        source.onlyKeys("appVersion", "androidSdk")
        val deviceInfo = BackupSourceDeviceInfo(
            appVersion = source.string("appVersion"),
            androidSdk = source.int("androidSdk"),
        )
        val settingsObject = root.obj("settings")
        val settings = settingsObject.mapValues { (key, value) ->
            if (key.isBlank() || key.length > 80) fail("Некорректный ключ настройки.")
            value.asString("Значение настройки '$key' должно быть строкой.")
        }
        if (settings.size > 100) fail("Слишком много настроек в резервной копии.")

        val document = BackupDocument(
            app = root.string("app"),
            backupFormatVersion = root.int("backupFormatVersion"),
            schemaVersion = root.int("schemaVersion"),
            exportedAt = root.string("exportedAt"),
            sourceDeviceInfo = deviceInfo,
            workoutSessions = root.array("workoutSessions").mapIndexed { index, value -> value.decodeSession("workoutSessions[$index]") },
            sessionExercises = root.array("sessionExercises").mapIndexed { index, value -> value.decodeSessionExercise("sessionExercises[$index]") },
            performedSets = root.array("performedSets").mapIndexed { index, value -> value.decodeSet("performedSets[$index]") },
            exercises = root.array("exercises").mapIndexed { index, value -> value.decodeExercise("exercises[$index]") },
            templates = root.array("templates").mapIndexed { index, value -> value.decodeTemplate("templates[$index]") },
            templateExercises = root.array("templateExercises").mapIndexed { index, value -> value.decodeTemplateExercise("templateExercises[$index]") },
            sequences = root.array("sequences").mapIndexed { index, value -> value.decodeSequence("sequences[$index]") },
            sequenceEntries = root.array("sequenceEntries").mapIndexed { index, value -> value.decodeSequenceEntry("sequenceEntries[$index]") },
            restTimers = root.array("restTimers").mapIndexed { index, value -> value.decodeTimer("restTimers[$index]") },
            bodyWeightEntries = emptyList(),
            settings = settings,
        )
        validate(document)
        return BackupImportPlan(document, document.preview())
    }

    internal fun validate(document: BackupDocument) {
        if (document.app != APP_MARKER) fail("Это не резервная копия ПОДХОД.")
        if (document.backupFormatVersion != FORMAT_VERSION) fail("Версия формата резервной копии не поддерживается.")
        if (document.schemaVersion != ROOM_SCHEMA_VERSION) fail("Версия схемы данных не поддерживается.")
        try { Instant.parse(document.exportedAt) } catch (e: Exception) { throw BackupFormatException("Некорректная дата экспорта.", e) }
        if (document.sourceDeviceInfo.appVersion.isBlank() || document.sourceDeviceInfo.appVersion.length > 64) fail("Некорректная версия приложения в резервной копии.")
        if (document.sourceDeviceInfo.androidSdk !in 1..100) fail("Некорректная версия Android в резервной копии.")
        if (document.bodyWeightEntries.isNotEmpty()) fail("Восстановление записей массы тела в этой версии не поддерживается.")
        if (document.settings.size > 100 || document.settings.any { it.key.isBlank() || it.key.length > 80 || it.value.length > 4_000 }) {
            fail("Некорректный раздел настроек.")
        }
        listOf(
            document.workoutSessions.size, document.sessionExercises.size, document.performedSets.size,
            document.exercises.size, document.templates.size, document.templateExercises.size,
            document.sequences.size, document.sequenceEntries.size, document.restTimers.size,
        ).forEach { if (it > MAX_ROWS_PER_TABLE) fail("В резервной копии слишком много записей.") }

        val exerciseIds = uniqueIds(document.exercises.map { it.exerciseId }, "упражнений")
        val templateIds = uniqueIds(document.templates.map { it.templateId }, "программ")
        val sequenceIds = uniqueIds(document.sequences.map { it.sequenceId }, "очередей")
        val sessionIds = uniqueIds(document.workoutSessions.map { it.sessionId }, "тренировок")
        val templateExerciseIds = uniqueIds(document.templateExercises.map { it.templateExerciseId }, "упражнений программ")
        val sequenceEntryIds = uniqueIds(document.sequenceEntries.map { it.sequenceEntryId }, "элементов очереди")
        val sessionExerciseIds = uniqueIds(document.sessionExercises.map { it.sessionExerciseId }, "упражнений тренировок")
        uniqueIds(document.performedSets.map { it.setId }, "подходов")
        uniqueIds(document.restTimers.map { it.timerId }, "таймеров")

        document.exercises.forEach { exercise ->
            text(exercise.name, "Название упражнения", 240)
            if (exercise.measureMode !in MEASURE_MODES) fail("Неизвестный тип измерения упражнения '${exercise.measureMode}'.")
            if (exercise.defaultIncrementGrams !in 1..MAX_WEIGHT_GRAMS) fail("Некорректный шаг веса упражнения.")
            if (exercise.defaultRestSec !in 0..MAX_DURATION_SEC) fail("Некорректная длительность отдыха упражнения.")
            if (exercise.weightMeaning !in WEIGHT_MEANINGS || exercise.unilateralMode !in UNILATERAL_MODES) fail("Некорректная схема учёта веса упражнения.")
        }
        document.templates.forEach { text(it.name, "Название программы", 240); if (it.description != null) text(it.description, "Описание программы", 4_000) }
        document.sequences.forEach { text(it.title, "Название очереди", 240); if (it.nextIndex < 0) fail("Некорректная позиция в очереди.") }
        if (document.sequences.count { it.isActive } > 1) fail("В резервной копии отмечено несколько активных очередей.")

        uniqueOrder(document.templateExercises.map { it.templateId to it.orderIndex }, "порядке упражнений программы")
        document.templateExercises.forEach {
            if (it.templateId !in templateIds || it.exerciseId !in exerciseIds) fail("Упражнение программы ссылается на отсутствующую запись.")
            if (it.orderIndex < 0 || it.targetWorkSets !in 1..100) fail("Некорректные параметры упражнения программы.")
            validateRepRange(it.targetRepsMin, it.targetRepsMax)
            if (it.defaultWeightGrams?.let { value -> value !in 0..MAX_WEIGHT_GRAMS } == true) fail("Некорректный целевой вес программы.")
            if (it.restSec?.let { value -> value !in 0..MAX_DURATION_SEC } == true) fail("Некорректное время отдыха программы.")
            if (it.perExerciseIncrementGrams?.let { value -> value !in 1..MAX_WEIGHT_GRAMS } == true) fail("Некорректный шаг веса программы.")
        }
        uniqueOrder(document.sequenceEntries.map { it.sequenceId to it.orderIndex }, "порядке очереди")
        document.sequenceEntries.forEach {
            if (it.sequenceId !in sequenceIds || it.templateId !in templateIds || it.orderIndex < 0) fail("Элемент очереди ссылается на отсутствующую запись или имеет неверный порядок.")
        }

        val sessions = document.workoutSessions.associateBy { it.sessionId }
        document.workoutSessions.forEach { session ->
            if (session.sourceTemplateId != null && session.sourceTemplateId !in templateIds) fail("Тренировка ссылается на отсутствующую программу.")
            if (session.state !in SESSION_STATES || session.launchKind !in LAUNCH_KINDS) fail("Неизвестное состояние или источник тренировки.")
            if (session.startWallTimeEpochMs <= 0 || session.accumulatedPauseMs < 0) fail("Некорректные временные данные тренировки.")
            if (session.startElapsedRealtimeMs?.let { it < 0 } == true || session.pausedAtWallTimeEpochMs?.let { it <= 0 } == true) fail("Некорректные метки времени тренировки.")
            if (session.finishTimeEpochMs?.let { it < session.startWallTimeEpochMs } == true) fail("Дата завершения раньше даты начала тренировки.")
            if (session.state in OPEN_STATES) {
                if (session.finishTimeEpochMs != null || session.openSlot != 1) fail("Активная тренировка должна иметь openSlot=1 и не иметь даты завершения.")
            } else if (session.openSlot != null || session.finishTimeEpochMs == null) {
                fail("Завершённая тренировка имеет некорректное состояние.")
            }
        }
        if (document.workoutSessions.count { it.state in OPEN_STATES } > 1) fail("В резервной копии больше одной открытой тренировки.")

        uniqueOrder(document.sessionExercises.map { it.sessionId to it.orderIndex }, "порядке упражнений тренировки")
        document.sessionExercises.forEach {
            if (it.sessionId !in sessionIds || it.sourceExerciseId?.let { id -> id !in exerciseIds } == true) fail("Упражнение тренировки ссылается на отсутствующую запись.")
            if (it.snapshotName.isBlank() || it.snapshotName.length > 240 || it.snapshotMeasurement !in MEASURE_MODES || it.snapshotWeightMeaning !in WEIGHT_MEANINGS) fail("Некорректный снимок упражнения тренировки.")
            if (it.orderIndex < 0 || it.status !in EXERCISE_STATES) fail("Некорректное состояние упражнения тренировки.")
            if (it.targetWorkSets?.let { value -> value !in 1..100 } == true) fail("Некорректное число целевых подходов.")
            validateRepRange(it.targetRepsMin, it.targetRepsMax)
            if (it.restSec?.let { value -> value !in 0..MAX_DURATION_SEC } == true) fail("Некорректное время отдыха.")
            if (it.weightIncrementGrams?.let { value -> value !in 1..MAX_WEIGHT_GRAMS } == true || it.targetWeightGrams?.let { value -> value !in 0..MAX_WEIGHT_GRAMS } == true) fail("Некорректные целевые параметры веса.")
        }
        val setOrderKeys = document.performedSets.map { Triple(it.sessionExerciseId, it.kind, it.orderIndex) }
        if (setOrderKeys.toSet().size != setOrderKeys.size) fail("В резервной копии повторяется номер подхода одного типа.")
        val exerciseById = document.sessionExercises.associateBy { it.sessionExerciseId }
        document.performedSets.forEach { set ->
            val exercise = exerciseById[set.sessionExerciseId] ?: fail("Подход ссылается на отсутствующее упражнение тренировки.")
            if (set.orderIndex < 0 || set.kind !in SET_KINDS || set.sideMode !in UNILATERAL_MODES) fail("Некорректный тип или порядок подхода.")
            if (set.createdAtEpochMs <= 0 || set.revision < 0) fail("Некорректные временные данные подхода.")
            if (set.weightGrams?.let { it !in 0..MAX_WEIGHT_GRAMS } == true || set.reps?.let { it !in 1..MAX_REPS } == true || set.durationSec?.let { it !in 1..MAX_DURATION_SEC } == true) fail("Некорректные значения подхода.")
            when (exercise.snapshotMeasurement) {
                "WEIGHT_REPS" -> if (set.weightGrams == null || set.reps == null || set.durationSec != null) fail("Весовой подход должен содержать вес и повторы.")
                "REPS" -> if (set.weightGrams != null || set.reps == null || set.durationSec != null) fail("Подход с повторами имеет неверный набор значений.")
                "DURATION" -> if (set.weightGrams != null || set.reps != null || set.durationSec == null) fail("Подход на время имеет неверный набор значений.")
            }
        }
        document.restTimers.forEach { timer ->
            val session = sessions[timer.sessionId] ?: fail("Таймер ссылается на отсутствующую тренировку.")
            if (session.state !in OPEN_STATES || timer.status !in TIMER_STATES) fail("Таймер может принадлежать только открытой тренировке.")
            if (timer.durationSec !in 1..MAX_DURATION_SEC || timer.remainingSec !in 0..timer.durationSec || timer.startElapsedRealtimeMs < 0 || timer.deadlineElapsedRealtimeMs < 0 || timer.deadlineWallTimeEpochMs <= 0 || timer.revision < 0) fail("Некорректные данные таймера.")
        }
        uniqueOrder(document.restTimers.map { it.sessionId to 0 }, "таймерах тренировки")
    }

    private fun uniqueIds(values: List<String>, label: String): Set<String> {
        values.forEach { value ->
            try {
                if (UUID.fromString(value).toString() != value.lowercase()) fail("Некорректный UUID в разделе $label.")
            } catch (e: IllegalArgumentException) {
                if (e is BackupFormatException) throw e
                throw BackupFormatException("Некорректный UUID в разделе $label.", e)
            }
        }
        if (values.toSet().size != values.size) fail("В резервной копии повторяется идентификатор: $label.")
        return values.toSet()
    }

    private fun uniqueOrder(values: List<Pair<String, Int>>, label: String) {
        if (values.any { it.second < 0 } || values.toSet().size != values.size) fail("Некорректный или повторяющийся $label.")
    }

    private fun validateRepRange(min: Int?, max: Int?) {
        if (min?.let { it !in 1..MAX_REPS } == true || max?.let { it !in 1..MAX_REPS } == true || (min != null && max != null && min > max)) {
            fail("Некорректный диапазон повторений.")
        }
    }

    private fun text(value: String, label: String, max: Int) {
        if (value.isBlank() || value.length > max) fail("Некорректное поле: $label.")
    }

    private fun BackupDocument.preview() = BackupPreview(
        workoutCount = workoutSessions.size,
        exerciseCount = exercises.size,
        templateCount = templates.size,
        performedSetCount = performedSets.size,
        latestWorkoutAtEpochMs = workoutSessions.maxOfOrNull { it.startWallTimeEpochMs },
    )

    private fun BackupDocument.toJson(): JValue.Obj = obj(
        "app" to str(app),
        "backupFormatVersion" to num(backupFormatVersion),
        "schemaVersion" to num(schemaVersion),
        "exportedAt" to str(exportedAt),
        "sourceDeviceInfo" to obj("appVersion" to str(sourceDeviceInfo.appVersion), "androidSdk" to num(sourceDeviceInfo.androidSdk)),
        "workoutSessions" to arr(workoutSessions.map { it.toJson() }),
        "sessionExercises" to arr(sessionExercises.map { it.toJson() }),
        "performedSets" to arr(performedSets.map { it.toJson() }),
        "exercises" to arr(exercises.map { it.toJson() }),
        "templates" to arr(templates.map { it.toJson() }),
        "templateExercises" to arr(templateExercises.map { it.toJson() }),
        "sequences" to arr(sequences.map { it.toJson() }),
        "sequenceEntries" to arr(sequenceEntries.map { it.toJson() }),
        "restTimers" to arr(restTimers.map { it.toJson() }),
        "bodyWeightEntries" to arr(emptyList()),
        "settings" to obj(*settings.toSortedMap().map { it.key to str(it.value) }.toTypedArray()),
    )

    private fun ExerciseEntity.toJson() = obj(
        "exerciseId" to str(exerciseId), "name" to str(name), "primaryMuscle" to nullable(primaryMuscle),
        "equipment" to nullable(equipment), "measureMode" to str(measureMode), "defaultIncrementGrams" to num(defaultIncrementGrams),
        "defaultRestSec" to num(defaultRestSec), "weightMeaning" to str(weightMeaning), "unilateralMode" to str(unilateralMode),
        "isArchived" to bool(isArchived),
    )

    private fun WorkoutTemplateEntity.toJson() = obj(
        "templateId" to str(templateId), "name" to str(name), "description" to nullable(description), "isArchived" to bool(isArchived),
    )

    private fun TemplateSequenceEntity.toJson() = obj(
        "sequenceId" to str(sequenceId), "title" to str(title), "isActive" to bool(isActive), "nextIndex" to num(nextIndex),
    )

    private fun SequenceEntryEntity.toJson() = obj(
        "sequenceEntryId" to str(sequenceEntryId), "sequenceId" to str(sequenceId), "templateId" to str(templateId), "orderIndex" to num(orderIndex),
    )

    private fun TemplateExerciseEntity.toJson() = obj(
        "templateExerciseId" to str(templateExerciseId), "templateId" to str(templateId), "exerciseId" to str(exerciseId),
        "orderIndex" to num(orderIndex), "targetWorkSets" to num(targetWorkSets), "targetRepsMin" to nullable(targetRepsMin),
        "targetRepsMax" to nullable(targetRepsMax), "defaultWeightGrams" to nullable(defaultWeightGrams),
        "restSec" to nullable(restSec), "perExerciseIncrementGrams" to nullable(perExerciseIncrementGrams),
    )

    private fun WorkoutSessionEntity.toJson() = obj(
        "sessionId" to str(sessionId), "sourceTemplateId" to nullable(sourceTemplateId), "sourceSequenceId" to nullable(sourceSequenceId),
        "sourceSequenceEntryId" to nullable(sourceSequenceEntryId), "launchKind" to str(launchKind), "state" to str(state),
        "startWallTimeEpochMs" to num(startWallTimeEpochMs), "startElapsedRealtimeMs" to nullable(startElapsedRealtimeMs),
        "bootMarker" to nullable(bootMarker), "finishTimeEpochMs" to nullable(finishTimeEpochMs), "accumulatedPauseMs" to num(accumulatedPauseMs),
        "pausedAtWallTimeEpochMs" to nullable(pausedAtWallTimeEpochMs), "note" to nullable(note), "openSlot" to nullable(openSlot),
    )

    private fun SessionExerciseEntity.toJson() = obj(
        "sessionExerciseId" to str(sessionExerciseId), "sessionId" to str(sessionId), "sourceExerciseId" to nullable(sourceExerciseId),
        "sourceTemplateExerciseId" to nullable(sourceTemplateExerciseId), "snapshotName" to str(snapshotName),
        "snapshotMeasurement" to str(snapshotMeasurement), "snapshotWeightMeaning" to str(snapshotWeightMeaning), "orderIndex" to num(orderIndex),
        "status" to str(status), "targetWorkSets" to nullable(targetWorkSets), "targetRepsMin" to nullable(targetRepsMin),
        "targetRepsMax" to nullable(targetRepsMax), "restSec" to nullable(restSec),
        "weightIncrementGrams" to nullable(weightIncrementGrams), "targetWeightGrams" to nullable(targetWeightGrams),
    )

    private fun PerformedSetEntity.toJson() = obj(
        "setId" to str(setId), "sessionExerciseId" to str(sessionExerciseId), "orderIndex" to num(orderIndex), "kind" to str(kind),
        "weightGrams" to nullable(weightGrams), "reps" to nullable(reps), "durationSec" to nullable(durationSec), "sideMode" to str(sideMode),
        "createdAtEpochMs" to num(createdAtEpochMs), "revision" to num(revision),
    )

    private fun RestTimerEntity.toJson() = obj(
        "timerId" to str(timerId), "sessionId" to str(sessionId), "status" to str(status), "durationSec" to num(durationSec),
        "remainingSec" to num(remainingSec), "startElapsedRealtimeMs" to num(startElapsedRealtimeMs),
        "deadlineElapsedRealtimeMs" to num(deadlineElapsedRealtimeMs), "deadlineWallTimeEpochMs" to num(deadlineWallTimeEpochMs),
        "revision" to num(revision),
    )

    private fun JValue.decodeExercise(path: String): ExerciseEntity {
        val o = asObject("$path должен быть объектом.")
        o.onlyKeys("exerciseId", "name", "primaryMuscle", "equipment", "measureMode", "defaultIncrementGrams", "defaultRestSec", "weightMeaning", "unilateralMode", "isArchived")
        return ExerciseEntity(o.string("exerciseId"), o.string("name"), o.nullableString("primaryMuscle"), o.nullableString("equipment"), o.string("measureMode"), o.int("defaultIncrementGrams"), o.int("defaultRestSec"), o.string("weightMeaning"), o.string("unilateralMode"), o.boolean("isArchived"))
    }

    private fun JValue.decodeTemplate(path: String): WorkoutTemplateEntity {
        val o = asObject("$path должен быть объектом.")
        o.onlyKeys("templateId", "name", "description", "isArchived")
        return WorkoutTemplateEntity(o.string("templateId"), o.string("name"), o.nullableString("description"), o.boolean("isArchived"))
    }

    private fun JValue.decodeSequence(path: String): TemplateSequenceEntity {
        val o = asObject("$path должен быть объектом.")
        o.onlyKeys("sequenceId", "title", "isActive", "nextIndex")
        return TemplateSequenceEntity(o.string("sequenceId"), o.string("title"), o.boolean("isActive"), o.int("nextIndex"))
    }

    private fun JValue.decodeSequenceEntry(path: String): SequenceEntryEntity {
        val o = asObject("$path должен быть объектом.")
        o.onlyKeys("sequenceEntryId", "sequenceId", "templateId", "orderIndex")
        return SequenceEntryEntity(o.string("sequenceEntryId"), o.string("sequenceId"), o.string("templateId"), o.int("orderIndex"))
    }

    private fun JValue.decodeTemplateExercise(path: String): TemplateExerciseEntity {
        val o = asObject("$path должен быть объектом.")
        o.onlyKeys("templateExerciseId", "templateId", "exerciseId", "orderIndex", "targetWorkSets", "targetRepsMin", "targetRepsMax", "defaultWeightGrams", "restSec", "perExerciseIncrementGrams")
        return TemplateExerciseEntity(o.string("templateExerciseId"), o.string("templateId"), o.string("exerciseId"), o.int("orderIndex"), o.int("targetWorkSets"), o.nullableInt("targetRepsMin"), o.nullableInt("targetRepsMax"), o.nullableInt("defaultWeightGrams"), o.nullableInt("restSec"), o.nullableInt("perExerciseIncrementGrams"))
    }

    private fun JValue.decodeSession(path: String): WorkoutSessionEntity {
        val o = asObject("$path должен быть объектом.")
        o.onlyKeys("sessionId", "sourceTemplateId", "sourceSequenceId", "sourceSequenceEntryId", "launchKind", "state", "startWallTimeEpochMs", "startElapsedRealtimeMs", "bootMarker", "finishTimeEpochMs", "accumulatedPauseMs", "pausedAtWallTimeEpochMs", "note", "openSlot")
        return WorkoutSessionEntity(o.string("sessionId"), o.nullableString("sourceTemplateId"), o.nullableString("sourceSequenceId"), o.nullableString("sourceSequenceEntryId"), o.string("launchKind"), o.string("state"), o.long("startWallTimeEpochMs"), o.nullableLong("startElapsedRealtimeMs"), o.nullableString("bootMarker"), o.nullableLong("finishTimeEpochMs"), o.long("accumulatedPauseMs"), o.nullableLong("pausedAtWallTimeEpochMs"), o.nullableString("note"), o.nullableInt("openSlot"))
    }

    private fun JValue.decodeSessionExercise(path: String): SessionExerciseEntity {
        val o = asObject("$path должен быть объектом.")
        o.onlyKeys("sessionExerciseId", "sessionId", "sourceExerciseId", "sourceTemplateExerciseId", "snapshotName", "snapshotMeasurement", "snapshotWeightMeaning", "orderIndex", "status", "targetWorkSets", "targetRepsMin", "targetRepsMax", "restSec", "weightIncrementGrams", "targetWeightGrams")
        return SessionExerciseEntity(o.string("sessionExerciseId"), o.string("sessionId"), o.nullableString("sourceExerciseId"), o.nullableString("sourceTemplateExerciseId"), o.string("snapshotName"), o.string("snapshotMeasurement"), o.string("snapshotWeightMeaning"), o.int("orderIndex"), o.string("status"), o.nullableInt("targetWorkSets"), o.nullableInt("targetRepsMin"), o.nullableInt("targetRepsMax"), o.nullableInt("restSec"), o.nullableInt("weightIncrementGrams"), o.nullableInt("targetWeightGrams"))
    }

    private fun JValue.decodeSet(path: String): PerformedSetEntity {
        val o = asObject("$path должен быть объектом.")
        o.onlyKeys("setId", "sessionExerciseId", "orderIndex", "kind", "weightGrams", "reps", "durationSec", "sideMode", "createdAtEpochMs", "revision")
        return PerformedSetEntity(o.string("setId"), o.string("sessionExerciseId"), o.int("orderIndex"), o.string("kind"), o.nullableInt("weightGrams"), o.nullableInt("reps"), o.nullableInt("durationSec"), o.string("sideMode"), o.long("createdAtEpochMs"), o.int("revision"))
    }

    private fun JValue.decodeTimer(path: String): RestTimerEntity {
        val o = asObject("$path должен быть объектом.")
        o.onlyKeys("timerId", "sessionId", "status", "durationSec", "remainingSec", "startElapsedRealtimeMs", "deadlineElapsedRealtimeMs", "deadlineWallTimeEpochMs", "revision")
        return RestTimerEntity(o.string("timerId"), o.string("sessionId"), o.string("status"), o.int("durationSec"), o.int("remainingSec"), o.long("startElapsedRealtimeMs"), o.long("deadlineElapsedRealtimeMs"), o.long("deadlineWallTimeEpochMs"), o.int("revision"))
    }

    private val MEASURE_MODES = setOf("WEIGHT_REPS", "REPS", "DURATION")
    private val WEIGHT_MEANINGS = setOf("TOTAL_LOAD", "SINGLE", "PER_SIDE", "BILATERAL_PAIR")
    private val UNILATERAL_MODES = setOf("SINGLE", "PER_SIDE", "BILATERAL_PAIR")
    private val SESSION_STATES = setOf("ACTIVE", "PAUSED", "COMPLETED", "ENDED_EARLY", "CANCELLED")
    private val OPEN_STATES = setOf("ACTIVE", "PAUSED")
    private val LAUNCH_KINDS = setOf("SEQUENCE", "MANUAL", "FREE", "REPEAT")
    private val EXERCISE_STATES = setOf("PLANNED", "COMPLETED", "SKIPPED")
    private val SET_KINDS = setOf("WORK", "WARMUP")
    private val TIMER_STATES = setOf("RUNNING", "PAUSED")
    private const val MAX_WEIGHT_GRAMS = 2_000_000
    private const val MAX_REPS = 10_000
    private const val MAX_DURATION_SEC = 86_400
}

/** Helper kept public so the DataStore coordinator can apply the same reset to its marker logic. */
fun importedSessionsPaused(sessions: List<WorkoutSessionEntity>, restoredAtEpochMs: Long): List<WorkoutSessionEntity> {
    if (restoredAtEpochMs <= 0) throw BackupFormatException("Некорректное время восстановления.")
    return sessions.map { session ->
        if (session.state == "ACTIVE" || session.state == "PAUSED") {
            session.copy(
                state = "PAUSED",
                startElapsedRealtimeMs = null,
                bootMarker = null,
                pausedAtWallTimeEpochMs = restoredAtEpochMs,
                openSlot = 1,
            )
        } else session.copy(openSlot = null)
    }
}

private sealed interface JValue {
    data class Obj(val fields: LinkedHashMap<String, JValue>) : JValue
    data class Array(val values: List<JValue>) : JValue
    data class StringValue(val value: String) : JValue
    data class NumberValue(val raw: String) : JValue
    data class BooleanValue(val value: Boolean) : JValue
    data object NullValue : JValue
}

private fun obj(vararg fields: Pair<String, JValue>) = JValue.Obj(linkedMapOf(*fields))
private fun arr(values: List<JValue>) = JValue.Array(values)
private fun str(value: String) = JValue.StringValue(value)
private fun bool(value: Boolean) = JValue.BooleanValue(value)
private fun num(value: Int) = JValue.NumberValue(value.toString())
private fun num(value: Long) = JValue.NumberValue(value.toString())
private fun nullable(value: String?) = value?.let(::str) ?: JValue.NullValue
private fun nullable(value: Int?) = value?.let(::num) ?: JValue.NullValue
private fun nullable(value: Long?) = value?.let(::num) ?: JValue.NullValue

private fun JValue.asObject(message: String): LinkedHashMap<String, JValue> = (this as? JValue.Obj)?.fields ?: fail(message)
private fun JValue.asArray(message: String): List<JValue> = (this as? JValue.Array)?.values ?: fail(message)
private fun JValue.asString(message: String): String = (this as? JValue.StringValue)?.value?.takeIf { it.length <= BackupCodec.MAX_BACKUP_CHARS } ?: fail(message)

private fun LinkedHashMap<String, JValue>.onlyKeys(vararg allowed: String) {
    val extra = keys - allowed.toSet()
    if (extra.isNotEmpty()) fail("Неизвестные поля резервной копии: ${extra.take(3).joinToString()}.")
}

private fun LinkedHashMap<String, JValue>.required(key: String): JValue = this[key] ?: fail("В резервной копии отсутствует поле '$key'.")
private fun LinkedHashMap<String, JValue>.string(key: String) = required(key).asString("Поле '$key' должно быть строкой.")
private fun LinkedHashMap<String, JValue>.array(key: String): List<JValue> = required(key).asArray("Поле '$key' должно быть массивом.").also { if (it.size > 200_000) fail("Слишком много записей в поле '$key'.") }
private fun LinkedHashMap<String, JValue>.obj(key: String) = required(key).asObject("Поле '$key' должно быть объектом.")
private fun LinkedHashMap<String, JValue>.boolean(key: String) = (required(key) as? JValue.BooleanValue)?.value ?: fail("Поле '$key' должно быть логическим.")
private fun LinkedHashMap<String, JValue>.int(key: String) = required(key).asLong(key).toIntExact(key)
private fun LinkedHashMap<String, JValue>.long(key: String) = required(key).asLong(key)
private fun LinkedHashMap<String, JValue>.nullableString(key: String) = required(key).let { if (it === JValue.NullValue) null else it.asString("Поле '$key' должно быть строкой или null.") }
private fun LinkedHashMap<String, JValue>.nullableInt(key: String) = required(key).let { if (it === JValue.NullValue) null else it.asLong(key).toIntExact(key) }
private fun LinkedHashMap<String, JValue>.nullableLong(key: String) = required(key).let { if (it === JValue.NullValue) null else it.asLong(key) }
private fun JValue.asLong(label: String): Long {
    val raw = (this as? JValue.NumberValue)?.raw ?: fail("Поле '$label' должно быть целым числом.")
    if (!raw.matches(Regex("-?(0|[1-9][0-9]*)"))) fail("Поле '$label' должно быть целым числом.")
    return raw.toLongOrNull() ?: fail("Число в поле '$label' выходит за допустимый диапазон.")
}
private fun Long.toIntExact(label: String): Int = if (this in Int.MIN_VALUE..Int.MAX_VALUE) toInt() else fail("Число в поле '$label' выходит за допустимый диапазон.")
private fun fail(message: String): Nothing = throw BackupFormatException(message)

private object Json {
    fun parse(input: String): JValue = Parser(input).parse()

    fun stringify(value: JValue): String = buildString { appendValue(value) }

    private fun StringBuilder.appendValue(value: JValue) {
        when (value) {
            is JValue.Obj -> {
                append('{')
                value.fields.entries.forEachIndexed { index, entry ->
                    if (index > 0) append(',')
                    appendString(entry.key); append(':'); appendValue(entry.value)
                }
                append('}')
            }
            is JValue.Array -> {
                append('[')
                value.values.forEachIndexed { index, item -> if (index > 0) append(','); appendValue(item) }
                append(']')
            }
            is JValue.StringValue -> appendString(value.value)
            is JValue.NumberValue -> append(value.raw)
            is JValue.BooleanValue -> append(if (value.value) "true" else "false")
            JValue.NullValue -> append("null")
        }
    }

    private fun StringBuilder.appendString(value: String) {
        append('"')
        value.forEach { char ->
            when (char) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (char.code < 0x20) append("\\u%04x".format(char.code)) else append(char)
            }
        }
        append('"')
    }

    private class Parser(private val input: String) {
        private var index = 0
        private var depth = 0

        fun parse(): JValue {
            skipWhitespace()
            val value = value()
            skipWhitespace()
            if (index != input.length) fail("После JSON найдены лишние данные.")
            return value
        }

        private fun value(): JValue {
            if (++depth > 64) fail("JSON слишком глубоко вложен.")
            val result = when (peek()) {
                '{' -> objectValue()
                '[' -> arrayValue()
                '"' -> JValue.StringValue(stringValue())
                't' -> literal("true", JValue.BooleanValue(true))
                'f' -> literal("false", JValue.BooleanValue(false))
                'n' -> literal("null", JValue.NullValue)
                '-', in '0'..'9' -> numberValue()
                else -> fail("Некорректный JSON около символа ${index + 1}.")
            }
            depth--
            return result
        }

        private fun objectValue(): JValue.Obj {
            take('{'); skipWhitespace()
            val fields = linkedMapOf<String, JValue>()
            if (peek() == '}') { take('}'); return JValue.Obj(fields) }
            while (true) {
                if (fields.size >= 512) fail("Слишком много полей объекта JSON.")
                if (peek() != '"') fail("Ожидалось имя поля JSON.")
                val key = stringValue()
                if (fields.containsKey(key)) fail("В JSON повторяется поле '$key'.")
                skipWhitespace(); take(':'); skipWhitespace()
                fields[key] = value()
                skipWhitespace()
                when (peek()) { ',' -> { take(','); skipWhitespace() }; '}' -> { take('}'); return JValue.Obj(fields) }; else -> fail("Некорректный объект JSON.") }
            }
        }

        private fun arrayValue(): JValue.Array {
            take('['); skipWhitespace()
            val values = ArrayList<JValue>()
            if (peek() == ']') { take(']'); return JValue.Array(values) }
            while (true) {
                if (values.size >= 200_000) fail("Слишком много элементов массива JSON.")
                values += value()
                skipWhitespace()
                when (peek()) { ',' -> { take(','); skipWhitespace() }; ']' -> { take(']'); return JValue.Array(values) }; else -> fail("Некорректный массив JSON.") }
            }
        }

        private fun stringValue(): String {
            take('"')
            val result = StringBuilder()
            while (index < input.length) {
                val char = input[index++]
                when {
                    char == '"' -> return result.toString()
                    char == '\\' -> {
                        if (index >= input.length) fail("Оборванная escape-последовательность JSON.")
                        when (val escaped = input[index++]) {
                            '"', '\\', '/' -> result.append(escaped)
                            'b' -> result.append('\b')
                            'f' -> result.append('\u000C')
                            'n' -> result.append('\n')
                            'r' -> result.append('\r')
                            't' -> result.append('\t')
                            'u' -> result.append(readUnicode())
                            else -> fail("Некорректная escape-последовательность JSON.")
                        }
                    }
                    char.code < 0x20 -> fail("Неэкранированный управляющий символ в строке JSON.")
                    else -> result.append(char)
                }
                if (result.length > BackupCodec.MAX_BACKUP_CHARS) fail("Строка JSON слишком длинная.")
            }
            fail("Строка JSON не закрыта.")
        }

        private fun readUnicode(): Char {
            if (index + 4 > input.length) fail("Оборванный Unicode escape в JSON.")
            val hex = input.substring(index, index + 4)
            val code = hex.toIntOrNull(16) ?: fail("Некорректный Unicode escape в JSON.")
            index += 4
            return code.toChar()
        }

        private fun numberValue(): JValue.NumberValue {
            val start = index
            if (peek() == '-') index++
            when (peek()) {
                '0' -> { index++; if (peek() in '0'..'9') fail("Некорректное число JSON.") }
                in '1'..'9' -> while (peek() in '0'..'9') index++
                else -> fail("Некорректное число JSON.")
            }
            if (peek() == '.') { index++; if (peek() !in '0'..'9') fail("Некорректное число JSON."); while (peek() in '0'..'9') index++ }
            if (peek() == 'e' || peek() == 'E') {
                index++; if (peek() == '+' || peek() == '-') index++
                if (peek() !in '0'..'9') fail("Некорректное число JSON.")
                while (peek() in '0'..'9') index++
            }
            return JValue.NumberValue(input.substring(start, index))
        }

        private fun <T : JValue> literal(value: String, result: T): T {
            if (!input.startsWith(value, index)) fail("Некорректное значение JSON.")
            index += value.length
            return result
        }

        private fun skipWhitespace() { while (peek() == ' ' || peek() == '\n' || peek() == '\r' || peek() == '\t') index++ }
        private fun peek(): Char = input.getOrNull(index) ?: '\u0000'
        private fun take(expected: Char) { if (peek() != expected) fail("Некорректный JSON около символа ${index + 1}."); index++ }
    }
}
