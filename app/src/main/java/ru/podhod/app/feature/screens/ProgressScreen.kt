package ru.podhod.app.feature.screens

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import ru.podhod.app.core.design.CompactSearchField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.podhod.app.R
import ru.podhod.app.core.design.OutlinedNumberInput
import ru.podhod.app.core.design.dismissInputOnBackgroundTap
import ru.podhod.app.core.design.rememberInputDismissal
import ru.podhod.app.core.design.podhodFilterChipColors
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

enum class ProgressSection { OVERVIEW, HISTORY, EXERCISES }
enum class ProgressPeriod { MONTH, THREE_MONTHS, YEAR, ALL }
enum class ProgressMetric { WEIGHT, REPS, VOLUME, DURATION }

data class ProgressChartPoint(
    val sessionId: String,
    val dateLabel: String,
    val value: Float,
)

data class ProgressOverviewStats(
    val workoutCount: Int = 0,
    val workSetCount: Int = 0,
)

data class ProgressSessionSummary(
    val id: String,
    val date: LocalDate,
    val dateLabel: String,
    val timeLabel: String? = null,
    val stateLabel: String,
    val exerciseSummary: String,
    val workSetCount: Int,
    val durationLabel: String? = null,
)

data class ProgressSetUi(
    val setId: String,
    val label: String,
    val value: String,
    val weightGrams: Int? = null,
    val reps: Int? = null,
    val durationSec: Int? = null,
    val kind: String = "WORK",
) {
    val isWarmup: Boolean get() = kind == "WARMUP"
}

data class ProgressExerciseInSessionUi(
    val name: String,
    val sets: List<ProgressSetUi>,
)

data class ProgressSessionDetail(
    val id: String,
    val dateLabel: String,
    val stateLabel: String,
    val durationLabel: String? = null,
    val note: String? = null,
    val exercises: List<ProgressExerciseInSessionUi> = emptyList(),
)

data class ProgressExerciseSummary(
    val id: String,
    val name: String,
    val measurementLabel: String,
    val bestWeightLabel: String? = null,
    val bestRepsLabel: String? = null,
    val bestDurationLabel: String? = null,
    val lastPerformedLabel: String? = null,
    val weightPoints: List<ProgressChartPoint> = emptyList(),
    val repsPoints: List<ProgressChartPoint> = emptyList(),
    val volumePoints: List<ProgressChartPoint> = emptyList(),
    val durationPoints: List<ProgressChartPoint> = emptyList(),
    val sessions: List<ProgressSessionSummary> = emptyList(),
)

data class ProgressUiState(
    val period: ProgressPeriod = ProgressPeriod.MONTH,
    val selectedMonth: YearMonth = YearMonth.now(),
    /** Dates for the whole visible month, independent from paged session rows. */
    val calendarSessionDates: Set<LocalDate> = emptySet(),
    val selectedDate: LocalDate? = null,
    val query: String = "",
    val sessions: List<ProgressSessionSummary> = emptyList(),
    val hasMoreSessions: Boolean = false,
    val isLoadingMore: Boolean = false,
    val overview: ProgressOverviewStats = ProgressOverviewStats(),
    val exercises: List<ProgressExerciseSummary> = emptyList(),
    val selectedExerciseId: String? = null,
    val sessionDetail: ProgressSessionDetail? = null,
)

data class ProgressActions(
    val onPeriodSelected: (ProgressPeriod) -> Unit = {},
    val onMonthChanged: (YearMonth) -> Unit = {},
    val onDateSelected: (LocalDate?) -> Unit = {},
    val onQueryChanged: (String) -> Unit = {},
    val onLoadMore: () -> Unit = {},
    val onExerciseSelected: (String) -> Unit = {},
    val onOpenSession: (String) -> Unit = {},
    val onCloseSession: () -> Unit = {},
    val onRepeatSession: (String) -> Unit = {},
    val onEditSet: (setId: String, weightGrams: Int?, reps: Int?, durationSec: Int?, kind: String) -> Unit = { _, _, _, _, _ -> },
    val onSaveNote: (String, String) -> Unit = { _, _ -> },
    val onDeleteSession: (String) -> Unit = {},
)

