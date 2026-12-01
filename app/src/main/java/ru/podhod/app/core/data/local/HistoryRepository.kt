package ru.podhod.app.core.data.local

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import ru.podhod.app.R
import ru.podhod.app.core.domain.ExerciseProgressHistory
import ru.podhod.app.core.domain.ExerciseProgressPoint
import ru.podhod.app.core.domain.ExerciseWorkoutFact
import ru.podhod.app.core.domain.ProgressAnalytics
import ru.podhod.app.core.domain.ProgressSetFact

/** Local, finished-workout reads and corrections used by the Progress area. */
class HistoryRepository(private val db: PodhodDatabase) {
    fun observeFinishedPage(
        query: String = "",
        startInclusiveEpochMs: Long? = null,
        endExclusiveEpochMs: Long? = null,
        limit: Int = DEFAULT_PAGE_SIZE,
        offset: Int = 0,
    ): Flow<List<FinishedSessionSummary>> {
        validatePage(limit, offset)
        validateDateRange(startInclusiveEpochMs, endExclusiveEpochMs)
        return db.workoutSessionDao().observeFinishedPage(query.trim(), startInclusiveEpochMs, endExclusiveEpochMs, limit, offset)
    }

    suspend fun finishedWorkoutsForReport(): List<FinishedWorkoutDetails> = db.withTransaction {
        val dao = db.workoutTransactionDao()
        db.backupDao().backupSessions()
            .filter { it.state in FINISHED_STATES }
            .map { session ->
                FinishedWorkoutDetails(session, dao.exercises(session.sessionId).map { exercise ->
                    SessionExerciseWithSets(exercise, dao.sets(exercise.sessionExerciseId))
                })
            }
    }

    fun observeFinishedCount(
        query: String = "",
        startInclusiveEpochMs: Long? = null,
        endExclusiveEpochMs: Long? = null,
    ): Flow<Int> {
        validateDateRange(startInclusiveEpochMs, endExclusiveEpochMs)
        return db.workoutSessionDao().observeFinishedCount(query.trim(), startInclusiveEpochMs, endExclusiveEpochMs)
    }

    fun observeWorkoutDayCounts(startInclusiveEpochMs: Long, endExclusiveEpochMs: Long): Flow<List<WorkoutDayCount>> {
        require(endExclusiveEpochMs > startInclusiveEpochMs) { "Date range must be non-empty" }
        require(endExclusiveEpochMs - startInclusiveEpochMs <= MAX_CALENDAR_RANGE_MS) { "Calendar query is limited to one month" }
        return db.workoutSessionDao().observeWorkoutDayCounts(startInclusiveEpochMs, endExclusiveEpochMs)
    }

    fun observeOverview(startInclusiveEpochMs: Long, endExclusiveEpochMs: Long): Flow<OverviewAggregate> {
        require(endExclusiveEpochMs > startInclusiveEpochMs) { "Date range must be non-empty" }
        return db.workoutSessionDao().observeOverviewAggregate(startInclusiveEpochMs, endExclusiveEpochMs)
    }

    fun observeExerciseCatalog(
        query: String = "",
        limit: Int = DEFAULT_PAGE_SIZE,
        offset: Int = 0,
    ): Flow<List<ExerciseHistoryCatalogRow>> {
        validatePage(limit, offset)
        return db.exerciseDao().observeHistoryCatalog(query.trim(), limit, offset)
    }

    fun observeExercisePage(
        exerciseId: String,
        startInclusiveEpochMs: Long? = null,
        endExclusiveEpochMs: Long? = null,
        limit: Int = DEFAULT_PAGE_SIZE,
        offset: Int = 0,
    ): Flow<List<ExerciseHistoryEntry>> {
        validatePage(limit, offset)
        validateDateRange(startInclusiveEpochMs, endExclusiveEpochMs)
        return db.workoutTransactionDao().observeExerciseHistory(exerciseId, startInclusiveEpochMs, endExclusiveEpochMs, limit, offset)
            .map { entries -> entries.map { it.copy(sets = it.sets.sortedBy(PerformedSetEntity::orderIndex)) } }
            .flowOn(Dispatchers.Default)
    }

