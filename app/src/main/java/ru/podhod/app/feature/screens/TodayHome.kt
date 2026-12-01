package ru.podhod.app.feature.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import ru.podhod.app.R
import ru.podhod.app.core.data.local.FinishedSessionSummary
import ru.podhod.app.core.data.local.ProgramSequenceRow
import ru.podhod.app.core.data.local.WorkoutTemplateEntity

@Composable
internal fun WorkoutMenu(
    label: String,
    onOpen: () -> Unit = {},
    content: @Composable (() -> Unit) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        FilledTonalIconButton(
            onClick = { onOpen(); expanded = true },
            modifier = Modifier.semantics { contentDescription = label },
            shape = MaterialTheme.shapes.small,
        ) { Text("⋯", style = MaterialTheme.typography.titleLarge) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            content { expanded = false }
        }
    }
}

@Composable
internal fun TodayHome(
    activeQueue: List<ProgramSequenceRow>,
    templates: List<WorkoutTemplateEntity>,
    finished: List<FinishedSessionSummary>,
    busy: Boolean,
    welcomeMessage: String?,
    emptyHistoryMessage: String?,
    onStartNext: () -> Unit,
    onStartFree: () -> Unit,
    onStartTemplate: (String) -> Unit,
    onOpenProgram: () -> Unit,
    onShowHistory: (String) -> Unit,
    onRepeat: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var showTemplates by rememberSaveable { mutableStateOf(false) }
    val nextIndex = activeQueue.firstOrNull()?.nextIndex ?: 0
    val cycle = if (activeQueue.isEmpty()) emptyList() else
        activeQueue.drop(nextIndex.mod(activeQueue.size)) + activeQueue.take(nextIndex.mod(activeQueue.size))
    val next = cycle.firstOrNull { it.templateArchived == false }
    val exerciseCount = next?.templateExerciseCount ?: 0
    val canStartNext = next != null && exerciseCount > 0
    val context = LocalContext.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (next != null) {
                Text(stringResource(R.string.today_next_workout), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                next?.templateName ?: stringResource(R.string.workout_free_title),
                style = MaterialTheme.typography.titleLarge,
            )
            if (next != null) {
                Text(
                    pluralStringResource(R.plurals.workout_exercise_count, exerciseCount, exerciseCount),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                val queued = cycle.filter { it.templateArchived == false }
                val codes = queued.mapNotNull { entry ->
                    entry.templateName?.substringBefore(" ·")?.takeIf { it in listOf("A", "B", "C") }
                }
                if (codes.size == queued.size && codes.size in 2..3 && codes.distinct().size == codes.size) {
                    val sequenceLabel = queued.joinToString(" → ") { it.templateName.orEmpty() }
                    Row(
                        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = sequenceLabel },
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        codes.forEachIndexed { index, code ->
                            if (index > 0) androidx.compose.material3.HorizontalDivider(
                                Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            Surface(
                                modifier = Modifier.size(32.dp),
                                shape = CircleShape,
                                color = if (index == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = if (index == 0) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            ) { Box(contentAlignment = Alignment.Center) { Text(code, style = MaterialTheme.typography.labelLarge) } }
                        }
                    }
                } else queued.getOrNull(1)?.templateName?.let { upcoming ->
                    Text(stringResource(R.string.today_queue_following, upcoming), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Button(
                onClick = if (canStartNext) onStartNext else if (next == null) onStartFree else onOpenProgram,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.small,
            ) {
                Text(stringResource(if (next == null || canStartNext) R.string.start_workout else R.string.today_open_program))
            }
        }
    }
    if (next != null || templates.any { !it.isArchived }) {
        FilledTonalButton(
            onClick = { showTemplates = true },
            enabled = !busy,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.today_choose_workout)) }
    }
    if (next != null) {
        FilledTonalButton(onClick = onStartFree, enabled = !busy, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.workout_free_title))
        }
    }
    welcomeMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Text(stringResource(R.string.today_recent), style = MaterialTheme.typography.titleLarge)
    if (finished.isEmpty()) {
        Text(emptyHistoryMessage ?: stringResource(R.string.empty_history), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    finished.forEach { item ->
        val session = item.session
        val title = templates.firstOrNull { it.templateId == session.sourceTemplateId }?.name
            ?: item.exerciseSummary.takeIf(String::isNotBlank)
            ?: stringResource(R.string.workout_free_title)
        val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(session.startWallTimeEpochMs))
        val activeTime = session.finishTimeEpochMs?.let {
            formatElapsed(context, (it - session.startWallTimeEpochMs - session.accumulatedPauseMs).coerceAtLeast(0))
        }
        Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = { onShowHistory(session.sessionId) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("today-history-open"),
                    color = MaterialTheme.colorScheme.surface,
                ) {
                    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        val completion = if (session.state == "ENDED_EARLY") stringResource(R.string.today_ended_early) else null
                        Text(listOfNotNull(date, activeTime, completion).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        Text(
                            pluralStringResource(R.plurals.today_work_set_count, item.workSetCount, item.workSetCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                WorkoutMenu(stringResource(R.string.today_history_actions)) { close ->
                    DropdownMenuItem(text = { Text(stringResource(R.string.workout_show_sets)) }, onClick = { close(); onShowHistory(session.sessionId) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.workout_repeat_session)) }, enabled = !busy, onClick = { close(); onRepeat(session.sessionId) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.progress_delete), color = MaterialTheme.colorScheme.error) }, enabled = !busy, onClick = { close(); onDelete(session.sessionId) })
                }
            }
        }
    }
    if (showTemplates) {
        AlertDialog(
            onDismissRequest = { showTemplates = false },
            title = { Text(stringResource(R.string.today_choose_workout)) },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(templates.size) { index ->
                        val template = templates[index]
                        if (!template.isArchived) DropdownMenuItem(text = { Text(template.name) }, onClick = {
                            showTemplates = false
                            onStartTemplate(template.templateId)
                        })
                    }
                }
            },
            confirmButton = { FilledTonalButton(onClick = { showTemplates = false }) { Text(stringResource(R.string.dialog_close)) } },
        )
    }
}