@Composable
fun ProgressScreen(
    state: ProgressUiState,
    actions: ProgressActions,
    modifier: Modifier = Modifier,
) {
    var section by remember { mutableStateOf(ProgressSection.OVERVIEW) }
    var metric by remember { mutableStateOf(ProgressMetric.WEIGHT) }
    var selectedSessionId by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    var showNoteEditor by remember { mutableStateOf(false) }
    var setBeingEdited by remember { mutableStateOf<ProgressSetUi?>(null) }
    var noteDraft by remember(state.sessionDetail?.id, state.sessionDetail?.note) {
        mutableStateOf(state.sessionDetail?.note.orEmpty())
    }

    val detail = state.sessionDetail?.takeIf { it.id == selectedSessionId }
    val contentScrollState = rememberScrollState()
    val sectionScrollState = rememberScrollState()
    val selectedExercise = state.exercises.firstOrNull { it.id == state.selectedExerciseId }
        ?: state.exercises.firstOrNull()
    val exercisePoints = when (metric) {
        ProgressMetric.WEIGHT -> selectedExercise?.weightPoints.orEmpty()
        ProgressMetric.REPS -> selectedExercise?.repsPoints.orEmpty()
        ProgressMetric.VOLUME -> selectedExercise?.volumePoints.orEmpty()
        ProgressMetric.DURATION -> selectedExercise?.durationPoints.orEmpty()
    }
    LaunchedEffect(detail?.id) {
        if (detail != null) {
            if (ValueAnimator.areAnimatorsEnabled()) contentScrollState.animateScrollTo(0)
            else contentScrollState.scrollTo(0)
        }
    }
    LaunchedEffect(section, sectionScrollState.maxValue) {
        sectionScrollState.scrollTo(if (section == ProgressSection.OVERVIEW) 0 else sectionScrollState.maxValue)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(contentScrollState)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = stringResource(R.string.progress_title),
            modifier = Modifier.testTag("progress-screen-title"),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(sectionScrollState).padding(end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ProgressSection.entries.forEach { item ->
                FilterChip(
                    selected = section == item,
                    onClick = { section = item },
                    modifier = Modifier.testTag("progress-tab-${item.name}"),
                    label = { Text(stringResource(item.labelResource()), maxLines = 1) },
                    colors = podhodFilterChipColors(),
                )
            }
        }

        PeriodPicker(state.period) { period ->
            section = ProgressSection.EXERCISES
            actions.onPeriodSelected(period)
        }

        detail?.let { sessionDetail ->
            SessionDetailCard(
                detail = sessionDetail,
                onClose = { selectedSessionId = null; actions.onCloseSession() },
                onRepeat = { actions.onRepeatSession(sessionDetail.id) },
                onEditSet = { setBeingEdited = it },
                onNote = { noteDraft = sessionDetail.note.orEmpty(); showNoteEditor = true },
                onDelete = { showDeleteConfirmation = true },
            )
        }
        if (selectedSessionId != null && detail == null) {
            EmptyProgressCard(
                modifier = Modifier.testTag("progress-session-loading"),
                message = stringResource(R.string.progress_loading_details),
            )
        }

        when (section) {
            ProgressSection.OVERVIEW -> {
                OverviewSection(
                    state = state,
                    onSessionSelected = { id -> selectedSessionId = id; actions.onOpenSession(id) },
                    onDateSelected = actions.onDateSelected,
                    onMonthChanged = actions.onMonthChanged,
                )
            }
            ProgressSection.HISTORY -> HistorySection(
                state = state,
                actions = actions,
                onOpenSession = { id -> selectedSessionId = id; actions.onOpenSession(id) },
            )
            ProgressSection.EXERCISES -> ExercisesSection(
                exercises = state.exercises,
                selectedExercise = selectedExercise,
                metric = metric,
                points = exercisePoints,
                onExerciseSelected = actions.onExerciseSelected,
                onMetricSelected = { metric = it },
                onPointSelected = { id -> selectedSessionId = id; actions.onOpenSession(id) },
                onOpenSession = { id -> selectedSessionId = id; actions.onOpenSession(id) },
            )
        }

    }

    if (showDeleteConfirmation && selectedSessionId != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = false },
            title = { Text(stringResource(R.string.progress_delete_title)) },
            text = { Text(stringResource(R.string.progress_delete_confirmation)) },
            confirmButton = {
                FilledTonalButton(
                    modifier = Modifier.testTag("progress-delete-confirm"),
                    onClick = {
                        actions.onDeleteSession(selectedSessionId!!)
                        showDeleteConfirmation = false
                        selectedSessionId = null
                    },
                ) { Text(stringResource(R.string.progress_delete)) }
            },
            dismissButton = {
                FilledTonalButton(onClick = { showDeleteConfirmation = false }) {
                    Text(stringResource(R.string.dialog_close))
                }
            },
        )
    }

    if (showNoteEditor && selectedSessionId != null) {
        AlertDialog(
            onDismissRequest = { showNoteEditor = false },
            title = { Text(stringResource(R.string.progress_note_title)) },
            text = {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    label = { Text(stringResource(R.string.progress_note_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                )
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        actions.onSaveNote(selectedSessionId!!, noteDraft.trim())
                        showNoteEditor = false
                    },
                ) { Text(stringResource(R.string.program_save)) }
            },
            dismissButton = {
                FilledTonalButton(onClick = { showNoteEditor = false }) { Text(stringResource(R.string.dialog_close)) }
            },
        )
    }

    setBeingEdited?.let { set ->
        ProgressEditSetDialog(
            set = set,
            onDismiss = { setBeingEdited = null },
            onSave = { weightGrams, reps, durationSec, kind ->
                actions.onEditSet(set.setId, weightGrams, reps, durationSec, kind)
                setBeingEdited = null
            },
        )
    }
}

