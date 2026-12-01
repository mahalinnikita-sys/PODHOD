package ru.podhod.app.core.timer

import android.content.Context
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.podhod.app.core.data.local.PodhodDatabase
import ru.podhod.app.core.data.local.RestTimerEntity
import ru.podhod.app.core.data.local.WorkoutRepository
import ru.podhod.app.core.data.settings.PodhodSettingsDataStore

enum class RestTimerAction(val adjustment: Int = 0) {
    ADD_30(30), SUBTRACT_30(-30), PAUSE, RESUME, SKIP, STOP_SIGNAL,
}

internal class RestTimerCoordinator(
    private val context: Context,
    private val database: PodhodDatabase,
    private val workouts: WorkoutRepository,
    private val settings: PodhodSettingsDataStore,
) {
    private val alarms = RestTimerAlarmScheduler(context)
    private val notifications = RestTimerNotifications(context)
    val previewSignal = RestSignalPlayer(context)
    private val lock = Mutex()
    private val snapshot = MutableStateFlow<RestTimerEntity?>(null)
    val state = snapshot.asStateFlow()
    private var scheduled: Pair<RestTimerAlarmToken, Boolean>? = null
    private var requested: RestTimerAlarmToken? = null

    suspend fun observe() {
        combine(database.restTimerDao().observeOpenTimer(), settings.backgroundRestNotificationsEnabled) { _, _ -> }
            .collect { refresh() }
    }

    suspend fun refresh(force: Boolean = false, requestService: Boolean = true) = lock.withLock {
        refreshLocked(force, requestService)
    }

    suspend fun onAlarm(token: RestTimerAlarmToken) = lock.withLock {
        val timer = database.restTimerDao().getOpenTimer() ?: return@withLock
        if (!token.matches(timer) || !settings.backgroundRestNotificationsEnabled.first()) return@withLock
        if (RestTimerAlarmPolicy.shouldReschedule(timer, token, SystemClock.elapsedRealtime())) {
            refreshLocked(force = true, requestService = true)
        } else {
            RestTimerService.requestStart(context, token)
        }
    }

    suspend fun complete(token: RestTimerAlarmToken): RestTimerEntity? = lock.withLock {
        val completed = workouts.completeRestTimerIfDue(token)
        refreshLocked(force = false, requestService = false)
        snapshot.value.takeIf { completed && it?.timerId == token.timerId && it.status == "COMPLETED" }
    }

    suspend fun command(expected: RestTimerEntity, action: RestTimerAction) = lock.withLock {
        val session = database.workoutSessionDao().getOpenSession() ?: return@withLock
        if (session.sessionId != expected.sessionId || (session.state != "ACTIVE" && action != RestTimerAction.SKIP)) return@withLock
        val timer = database.restTimerDao().getForSession(expected.sessionId) ?: return@withLock
        if (timer.timerId != expected.timerId || timer.revision != expected.revision) return@withLock
        when (action) {
            RestTimerAction.ADD_30, RestTimerAction.SUBTRACT_30 -> {
                if (timer.status != "COMPLETED") workouts.adjustRestTimer(timer.sessionId, action.adjustment)
            }
            RestTimerAction.PAUSE -> if (timer.status == "RUNNING") workouts.pauseRestTimer(timer.sessionId) else Unit
            RestTimerAction.RESUME -> if (timer.status == "PAUSED") workouts.resumeRestTimer(timer.sessionId) else Unit
            RestTimerAction.SKIP -> workouts.skipRestTimer(timer.sessionId)
            RestTimerAction.STOP_SIGNAL -> return@withLock
        }
        refreshLocked(force = false, requestService = true)
    }

    suspend fun exerciseName(timer: RestTimerEntity): String? = database.restTimerDao().exerciseName(timer.sessionId)

    private suspend fun refreshLocked(force: Boolean, requestService: Boolean) {
        val previousTimer = snapshot.value
        val timer = database.restTimerDao().getOpenTimer()
        snapshot.value = timer
        if (timer == null && previousTimer != null) notifications.cancel()
        val running = timer?.takeIf { it.status == "RUNNING" }?.let(::RestTimerAlarmToken)
        val next = running?.takeIf { settings.backgroundRestNotificationsEnabled.first() }
            ?.let { it to alarms.canScheduleExact() }
        val previous = scheduled
        if (previous != next || force) {
            if (previous != null && previous.first != next?.first) alarms.cancel(previous.first)
            scheduled = null
            if (next != null) runCatching {
                alarms.schedule(next.first, next.second)
                scheduled = next
            }.onFailure { Log.w("RestAlarm", "Could not schedule backup wake-up", it) }
        }
        if (running == null) requested = null
        if (requestService && running != null && (requested != running || force) && !RestTimerService.isRunning) {
            if (RestTimerService.requestStart(context)) requested = running
        }
    }
}
