package ru.podhod.app.core.data.local

import android.os.SystemClock
import androidx.room.withTransaction
import ru.podhod.app.R
import kotlin.math.abs
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.podhod.app.core.domain.ExerciseState
import ru.podhod.app.core.domain.SessionState
import ru.podhod.app.core.domain.WorkoutRules
import ru.podhod.app.core.timer.RestTimerAlarmToken
import ru.podhod.app.core.timer.RestTimerAlarmPolicy

class WorkoutFailure(val messageRes: Int) : IllegalStateException()

private fun ensure(condition: Boolean, messageRes: Int) {
    if (!condition) throw WorkoutFailure(messageRes)
}

private fun validMeasurement(mode: String, weightGrams: Int?, reps: Int?, durationSec: Int?): Boolean = when (mode) {
    "WEIGHT_REPS" -> weightGrams != null && weightGrams >= 0 && reps != null && reps > 0 && durationSec == null
    "REPS" -> weightGrams == null && reps != null && reps > 0 && durationSec == null
    "DURATION" -> weightGrams == null && reps == null && durationSec != null && durationSec > 0
    else -> false
}

class WorkoutRepository(
    private val db: PodhodDatabase,
    private val currentBootMarker: String? = null,
) {
    fun openSession(): Flow<WorkoutSessionEntity?> = db.workoutSessionDao().observeOpenSession()
    fun finishedSessions(): Flow<List<WorkoutSessionEntity>> = db.workoutSessionDao().observeFinished()
    fun recentFinishedSessions(limit: Int = 3): Flow<List<WorkoutSessionEntity>> =
        db.workoutSessionDao().observeRecentFinished(limit.coerceIn(1, 20))
    fun restTimer(sessionId: String): Flow<RestTimerEntity?> = db.restTimerDao().observeForSession(sessionId)
    fun exercises(sessionId: String): Flow<List<SessionExerciseWithSets>> =
        db.workoutTransactionDao().observeExercisesWithSets(sessionId).map { exercises ->
            exercises.map { item -> item.copy(sets = item.sets.sortedBy(PerformedSetEntity::orderIndex)) }
        }

    suspend fun incrementForExercise(sessionExerciseId: String): Int {
        val sessionExercise = db.workoutTransactionDao().sessionExercise(sessionExerciseId)
            ?: throw WorkoutFailure(R.string.exercise_not_found)
        sessionExercise.weightIncrementGrams?.takeIf { it > 0 }?.let { return it }
        val exercise = sessionExercise.sourceExerciseId?.let { id -> db.exerciseDao().findById(id) }
        return exercise?.defaultIncrementGrams?.takeIf { it > 0 } ?: 2_500
    }

    suspend fun suggestedSet(
        sessionExerciseId: String,
        currentSessionId: String,
        kind: String = "WORK",
        setIndex: Int = 0,
    ): PerformedSetEntity? {
        if (kind !in setOf("WORK", "WARMUP") || setIndex < 0) return null
        val item = db.workoutTransactionDao().sessionExercise(sessionExerciseId) ?: return null
        val exerciseId = item.sourceExerciseId ?: return null
        return db.performedSetDao().latestRecordedForExercise(
            exerciseId = exerciseId,
            currentSessionId = currentSessionId,
            measureMode = item.snapshotMeasurement,
            kind = kind,
            setIndex = setIndex,
        )
    }

    suspend fun moveExercise(sessionId: String, sessionExerciseId: String, direction: Int) {
        ensure(direction == -1 || direction == 1, R.string.exercise_order_invalid)
        moveExerciseBy(sessionId, sessionExerciseId, direction)
    }

    suspend fun moveExerciseBy(sessionId: String, sessionExerciseId: String, offset: Int) = db.withTransaction {
        val session = db.workoutTransactionDao().getSession(sessionId) ?: throw WorkoutFailure(R.string.session_not_found)
        ensure(session.state == "ACTIVE", R.string.session_not_active)
        val dao = db.workoutTransactionDao()
        val items = dao.exercises(sessionId)
        val index = items.indexOfFirst { it.sessionExerciseId == sessionExerciseId }
        ensure(index >= 0, R.string.exercise_not_found)
        val target = (index.toLong() + offset).coerceIn(0L, items.lastIndex.toLong()).toInt()
        if (target == index) return@withTransaction
        val reordered = items.toMutableList().apply { add(target, removeAt(index)) }
        for (position in minOf(index, target)..maxOf(index, target)) {
            check(dao.updateExerciseOrder(reordered[position].sessionExerciseId, items[position].orderIndex) == 1)
        }
    }

    suspend fun recoverAfterProcessDeath(
        now: Long = System.currentTimeMillis(),
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
    ) {
        db.withTransaction {
            val session = db.workoutTransactionDao().openSession()
            if (session?.state == "ACTIVE") {
                val timer = db.restTimerDao().getForSession(session.sessionId)
                if (timer != null && (timer.status == "RUNNING" || timer.status == "PAUSED") &&
                    timer.startElapsedRealtimeMs <= elapsedRealtimeMs &&
                    (if (session.bootMarker != null && currentBootMarker != null) session.bootMarker == currentBootMarker
                    else abs((timer.deadlineWallTimeEpochMs - timer.deadlineElapsedRealtimeMs) - (now - elapsedRealtimeMs)) <= BOOT_TIME_ESTIMATE_TOLERANCE_MS)
                ) return@withTransaction
                db.workoutSessionDao().transition(session.sessionId, "ACTIVE", "PAUSED", session.accumulatedPauseMs, now)
                pauseTimerInTransaction(session.sessionId, now, elapsedRealtimeMs)
            }
        }
    }

    suspend fun startFree(now: Long = System.currentTimeMillis()): String = db.withTransaction {
        db.workoutTransactionDao().startFree(now).sessionId
    }

    suspend fun repeatSession(sourceSessionId: String, now: Long = System.currentTimeMillis()): String = db.withTransaction {
        val tx = db.workoutTransactionDao()
        ensure(tx.openSession() == null, R.string.session_open_exists)
        val original = tx.getSession(sourceSessionId) ?: throw WorkoutFailure(R.string.session_not_found)
        ensure(original.state == "COMPLETED" || original.state == "ENDED_EARLY", R.string.session_not_found)
        val repeated = WorkoutSessionEntity(
            sourceTemplateId = original.sourceTemplateId,
            launchKind = "REPEAT",
            state = "ACTIVE",
            startWallTimeEpochMs = now,
            startElapsedRealtimeMs = null,
            bootMarker = null,
            finishTimeEpochMs = null,
            pausedAtWallTimeEpochMs = null,
            note = null,
            openSlot = 1,
        )
        tx.insertSession(repeated)
        tx.exercises(sourceSessionId).forEachIndexed { index, old ->
            tx.insertSessionExercise(
                old.copy(
                    sessionExerciseId = UUID.randomUUID().toString(),
                    sessionId = repeated.sessionId,
                    orderIndex = index,
                    status = "PLANNED",
                ),
            )
        }
        repeated.sessionId
    }

    suspend fun addExercise(name: String, sessionId: String, now: Long = System.currentTimeMillis()): String = db.withTransaction {
        ensure(name.trim().isNotEmpty(), R.string.exercise_name_required)
        val session = db.workoutTransactionDao().getSession(sessionId) ?: throw WorkoutFailure(R.string.session_not_found)
        ensure(session.state == "ACTIVE", R.string.session_need_resume)
        val cleanName = name.trim()
        val definition = db.exerciseDao().findActiveByName(cleanName) ?: ExerciseEntity(
            name = cleanName,
            primaryMuscle = null,
            equipment = null,
            measureMode = "WEIGHT_REPS",
            defaultIncrementGrams = 2_500,
            defaultRestSec = 0,
            weightMeaning = "TOTAL_LOAD",
            unilateralMode = "SINGLE",
        ).also { db.workoutTransactionDao().insertExercise(it) }
        val sessionExerciseId = UUID.randomUUID().toString()
        val nextOrder = db.workoutTransactionDao().exercises(sessionId).size
        db.workoutTransactionDao().insertSessionExercise(
            SessionExerciseEntity(sessionExerciseId = sessionExerciseId, sessionId = sessionId,
                sourceExerciseId = definition.exerciseId, sourceTemplateExerciseId = null, snapshotName = definition.name,
                snapshotMeasurement = definition.measureMode, snapshotWeightMeaning = definition.weightMeaning,
                orderIndex = nextOrder, status = "PLANNED", targetWorkSets = null, targetRepsMin = null,
                targetRepsMax = null, restSec = definition.defaultRestSec,
                weightIncrementGrams = definition.defaultIncrementGrams),
        )
        sessionExerciseId
    }

    suspend fun recordSet(sessionExerciseId: String, setId: String, weightGrams: Int, reps: Int, now: Long = System.currentTimeMillis(), kind: String = "WORK") {
        recordMeasuredSet(sessionExerciseId, setId, weightGrams, reps, null, now, kind)
    }

    suspend fun recordMeasuredSet(
        sessionExerciseId: String,
        setId: String,
        weightGrams: Int?,
        reps: Int?,
        durationSec: Int?,
        now: Long = System.currentTimeMillis(),
        kind: String = "WORK",
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
        defaultRestSec: Int = 0,
    ) {
        ensure(kind == "WORK" || kind == "WARMUP", R.string.set_input_invalid)
        db.withTransaction {
            val exercise = db.workoutTransactionDao().sessionExercise(sessionExerciseId) ?: throw WorkoutFailure(R.string.exercise_not_found)
            val session = db.workoutTransactionDao().getSession(exercise.sessionId) ?: throw WorkoutFailure(R.string.session_not_found)
            ensure(validMeasurement(exercise.snapshotMeasurement, weightGrams, reps, durationSec), R.string.set_input_invalid)
            val old = db.workoutTransactionDao().setById(setId)
            if (old != null) {
                ensure(old.sessionExerciseId == sessionExerciseId, R.string.session_duplicate_id)
                return@withTransaction
            }
            ensure(session.state == "ACTIVE", R.string.session_not_active)
            ensure(exercise.status == "PLANNED", if (exercise.status == "SKIPPED") R.string.exercise_skipped_error else R.string.exercise_completed_error)
            val order = db.workoutTransactionDao().sets(sessionExerciseId).size
            db.workoutTransactionDao().insertSet(
                PerformedSetEntity(setId = setId, sessionExerciseId = sessionExerciseId, orderIndex = order,
                    kind = kind, weightGrams = weightGrams, reps = reps, durationSec = durationSec,
                    sideMode = "SINGLE", createdAtEpochMs = now),
            )
            if (kind == "WORK") {
                startOrClearTimerInTransaction(session, exercise, now, elapsedRealtimeMs, defaultRestSec)
            }
        }
    }

    suspend fun editSet(setId: String, weightGrams: Int, reps: Int, kind: String? = null) =
        editMeasuredSet(setId, weightGrams, reps, null, kind)

    suspend fun editMeasuredSet(
        setId: String,
        weightGrams: Int?,
        reps: Int?,
        durationSec: Int?,
        kind: String? = null,
    ) = db.withTransaction {
        if (kind != null) ensure(kind == "WORK" || kind == "WARMUP", R.string.set_input_invalid)
        val set = db.workoutTransactionDao().setById(setId) ?: throw WorkoutFailure(R.string.set_not_found)
        val exercise = db.workoutTransactionDao().sessionExercise(set.sessionExerciseId) ?: throw WorkoutFailure(R.string.exercise_not_found)
        ensure(validMeasurement(exercise.snapshotMeasurement, weightGrams, reps, durationSec), R.string.set_input_invalid)
        ensure(db.workoutTransactionDao().getSession(exercise.sessionId)?.state == "ACTIVE", R.string.set_edit_restricted)
        db.workoutTransactionDao().updateSet(
            set.copy(
                weightGrams = weightGrams,
                reps = reps,
                durationSec = durationSec,
                kind = kind ?: set.kind,
                revision = set.revision + 1,
            ),
        )
    }

    suspend fun skipExercise(sessionExerciseId: String) = db.withTransaction {
        val exercise = db.workoutTransactionDao().sessionExercise(sessionExerciseId) ?: throw WorkoutFailure(R.string.exercise_not_found)
        val session = db.workoutTransactionDao().getSession(exercise.sessionId) ?: throw WorkoutFailure(R.string.session_not_found)
        ensure(session.state == "ACTIVE", R.string.session_not_active)
        ensure(db.workoutTransactionDao().sets(sessionExerciseId).isEmpty(), R.string.exercise_has_sets)
        ensure(db.workoutTransactionDao().updateExerciseStatus(sessionExerciseId, "SKIPPED") == 1, R.string.exercise_already_processed)
    }

    suspend fun completeExercise(sessionExerciseId: String) = db.withTransaction {
        val exercise = db.workoutTransactionDao().sessionExercise(sessionExerciseId) ?: throw WorkoutFailure(R.string.exercise_not_found)
        val session = db.workoutTransactionDao().getSession(exercise.sessionId) ?: throw WorkoutFailure(R.string.session_not_found)
        ensure(session.state == "ACTIVE", R.string.session_not_active)
        ensure(db.workoutTransactionDao().sets(sessionExerciseId).isNotEmpty(), R.string.exercise_need_set)
        ensure(db.workoutTransactionDao().updateExerciseStatus(sessionExerciseId, "COMPLETED") == 1, R.string.exercise_completed_error)
    }

    suspend fun pause(
        sessionId: String,
        now: Long = System.currentTimeMillis(),
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
    ) = db.withTransaction {
        val session = db.workoutTransactionDao().getSession(sessionId) ?: throw WorkoutFailure(R.string.session_not_found)
        ensure(db.workoutSessionDao().transition(sessionId, "ACTIVE", "PAUSED", session.accumulatedPauseMs, now) == 1, R.string.session_not_active)
        pauseTimerInTransaction(sessionId, now, elapsedRealtimeMs)
    }

    suspend fun resume(
        sessionId: String,
        now: Long = System.currentTimeMillis(),
        elapsedRealtimeMs: Long = SystemClock.elapsedRealtime(),
    ) = db.withTransaction {
        val session = db.workoutTransactionDao().getSession(sessionId) ?: throw WorkoutFailure(R.string.session_not_found)
        ensure(session.state == "PAUSED", R.string.session_not_paused)
        val pausedAt = session.pausedAtWallTimeEpochMs ?: now
        ensure(db.workoutSessionDao().transition(sessionId, "PAUSED", "ACTIVE", session.accumulatedPauseMs + (now - pausedAt).coerceAtLeast(0), null) == 1, R.string.session_not_paused)
        resumeTimerInTransaction(sessionId, now, elapsedRealtimeMs)
    }

    suspend fun end(sessionId: String, now: Long = System.currentTimeMillis()): SessionState = db.withTransaction {
        val tx = db.workoutTransactionDao()
        val session = tx.getSession(sessionId) ?: throw WorkoutFailure(R.string.session_not_found)
        ensure(session.state == "ACTIVE" || session.state == "PAUSED", R.string.session_already_done)
        val exercises = tx.exercises(sessionId)
        val outcomes = exercises.map { when (it.status) {
            "COMPLETED" -> ExerciseState.COMPLETED
            "SKIPPED" -> ExerciseState.SKIPPED
            else -> ExerciseState.PLANNED
        } }
        val final = WorkoutRules.finalState(outcomes)
        if (final == SessionState.CANCELLED) {
            ensure(tx.deleteOpen(sessionId) == 1, R.string.session_already_done)
            db.restTimerDao().deleteForSession(sessionId)
            return@withTransaction final
        }
        val persisted = if (final == SessionState.COMPLETED) "COMPLETED" else "ENDED_EARLY"
        ensure(tx.end(sessionId, persisted, now) == 1, R.string.session_already_done)
        db.restTimerDao().deleteForSession(sessionId)
        if (session.launchKind == "SEQUENCE" && tx.countForSession(sessionId) > 0) {
            val sequenceId = session.sourceSequenceId
            val entryId = session.sourceSequenceEntryId
            if (sequenceId != null && entryId != null) {
                val queue = tx.sequenceEntries(sequenceId)
                val completedIndex = queue.indexOfFirst { it.sequenceEntryId == entryId }
                if (completedIndex >= 0 && queue.isNotEmpty()) {
                    tx.advanceSequence(sequenceId, (completedIndex + 1) % queue.size)
                }
            }
        }
        final
    }

    suspend fun cancel(sessionId: String) = db.withTransaction {
        val tx = db.workoutTransactionDao()
        val session = tx.getSession(sessionId) ?: throw WorkoutFailure(R.string.session_not_found)
        ensure(session.state == "ACTIVE" || session.state == "PAUSED", R.string.session_already_done)
        ensure(tx.exercises(sessionId).sumOf { tx.sets(it.sessionExerciseId).size } == 0, R.string.workout_cancel_has_sets)
        ensure(tx.deleteOpen(sessionId) == 1, R.string.session_already_done)
        db.restTimerDao().deleteForSession(sessionId)
    }

    suspend fun adjustRestTimer(sessionId: String, deltaSeconds: Int, nowWall: Long = System.currentTimeMillis(), nowElapsed: Long = SystemClock.elapsedRealtime()) = db.withTransaction {
        require(deltaSeconds in setOf(-60, -30, -15, 15, 30, 60))
        val timer = db.restTimerDao().getForSession(sessionId) ?: return@withTransaction
        val remaining = remainingSeconds(timer, nowWall, nowElapsed)
        val adjusted = (remaining.toLong() + deltaSeconds).coerceIn(0L, 86_400L).toInt()
        val status = if (timer.status == "PAUSED") "PAUSED" else "RUNNING"
        val deadlineElapsed = nowElapsed + adjusted * 1_000L
        db.restTimerDao().updateState(sessionId, status, adjusted, nowElapsed, deadlineElapsed, nowWall + adjusted * 1_000L)
    }

    suspend fun pauseRestTimer(sessionId: String, nowWall: Long = System.currentTimeMillis(), nowElapsed: Long = SystemClock.elapsedRealtime()) = db.withTransaction {
        pauseTimerInTransaction(sessionId, nowWall, nowElapsed)
    }

    suspend fun resumeRestTimer(sessionId: String, nowWall: Long = System.currentTimeMillis(), nowElapsed: Long = SystemClock.elapsedRealtime()) = db.withTransaction {
        resumeTimerInTransaction(sessionId, nowWall, nowElapsed)
    }

    suspend fun skipRestTimer(sessionId: String) = db.withTransaction {
        db.restTimerDao().deleteForSession(sessionId)
    }

    suspend fun completeRestTimerIfDue(
        token: RestTimerAlarmToken,
        nowWall: Long = System.currentTimeMillis(),
        nowElapsed: Long = SystemClock.elapsedRealtime(),
    ): Boolean = db.withTransaction {
        val timer = db.restTimerDao().getForSession(token.sessionId) ?: return@withTransaction false
        val session = db.workoutSessionDao().getOpenSession()
        if (session?.sessionId != token.sessionId || session.state != "ACTIVE" ||
            !RestTimerAlarmPolicy.isDue(timer, token, nowElapsed)
        ) return@withTransaction false
        db.restTimerDao().updateState(
            sessionId = token.sessionId,
            status = "COMPLETED",
            remainingSec = 0,
            startElapsed = nowElapsed,
            deadlineElapsed = token.deadlineElapsedRealtimeMs,
            deadlineWall = nowWall,
        ) == 1
    }

    private suspend fun startOrClearTimerInTransaction(
        session: WorkoutSessionEntity,
        exercise: SessionExerciseEntity,
        nowWall: Long,
        nowElapsed: Long,
        defaultRestSec: Int,
    ) {
        val restSec = exercise.restSec?.takeIf { it > 0 } ?: defaultRestSec.coerceIn(0, 3_600)
        if (restSec == 0) {
            db.restTimerDao().deleteForSession(session.sessionId)
            return
        }
        db.workoutSessionDao().updateTimerBootMarker(session.sessionId, currentBootMarker)
        val deadlineElapsed = nowElapsed + restSec * 1_000L
        db.restTimerDao().save(
            RestTimerEntity(
                timerId = UUID.randomUUID().toString(),
                sessionId = session.sessionId,
                status = "RUNNING",
                durationSec = restSec,
                remainingSec = restSec,
                startElapsedRealtimeMs = nowElapsed,
                deadlineElapsedRealtimeMs = deadlineElapsed,
                deadlineWallTimeEpochMs = nowWall + restSec * 1_000L,
                revision = 0,
            ),
        )
    }

    private suspend fun pauseTimerInTransaction(sessionId: String, nowWall: Long, nowElapsed: Long) {
        val timer = db.restTimerDao().getForSession(sessionId) ?: return
        if (timer.status != "RUNNING") return
        val remaining = remainingSeconds(timer, nowWall, nowElapsed)
        val deadlineElapsed = nowElapsed + remaining * 1_000L
        db.restTimerDao().updateState(
            sessionId,
            "PAUSED",
            remaining,
            nowElapsed,
            deadlineElapsed,
            nowWall + remaining * 1_000L,
        )
    }

    private suspend fun resumeTimerInTransaction(sessionId: String, nowWall: Long, nowElapsed: Long) {
        val timer = db.restTimerDao().getForSession(sessionId) ?: return
        if (timer.status != "PAUSED" || timer.remainingSec <= 0) {
            if (timer.status == "PAUSED" && timer.remainingSec <= 0) db.restTimerDao().deleteForSession(sessionId)
            return
        }
        db.workoutSessionDao().updateTimerBootMarker(sessionId, currentBootMarker)
        val deadlineElapsed = nowElapsed + timer.remainingSec * 1_000L
        db.restTimerDao().updateState(
            sessionId,
            "RUNNING",
            timer.remainingSec,
            nowElapsed,
            deadlineElapsed,
            nowWall + timer.remainingSec * 1_000L,
        )
    }

    private fun remainingSeconds(timer: RestTimerEntity, nowWall: Long, nowElapsed: Long): Int {
        if (timer.status != "RUNNING") return timer.remainingSec.coerceAtLeast(0)

        val timerBootTimeEstimate = timer.deadlineWallTimeEpochMs - timer.deadlineElapsedRealtimeMs
        val currentBootTimeEstimate = nowWall - nowElapsed
        val bootEstimateDelta = abs(timerBootTimeEstimate - currentBootTimeEstimate)
        val elapsedRealtimeReset = nowElapsed < timer.startElapsedRealtimeMs
        val bootChangedOrWallClockAdjusted = elapsedRealtimeReset || bootEstimateDelta > BOOT_TIME_ESTIMATE_TOLERANCE_MS

        // elapsedRealtime is only comparable within the same boot. On reboot (or a material
        // wall/elapsed offset change), fall back to the persisted wall deadline and bound it
        // by the configured duration or the last explicitly saved remainder.
        val remainingMs = if (bootChangedOrWallClockAdjusted) {
            timer.deadlineWallTimeEpochMs - nowWall
        } else {
            timer.deadlineElapsedRealtimeMs - nowElapsed
        }
        val roundedSeconds = ((remainingMs.coerceAtLeast(0) + 999) / 1_000L)
        val safeSeconds = if (bootChangedOrWallClockAdjusted) {
            // Preserve explicit user extensions while preventing a bad wall clock from
            // restoring more time than either the configured duration or last saved remainder.
            roundedSeconds.coerceAtMost(maxOf(timer.durationSec, timer.remainingSec).coerceAtLeast(0).toLong())
        } else {
            roundedSeconds
        }
        return safeSeconds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private companion object {
        const val BOOT_TIME_ESTIMATE_TOLERANCE_MS = 60_000L
    }
}