@Composable
private fun OverviewSection(
    state: ProgressUiState,
    onSessionSelected: (String) -> Unit,
    onDateSelected: (LocalDate?) -> Unit,
    onMonthChanged: (YearMonth) -> Unit,
) {
    if (state.overview.workoutCount == 0) {
        EmptyProgressCard(
            modifier = Modifier.testTag("progress-empty-state"),
            message = stringResource(R.string.progress_empty_overview),
        )
        return
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.progress_overview_heading), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.progress_workout_count, state.overview.workoutCount))
            Text(stringResource(R.string.progress_work_set_count, state.overview.workSetCount))
        }
    }
    HistoryCalendar(
        month = state.selectedMonth,
        sessionDates = state.calendarSessionDates.ifEmpty { state.sessions.map { it.date }.toSet() },
        selectedDate = state.selectedDate,
        onMonthChanged = onMonthChanged,
        onDateSelected = onDateSelected,
    )
    state.sessions.take(3).forEach { session ->
        SessionRow(session = session, onOpen = { onSessionSelected(session.id) })
    }
}

@Composable
private fun HistorySection(
    state: ProgressUiState,
    actions: ProgressActions,
    onOpenSession: (String) -> Unit,
) {
    HistoryCalendar(
        month = state.selectedMonth,
        sessionDates = state.calendarSessionDates.ifEmpty { state.sessions.map { it.date }.toSet() },
        selectedDate = state.selectedDate,
        onMonthChanged = actions.onMonthChanged,
        onDateSelected = actions.onDateSelected,
    )
    CompactSearchField(
        value = state.query,
        onValueChange = actions.onQueryChanged,
        label = stringResource(R.string.progress_search_label),
        modifier = Modifier.fillMaxWidth().testTag("progress-history-search"),
    )
    val visible = state.sessions.filter { session ->
        (state.selectedDate == null || session.date == state.selectedDate) &&
            (state.query.isBlank() || session.exerciseSummary.contains(state.query, ignoreCase = true))
    }
    if (visible.isEmpty()) {
        EmptyProgressCard(
            modifier = Modifier.testTag("progress-history-empty"),
            message = stringResource(R.string.progress_empty_history),
        )
    } else {
        visible.forEach { session ->
            SessionRow(session = session, onOpen = { onOpenSession(session.id) })
        }
    }
    if (state.hasMoreSessions) {
        FilledTonalButton(
            onClick = actions.onLoadMore,
            enabled = !state.isLoadingMore,
            modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp),
        ) {
            Text(stringResource(if (state.isLoadingMore) R.string.progress_loading else R.string.progress_load_more))
        }
    }
}

