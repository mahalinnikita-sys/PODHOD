package ru.podhod.app.core.timer

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import android.os.PowerManager
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.podhod.app.core.data.local.PodhodApplication

class RestTimerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? PodhodApplication ?: return
        val permissionChanged = intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        val token = RestTimerAlarmScheduler.read(intent)
        if (!permissionChanged && token == null) return
        val result = goAsync()
        val wakeLock = if (token == null) null else runCatching {
            context.getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PODHOD:rest-signal")
                ?.apply { acquire(9_000L) }
        }.getOrNull()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeout(8_500L) {
                    app.awaitRecovery()
                    if (permissionChanged) app.restTimers.refresh(force = true)
                    else if (token != null) app.restTimers.onAlarm(token)
                }
            } catch (failure: Exception) {
                Log.w("RestAlarm", "Could not finish rest timer", failure)
            } finally {
                try { if (wakeLock?.isHeld == true) wakeLock.release() } finally { result.finish() }
            }
        }
    }
}
