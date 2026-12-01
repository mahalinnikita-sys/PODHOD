package ru.podhod.app.core.timer

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import ru.podhod.app.MainActivity
import ru.podhod.app.R
import ru.podhod.app.core.data.local.RestTimerEntity

internal class RestTimerNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun build(timer: RestTimerEntity?, exerciseName: String? = null, playing: Boolean = false): Notification {
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL, context.getString(R.string.rest_notification_title), NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setSound(null, null)
            enableVibration(false)
        })
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).setAction(ACTION_OPEN)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val completed = timer?.status == "COMPLETED"
        val running = timer?.status == "RUNNING"
        val paused = timer?.status == "PAUSED"
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(context.getString(when {
                completed -> R.string.rest_timer_done_title
                paused -> R.string.rest_notification_paused
                else -> R.string.rest_notification_title
            }))
            .setContentText(if (completed) context.getString(R.string.rest_timer_done_message) else exerciseName)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setOngoing(running || playing)
            .setAutoCancel(completed && !playing)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        if (timer != null) {
            if (running || paused) builder.action(timer, RestTimerAction.ADD_30, R.string.rest_timer_plus_30)
            if (running) {
                val remaining = (timer.deadlineElapsedRealtimeMs - SystemClock.elapsedRealtime()).coerceAtLeast(0)
                builder.setWhen(System.currentTimeMillis() + remaining).setShowWhen(true)
                    .setUsesChronometer(true).setChronometerCountDown(true)
                builder.action(timer, RestTimerAction.PAUSE, R.string.rest_timer_pause)
            } else if (paused) {
                val seconds = timer.remainingSec
                builder.setSubText(context.getString(R.string.rest_timer_value, seconds / 60, seconds % 60))
                builder.action(timer, RestTimerAction.RESUME, R.string.rest_timer_resume)
            }
            if (running || paused) builder.action(timer, RestTimerAction.SKIP, R.string.rest_timer_skip)
            if (playing) builder.action(timer, RestTimerAction.STOP_SIGNAL, R.string.settings_stop_signal)
        }
        return builder.build()
    }

    private fun NotificationCompat.Builder.action(timer: RestTimerEntity, action: RestTimerAction, label: Int) {
        val data = Uri.Builder().scheme("podhod").authority("rest-control")
            .appendPath(timer.timerId).appendPath(timer.revision.toString()).appendPath(action.name).build()
        val command = PendingIntent.getForegroundService(
            context, 0, Intent(context, RestTimerService::class.java).setData(data),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        addAction(0, context.getString(label), command)
    }

    @SuppressLint("MissingPermission") // The platform suppresses updates if notification permission is denied.
    fun publish(notification: Notification) = manager.notify(ID, notification)

    fun cancel() = manager.cancel(ID)

    companion object {
        const val ID = 52189
        const val CHANNEL = "rest_timer_status_v3"
        const val ACTION_OPEN = "ru.podhod.app.action.OPEN_REST"
    }
}
