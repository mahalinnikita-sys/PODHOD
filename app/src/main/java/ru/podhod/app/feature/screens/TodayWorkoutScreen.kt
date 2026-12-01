package ru.podhod.app.feature.screens

import android.animation.ValueAnimator
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.podhod.app.R
import ru.podhod.app.core.data.local.PerformedSetEntity
import ru.podhod.app.core.data.local.HistoryRepository
import ru.podhod.app.core.data.local.ExerciseEntity
import ru.podhod.app.core.data.local.ProgramFailure
import ru.podhod.app.core.data.local.ProgramRepository
import androidx.compose.foundation.layout.imePadding
import ru.podhod.app.core.data.local.SessionExerciseWithSets
import ru.podhod.app.core.data.local.WorkoutFailure
import ru.podhod.app.core.data.local.WorkoutRepository
import ru.podhod.app.core.timer.RestTimerAction
import ru.podhod.app.core.data.local.RestTimerEntity
import ru.podhod.app.core.data.local.WorkoutSessionEntity
import ru.podhod.app.core.domain.WorkoutRules
import ru.podhod.app.core.copy.CopyEvent
import ru.podhod.app.core.design.dismissInputOnBackgroundTap
import ru.podhod.app.core.design.rememberInputDismissal

private data class SetDraft(
    val weight: String = "",
    val reps: String = "",
    val durationSec: String = "",
    val kind: String = "WORK",
    val editingSetId: String? = null,
    val operationId: String = UUID.randomUUID().toString(),
    val fromHistory: Boolean = false,
)

private val SetDraftsSaver: Saver<SnapshotStateMap<String, SetDraft>, Any> = listSaver<SnapshotStateMap<String, SetDraft>, String>(
    save = { drafts ->
        drafts.flatMap { (exerciseId, draft) ->
            listOf(exerciseId, draft.weight, draft.reps, draft.durationSec, draft.kind, draft.editingSetId.orEmpty(), draft.operationId, draft.fromHistory.toString())
        }
    },
    restore = { values ->
        mutableStateMapOf<String, SetDraft>().apply {
            values.chunked(8).filter { it.size == 8 }.forEach { row ->
                this[row[0]] = SetDraft(
                    weight = row[1],
                    reps = row[2],
                    durationSec = row[3],
                    kind = row[4],
                    editingSetId = row[5].ifBlank { null },
                    operationId = row[6],
                    fromHistory = row[7].toBooleanStrictOrNull() ?: false,
                )
            }
        }
    },
)