@Composable
private fun ExercisesSection(
    exercises: List<ProgressExerciseSummary>,
    selectedExercise: ProgressExerciseSummary?,
    metric: ProgressMetric,
    points: List<ProgressChartPoint>,
    onExerciseSelected: (String) -> Unit,
    onMetricSelected: (ProgressMetric) -> Unit,
    onPointSelected: (String) -> Unit,
    onOpenSession: (String) -> Unit,
) {
    if (exercises.isEmpty()) {
        EmptyProgressCard(
            modifier = Modifier.testTag("progress-exercises-empty"),
            message = stringResource(R.string.progress_empty_exercises),
        )
        return
    }
    var expanded by remember { mutableStateOf(false) }
    val chosen = selectedExercise ?: exercises.first()
    Box {
        FilledTonalButton(
            modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp),
            onClick = { expanded = true },
        ) {
            Text(
                chosen.name,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text("⌄", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            exercises.forEach { exercise ->
                DropdownMenuItem(
                    text = { Text(exercise.name) },
                    onClick = { onExerciseSelected(exercise.id); expanded = false },
                )
            }
        }
    }
    Text(chosen.measurementLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.progress_records_heading), style = MaterialTheme.typography.titleMedium)
            chosen.bestWeightLabel?.let { Text(stringResource(R.string.progress_best_weight, it)) }
            chosen.bestRepsLabel?.let { Text(stringResource(R.string.progress_best_reps, it)) }
            chosen.bestDurationLabel?.let { Text(stringResource(R.string.progress_best_duration, it)) }
            chosen.lastPerformedLabel?.let { Text(stringResource(R.string.progress_last_performed, it)) }
            if (chosen.bestWeightLabel == null && chosen.bestRepsLabel == null && chosen.bestDurationLabel == null) {
                Text(stringResource(R.string.progress_no_records))
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = metric == ProgressMetric.WEIGHT,
            onClick = { onMetricSelected(ProgressMetric.WEIGHT) },
            modifier = Modifier.testTag("progress-metric-WEIGHT"),
            label = { Text(stringResource(R.string.progress_metric_weight)) },
            colors = podhodFilterChipColors(),
        )
        FilterChip(
            selected = metric == ProgressMetric.REPS,
            onClick = { onMetricSelected(ProgressMetric.REPS) },
            modifier = Modifier.testTag("progress-metric-REPS"),
            label = { Text(stringResource(R.string.progress_metric_reps)) },
            colors = podhodFilterChipColors(),
        )
        FilterChip(
            selected = metric == ProgressMetric.VOLUME,
            onClick = { onMetricSelected(ProgressMetric.VOLUME) },
            modifier = Modifier.testTag("progress-metric-VOLUME"),
            label = { Text(stringResource(R.string.progress_metric_volume)) },
            colors = podhodFilterChipColors(),
        )
        FilterChip(
            selected = metric == ProgressMetric.DURATION,
            onClick = { onMetricSelected(ProgressMetric.DURATION) },
            modifier = Modifier.testTag("progress-metric-DURATION"),
            label = { Text(stringResource(R.string.progress_metric_duration)) },
            colors = podhodFilterChipColors(),
        )
    }
    ChartCard(
        title = stringResource(
            when (metric) {
                ProgressMetric.WEIGHT -> R.string.progress_weight_chart_title
                ProgressMetric.REPS -> R.string.progress_reps_chart_title
                ProgressMetric.VOLUME -> R.string.progress_volume_exercise_chart_title
                ProgressMetric.DURATION -> R.string.progress_duration_chart_title
            },
        ),
        metricLabel = stringResource(
            when (metric) {
                ProgressMetric.WEIGHT -> R.string.progress_metric_weight
                ProgressMetric.REPS -> R.string.progress_metric_reps
                ProgressMetric.VOLUME -> R.string.progress_metric_volume
                ProgressMetric.DURATION -> R.string.progress_metric_duration
            },
        ),
        points = points,
        emptyMessage = when (metric) {
            ProgressMetric.VOLUME -> R.string.progress_volume_exercise_empty
            ProgressMetric.DURATION -> R.string.progress_duration_exercise_empty
            else -> R.string.progress_chart_empty
        },
        onPointSelected = onPointSelected,
    )
    chosen.sessions.forEach { session ->
        SessionRow(session = session, onOpen = { onOpenSession(session.id) })
    }
}

@Composable
private fun PeriodPicker(period: ProgressPeriod, onSelected: (ProgressPeriod) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ProgressPeriod.entries.forEach { item ->
            FilterChip(
                selected = period == item,
                onClick = { onSelected(item) },
                modifier = Modifier.testTag("progress-period-${item.name}"),
                label = { Text(stringResource(item.labelResource()), maxLines = 1) },
                colors = podhodFilterChipColors(),
            )
        }
    }
}

