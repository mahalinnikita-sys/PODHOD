package ru.podhod.app.core.data.local

import android.app.Notification
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.R
import ru.podhod.app.core.timer.RestTimerNotifications

@RunWith(AndroidJUnit4::class)
class RestTimerNotificationTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val notifications get() = RestTimerNotifications(context)

    @Test fun countdownUsesSystemClockAndSilentStateSpecificActions() {
        val timer = RestTimerEntity("timer", "session", "RUNNING", 90, 90, SystemClock.elapsedRealtime(),
            SystemClock.elapsedRealtime() + 90_000, System.currentTimeMillis() + 90_000)
        val running = notifications.build(timer, "Bench press")
        assertTrue(running.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertTrue(running.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(running.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        assertEquals("Bench press", running.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertActions(running, R.string.rest_timer_plus_30, R.string.rest_timer_pause, R.string.rest_timer_skip)
        assertActions(notifications.build(timer.copy(status = "PAUSED")), R.string.rest_timer_plus_30,
            R.string.rest_timer_resume, R.string.rest_timer_skip)
        val completed = timer.copy(status = "COMPLETED")
        assertActions(notifications.build(completed, playing = true), R.string.settings_stop_signal)
        assertActions(notifications.build(completed))
        assertFalse(notifications.build(completed).flags and Notification.FLAG_ONGOING_EVENT != 0)
    }

    private fun assertActions(notification: Notification, vararg labels: Int) {
        assertEquals(labels.map { context.getString(it) }, notification.actions.orEmpty().map { it.title.toString() })
    }
}