@Composable
fun TodayWorkoutScreen(
    repository: WorkoutRepository,
    programs: ProgramRepository,
    history: HistoryRepository,
    onOpenProgram: () -> Unit,
    onActiveWorkoutChanged: (Boolean) -> Unit,
    defaultRestSeconds: Int,
    vibrationEnabled: Boolean,
    onDeleteFinishedSession: suspend (String) -> Unit,
    awaitRecovery: suspend () -> Unit = {},
    onRestAction: suspend (RestTimerEntity, RestTimerAction) -> Unit,
    welcomeMessage: String? = null,
    emptyHistoryMessage: String? = null,
    onEmotionEvent: (CopyEvent) -> Unit = {},
) {
    var session by remember { mutableStateOf<WorkoutSessionEntity?>(null) }
    var loaded by remember { mutableStateOf(false) }
    val finished by remember(history) { history.observeFinishedPage(limit = 3) }.collectAsState(initial = emptyList())
    val templates by remember(programs) { programs.allTemplates() }.collectAsState(initial = emptyList())
    val catalog by remember(programs) { programs.exercises() }.collectAsState(initial = emptyList())
    val sequenceRows by remember(programs) { programs.sequenceRows() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var exerciseName by rememberSaveable { mutableStateOf("") }
    var expandedExerciseId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddExercise by rememberSaveable { mutableStateOf(false) }
    val drafts = rememberSaveable(session?.sessionId, saver = SetDraftsSaver) { mutableStateMapOf<String, SetDraft>() }
    var error by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var endDialog by remember { mutableStateOf(false) }
    var historySessionId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteHistorySessionId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(repository) {
        awaitRecovery()
        repository.openSession().collect { session = it; loaded = true }
    }

    LaunchedEffect(loaded, session?.sessionId, session?.state) {
        onActiveWorkoutChanged(session?.state == "ACTIVE")
    }

    fun perform(action: suspend () -> Unit, afterSuccess: () -> Unit = {}) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                action()
                error = null
                afterSuccess()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                error = when (failure) {
                    is WorkoutFailure -> failure.messageRes
                    is ProgramFailure -> failure.messageRes
                    else -> R.string.save_error_message
                }
            } finally {
                busy = false
            }
        }
    }

    fun startWorkout(action: suspend () -> Unit) {
        perform(action, afterSuccess = {
            expandedExerciseId = null
            showAddExercise = false
            onEmotionEvent(CopyEvent.WORKOUT_START)
        })
    }

    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (session == null) {
            Text(stringResource(R.string.today_title), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
        }
        if (!loaded) {
            Text(stringResource(R.string.workout_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (session == null) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TodayHome(
                    activeQueue = sequenceRows.filter { it.isActive && it.sequenceEntryId != null },
                    templates = templates,
                    finished = finished,
                    busy = busy,
                    welcomeMessage = welcomeMessage,
                    emptyHistoryMessage = emptyHistoryMessage,
                    onStartNext = { startWorkout { programs.startNextInSequence() } },
                    onStartFree = { startWorkout { repository.startFree() } },
                    onStartTemplate = { id -> startWorkout { programs.startTemplate(id) } },
                    onOpenProgram = onOpenProgram,
                    onShowHistory = { historySessionId = it },
                    onRepeat = { id -> startWorkout { repository.repeatSession(id) } },
                    onDelete = { deleteHistorySessionId = it },
                )
            }
            historySessionId?.let { HistoryDetails(repository, it, onClose = { historySessionId = null }) }
            deleteHistorySessionId?.let { id ->
                AlertDialog(
                    onDismissRequest = { deleteHistorySessionId = null },
                    title = { Text(stringResource(R.string.progress_delete_title)) },
                    text = { Text(stringResource(R.string.progress_delete_confirmation)) },
                    confirmButton = {
                        FilledTonalButton(
                            onClick = {
                                perform(
                                    action = { onDeleteFinishedSession(id) },
                                    afterSuccess = { deleteHistorySessionId = null },
                                )
                            },
                            enabled = !busy,
                        ) { Text(stringResource(R.string.progress_delete)) }
                    },
                    dismissButton = {
                        FilledTonalButton(onClick = { deleteHistorySessionId = null }) {
                            Text(stringResource(R.string.dialog_close))
                        }
                    },
                )
            }
        } else {
            ActiveWorkout(
                repository = repository,
                session = session!!,
                sessionTitle = templates.firstOrNull { it.templateId == session?.sourceTemplateId }?.name,
                catalog = catalog.filterNot { it.isArchived },
                vibrationEnabled = vibrationEnabled,
                onEmotionEvent = onEmotionEvent,
                expandedExerciseId = expandedExerciseId,
                onExpandExercise = { expandedExerciseId = it },
                exerciseName = exerciseName,
                onExerciseName = { exerciseName = it },
                showAddExercise = showAddExercise,
                onToggleAddExercise = { showAddExercise = !showAddExercise },
                drafts = drafts,
                busy = busy,
                onSaveDraft = { exerciseId, draft -> drafts[exerciseId] = draft },
                onAddExercise = {
                    if (exerciseName.isBlank()) error = R.string.exercise_name_required
                    else perform(action = {
                        val id = repository.addExercise(exerciseName, session!!.sessionId)
                        drafts[id] = SetDraft()
                        expandedExerciseId = id
                        exerciseName = ""
                        showAddExercise = false
                    })
                },
                onMoveExercise = { exerciseId, direction ->
                    perform(action = { repository.moveExerciseBy(session!!.sessionId, exerciseId, direction) })
                },
                onRecord = { exerciseId, measureMode, setIndex, targetWeightGrams, targetRepsMin ->
                    val draft = drafts[exerciseId] ?: SetDraft().also { drafts[exerciseId] = it }
                    val isNewSet = draft.editingSetId == null
                    val grams = if (measureMode == "WEIGHT_REPS") WorkoutRules.weightKgToGrams(draft.weight) else null
                    val repCount = if (measureMode == "WEIGHT_REPS" || measureMode == "REPS") WorkoutRules.validReps(draft.reps) else null
                    val duration = if (measureMode == "DURATION") draft.durationSec.toIntOrNull()?.takeIf { it > 0 } else null
                    val valid = when (measureMode) {
                        "WEIGHT_REPS" -> grams != null && repCount != null
                        "REPS" -> repCount != null
                        "DURATION" -> duration != null
                        else -> false
                    }
                    if (!valid) error = when (measureMode) {
                        "REPS" -> R.string.set_reps_input_invalid
                        "DURATION" -> R.string.set_duration_input_invalid
                        else -> R.string.set_input_invalid
                    }
                    else perform(action = {
                        val current = drafts[exerciseId] ?: draft
                        if (current.editingSetId == null) {
                            repository.recordMeasuredSet(exerciseId, current.operationId, grams, repCount, duration, kind = current.kind, defaultRestSec = defaultRestSeconds)
                            val previous = repository.suggestedSet(
                                sessionExerciseId = exerciseId,
                                currentSessionId = session!!.sessionId,
                                kind = current.kind,
                                setIndex = setIndex + 1,
                            )
                            val nextWeight = previous?.weightGrams
                                ?: targetWeightGrams.takeIf { current.kind == "WORK" && setIndex == 0 }
                            val nextReps = previous?.reps
                                ?: targetRepsMin.takeIf { current.kind == "WORK" && setIndex == 0 }
                            val nextDuration = previous?.durationSec
                            drafts[exerciseId] = current.copy(
                                weight = nextWeight?.let(::formatKg).orEmpty(),
                                reps = nextReps?.toString().orEmpty(),
                                durationSec = nextDuration?.toString().orEmpty(),
                                editingSetId = null,
                                operationId = UUID.randomUUID().toString(),
                                fromHistory = previous != null,
                            )
                        } else {
                            repository.editMeasuredSet(current.editingSetId, grams, repCount, duration, current.kind)
                            drafts[exerciseId] = current.copy(
                                editingSetId = null,
                                operationId = UUID.randomUUID().toString(),
                                fromHistory = false,
                            )
                        }
                    }, afterSuccess = {
                        onEmotionEvent(if (isNewSet) CopyEvent.SET_RECORDED else CopyEvent.SET_EDITED)
                    })
                },
                onSkipExercise = { exerciseId ->
                    perform(action = { repository.skipExercise(exerciseId) }, afterSuccess = {
                        onEmotionEvent(CopyEvent.EXERCISE_SKIPPED)
                    })
                },
                onCompleteExercise = { exerciseId ->
                    perform(action = { repository.completeExercise(exerciseId) })
                },
                onPauseResume = {
                    val current = session!!
                    perform(action = {
                        if (current.state == "ACTIVE") repository.pause(current.sessionId)
                        else repository.resume(current.sessionId)
                    }, afterSuccess = {
                        onEmotionEvent(if (current.state == "ACTIVE") CopyEvent.WORKOUT_PAUSED else CopyEvent.WORKOUT_RESUMED)
                    })
                },
                onTimerAction = { timer, action ->
                    perform(action = { onRestAction(timer, action) }, afterSuccess = {
                        if (action == RestTimerAction.RESUME) onEmotionEvent(CopyEvent.REST_STARTED)
                    })
                },
                onEnd = { endDialog = true },
                onCancel = { perform(action = { repository.cancel(session!!.sessionId) }) },
            )
        }
    }

    if (error != null) AlertDialog(
        onDismissRequest = { error = null },
        title = { Text(stringResource(R.string.save_error_title)) },
        text = { Text(stringResource(error ?: R.string.save_error_message)) },
        confirmButton = { FilledTonalButton(onClick = { error = null }) { Text(stringResource(R.string.save_error_ok)) } },
    )
    if (endDialog && session != null) AlertDialog(
        onDismissRequest = { endDialog = false },
        title = { Text(stringResource(R.string.workout_end_confirm_title)) },
        text = { Text(stringResource(R.string.workout_end_confirm_message)) },
        confirmButton = {
            FilledTonalButton(onClick = {
                val id = session!!.sessionId
                var finalState: String? = null
                endDialog = false
                perform(action = { finalState = repository.end(id).name }, afterSuccess = {
                    when (finalState) {
                        "COMPLETED" -> onEmotionEvent(CopyEvent.WORKOUT_COMPLETE)
                        "ENDED_EARLY" -> onEmotionEvent(CopyEvent.WORKOUT_END_EARLY)
                    }
                })
            }) { Text(stringResource(R.string.workout_end_confirm_action)) }
        },
        dismissButton = { FilledTonalButton(onClick = { endDialog = false }) { Text(stringResource(R.string.workout_continue)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveWorkout(
    repository: WorkoutRepository,
    session: WorkoutSessionEntity,
    sessionTitle: String?,
    catalog: List<ExerciseEntity>,
    vibrationEnabled: Boolean,
    onEmotionEvent: (CopyEvent) -> Unit,
    expandedExerciseId: String?,
    onExpandExercise: (String) -> Unit,
    exerciseName: String,
    onExerciseName: (String) -> Unit,
    showAddExercise: Boolean,
    onToggleAddExercise: () -> Unit,
    drafts: SnapshotStateMap<String, SetDraft>,
    busy: Boolean,
    onSaveDraft: (String, SetDraft) -> Unit,
    onAddExercise: () -> Unit,
    onMoveExercise: (String, Int) -> Unit,
    onRecord: (String, String, Int, Int?, Int?) -> Unit,
    onSkipExercise: (String) -> Unit,
    onCompleteExercise: (String) -> Unit,
    onPauseResume: () -> Unit,
    onTimerAction: (RestTimerEntity, RestTimerAction) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
) {
    val exercises by remember(repository, session.sessionId) { repository.exercises(session.sessionId) }.collectAsState(initial = emptyList())
    val restTimer by remember(repository, session.sessionId) { repository.restTimer(session.sessionId) }.collectAsState(initial = null)
    var increments by remember(session.sessionId) { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var restExerciseId by rememberSaveable(session.sessionId) { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val input = rememberInputDismissal()
    var contentHasFocus by remember { mutableStateOf(false) }
    val imeVisible = WindowInsets.isImeVisible
    var observedRunningTimerId by remember(session.sessionId) { mutableStateOf<String?>(null) }
    val currentEmotionEvent by rememberUpdatedState(onEmotionEvent)
    LaunchedEffect(restTimer?.timerId, restTimer?.status) {
        val timer = restTimer
        when (timer?.status) {
            "RUNNING" -> observedRunningTimerId = timer.timerId
            "COMPLETED" -> if (observedRunningTimerId == timer.timerId) {
                observedRunningTimerId = null
                currentEmotionEvent(CopyEvent.REST_COMPLETE)
            }
            null -> observedRunningTimerId = null
        }
    }

    LaunchedEffect(session.sessionId, exercises.map { it.exercise.sessionExerciseId }) {
        increments = exercises.associate { item ->
            item.exercise.sessionExerciseId to repository.incrementForExercise(item.exercise.sessionExerciseId)
        }
        exercises.forEach { item ->
            val exerciseId = item.exercise.sessionExerciseId
            if (drafts[exerciseId] == null) {
                val previous = repository.suggestedSet(exerciseId, session.sessionId)
                val weight = previous?.weightGrams ?: item.exercise.targetWeightGrams
                val reps = previous?.reps ?: item.exercise.targetRepsMin
                val duration = previous?.durationSec
                if (weight != null || reps != null || duration != null) {
                    drafts[exerciseId] = SetDraft(
                        weight = weight?.let(::formatKg).orEmpty(),
                        reps = reps?.toString().orEmpty(),
                        durationSec = duration?.toString().orEmpty(),
                        fromHistory = previous != null,
                    )
                }
            }
        }
        if (expandedExerciseId == null || exercises.none { it.exercise.sessionExerciseId == expandedExerciseId }) {
            onExpandExercise(exercises.firstOrNull()?.exercise?.sessionExerciseId ?: "")
        }
    }

    val active = session.state == "ACTIVE"
    val selectedIndex = exercises.indexOfFirst { it.exercise.sessionExerciseId == expandedExerciseId }
    val selectedExercise = exercises.getOrNull(selectedIndex)
    val otherExercises = remember(exercises, expandedExerciseId) {
        exercises.filterNot { it.exercise.sessionExerciseId == expandedExerciseId }
    }
    LaunchedEffect(expandedExerciseId) {
        if (!expandedExerciseId.isNullOrEmpty()) listState.scrollToItem(0)
    }
    BackHandler(enabled = active && restTimer == null) {
        if (imeVisible || contentHasFocus) input.dismiss()
        else if (!busy) onPauseResume()
    }
    Column(
        Modifier.fillMaxSize()
            .onFocusChanged { contentHasFocus = it.hasFocus }
            .focusGroup()
            .dismissInputOnBackgroundTap(input),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                sessionTitle ?: stringResource(R.string.workout_free_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            val pauseLabel = stringResource(if (active) R.string.workout_pause else R.string.workout_continue)
            FilledTonalIconButton(
                onClick = { input.dismiss(); onPauseResume() },
                enabled = !busy,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.testTag("workout-pause-resume").semantics { contentDescription = pauseLabel },
            ) { Text(if (active) "Ⅱ" else "▶") }
            WorkoutMenu(stringResource(R.string.workout_session_actions), onOpen = input::dismiss) { close ->
                DropdownMenuItem(text = { Text(stringResource(R.string.workout_end_short)) }, enabled = !busy, onClick = { input.dismiss(); close(); onEnd() })
            }
        }
        WorkoutStepLabel(session, selectedIndex, exercises.size)
        if (exercises.isNotEmpty()) {
            LinearProgressIndicator(
                progress = { exercises.count { it.exercise.status != "PLANNED" }.toFloat() / exercises.size },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp),
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
        } else Spacer(Modifier.height(8.dp))

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().preferredFrameRate(FrameRateCategory.High),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
        ) {
            if (exercises.isEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.workout_add_first_exercise), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (selectedExercise != null) item(key = "active-exercise") {
                androidx.compose.runtime.key(selectedExercise.exercise.sessionExerciseId) {
                    val id = selectedExercise.exercise.sessionExerciseId
                    val draft = drafts[id] ?: SetDraft()
                    ExerciseCard(
                        item = selectedExercise,
                        isActive = active,
                        busy = busy,
                        incrementGrams = increments[id] ?: 2_500,
                        draft = draft,
                        onDraftChange = { onSaveDraft(id, it) },
                        onDismissInput = input::dismiss,
                        onRecord = {
                            restExerciseId = id
                            input.dismiss()
                            val setIndex = selectedExercise.sets.count { it.kind == draft.kind && it.setId != draft.editingSetId }
                            onRecord(id, selectedExercise.exercise.snapshotMeasurement, setIndex, selectedExercise.exercise.targetWeightGrams, selectedExercise.exercise.targetRepsMin)
                        },
                        onSkip = { input.dismiss(); onSkipExercise(id) },
                        onComplete = { input.dismiss(); onCompleteExercise(id) },
                    )
                }
            }
            if (otherExercises.isNotEmpty()) item {
                Text(stringResource(R.string.workout_other_exercises), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(otherExercises, key = { it.exercise.sessionExerciseId }) { item ->
                val id = item.exercise.sessionExerciseId
                val index = exercises.indexOf(item)
                CompactExercise(
                    modifier = Modifier.animateItem(fadeInSpec = tween(200), fadeOutSpec = tween(180)),
                    item = item,
                    onOpen = { input.dismiss(); onExpandExercise(id) },
                    onMove = { input.dismiss(); onMoveExercise(id, it) },
                    reorderEnabled = active && !busy,
                    canMoveUp = index > 0,
                    canMoveDown = index < exercises.lastIndex,
                )
            }
            if (session.state == "ACTIVE") {
                item {
                    if (showAddExercise) {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = exerciseName,
                                    onValueChange = onExerciseName,
                                    label = { Text(stringResource(R.string.exercise_name)) },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                )
                                catalog.asSequence().filter { !it.isArchived && exerciseName.isNotBlank() &&
                                    it.name.contains(exerciseName.trim(), ignoreCase = true) && it.name != exerciseName
                                }.take(4).forEach { suggestion ->
                                    FilledTonalButton(
                                        onClick = { onExerciseName(suggestion.name) },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.small,
                                    ) { Text(suggestion.name) }
                                }
                                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { input.dismiss(); onAddExercise() }, enabled = !busy && exerciseName.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) {
                                        Text(stringResource(R.string.exercise_add))
                                    }
                                    FilledTonalButton(onClick = { input.dismiss(); onToggleAddExercise() }, modifier = Modifier.heightIn(min = 48.dp)) {
                                        Text(stringResource(R.string.dialog_close))
                                    }
                                }
                            }
                        }
                    } else {
                        FilledTonalButton(onClick = { input.dismiss(); onToggleAddExercise() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.exercise_add))
                        }
                    }
                }
            }
            if (session.state == "ACTIVE" && exercises.sumOf { it.sets.size } == 0) {
                item {
                    FilledTonalButton(onClick = { input.dismiss(); onCancel() }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.workout_cancel))
                    }
                }
            }
        }
    }

    restTimer?.let { timer ->
        val restExercise = exercises.firstOrNull { it.exercise.sessionExerciseId == restExerciseId } ?: selectedExercise
        val nextDraft = restExercise?.let { drafts[it.exercise.sessionExerciseId] }
        val nextSet = if (restExercise == null || nextDraft == null) null else when (restExercise.exercise.snapshotMeasurement) {
            "WEIGHT_REPS" -> if (nextDraft.weight.isNotBlank() && nextDraft.reps.isNotBlank()) {
                stringResource(R.string.set_value, nextDraft.weight, nextDraft.reps)
            } else null
            "REPS" -> nextDraft.reps.toIntOrNull()?.let { stringResource(R.string.set_value_reps, it) }
            "DURATION" -> nextDraft.durationSec.toIntOrNull()?.let { stringResource(R.string.set_value_duration, it) }
            else -> null
        }
        WorkoutRestScreen(
            timer = timer,
            exerciseName = restExercise?.exercise?.snapshotName,
            nextSet = nextSet,
            nextSetFromHistory = nextDraft?.fromHistory == true,
            vibrationEnabled = vibrationEnabled,
            workoutActive = active,
            busy = busy,
            onAdjust = { onTimerAction(timer, if (it > 0) RestTimerAction.ADD_30 else RestTimerAction.SUBTRACT_30) },
            onToggle = { onTimerAction(timer, if (it) RestTimerAction.PAUSE else RestTimerAction.RESUME) },
            onCloseRest = { onTimerAction(timer, RestTimerAction.SKIP) },
            onResumeWorkout = onPauseResume,
        )
    }
}