@Composable
private fun HistoryCalendar(
    month: YearMonth,
    sessionDates: Set<LocalDate>,
    selectedDate: LocalDate?,
    onMonthChanged: (YearMonth) -> Unit,
    onDateSelected: (LocalDate?) -> Unit,
) {
    val monthLabel = remember(month) {
        month.atDay(1).format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale("ru")))
    }
    val weekdayNames = stringArrayResource(R.array.progress_weekdays)
    val leadingCells = month.atDay(1).dayOfWeek.value - 1
    val days = (1..month.lengthOfMonth()).map { month.atDay(it) }
    val cells: List<LocalDate?> = List(leadingCells) { null } + days

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("progress-month-previous"),
                    onClick = { onMonthChanged(month.minusMonths(1)) },
                ) { Text("‹", style = MaterialTheme.typography.titleLarge) }
                Text(
                    monthLabel.replaceFirstChar { it.titlecase(Locale("ru")) },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FilledTonalButton(
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("progress-month-next"),
                    onClick = { onMonthChanged(month.plusMonths(1)) },
                ) { Text("›", style = MaterialTheme.typography.titleLarge) }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                weekdayNames.forEach { day ->
                    Box(Modifier.width(48.dp).heightIn(min = 40.dp), contentAlignment = Alignment.Center) {
                        Text(day, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            cells.chunked(7).forEach { week ->
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    week.forEach { date ->
                        if (date == null) {
                            Spacer(Modifier.size(width = 48.dp, height = 48.dp))
                        } else {
                            val selected = selectedDate == date
                            val hasSession = date in sessionDates
                            Surface(
                                modifier = Modifier
                                    .size(width = 48.dp, height = 48.dp)
                                    .clickable(role = Role.Button) { onDateSelected(if (selected) null else date) }
                                    .semantics {
                                        contentDescription = date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru")))
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.bodySmall)
                                    if (hasSession) {
                                        Box(Modifier.size(4.dp), contentAlignment = Alignment.Center) {
                                            Surface(Modifier.size(4.dp), shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary) {}
                                        }
                                    } else {
                                        Spacer(Modifier.size(4.dp))
                                    }
                                }
                            }
                        }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.size(width = 48.dp, height = 48.dp)) }
                }
            }
            FilledTonalButton(
                modifier = Modifier.align(Alignment.End).sizeIn(minHeight = 48.dp),
                onClick = { onDateSelected(null) },
            ) { Text(stringResource(R.string.progress_clear_date)) }
        }
    }
}

@Composable
private fun SessionRow(
    session: ProgressSessionSummary,
    onOpen: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).testTag("progress-session-row-${session.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = buildString {
                    append(session.dateLabel)
                    session.timeLabel?.let { append(" · ").append(it) }
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(session.stateLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(session.exerciseSummary, style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.progress_session_work_sets, session.workSetCount))
            session.durationLabel?.let { Text(stringResource(R.string.progress_duration, it)) }
        }
    }
}

@Composable
private fun SessionDetailCard(
    detail: ProgressSessionDetail,
    onClose: () -> Unit,
    onRepeat: () -> Unit,
    onEditSet: (ProgressSetUi) -> Unit,
    onNote: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("progress-session-detail"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.progress_session_detail), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                FilledTonalButton(onClick = onClose, modifier = Modifier.sizeIn(minHeight = 48.dp)) { Text(stringResource(R.string.dialog_close)) }
            }
            Text(detail.dateLabel, style = MaterialTheme.typography.titleMedium)
            Text(detail.stateLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
            detail.durationLabel?.let { Text(stringResource(R.string.progress_duration, it)) }
            detail.exercises.forEach { exercise ->
                Text(exercise.name, style = MaterialTheme.typography.titleSmall)
                if (exercise.sets.isEmpty()) Text(stringResource(R.string.progress_no_sets))
                exercise.sets.forEach { set ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.progress_set_line, set.label, set.value),
                            modifier = Modifier.weight(1f),
                            color = if (set.isWarmup) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                        FilledTonalButton(
                            modifier = Modifier.sizeIn(minHeight = 48.dp).testTag("progress-edit-set-${set.setId}"),
                            onClick = { onEditSet(set) },
                        ) { Text(stringResource(R.string.progress_edit_set)) }
                    }
                }
            }
            Text(stringResource(R.string.progress_note_value, detail.note?.takeIf(String::isNotBlank) ?: stringResource(R.string.progress_note_empty)))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(onClick = onRepeat, modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)) {
                    Text(stringResource(R.string.workout_repeat_session))
                }
                FilledTonalButton(onClick = onNote, modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp)) {
                    Text(stringResource(R.string.progress_add_note))
                }
                FilledTonalButton(
                    modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp).testTag("progress-delete-session"),
                    onClick = onDelete,
                ) { Text(stringResource(R.string.progress_delete)) }
            }
        }
    }
}

