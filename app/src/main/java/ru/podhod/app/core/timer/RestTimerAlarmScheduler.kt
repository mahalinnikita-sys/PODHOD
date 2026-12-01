package ru.podhod.app.core.timer

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

internal class RestTimerAlarmScheduler(private val context: Context) {
    private val alarms get() = context.getSystemService(AlarmManager::class.java)
    private val notifications get() = context.getSystemService(NotificationManager::class.java)

    fun canScheduleExact(): Boolean = alarms?.let { Build.VERSION.SDK_INT < 31 || it.canScheduleExactAlarms() } == true

    fun schedule(token: RestTimerAlarmToken, exact: Boolean) {
        val manager = alarms ?: return
        val operation = pending(token, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        val whenElapsed = token.deadlineElapsedRealtimeMs.coerceAtLeast(SystemClock.elapsedRealtime())
        if (exact) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, whenElapsed, operation)
                return
            } catch (failure: SecurityException) {
                Log.w("RestAlarm", "Exact alarm access changed; using inexact delivery", failure)
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, whenElapsed, operation)
    }

    fun cancel(token: RestTimerAlarmToken) {
        pending(token, PendingIntent.FLAG_NO_CREATE)?.let {
            alarms?.cancel(it)
            it.cancel()
        }
    }

    private fun pending(token: RestTimerAlarmToken, flag: Int): PendingIntent? {
        // Generation in Intent.data makes the old PendingIntent immutable even during a reschedule.
        val intent = Intent(context, RestTimerAlarmReceiver::class.java).setAction(ACTION)
            .setData(Uri.Builder().scheme("podhod").authority("rest-alarm")
                .appendPath(token.sessionId).appendPath(token.timerId).appendPath(token.revision.toString())
                .appendPath(token.deadlineElapsedRealtimeMs.toString()).build())
        return PendingIntent.getBroadcast(context, 0, intent, flag or PendingIntent.FLAG_IMMUTABLE)
    }

    fun notificationsAllowed(): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            notifications?.getNotificationChannel(RestTimerNotifications.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    companion object {
        const val ACTION = "ru.podhod.app.action.REST_TIMER_ALARM_V2"

        fun read(intent: Intent): RestTimerAlarmToken? {
            if (intent.action != ACTION) return null
            val uri = intent.data?.takeIf { it.scheme == "podhod" && it.authority == "rest-alarm" } ?: return null
            val parts = uri.pathSegments
            if (parts.size != 4) return null
            return RestTimerAlarmToken(parts[1], parts[0], parts[2].toIntOrNull() ?: return null, parts[3].toLongOrNull() ?: return null)
        }
    }
}
