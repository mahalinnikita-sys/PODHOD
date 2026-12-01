package ru.podhod.app.core.timer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.podhod.app.core.data.local.RestTimerEntity

class RestTimerAlarmPolicyTest {
    @Test
    fun currentRunningTimerIsDeliveredAtOrAfterItsDeadline() {
        val timer = timer()
        val token = timer.toToken()

        assertFalse(RestTimerAlarmPolicy.isDue(timer, token, nowElapsedRealtimeMs = 9_999))
        assertTrue(RestTimerAlarmPolicy.isDue(timer, token, nowElapsedRealtimeMs = 10_000))
        assertTrue(RestTimerAlarmPolicy.isDue(timer, token, nowElapsedRealtimeMs = 12_000))
    }

    @Test
    fun oldRevisionIsRejectedAfterTimerWasReplacedOrAdjusted() {
        val scheduled = timer(revision = 2)
        val current = scheduled.copy(revision = 3, deadlineElapsedRealtimeMs = 15_000)

        assertFalse(RestTimerAlarmPolicy.isDue(current, scheduled.toToken(), nowElapsedRealtimeMs = 20_000))
        assertFalse(RestTimerAlarmPolicy.shouldReschedule(current, scheduled.toToken(), nowElapsedRealtimeMs = 12_000))
    }

    @Test
    fun changedDeadlineIsRejectedEvenIfRevisionWasNotAdvanced() {
        val scheduled = timer()
        val current = scheduled.copy(deadlineElapsedRealtimeMs = 15_000)

        assertFalse(RestTimerAlarmPolicy.isDue(current, scheduled.toToken(), nowElapsedRealtimeMs = 20_000))
    }

    @Test
    fun pausedOrMissingTimerCannotBeDelivered() {
        val scheduled = timer()
        val paused = scheduled.copy(status = "PAUSED")

        assertFalse(RestTimerAlarmPolicy.isDue(paused, scheduled.toToken(), nowElapsedRealtimeMs = 20_000))
    }

    @Test
    fun matchingEarlyAlarmIsRescheduledAgainstThePersistedDeadline() {
        val timer = timer()

        assertTrue(RestTimerAlarmPolicy.shouldReschedule(timer, timer.toToken(), nowElapsedRealtimeMs = 9_999))
        assertFalse(RestTimerAlarmPolicy.shouldReschedule(timer, timer.toToken(), nowElapsedRealtimeMs = 10_000))
    }

    private fun timer(
        revision: Int = 2,
        status: String = "RUNNING",
        deadlineElapsedRealtimeMs: Long = 10_000,
    ) = RestTimerEntity(
        timerId = "timer-1",
        sessionId = "session-1",
        status = status,
        durationSec = 120,
        remainingSec = 120,
        startElapsedRealtimeMs = 0,
        deadlineElapsedRealtimeMs = deadlineElapsedRealtimeMs,
        deadlineWallTimeEpochMs = 120_000,
        revision = revision,
    )

    private fun RestTimerEntity.toToken() = RestTimerAlarmToken(
        timerId = timerId,
        sessionId = sessionId,
        revision = revision,
        deadlineElapsedRealtimeMs = deadlineElapsedRealtimeMs,
    )
}