@Composable
private fun ProgressEditSetDialog(
    set: ProgressSetUi,
    onDismiss: () -> Unit,
    onSave: (weightGrams: Int?, reps: Int?, durationSec: Int?, kind: String) -> Unit,
) {
    val hasWeight = set.weightGrams != null
    val hasDuration = set.durationSec != null
    var weight by remember(set.setId) { mutableStateOf(set.weightGrams?.let(::formatWeightKg).orEmpty()) }
    var reps by remember(set.setId) { mutableStateOf(set.reps?.toString().orEmpty()) }
    var duration by remember(set.setId) { mutableStateOf(set.durationSec?.toString().orEmpty()) }
    var kind by remember(set.setId) { mutableStateOf(set.kind) }
    var invalidNumbers by remember(set.setId) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.progress_edit_set_title, set.label)) },
        text = {
            val input = rememberInputDismissal()
            Column(
                modifier = Modifier.dismissInputOnBackgroundTap(input).heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (hasWeight) {
                    OutlinedNumberInput(
                        value = weight,
                        onValueChange = { weight = it.filter { char -> char.isDigit() || char == '.' || char == ',' } },
                        label = stringResource(R.string.progress_weight_kg_label),
                        input = input,
                        decimal = true,
                        modifier = Modifier.fillMaxWidth().testTag("progress-edit-set-weight"),
                    )
                }
                if (hasDuration) {
                    OutlinedNumberInput(
                        value = duration,
                        onValueChange = { duration = it.filter(Char::isDigit) },
                        label = stringResource(R.string.progress_duration_seconds_label),
                        input = input,
                        modifier = Modifier.fillMaxWidth().testTag("progress-edit-set-duration"),
                    )
                } else {
                    OutlinedNumberInput(
                        value = reps,
                        onValueChange = { reps = it.filter(Char::isDigit) },
                        label = stringResource(R.string.progress_reps_label),
                        input = input,
                        modifier = Modifier.fillMaxWidth().testTag("progress-edit-set-reps"),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == "WORK",
                        onClick = { input.dismiss(); kind = "WORK" },
                        label = { Text(stringResource(R.string.set_kind_work)) },
                        colors = podhodFilterChipColors(),
                    )
                    FilterChip(
                        selected = kind == "WARMUP",
                        onClick = { input.dismiss(); kind = "WARMUP" },
                        label = { Text(stringResource(R.string.set_kind_warmup)) },
                        colors = podhodFilterChipColors(),
                    )
                }
                if (invalidNumbers) Text(stringResource(R.string.number_input_check_values), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            FilledTonalButton(
                modifier = Modifier.testTag("progress-edit-set-confirm"),
                onClick = {
                    val grams = if (hasWeight) weight.replace(',', '.').toDoubleOrNull()
                        ?.takeIf { it >= 0 }
                        ?.let { (it * 1_000).roundToInt() } else null
                    val parsedReps = if (hasDuration) null else reps.toIntOrNull()?.takeIf { it > 0 }
                    val parsedDuration = if (hasDuration) duration.toIntOrNull()?.takeIf { it > 0 } else null
                    invalidNumbers = if (hasDuration) parsedDuration == null else
                        parsedReps == null || (hasWeight && grams == null)
                    if (!invalidNumbers) onSave(grams, parsedReps, parsedDuration, kind)
                },
            ) { Text(stringResource(R.string.program_save)) }
        },
        dismissButton = { FilledTonalButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_close)) } },
    )
}

