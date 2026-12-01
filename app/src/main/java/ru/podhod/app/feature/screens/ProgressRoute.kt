package ru.podhod.app.feature.screens

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import ru.podhod.app.R
import ru.podhod.app.core.data.local.ExerciseHistoryCatalogRow
import ru.podhod.app.core.data.local.ExerciseHistoryEntry
import ru.podhod.app.core.data.local.FinishedSessionSummary
import ru.podhod.app.core.data.local.FinishedWorkoutDetails
import ru.podhod.app.core.data.local.HistoryRepository
import ru.podhod.app.core.data.local.OverviewAggregate
import ru.podhod.app.core.data.local.WorkoutFailure
import ru.podhod.app.core.data.local.WorkoutRepository
import ru.podhod.app.core.copy.CopyEvent
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val PROGRESS_PAGE_SIZE = 20
private const val PROGRESS_MAX_PAGE_SIZE = 100
private val PROGRESS_RU = Locale("ru", "RU")
private val PROGRESS_DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", PROGRESS_RU)
private val PROGRESS_TIME = DateTimeFormatter.ofPattern("HH:mm", PROGRESS_RU)
private val PROGRESS_SHORT_DATE = DateTimeFormatter.ofPattern("d.MM.yy", PROGRESS_RU)

@Composable
fun ProgressRoute(
    history: HistoryRepository,
    workouts: WorkoutRepository,
    onWorkoutStarted: () -> Unit,
    onMessage: (String) -> Unit,
    onEmotionEvent: (CopyEvent) -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }

    var state by remember { mutableStateOf(ProgressUiState(selectedMonth = YearMonth.from(today))) }
    var pageCount by remember { mutableStateOf(0) }
    var exerciseCatalog by remember { mutableStateOf<List<ExerciseHistoryCatalogRow>>(emptyList()) }
    var exerciseHistory by remember { mutableStateOf<ru.podhod.app.core.domain.ExerciseProgressHistory?>(null) }
    var exerciseRows by remember { mutableStateOf<List<ExerciseHistoryEntry>>(emptyList()) }
    var detail by remember { mutableStateOf<ProgressSessionDetail?>(null) }
    var busy by remember { mutableStateOf(false) }
    var selectedSessionId by remember { mutableStateOf<String?>(null) }

    val periodRange = remember(state.period, today) { progressRange(state.period, today, zone) }
    val historyRange = remember(state.selectedDate, state.period, today, zone) {
        state.selectedDate?.let { dateRange(it, zone) } ?: periodRange
    }
    val monthRange = remember(state.selectedMonth, zone) { monthRange(state.selectedMonth, zone) }

    LaunchedEffect(state.query, historyRange) {
        state = state.copy(isLoadingMore = true)
        try {
            val pageFlow = history.observeFinishedPage(
                query = state.query,
                startInclusiveEpochMs = historyRange.first,
                endExclusiveEpochMs = historyRange.second,
                limit = PROGRESS_PAGE_SIZE,
                offset = 0,
            )
            val countFlow = history.observeFinishedCount(state.query, historyRange.first, historyRange.second)
            pageFlow.combine(countFlow) { rows, count -> rows to count }.collect { (rows, count) ->
                pageCount = count
                state = state.copy(
                    sessions = rows.map { it.toUiSummary(zone, context) },
                    hasMoreSessions = count > rows.size,
                    isLoadingMore = false,
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state = state.copy(isLoadingMore = false)
            onMessage(resources.getString(R.string.save_error_message))
        }
    }

    LaunchedEffect(monthRange) {
        try {
            val dates = history.observeWorkoutDayCounts(monthRange.first, monthRange.second)
                .first()
                .mapNotNull { runCatching { LocalDate.parse(it.localDate) }.getOrNull() }
                .toSet()
            state = state.copy(calendarSessionDates = dates)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state = state.copy(calendarSessionDates = emptySet())
        }
    }

    LaunchedEffect(periodRange) {
        try {
            val overview = history.observeOverview(
                periodRange.first ?: Long.MIN_VALUE,
                periodRange.second ?: Long.MAX_VALUE,
            ).first()
            state = state.copy(overview = overview.toUiStats())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            state = state.copy(overview = ProgressOverviewStats())
        }
    }

    LaunchedEffect(state.query) {
        history.observeExerciseCatalog(state.query, limit = PROGRESS_MAX_PAGE_SIZE, offset = 0).collect { rows ->
            exerciseCatalog = rows
            if (state.selectedExerciseId == null || rows.none { it.exerciseId == state.selectedExerciseId }) {
                state = state.copy(selectedExerciseId = rows.firstOrNull()?.exerciseId)
            }
        }
    }

    LaunchedEffect(state.selectedExerciseId) {
        val id = state.selectedExerciseId
        if (id == null) {
            exerciseHistory = null
            exerciseRows = emptyList()
        } else {
            history.observeExerciseProgress(id).collect { exerciseHistory = it }
        }
    }

    LaunchedEffect(state.selectedExerciseId, periodRange) {
        val id = state.selectedExerciseId ?: return@LaunchedEffect
        history.observeExercisePage(
            id,
            startInclusiveEpochMs = periodRange.first,
            endExclusiveEpochMs = periodRange.second,
            limit = PROGRESS_MAX_PAGE_SIZE,
            offset = 0,
        ).collect { exerciseRows = it }
    }

    LaunchedEffect(state.sessions, exerciseCatalog, exerciseHistory, exerciseRows, state.period) {
        val selectedId = state.selectedExerciseId
        val catalogUi = exerciseCatalog.map { catalog ->
            val selected = catalog.exerciseId == selectedId
            val historyModel = exerciseHistory?.takeIf { selected && it.exerciseId == selectedId }
            val points = historyModel?.pointsNewestFirst.orEmpty().filter { periodRange.contains(it.startWallTimeEpochMs) }
            catalog.toExerciseUi(
                history = historyModel,
                points = points,
                entries = if (selected) exerciseRows else emptyList(),
                context = context,
                zone = zone,
            )
        }
        state = state.copy(exercises = catalogUi)
    }

    LaunchedEffect(selectedSessionId) {
        val sessionId = selectedSessionId ?: run { detail = null; return@LaunchedEffect }
        detail = null
        history.observeFinishedDetails(sessionId).collect { rows ->
            detail = rows?.toUiDetail(zone, context)
        }
    }

    val actions = ProgressActions(
        onPeriodSelected = { state = state.copy(period = it, selectedDate = null) },
        onMonthChanged = { state = state.copy(selectedMonth = it) },
        onDateSelected = { state = state.copy(selectedDate = it) },
        onQueryChanged = { state = state.copy(query = it) },
        onLoadMore = {
            if (!state.isLoadingMore && state.hasMoreSessions) {
                state = state.copy(isLoadingMore = true)
                scope.launch {
                    try {
                        val current = state.sessions
                        val more = history.observeFinishedPage(
                            state.query,
                            historyRange.first,
                            historyRange.second,
                            PROGRESS_PAGE_SIZE,
                            current.size,
                        ).first()
                        state = state.copy(
                            sessions = current + more.map { it.toUiSummary(zone, context) },
                            hasMoreSessions = current.size + more.size < pageCount,
                            isLoadingMore = false,
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        state = state.copy(isLoadingMore = false)
                        onMessage(resources.getString(R.string.save_error_message))
                    }
                }
            }
        },
        onExerciseSelected = { id ->
            state = state.copy(selectedExerciseId = id)
        },
        onOpenSession = { id -> selectedSessionId = id },
        onCloseSession = { selectedSessionId = null },
        onRepeatSession = { id ->
            if (!busy) {
                busy = true
                scope.launch {
                    try {
                        workouts.repeatSession(id)
                        onWorkoutStarted()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Throwable) {
                        onMessage(workoutFailureMessage(context, failure))
                    } finally {
                        busy = false
                    }
                }
            }
        },
        onEditSet = { setId, grams, reps, duration, kind ->
            runProgressWrite(scope, context, onMessage, busy, { busy = it }, afterSuccess = {
                onEmotionEvent(CopyEvent.SET_EDITED)
            }) {
                history.editFinishedSet(setId, grams, reps, duration, kind)
            }
        },
        onSaveNote = { id, note ->
            runProgressWrite(scope, context, onMessage, busy, { busy = it }) {
                history.updateFinishedNote(id, note)
            }
        },
        onDeleteSession = { id ->
            runProgressWrite(scope, context, onMessage, busy, { busy = it }) {
                history.deleteFinishedSession(id)
                selectedSessionId = null
            }
        },
    )

    ProgressScreen(
        state = state.copy(sessionDetail = detail?.takeIf { it.id == selectedSessionId }),
        actions = actions,
    )
}

private data class EpochRange(val first: Long?, val second: Long?)

private fun progressRange(period: ProgressPeriod, today: LocalDate, zone: ZoneId): EpochRange {
    if (period == ProgressPeriod.ALL) return EpochRange(Long.MIN_VALUE, Long.MAX_VALUE)
    val currentMonth = YearMonth.from(today)
    val firstMonth = when (period) {
        ProgressPeriod.MONTH -> currentMonth
        ProgressPeriod.THREE_MONTHS -> currentMonth.minusMonths(2)
        ProgressPeriod.YEAR -> currentMonth.minusMonths(11)
        ProgressPeriod.ALL -> currentMonth
    }
    val endMonth = currentMonth.plusMonths(1)
    return EpochRange(firstMonth.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(), endMonth.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli())
}

private fun monthRange(month: YearMonth, zone: ZoneId): Pair<Long, Long> =
    month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() to
        month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()

private fun dateRange(date: LocalDate, zone: ZoneId): EpochRange = EpochRange(
    date.atStartOfDay(zone).toInstant().toEpochMilli(),
    date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
)

private fun FinishedSessionSummary.toUiSummary(zone: ZoneId, context: Context): ProgressSessionSummary {
    val dateTime = Instant.ofEpochMilli(session.startWallTimeEpochMs).atZone(zone)
    val activeMs = session.finishTimeEpochMs?.minus(session.startWallTimeEpochMs)
        ?.minus(session.accumulatedPauseMs)
        ?.coerceAtLeast(0)
    return ProgressSessionSummary(
        id = session.sessionId,
        date = dateTime.toLocalDate(),
        dateLabel = dateTime.format(PROGRESS_DATE),
        timeLabel = dateTime.format(PROGRESS_TIME),
        stateLabel = context.getString(if (session.state == "COMPLETED") R.string.workout_finished else R.string.workout_finished_early),
        exerciseSummary = exerciseSummary,
        workSetCount = workSetCount,
        durationLabel = activeMs?.let { formatElapsed(context, it) },
    )
}

private fun OverviewAggregate.toUiStats() = ProgressOverviewStats(
    workoutCount = finishedWorkoutCount,
    workSetCount = workSetCount,
)

private fun ExerciseHistoryCatalogRow.toExerciseUi(
    history: ru.podhod.app.core.domain.ExerciseProgressHistory?,
    points: List<ru.podhod.app.core.domain.ExerciseProgressPoint>,
    entries: List<ExerciseHistoryEntry>,
    context: Context,
    zone: ZoneId,
): ProgressExerciseSummary {
    val mode = history?.measureMode ?: measureMode
    val weightRecord = history?.personalRecords?.maxWorkingWeightGrams
    val repsRecord = history?.personalRecords?.maxRepetitionsAtWeight?.maxByOrNull { it.repetitions }
    val bestReps = when (mode) {
        "WEIGHT_REPS" -> repsRecord?.let { context.getString(R.string.progress_best_reps_at_weight, it.repetitions, formatWeight(it.weightGrams)) }
        "REPS" -> history?.pointsNewestFirst.orEmpty().mapNotNull { it.metrics.maxWorkingRepetitions }.maxOrNull()?.toString()
        else -> null
    }
    val bestDuration = history?.pointsNewestFirst.orEmpty()
        .mapNotNull { it.metrics.maxWorkingDurationSec }
        .maxOrNull()?.let { context.getString(R.string.program_seconds_value, it) }
    val selectedPoints = points
    val chartPoints = selectedPoints.asReversed()
    val sessions = selectedPoints.map { point ->
        val dateTime = Instant.ofEpochMilli(point.startWallTimeEpochMs).atZone(zone)
        val elapsed = point.finishTimeEpochMs?.minus(point.startWallTimeEpochMs)?.coerceAtLeast(0)
        ProgressSessionSummary(
            id = point.sessionId,
            date = dateTime.toLocalDate(),
            dateLabel = dateTime.format(PROGRESS_DATE),
            timeLabel = dateTime.format(PROGRESS_TIME),
            stateLabel = context.getString(if (point.sessionState == "COMPLETED") R.string.workout_finished else R.string.workout_finished_early),
            exerciseSummary = exerciseName,
            workSetCount = point.metrics.workingSetCount,
            durationLabel = elapsed?.let { formatElapsed(context, it) },
        )
    }
    return ProgressExerciseSummary(
        id = exerciseId,
        name = exerciseName,
        measurementLabel = when (mode) {
            "REPS" -> context.getString(R.string.progress_measure_reps)
            "DURATION" -> context.getString(R.string.progress_measure_duration)
            else -> context.getString(R.string.progress_measure_weight_reps)
        },
        bestWeightLabel = weightRecord?.let { context.getString(R.string.progress_weight_value, formatWeight(it)) },
        bestRepsLabel = bestReps,
        bestDurationLabel = bestDuration,
        lastPerformedLabel = points.firstOrNull()?.startWallTimeEpochMs?.let {
            Instant.ofEpochMilli(it).atZone(zone).format(PROGRESS_DATE)
        },
        weightPoints = chartPoints.mapNotNull { point ->
            point.metrics.bestWorkingSet?.weightGrams?.let { weight ->
                ProgressChartPoint(point.sessionId, Instant.ofEpochMilli(point.startWallTimeEpochMs).atZone(zone).format(PROGRESS_SHORT_DATE), weight / 1000f)
            }
        },
        repsPoints = chartPoints.mapNotNull { point ->
            point.metrics.maxWorkingRepetitions?.let { reps ->
                ProgressChartPoint(point.sessionId, Instant.ofEpochMilli(point.startWallTimeEpochMs).atZone(zone).format(PROGRESS_SHORT_DATE), reps.toFloat())
            }
        },
        volumePoints = chartPoints.mapNotNull { point ->
            point.metrics.workingVolumeGramReps?.let { volume ->
                ProgressChartPoint(point.sessionId, Instant.ofEpochMilli(point.startWallTimeEpochMs).atZone(zone).format(PROGRESS_SHORT_DATE), volumeKilogramRepetitions(volume))
            }
        },
        durationPoints = chartPoints.mapNotNull { point ->
            point.metrics.maxWorkingDurationSec?.let { seconds ->
                ProgressChartPoint(point.sessionId, Instant.ofEpochMilli(point.startWallTimeEpochMs).atZone(zone).format(PROGRESS_SHORT_DATE), seconds.toFloat())
            }
        },
        sessions = if (selectedPoints.isNotEmpty()) sessions else entries.map { it.toUiSummary(zone, context) },
    )
}

private fun ExerciseHistoryEntry.toUiSummary(zone: ZoneId, context: Context): ProgressSessionSummary {
    val dateTime = Instant.ofEpochMilli(session.startWallTimeEpochMs).atZone(zone)
    return ProgressSessionSummary(
        id = session.sessionId,
        date = dateTime.toLocalDate(),
        dateLabel = dateTime.format(PROGRESS_DATE),
        timeLabel = dateTime.format(PROGRESS_TIME),
        stateLabel = context.getString(if (session.state == "COMPLETED") R.string.workout_finished else R.string.workout_finished_early),
        exerciseSummary = exercise.snapshotName,
        workSetCount = sets.count { it.kind == "WORK" },
        durationLabel = session.finishTimeEpochMs?.minus(session.startWallTimeEpochMs)?.coerceAtLeast(0)?.let { formatElapsed(context, it) },
    )
}

private fun FinishedWorkoutDetails.toUiDetail(zone: ZoneId, context: Context): ProgressSessionDetail {
    val start = Instant.ofEpochMilli(session.startWallTimeEpochMs).atZone(zone)
    val elapsedMs = session.finishTimeEpochMs?.minus(session.startWallTimeEpochMs)
        ?.minus(session.accumulatedPauseMs)?.coerceAtLeast(0)
    return ProgressSessionDetail(
        id = session.sessionId,
        dateLabel = start.format(PROGRESS_DATE) + " · " + start.format(PROGRESS_TIME),
        stateLabel = context.getString(if (session.state == "COMPLETED") R.string.workout_finished else R.string.workout_finished_early),
        durationLabel = elapsedMs?.let { formatElapsed(context, it) },
        note = session.note,
        exercises = exercises.map { row ->
            val grouped = row.sets.sortedBy { it.orderIndex }
            val perKind = mutableMapOf<String, Int>()
            ProgressExerciseInSessionUi(
                name = row.exercise.snapshotName,
                sets = grouped.map { set ->
                    val kindIndex = perKind.getOrDefault(set.kind, 0) + 1
                    perKind[set.kind] = kindIndex
                    val label = context.getString(if (set.kind == "WARMUP") R.string.progress_warmup_set_label else R.string.progress_work_set_label, kindIndex)
                    ProgressSetUi(
                        setId = set.setId,
                        label = label,
                        value = formatSet(context, row.exercise.snapshotMeasurement, set.weightGrams, set.reps, set.durationSec),
                        weightGrams = set.weightGrams,
                        reps = set.reps,
                        durationSec = set.durationSec,
                        kind = set.kind,
                    )
                },
            )
        },
    )
}

private fun runProgressWrite(
    scope: kotlinx.coroutines.CoroutineScope,
    context: Context,
    onMessage: (String) -> Unit,
    busy: Boolean,
    setBusy: (Boolean) -> Unit,
    afterSuccess: () -> Unit = {},
    action: suspend () -> Unit,
) {
    if (busy) return
    setBusy(true)
    scope.launch {
        try {
            action()
            afterSuccess()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            onMessage(workoutFailureMessage(context, failure))
        } finally {
            setBusy(false)
        }
    }
}

private fun workoutFailureMessage(context: Context, failure: Throwable): String =
    when (failure) {
        is WorkoutFailure -> context.getString(failure.messageRes)
        else -> context.getString(R.string.save_error_message)
    }

private fun formatWeight(grams: Int): String = BigDecimal(grams)
    .divide(BigDecimal(1_000), 2, RoundingMode.HALF_UP)
    .stripTrailingZeros()
    .toPlainString()
    .replace('.', ',')

internal fun formatSet(context: Context, mode: String, grams: Int?, reps: Int?, durationSec: Int?): String = when (mode) {
    "DURATION" -> durationSec?.let { context.getString(R.string.progress_format_seconds, it) } ?: "—"
    "REPS" -> reps?.let { context.getString(R.string.progress_format_repetitions, it) } ?: "—"
    else -> if (grams != null && reps != null) context.getString(R.string.progress_format_weight_reps, formatWeight(grams), reps) else "—"
}

internal fun formatElapsed(context: Context, milliseconds: Long): String {
    val totalMinutes = milliseconds / 60_000
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) context.getString(R.string.progress_elapsed_hours_minutes, hours, minutes)
    else context.getString(R.string.progress_elapsed_minutes, minutes)
}

internal fun volumeKilogramRepetitions(gramReps: Long): Float = gramReps / 1_000f

internal fun formatVolume(gramReps: Long): String = BigDecimal(gramReps)
    .divide(BigDecimal(1_000), 2, RoundingMode.HALF_UP)
    .stripTrailingZeros()
    .toPlainString()
    .replace('.', ',')

private fun EpochRange.contains(epochMillis: Long): Boolean =
    (first == null || epochMillis >= first) && (second == null || epochMillis < second)