    /** Lifetime record input for one stable exercise ID; callers filter returned graph points by period. */
    fun observeExerciseProgress(exerciseId: String): Flow<ExerciseProgressHistory> =
        db.workoutTransactionDao().observeAllExerciseHistory(exerciseId)
            .map { entries ->
                val entriesBySession = entries.groupBy { it.session.sessionId }
                val allWorkouts = entriesBySession.mapNotNull { (sessionId, sameSession) ->
                    val first = sameSession.firstOrNull() ?: return@mapNotNull null
                    val exerciseIdForSession = first.exercise.sourceExerciseId ?: return@mapNotNull null
                    ExerciseWorkoutFact(
                        sessionId = sessionId,
                        exerciseId = exerciseIdForSession,
                        measureMode = first.exercise.snapshotMeasurement,
                        startWallTimeEpochMs = first.session.startWallTimeEpochMs,
                        sets = sameSession.flatMap { entry ->
                            entry.sets.sortedBy(PerformedSetEntity::orderIndex).map { set ->
                                ProgressSetFact(
                                    setId = set.setId,
                                    kind = set.kind,
                                    weightGrams = set.weightGrams,
                                    reps = set.reps,
                                    durationSec = set.durationSec,
                                    weightMeaning = entry.exercise.snapshotWeightMeaning,
                                    sideMode = set.sideMode,
                                )
                            }
                        },
                    )
                }.sortedWith(compareBy<ExerciseWorkoutFact> { it.startWallTimeEpochMs }.thenBy { it.sessionId })
                val workouts = ProgressAnalytics.compatibleExerciseWorkouts(allWorkouts)
                val recordTimeline = ProgressAnalytics.recordTimeline(workouts)
                val points = workouts.mapIndexed { index, workout ->
                    val session = entriesBySession[workout.sessionId]?.firstOrNull()?.session
                    ExerciseProgressPoint(
                        sessionId = workout.sessionId,
                        startWallTimeEpochMs = workout.startWallTimeEpochMs,
                        finishTimeEpochMs = session?.finishTimeEpochMs,
                        sessionState = session?.state.orEmpty(),
                        measureMode = workout.measureMode,
                        metrics = ProgressAnalytics.summarizeWorkout(workout),
                        recordChanges = recordTimeline[index],
                    )
                }.asReversed()
                ExerciseProgressHistory(
                    exerciseId = exerciseId,
                    measureMode = workouts.lastOrNull()?.measureMode
                        ?: allWorkouts.maxWithOrNull(compareBy<ExerciseWorkoutFact> { it.startWallTimeEpochMs }.thenBy { it.sessionId })?.measureMode,
                    pointsNewestFirst = points,
                    personalRecords = ProgressAnalytics.personalRecords(workouts),
                )
            }
            .flowOn(Dispatchers.Default)

    fun observeFinishedDetails(sessionId: String): Flow<FinishedWorkoutDetails?> = combine(
        db.workoutSessionDao().observeFinishedSession(sessionId),
        db.workoutTransactionDao().observeExercisesWithSets(sessionId),
    ) { session, exercises ->
        if (session == null || session.state !in FINISHED_STATES) null
        else FinishedWorkoutDetails(session, exercises.map { item -> item.copy(sets = item.sets.sortedBy(PerformedSetEntity::orderIndex)) })
    }.flowOn(Dispatchers.Default)

    suspend fun updateFinishedNote(sessionId: String, note: String?) = db.withTransaction {
        val cleanNote = note?.trim()?.takeIf(String::isNotEmpty)
        ensureFinished(sessionId)
        if (db.workoutSessionDao().updateFinishedNote(sessionId, cleanNote) != 1) {
            throw WorkoutFailure(R.string.session_not_found)
        }
    }