private fun formatWeightKg(grams: Int): String {
    val whole = grams / 1_000
    val remainder = grams % 1_000
    if (remainder == 0) return whole.toString()
    return "$whole,${remainder.toString().padStart(3, '0').trimEnd('0')}"
}

@Composable
private fun ChartCard(
    title: String,
    metricLabel: String,
    points: List<ProgressChartPoint>,
    emptyMessage: Int,
    onPointSelected: (String) -> Unit,
) {
    val pointsDescription = points.joinToString(separator = "; ") { "${it.dateLabel}: ${it.value}" }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(metricLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (points.size) {
                0 -> Text(stringResource(emptyMessage), modifier = Modifier.testTag("progress-chart-empty"))
                1 -> {
                    Text(stringResource(R.string.progress_one_point_no_trend), modifier = Modifier.testTag("progress-chart-single-point"))
                    Text(stringResource(R.string.progress_chart_value, points.single().dateLabel, points.single().value))
                    val marker = MaterialTheme.colorScheme.primary
                    val grid = MaterialTheme.colorScheme.outlineVariant
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .testTag("progress-chart")
                            .semantics { contentDescription = "$title, $metricLabel: $pointsDescription" }
                            .pointerInput(points) {
                                detectTapGestures { onPointSelected(points.single().sessionId) }
                            },
                    ) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        drawLine(grid, Offset(20.dp.toPx(), center.y), Offset(size.width - 20.dp.toPx(), center.y), 1.dp.toPx())
                        drawCircle(marker, 6.dp.toPx(), center)
                    }
                }
                else -> {
                    val primary = MaterialTheme.colorScheme.primary
                    val secondary = MaterialTheme.colorScheme.secondary
                    val grid = MaterialTheme.colorScheme.outlineVariant
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .testTag("progress-chart")
                            .semantics { contentDescription = "$title, $metricLabel: $pointsDescription" }
                            .pointerInput(points) {
                                detectTapGestures { tap ->
                                    val selected = points.indices.minByOrNull { index ->
                                        val x = if (points.size == 1) 0f else index.toFloat() / (points.size - 1) * size.width
                                        kotlin.math.abs(x - tap.x)
                                    }
                                    selected?.let { onPointSelected(points[it].sessionId) }
                                }
                            },
                    ) {
                        val left = 20.dp.toPx()
                        val right = size.width - 20.dp.toPx()
                        val top = 16.dp.toPx()
                        val bottom = size.height - 20.dp.toPx()
                        drawLine(grid, Offset(left, bottom), Offset(right, bottom), strokeWidth = 1.dp.toPx())
                        val minValue = points.minOf { it.value }
                        val maxValue = points.maxOf { it.value }
                        val isFlat = maxValue - minValue < 0.0001f
                        val path = Path()
                        points.forEachIndexed { index, point ->
                            val x = if (points.size == 1) (left + right) / 2f
                            else left + index.toFloat() / (points.size - 1) * (right - left)
                            val y = if (isFlat) (top + bottom) / 2f
                            else bottom - ((point.value - minValue) / (maxValue - minValue)) * (bottom - top)
                            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, color = primary, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
                        points.forEachIndexed { index, point ->
                            val x = if (points.size == 1) (left + right) / 2f
                            else left + index.toFloat() / (points.size - 1) * (right - left)
                            val y = if (isFlat) (top + bottom) / 2f
                            else bottom - ((point.value - minValue) / (maxValue - minValue)) * (bottom - top)
                            drawCircle(color = secondary, radius = 5.dp.toPx(), center = Offset(x, y))
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(points.first().dateLabel, style = MaterialTheme.typography.labelSmall)
                        Text(points.last().dateLabel, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyProgressCard(message: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Text(
            message,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun ProgressSection.labelResource(): Int = when (this) {
    ProgressSection.OVERVIEW -> R.string.progress_section_overview
    ProgressSection.HISTORY -> R.string.progress_section_history
    ProgressSection.EXERCISES -> R.string.progress_section_exercises
}

private fun ProgressPeriod.labelResource(): Int = when (this) {
    ProgressPeriod.MONTH -> R.string.progress_period_month
    ProgressPeriod.THREE_MONTHS -> R.string.progress_period_three_months
    ProgressPeriod.YEAR -> R.string.progress_period_year
    ProgressPeriod.ALL -> R.string.progress_period_all
}

