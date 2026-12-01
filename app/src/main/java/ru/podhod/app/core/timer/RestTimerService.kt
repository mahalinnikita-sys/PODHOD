package ru.podhod.app.core.timer

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.podhod.app.core.data.local.PodhodApplication
import ru.podhod.app.core.data.local.RestTimerEntity

class RestTimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val app get() = application as PodhodApplication
    private val timerOwner get() = app.restTimers
    private lateinit var notifications: RestTimerNotifications
    private lateinit var player: RestSignalPlayer
    private var deadlineJob: Job? = null
    private var signalJob: Job? = null
    private var playingTimerId: String? = null
    private var shownTimer: RestTimerEntity? = null
    private var shownExercise: String? = null
    private var shownPlaying = false
    private var latestStartId = 0
    private var pendingStarts = 0
    private var finishing = false
    private var foreground = false

    override fun onCreate() {
        super.onCreate()
        notifications = RestTimerNotifications(this)
        player = RestSignalPlayer(this)
        scope.launch {
            app.awaitRecovery()
            timerOwner.state.collect { render(it) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        if (!foreground) {
            try {
                ServiceCompat.startForeground(
                    this, RestTimerNotifications.ID, notifications.build(timerOwner.state.value),
                    if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
                )
            } catch (failure: RuntimeException) {
                Log.w(TAG, "Could not promote rest timer service", failure)
                stopSelfResult(startId)
                return START_NOT_STICKY
            }
            foreground = true
            isRunning = true
            shownTimer = null
        }
        pendingStarts++
        scope.launch {
            try {
                app.awaitRecovery()
                timerOwner.refresh(requestService = false)
                handleAction(intent)
                val timer = timerOwner.state.value
                if (timer?.status == "RUNNING" && timer.timerId == intent?.getStringExtra(ALARM_TIMER_ID) &&
                    timer.revision == intent.getIntExtra(ALARM_REVISION, -1)
                ) finish(RestTimerAlarmToken(timer))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "Could not resume or control rest timer", failure)
            } finally {
                pendingStarts--
            }
            render(timerOwner.state.value)
        }
        return START_STICKY
    }

    private suspend fun handleAction(intent: Intent?) {
        val uri = intent?.data?.takeIf { it.scheme == "podhod" && it.authority == "rest-control" } ?: return
        val parts = uri.pathSegments
        val timer = timerOwner.state.value ?: return
        if (parts.size != 3 || parts[0] != timer.timerId || parts[1].toIntOrNull() != timer.revision) return
        val action = RestTimerAction.entries.firstOrNull { it.name == parts[2] } ?: return
        if (action == RestTimerAction.STOP_SIGNAL) {
            if (playingTimerId == timer.timerId) stopPlaying()
        } else {
            timerOwner.command(timer, action)
        }
    }

    private suspend fun render(timer: RestTimerEntity?) {
        if (!foreground || pendingStarts > 0 || finishing) return
        if (playingTimerId != null && (timer?.timerId != playingTimerId || timer?.status != "COMPLETED")) stopPlaying()
        val playing = playingTimerId != null
        if (shownTimer != timer || shownPlaying != playing || timer == null) {
            val name = timer?.let { timerOwner.exerciseName(it) }
            if (!foreground || pendingStarts > 0 || finishing || timer != timerOwner.state.value ||
                playing != (playingTimerId != null)
            ) return
            if (shownTimer != timer) {
                deadlineJob?.cancel()
                if (timer?.status == "RUNNING") deadlineJob = scheduleDeadline(RestTimerAlarmToken(timer))
            }
            shownTimer = timer
            shownExercise = name
            shownPlaying = playing
            if (timer != null && (timer.status == "RUNNING" || playing)) {
                notifications.publish(notifications.build(timer, name, playing))
            }
        }
        if (timer?.status != "RUNNING" && !playing) {
            foreground = false
            isRunning = false
            stopForeground(if (timer == null) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH)
            if (timer != null) notifications.publish(notifications.build(timer, shownExercise))
            stopSelfResult(latestStartId)
        }
    }

    private fun scheduleDeadline(token: RestTimerAlarmToken) = scope.launch {
        try {
            delay((token.deadlineElapsedRealtimeMs - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            // Handler delays use uptime. The backup alarm can wake us out of suspend.
            finish(token)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(TAG, "Could not complete rest timer", failure)
        }
    }

    private suspend fun finish(token: RestTimerAlarmToken) {
        if (finishing || !foreground) return
        finishing = true
        try {
            val completed = timerOwner.complete(token)
            val prefs = app.settings.restSignal.first()
            if (completed != null && prefs.mode != RestSignalMode.OFF && timerOwner.state.value == completed) {
                timerOwner.previewSignal.stop()
                playingTimerId = completed.timerId
                withContext(Dispatchers.IO) { player.play(prefs, completed.timerId) }
                signalJob = scope.launch {
                    delay(RestSignalPlayer.MAX_PLAYBACK_MS)
                    signalJob = null
                    stopPlaying()
                    render(timerOwner.state.value)
                }
            }
        } finally {
            finishing = false
            // This job can be the deadline job that render is about to replace.
            scope.launch { render(timerOwner.state.value) }
        }
    }

    private fun stopPlaying() {
        val id = playingTimerId ?: return
        signalJob?.cancel()
        signalJob = null
        playingTimerId = null
        player.stop(id)
    }

    override fun onDestroy() {
        isRunning = false
        scope.cancel()
        player.stop()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RestTimerService"
        @Volatile internal var isRunning = false
            private set

        internal fun requestStart(context: Context, alarm: RestTimerAlarmToken? = null): Boolean = try {
            val intent = Intent(context, RestTimerService::class.java)
            if (alarm != null) intent.putExtra(ALARM_REVISION, alarm.revision).putExtra(ALARM_TIMER_ID, alarm.timerId)
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (failure: RuntimeException) {
            Log.w(TAG, "Android deferred foreground timer start", failure)
            false
        }

        private const val ALARM_REVISION = "alarmRevision"
        private const val ALARM_TIMER_ID = "alarmTimerId"
    }
}
