package ru.podhod.app.core.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo
import java.util.UUID

@Entity(tableName = "exercise")
data class ExerciseEntity(
    @PrimaryKey val exerciseId: String = UUID.randomUUID().toString(),
    val name: String,
    val primaryMuscle: String?,
    val equipment: String?,
    val measureMode: String,
    val defaultIncrementGrams: Int,
    val defaultRestSec: Int,
    val weightMeaning: String,
    val unilateralMode: String,
    val isArchived: Boolean = false,
)

@Entity(tableName = "workout_template")
data class WorkoutTemplateEntity(
    @PrimaryKey val templateId: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String?,
    val isArchived: Boolean = false,
)

@Entity(tableName = "template_sequence")
data class TemplateSequenceEntity(
    @PrimaryKey val sequenceId: String = UUID.randomUUID().toString(),
    val title: String,
    val isActive: Boolean = false,
    val nextIndex: Int = 0,
)

@Entity(
    tableName = "sequence_entry",
    foreignKeys = [
        ForeignKey(
            entity = TemplateSequenceEntity::class,
            parentColumns = ["sequenceId"],
            childColumns = ["sequenceId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = WorkoutTemplateEntity::class,
            parentColumns = ["templateId"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sequenceId", "orderIndex"), Index("templateId")],
)
data class SequenceEntryEntity(
    @PrimaryKey val sequenceEntryId: String = UUID.randomUUID().toString(),
    val sequenceId: String,
    val templateId: String,
    val orderIndex: Int,
)

@Entity(
    tableName = "template_exercise",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutTemplateEntity::class,
            parentColumns = ["templateId"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["exerciseId"],
            childColumns = ["exerciseId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("templateId", "orderIndex"), Index("exerciseId")],
)
data class TemplateExerciseEntity(
    @PrimaryKey val templateExerciseId: String = UUID.randomUUID().toString(),
    val templateId: String,
    val exerciseId: String,
    val orderIndex: Int,
    val targetWorkSets: Int,
    val targetRepsMin: Int?,
    val targetRepsMax: Int?,
    val defaultWeightGrams: Int?,
    val restSec: Int?,
    val perExerciseIncrementGrams: Int?,
)

@Entity(
    tableName = "workout_session",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutTemplateEntity::class,
            parentColumns = ["templateId"],
            childColumns = ["sourceTemplateId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("startWallTimeEpochMs", "state"), Index("sourceTemplateId"), Index(value = ["openSlot"], unique = true)],
)
data class WorkoutSessionEntity(
    @PrimaryKey val sessionId: String = UUID.randomUUID().toString(),
    val sourceTemplateId: String?,
    @ColumnInfo(defaultValue = "NULL") val sourceSequenceId: String? = null,
    @ColumnInfo(defaultValue = "NULL") val sourceSequenceEntryId: String? = null,
    val launchKind: String,
    val state: String,
    val startWallTimeEpochMs: Long,
    val startElapsedRealtimeMs: Long?,
    val bootMarker: String?,
    val finishTimeEpochMs: Long?,
    val accumulatedPauseMs: Long = 0,
    val pausedAtWallTimeEpochMs: Long?,
    val note: String?,
    @ColumnInfo(defaultValue = "NULL") val openSlot: Int? = null,
)

@Entity(
    tableName = "session_exercise",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSessionEntity::class,
            parentColumns = ["sessionId"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["exerciseId"],
            childColumns = ["sourceExerciseId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("sessionId", "orderIndex"), Index("sourceExerciseId")],
)
data class SessionExerciseEntity(
    @PrimaryKey val sessionExerciseId: String = UUID.randomUUID().toString(),
    val sessionId: String,
    val sourceExerciseId: String?,
    val sourceTemplateExerciseId: String?,
    val snapshotName: String,
    val snapshotMeasurement: String,
    val snapshotWeightMeaning: String,
    val orderIndex: Int,
    val status: String,
    val targetWorkSets: Int?,
    val targetRepsMin: Int?,
    val targetRepsMax: Int?,
    val restSec: Int?,
    @ColumnInfo(defaultValue = "NULL") val weightIncrementGrams: Int? = null,
    @ColumnInfo(defaultValue = "NULL") val targetWeightGrams: Int? = null,
)

@Entity(
    tableName = "performed_set",
    foreignKeys = [
        ForeignKey(
            entity = SessionExerciseEntity::class,
            parentColumns = ["sessionExerciseId"],
            childColumns = ["sessionExerciseId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sessionExerciseId", "orderIndex")],
)
data class PerformedSetEntity(
    @PrimaryKey val setId: String = UUID.randomUUID().toString(),
    val sessionExerciseId: String,
    val orderIndex: Int,
    val kind: String,
    val weightGrams: Int?,
    val reps: Int?,
    val durationSec: Int?,
    val sideMode: String,
    val createdAtEpochMs: Long,
    val revision: Int = 0,
)

@Entity(
    tableName = "rest_timer",
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSessionEntity::class,
            parentColumns = ["sessionId"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId"], unique = true)],
)
data class RestTimerEntity(
    @PrimaryKey val timerId: String,
    val sessionId: String,
    val status: String,
    val durationSec: Int,
    val remainingSec: Int,
    val startElapsedRealtimeMs: Long,
    val deadlineElapsedRealtimeMs: Long,
    val deadlineWallTimeEpochMs: Long,
    val revision: Int = 0,
)
