package ru.podhod.app.core.data.local

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.podhod.app.core.timer.RestTimerAlarmToken

@RunWith(AndroidJUnit4::class)
class RestTimerCompletionTest {
    @Test fun restSurvivesSameBootColdStartAndCompletesExactlyOnce() = runBlocking {
        testDatabase { db, repository, sessionId, _ ->
            val token = RestTimerAlarmToken(checkNotNull(db.restTimerDao().getForSession(sessionId)))
            val reopened = WorkoutRepository(db, "42")
            reopened.recoverAfterProcessDeath(now = 2_000_000, elapsedRealtimeMs = 30_000)
            assertEquals("ACTIVE", db.workoutSessionDao().getOpenSession()?.state)
            val results = coroutineScope {
                List(2) { async { reopened.completeRestTimerIfDue(token, nowElapsed = 61_000) } }.awaitAll()
            }
            assertEquals(1, results.count { it })
            assertEquals("COMPLETED", db.restTimerDao().getForSession(sessionId)?.status)
        }
    }

    @Test fun pauseAdjustmentSkipAndEndingInvalidateScheduledGenerations() = runBlocking {
        testDatabase { db, repository, sessionId, exerciseId ->
            suspend fun timer() = checkNotNull(db.restTimerDao().getForSession(sessionId))
            val original = RestTimerAlarmToken(timer())
            repository.adjustRestTimer(sessionId, 30, nowWall = 1_002_000, nowElapsed = 3_000)
            val extended = RestTimerAlarmToken(timer())
            assertEquals(91_000L, extended.deadlineElapsedRealtimeMs)
            assertEquals(88, timer().durationSec)
            assertFalse(repository.completeRestTimerIfDue(original, nowElapsed = 91_000))
            repository.adjustRestTimer(sessionId, -30, nowWall = 1_002_000, nowElapsed = 3_000)
            val shortened = RestTimerAlarmToken(timer())
            assertEquals(61_000L, shortened.deadlineElapsedRealtimeMs)
            repository.pause(sessionId, now = 1_004_000, elapsedRealtimeMs = 5_000)
            assertFalse(repository.completeRestTimerIfDue(shortened, nowElapsed = 62_000))
            repository.resume(sessionId, now = 1_010_000, elapsedRealtimeMs = 11_000)
            val resumed = RestTimerAlarmToken(timer())
            assertEquals(67_000L, resumed.deadlineElapsedRealtimeMs)
            repository.skipRestTimer(sessionId)
            assertFalse(repository.completeRestTimerIfDue(resumed, nowElapsed = 67_000))
            repository.recordMeasuredSet(exerciseId, "second", 2_500, 8, null, now = 1_020_000, elapsedRealtimeMs = 21_000, defaultRestSec = 60)
            val next = RestTimerAlarmToken(timer())
            assertNotEquals(original.timerId, next.timerId)
            repository.end(sessionId, now = 1_021_000)
            assertNull(db.restTimerDao().getForSession(sessionId))
            assertFalse(repository.completeRestTimerIfDue(next, nowElapsed = 100_000))
        }
    }

    @Test fun oldBootDoesNotKeepRunningElapsedDeadline() = runBlocking {
        testDatabase { db, _, sessionId, _ ->
            val stale = RestTimerAlarmToken(checkNotNull(db.restTimerDao().getForSession(sessionId)))
            val nextBoot = WorkoutRepository(db, "43")
            nextBoot.recoverAfterProcessDeath(now = 1_002_000, elapsedRealtimeMs = 3_000)
            assertEquals("PAUSED", db.workoutSessionDao().getOpenSession()?.state)
            assertEquals("PAUSED", db.restTimerDao().getForSession(sessionId)?.status)
            assertFalse(nextBoot.completeRestTimerIfDue(stale, nowElapsed = 90_000))
        }
    }

    @Test fun pausedRestRemainsAvailableForResumeAfterRestartOnSameBoot() = runBlocking {
        testDatabase { db, repository, sessionId, _ ->
            repository.pauseRestTimer(sessionId, nowWall = 1_005_000, nowElapsed = 6_000)
            val paused = checkNotNull(db.restTimerDao().getForSession(sessionId))
            val reopened = WorkoutRepository(db, "42")
            reopened.recoverAfterProcessDeath(now = 1_010_000, elapsedRealtimeMs = 11_000)
            assertEquals("ACTIVE", db.workoutSessionDao().getOpenSession()?.state)
            assertEquals(paused, db.restTimerDao().getOpenTimer())
            reopened.resumeRestTimer(sessionId, nowWall = 1_010_000, nowElapsed = 11_000)
            assertEquals("RUNNING", db.restTimerDao().getOpenTimer()?.status)
        }
    }

    private suspend fun testDatabase(
        check: suspend (PodhodDatabase, WorkoutRepository, String, String) -> Unit,
    ) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, PodhodDatabase::class.java).build()
        try {
            val repository = WorkoutRepository(db, "42")
            val sessionId = repository.startFree(999_000)
            val exerciseId = repository.addExercise("Тяга", sessionId, 999_500)
            repository.recordMeasuredSet(exerciseId, "first", 2_500, 8, null, now = 1_000_000, elapsedRealtimeMs = 1_000, defaultRestSec = 60)
            check(db, repository, sessionId, exerciseId)
        } finally {
            db.close()
        }
    }
}