    suspend fun editFinishedSet(
        setId: String,
        weightGrams: Int?,
        reps: Int?,
        durationSec: Int?,
        kind: String? = null,
    ) = db.withTransaction {
        if (kind != null && kind !in SET_KINDS) throw WorkoutFailure(R.string.set_input_invalid)
        val tx = db.workoutTransactionDao()
        val set = tx.setById(setId) ?: throw WorkoutFailure(R.string.set_not_found)
        val exercise = tx.sessionExercise(set.sessionExerciseId) ?: throw WorkoutFailure(R.string.exercise_not_found)
        ensureFinished(exercise.sessionId)
        if (!isValidMeasurement(exercise.snapshotMeasurement, weightGrams, reps, durationSec)) {
            throw WorkoutFailure(R.string.set_input_invalid)
        }
        tx.updateSet(
            set.copy(
                weightGrams = weightGrams,
                reps = reps,
                durationSec = durationSec,
                kind = kind ?: set.kind,
                revision = set.revision + 1,
            ),
        )
    }

    suspend fun deleteFinishedSet(setId: String) = db.withTransaction {
        val tx = db.workoutTransactionDao()
        val set = tx.setById(setId) ?: throw WorkoutFailure(R.string.set_not_found)
        val exercise = tx.sessionExercise(set.sessionExerciseId) ?: throw WorkoutFailure(R.string.exercise_not_found)
        ensureFinished(exercise.sessionId)
        if (tx.deleteSet(setId) != 1) throw WorkoutFailure(R.string.set_not_found)
        tx.sets(exercise.sessionExerciseId).forEachIndexed { index, remaining ->
            if (remaining.orderIndex != index && tx.updateSetOrder(remaining.setId, index) != 1) {
                throw WorkoutFailure(R.string.set_not_found)
            }
        }
    }

    suspend fun deleteFinishedSession(sessionId: String) = db.withTransaction {
        ensureFinished(sessionId)
        if (db.workoutSessionDao().deleteFinished(sessionId) != 1) {
            throw WorkoutFailure(R.string.session_not_found)
        }
    }

    private suspend fun ensureFinished(sessionId: String) {
        val session = db.workoutSessionDao().getSession(sessionId)
        if (session == null) throw WorkoutFailure(R.string.session_not_found)
        if (session.state !in FINISHED_STATES) throw WorkoutFailure(R.string.history_session_not_finished)
    }

    private fun validatePage(limit: Int, offset: Int) {
        require(limit in 1..MAX_PAGE_SIZE) { "Page size must be between 1 and $MAX_PAGE_SIZE" }
        require(offset >= 0) { "Page offset cannot be negative" }
    }

    private fun validateDateRange(startInclusiveEpochMs: Long?, endExclusiveEpochMs: Long?) {
        require(startInclusiveEpochMs == null || endExclusiveEpochMs == null || endExclusiveEpochMs > startInclusiveEpochMs) {
            "Date range must be non-empty"
        }
    }

    private fun isValidMeasurement(mode: String, weightGrams: Int?, reps: Int?, durationSec: Int?): Boolean = when (mode) {
        "WEIGHT_REPS" -> weightGrams != null && weightGrams >= 0 && reps != null && reps > 0 && durationSec == null
        "REPS" -> weightGrams == null && reps != null && reps > 0 && durationSec == null
        "DURATION" -> weightGrams == null && reps == null && durationSec != null && durationSec > 0
        else -> false
    }

    private companion object {
        const val DEFAULT_PAGE_SIZE = 20
        const val MAX_PAGE_SIZE = 100
        const val MAX_CALENDAR_RANGE_MS = 32L * 24L * 60L * 60L * 1_000L
        val FINISHED_STATES = setOf("COMPLETED", "ENDED_EARLY")
        val SET_KINDS = setOf("WORK", "WARMUP")
    }
}