@Composable
private fun WorkoutStepLabel(session: WorkoutSessionEntity, selectedIndex: Int, count: Int) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val active = session.state == "ACTIVE"
    var elapsedSeconds by remember(session.sessionId) { mutableStateOf(0L) }
    LaunchedEffect(session, selectedIndex >= 0, lifecycle) {
        if (!active || selectedIndex < 0) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                elapsedSeconds = (System.currentTimeMillis() - session.startWallTimeEpochMs - session.accumulatedPauseMs)
                    .coerceAtLeast(0) / 1_000
                delay(1_000)
            }
        }
    }
    val elapsed = stringResource(R.string.rest_timer_value, (elapsedSeconds / 60).toInt(), (elapsedSeconds % 60).toInt())
    Text(
        if (!active) stringResource(R.string.workout_paused)
        else if (selectedIndex >= 0) stringResource(R.string.workout_step, selectedIndex + 1, count, elapsed)
        else stringResource(R.string.workout_running),
        modifier = Modifier.testTag("workout-step-label"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun CompactExercise(
    modifier: Modifier = Modifier,
    item: SessionExerciseWithSets,
    onOpen: () -> Unit,
    onMove: (Int) -> Unit,
    reorderEnabled: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
) {
    val name = item.exercise.snapshotName
    val moveUp = stringResource(R.string.exercise_move_up, name)
    val moveDown = stringResource(R.string.exercise_move_down, name)
    val dragLabel = stringResource(R.string.program_drag_reorder, name)
    val currentMove by rememberUpdatedState(onMove)
    val haptics = LocalHapticFeedback.current
    var dragY by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.small,
        modifier = modifier.zIndex(if (dragging) 1f else 0f).graphicsLayer {
            translationY = if (dragging) dragY else 0f
            scaleX = if (dragging && ValueAnimator.areAnimatorsEnabled()) 1.02f else 1f
            scaleY = scaleX
        },
        color = if (dragging) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClick = onOpen).padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                if (item.exercise.status != "PLANNED" || item.sets.isNotEmpty()) {
                    Text(exerciseStatus(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (reorderEnabled && (canMoveUp || canMoveDown)) Box(
                modifier = Modifier.size(48.dp).semantics {
                    contentDescription = dragLabel
                    customActions = buildList {
                        if (canMoveUp) add(CustomAccessibilityAction(moveUp) { onMove(-1); true })
                        if (canMoveDown) add(CustomAccessibilityAction(moveDown) { onMove(1); true })
                    }
                }.pointerInput(item.exercise.sessionExerciseId) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            dragY = 0f
                            dragging = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragCancel = { dragging = false },
                        onDragEnd = {
                            dragging = false
                            val positions = (dragY / 48.dp.toPx()).toInt()
                            if (positions != 0) currentMove(positions)
                        },
                    ) { change, amount -> change.consume(); dragY += amount.y }
                },
                contentAlignment = Alignment.Center,
            ) { Text("⠿", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun exerciseStatus(item: SessionExerciseWithSets): String = when (item.exercise.status) {
    "COMPLETED" -> stringResource(R.string.exercise_completed)
    "SKIPPED" -> stringResource(R.string.exercise_skipped)
    else -> stringResource(R.string.exercise_set_summary, item.sets.count { it.kind == "WORK" }, item.sets.count { it.kind == "WARMUP" })
}

@Composable
private fun ExerciseCard(
    item: SessionExerciseWithSets,
    isActive: Boolean,
    busy: Boolean,
    incrementGrams: Int,
    draft: SetDraft,
    onDraftChange: (SetDraft) -> Unit,
    onDismissInput: () -> Unit,
    onRecord: () -> Unit,
    onSkip: () -> Unit,
    onComplete: () -> Unit,
) {
    val sets = remember(item.sets) { displayOrderedSets(item.sets) }
    Card(
        modifier = Modifier.fillMaxWidth().animateContentSize(tween(240))
            .testTag("exercise-${item.exercise.sessionExerciseId}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.exercise.snapshotName, style = MaterialTheme.typography.titleLarge)
            val editable = isActive && item.exercise.status == "PLANNED"
            if (!editable || sets.isNotEmpty()) Text(exerciseStatus(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (editable) {
                if (draft.editingSetId != null) {
                    Text(stringResource(R.string.set_editing_label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                if (draft.fromHistory && draft.editingSetId == null) {
                    val previous = when (item.exercise.snapshotMeasurement) {
                        "WEIGHT_REPS" -> stringResource(R.string.set_value, draft.weight, draft.reps)
                        "REPS" -> stringResource(R.string.set_value_reps, draft.reps.toIntOrNull() ?: 0)
                        else -> stringResource(R.string.set_value_duration, draft.durationSec.toIntOrNull() ?: 0)
                    }
                    Text(stringResource(R.string.workout_previous_set, previous), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                WorkoutSetKindSelector(kind = draft.kind, enabled = !busy) { kind ->
                    onDismissInput()
                    onDraftChange(draft.copy(kind = kind))
                }
                MeasureInputs(item, draft, incrementGrams, onDraftChange, onDismissInput)
                if (item.exercise.snapshotMeasurement == "DURATION") {
                    StepInput(
                        label = stringResource(R.string.set_duration_seconds),
                        value = draft.durationSec,
                        onValueChange = { onDraftChange(draft.copy(durationSec = it)) },
                        keyboardType = KeyboardType.Number,
                        onDismissInput = onDismissInput,
                        onDecrease = { onDraftChange(draft.copy(durationSec = adjustDuration(draft.durationSec, -15))) },
                        onIncrease = { onDraftChange(draft.copy(durationSec = adjustDuration(draft.durationSec, 15))) },
                        decreaseDescription = stringResource(R.string.set_duration_decrease),
                        increaseDescription = stringResource(R.string.set_duration_increase),
                        testTag = "workout-duration-input",
                    )
                }
                val pressSource = remember { MutableInteractionSource() }
                val pressed by pressSource.collectIsPressedAsState()
                val buttonScale = animateFloatAsState(if (pressed) 0.98f else 1f, tween(120), label = "Set button press")
                Button(
                    onClick = onRecord,
                    enabled = !busy,
                    interactionSource = pressSource,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).graphicsLayer {
                        scaleX = buttonScale.value
                        scaleY = scaleX
                    }.testTag("record-current-set"),
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(stringResource(if (draft.editingSetId == null) R.string.record_set else R.string.set_edit_save))
                }
                if (draft.editingSetId != null) {
                    FilledTonalButton(
                        onClick = { onDismissInput(); onDraftChange(draft.copy(editingSetId = null)) },
                        enabled = !busy,
                        shape = MaterialTheme.shapes.small,
                    ) { Text(stringResource(R.string.set_edit_cancel)) }
                }
            }
            val visibleSets = sets.filter { draft.editingSetId == null || it.setId == draft.editingSetId }
            var showAllSets by rememberSaveable { mutableStateOf(false) }
            val visibleIds = (if (showAllSets) visibleSets else visibleSets.takeLast(3)).map { it.setId }.toSet()
            if (visibleSets.size > 3 && draft.editingSetId == null) {
                FilledTonalButton(onClick = { showAllSets = !showAllSets }, shape = MaterialTheme.shapes.small) {
                    val label = if (showAllSets) stringResource(R.string.workout_show_fewer_sets)
                    else stringResource(R.string.workout_show_all_sets, visibleSets.size)
                    Text(label)
                }
            }
            val setsByKind = remember(sets) { sets.groupBy { it.kind } }
            setsByKind.forEach { (kind, group) ->
                group.forEachIndexed { index, set ->
                    if (set.setId in visibleIds) {
                        val warmup = kind == "WARMUP"
                        key(set.setId) {
                            SetRow(
                                set = set,
                                measureMode = item.exercise.snapshotMeasurement,
                                label = stringResource(if (warmup) R.string.set_warmup_number else R.string.set_work_number, index + 1),
                                testTag = "set-row-${kind}-${index + 1}",
                                editTag = "edit-set-${kind}-${index + 1}",
                                active = editable && !busy,
                                onEdit = {
                                    onDismissInput()
                                    onDraftChange(draft.copy(
                                        weight = set.weightGrams?.let(::formatKg).orEmpty(),
                                        reps = set.reps?.toString().orEmpty(),
                                        durationSec = set.durationSec?.toString().orEmpty(),
                                        kind = set.kind,
                                        editingSetId = set.setId,
                                        fromHistory = false,
                                    ))
                                },
                            )
                        }
                    }
                }
            }
            if (editable) {
                FilledTonalButton(
                    onClick = if (sets.isEmpty()) onSkip else onComplete,
                    enabled = !busy,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    shape = MaterialTheme.shapes.small,
                ) { Text(stringResource(if (sets.isEmpty()) R.string.exercise_skip else R.string.exercise_complete)) }
            }
        }
    }
}

@Composable
private fun MeasureInputs(
    item: SessionExerciseWithSets,
    draft: SetDraft,
    incrementGrams: Int,
    onDraftChange: (SetDraft) -> Unit,
    onDismissInput: () -> Unit,
) {
    val weighted = item.exercise.snapshotMeasurement == "WEIGHT_REPS"
    if (!weighted && item.exercise.snapshotMeasurement != "REPS") return
    val weight: @Composable (Modifier) -> Unit = { modifier ->
        StepInput(
            label = stringResource(R.string.set_weight),
            value = draft.weight,
            onValueChange = { onDraftChange(draft.copy(weight = it, fromHistory = false)) },
            keyboardType = KeyboardType.Decimal,
            onDismissInput = onDismissInput,
            onDecrease = { onDraftChange(draft.copy(weight = adjustWeight(draft.weight, -incrementGrams), fromHistory = false)) },
            onIncrease = { onDraftChange(draft.copy(weight = adjustWeight(draft.weight, incrementGrams), fromHistory = false)) },
            decreaseDescription = stringResource(R.string.set_weight_decrease_by, formatKg(incrementGrams)),
            increaseDescription = stringResource(R.string.set_weight_increase_by, formatKg(incrementGrams)),
            testTag = "workout-weight-input",
            modifier = modifier,
        )
    }
    val reps: @Composable (Modifier) -> Unit = { modifier ->
        StepInput(
            label = stringResource(R.string.set_reps),
            value = draft.reps,
            onValueChange = { onDraftChange(draft.copy(reps = it, fromHistory = false)) },
            keyboardType = KeyboardType.Number,
            onDismissInput = onDismissInput,
            onDecrease = { onDraftChange(draft.copy(reps = adjustReps(draft.reps, -1), fromHistory = false)) },
            onIncrease = { onDraftChange(draft.copy(reps = adjustReps(draft.reps, 1), fromHistory = false)) },
            decreaseDescription = stringResource(R.string.set_reps_decrease),
            increaseDescription = stringResource(R.string.set_reps_increase),
            testTag = "workout-reps-input",
            modifier = modifier,
        )
    }
    BoxWithConstraints {
        if (weighted && maxWidth >= 240.dp && LocalDensity.current.fontScale < 1.5f) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                weight(Modifier.weight(1f))
                reps(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (weighted) weight(Modifier.fillMaxWidth())
                reps(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun SetRow(set: PerformedSetEntity, measureMode: String, label: String, testTag: String, editTag: String, active: Boolean, onEdit: () -> Unit) {
    val opacity = remember { Animatable(0f) }
    LaunchedEffect(Unit) { opacity.animateTo(1f, tween(180)) }
    val editDescription = stringResource(R.string.set_edit_content_description, label)
    val value = when (measureMode) {
        "REPS" -> stringResource(R.string.set_value_reps, set.reps ?: 0)
        "DURATION" -> stringResource(R.string.set_value_duration, set.durationSec ?: 0)
        else -> stringResource(R.string.set_value, formatKg(set.weightGrams), set.reps?.toString() ?: "—")
    }
    Surface(
        modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = opacity.value }.testTag(testTag),
        color = if (set.kind == "WARMUP") MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.small,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, modifier = Modifier.weight(0.8f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                value,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
            )
            if (active) {
                FilledTonalIconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(48.dp).testTag(editTag).semantics { contentDescription = editDescription },
                ) { Text("✎", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
private fun StepInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    onDismissInput: () -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    decreaseDescription: String,
    increaseDescription: String,
    testTag: String,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier, color = colors.surfaceContainerHigh, shape = MaterialTheme.shapes.small) {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            androidx.compose.material3.TextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag(testTag).semantics { contentDescription = label },
                placeholder = {
                    Text(
                        stringResource(R.string.number_input_placeholder),
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDismissInput() }),
                textStyle = (if (value.isEmpty()) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.headlineLarge)
                    .copy(textAlign = TextAlign.Center, fontFeatureSettings = "tnum"),
                colors = androidx.compose.material3.TextFieldDefaults.colors(
                    focusedContainerColor = colors.surfaceContainerHigh,
                    unfocusedContainerColor = colors.surfaceContainerHigh,
                    focusedTextColor = colors.primary,
                    unfocusedTextColor = colors.primary,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                FilledTonalIconButton(
                    onClick = { onDismissInput(); onDecrease() },
                    modifier = Modifier.size(48.dp).semantics { contentDescription = decreaseDescription },
                    shape = MaterialTheme.shapes.small,
                ) { Text("−", style = MaterialTheme.typography.titleLarge) }
                FilledTonalIconButton(
                    onClick = { onDismissInput(); onIncrease() },
                    modifier = Modifier.size(48.dp).semantics { contentDescription = increaseDescription },
                    shape = MaterialTheme.shapes.small,
                ) { Text("+", style = MaterialTheme.typography.titleLarge) }
            }
        }
    }
}

@Composable
private fun HistoryDetails(repository: WorkoutRepository, sessionId: String, onClose: () -> Unit) {
    val data by repository.exercises(sessionId).collectAsState(initial = emptyList())
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.history_sets_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                data.forEach { exercise ->
                    Text(exercise.exercise.snapshotName, style = MaterialTheme.typography.titleSmall)
                    val displayedSets = displayOrderedSets(exercise.sets)
                    val displayedWarmups = displayedSets.filter { it.kind == "WARMUP" }
                    val displayedWork = displayedSets.filter { it.kind == "WORK" }
                    displayedSets.forEach { set ->
                        val label = if (set.kind == "WARMUP") {
                            stringResource(R.string.set_warmup_number, displayedWarmups.indexOf(set) + 1)
                        } else {
                            val number = displayedWork.indexOf(set) + 1
                            stringResource(R.string.set_work_number, number)
                        }
                        SetRow(set, exercise.exercise.snapshotMeasurement, label, "history-row-${set.setId}", "history-edit-${set.setId}", active = false, onEdit = {})
                    }
                }
                if (data.isEmpty()) Text(stringResource(R.string.history_no_sets), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { FilledTonalButton(onClick = onClose, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.dialog_close)) } },
    )
}

internal fun displayOrderedSets(sets: List<PerformedSetEntity>): List<PerformedSetEntity> =
    sets.sortedWith(compareBy<PerformedSetEntity> { if (it.kind == "WARMUP") 0 else 1 }.thenBy { it.orderIndex })

internal fun adjustWeight(value: String, incrementGrams: Int): String {
    if (value.isBlank() && incrementGrams < 0) return value
    val current = value.trim().replace(',', '.').toBigDecimalOrNull() ?: BigDecimal.ZERO
    val step = BigDecimal(incrementGrams).divide(BigDecimal(1000))
    return current.add(step).coerceAtLeast(BigDecimal.ZERO).stripTrailingZeros().toPlainString()
}

private fun BigDecimal.coerceAtLeast(minimum: BigDecimal): BigDecimal = if (this < minimum) minimum else this

internal fun adjustReps(value: String, delta: Int): String {
    if (value.isBlank() && delta < 0) return value
    val current = value.trim().toIntOrNull() ?: 0
    return (current.toLong() + delta).coerceIn(1L, 1_000L).toString()
}

internal fun adjustDuration(value: String, delta: Int): String {
    if (value.isBlank() && delta < 0) return value
    val current = value.trim().toIntOrNull() ?: 0
    return (current.toLong() + delta).coerceIn(1L, Int.MAX_VALUE.toLong()).toString()
}

private fun formatKg(grams: Int?): String = grams?.let {
    BigDecimal(it).divide(BigDecimal(1000)).stripTrailingZeros().toPlainString()
} ?: "—"
