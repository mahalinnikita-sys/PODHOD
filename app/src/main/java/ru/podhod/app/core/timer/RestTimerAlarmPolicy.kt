package ru.podhod.app.core.timer

import ru.podhod.app.core.data.local.RestTimerEntity

data class RestTimerAlarmToken(
    val timerId: String,
    val sessionId: String,
    val revision: Int,
    val deadlineElapsedRealtimeMs: Long,
) {
    constructor(timer: RestTimerEntity) : this(timer.timerId, timer.sessionId, timer.revision, timer.deadlineElapsedRealtimeMs)

    fun matches(timer: RestTimerEntity): Boolean =
        timer.timerId == timerId &&
            timer.sessionId == sessionId &&
            timer.revision == revision &&
            timer.status == "RUNNING" &&
            timer.deadlineElapsedRealtimeMs == deadlineElapsedRealtimeMs
}
internal object RestTimerAlarmPolicy {
    fun isDue(timer: RestTimerEntity, token: RestTimerAlarmToken, nowElapsedRealtimeMs: Long): Boolean =
        token.matches(timer) && nowElapsedRealtimeMs >= timer.deadlineElapsedRealtimeMs

    fun shouldReschedule(timer: RestTimerEntity, token: RestTimerAlarmToken, nowElapsedRealtimeMs: Long): Boolean =
        token.matches(timer) && nowElapsedRealtimeMs < timer.deadlineElapsedRealtimeMs
}
