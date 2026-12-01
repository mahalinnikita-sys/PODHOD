package ru.podhod.app.feature.screens

import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.podhod.app.R
import ru.podhod.app.core.design.CompactSearchField
import ru.podhod.app.core.design.InputDismissal
import ru.podhod.app.core.design.OutlinedNumberInput
import ru.podhod.app.core.design.dismissInputOnBackgroundTap
import ru.podhod.app.core.design.rememberInputDismissal
import ru.podhod.app.core.design.podhodFilterChipColors

/** Screen-facing projections; the navigation layer maps Room/repository models into these values. */
data class ProgramsUiState(
    val templates: List<ProgramTemplateUi> = emptyList(),
    val exercises: List<CatalogExerciseUi> = emptyList(),
    val sequences: List<ProgramSequenceUi> = emptyList(),
    val activeSequenceId: String? = null,
    val selectedTemplateId: String? = null,
    val catalogImportPreview: CatalogImportPreviewUi? = null,
    val templateImportPreview: TemplateImportPreviewUi? = null,
)

data class CatalogImportPreviewUi(val total: Int, val newCount: Int, val conflictCount: Int)
data class TemplateImportPreviewUi(val templates: Int, val conflicts: Int, val newExercises: Int, val reusedExercises: Int)

data class ProgramTemplateUi(
    val id: String,
    val name: String,
    val description: String? = null,
    val isArchived: Boolean = false,
    /** Set for the predefined A/B/C templates; B and C may intentionally have no exercises. */
    val starterCode: String? = null,
)

enum class ExerciseMeasureMode { WEIGHT_REPS, REPS, DURATION }

private enum class ProgramSection(val label: Int) {
    TRAININGS(R.string.program_section_trainings),
    EXERCISES(R.string.program_section_exercises),
    QUEUE(R.string.program_section_queue),
}

data class CatalogExerciseUi(
    val id: String,
    val name: String,
    val measureMode: ExerciseMeasureMode = ExerciseMeasureMode.WEIGHT_REPS,
    val defaultIncrementGrams: Int = 2_500,
    val defaultRestSec: Int = 0,
    val isArchived: Boolean = false,
    val primaryMuscle: String? = null,
    val equipment: String? = null,
    val weightMeaning: String = "TOTAL_LOAD",
    val unilateralMode: String = "SINGLE",
)

data class TemplateExerciseUi(
    val id: String,
    val exerciseId: String,
    val name: String,
    val measureMode: ExerciseMeasureMode = ExerciseMeasureMode.WEIGHT_REPS,
    val orderIndex: Int,
    val targetWorkSets: Int,
    val targetRepsMin: Int? = null,
    val targetRepsMax: Int? = null,
    val defaultWeightGrams: Int? = null,
    val restSec: Int? = null,
    val incrementGrams: Int? = null,
    val isArchived: Boolean = false,
)

data class ProgramSequenceEntryUi(
    val templateId: String,
    val templateName: String,
    val sequenceEntryId: String = "",
    val hasExercises: Boolean = true,
)

data class ProgramSequenceUi(
    val id: String,
    val title: String,
    val entries: List<ProgramSequenceEntryUi>,
    val nextIndex: Int,
    val isActive: Boolean = false,
) {
    val nextEntry: ProgramSequenceEntryUi?
        get() = entries.getOrNull(nextIndex)
}

/**
 * Callback-driven UI boundary. Implementations should call ProgramRepository and surface write
 * failures in their owning state; this composable never reports a write as successful on its own.
 */
data class ProgramsActions(
    val onCreateTemplate: (name: String) -> Unit = {},
    val onRenameTemplate: (templateId: String, name: String) -> Unit = { _, _ -> },
    val onDuplicateTemplate: (templateId: String) -> Unit = {},
    val onDeleteTemplate: (templateId: String) -> Unit = {},
    val onSelectTemplate: (templateId: String) -> Unit = {},
    val onCreateExercise: (String, ExerciseMeasureMode, String?, String?, Int, Int, String, String) -> Unit = { _, _, _, _, _, _, _, _ -> },
    val onUpdateExercise: (String, String, ExerciseMeasureMode, String?, String?, Int, Int, String, String) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    val onDeleteExercise: (id: String) -> Unit = {},
    val onAddExerciseToTemplate: (templateId: String, exerciseId: String) -> Unit = { _, _ -> },
    val onUpdateTemplateExercise: (id: String, sets: Int, repsMin: Int?, repsMax: Int?, defaultWeightGrams: Int?, restSec: Int?, incrementGrams: Int?) -> Unit = { _, _, _, _, _, _, _ -> },
    val onRemoveExerciseFromTemplate: (templateExerciseId: String) -> Unit = {},
    val onReorderTemplateExercise: (templateExerciseId: String, direction: Int) -> Unit = { _, _ -> },
    val onActivateSequence: (sequenceId: String) -> Unit = {},
    val onCreateSequence: (title: String, templateIds: List<String>) -> Unit = { _, _ -> },
    val onRenameSequence: (sequenceId: String, title: String) -> Unit = { _, _ -> },
    val onAddTemplateToSequence: (sequenceId: String, templateId: String) -> Unit = { _, _ -> },
    val onRemoveTemplateFromSequence: (sequenceId: String, sequenceEntryId: String) -> Unit = { _, _ -> },
    val onReorderSequenceEntry: (sequenceId: String, sequenceEntryId: String, direction: Int) -> Unit = { _, _, _ -> },
    val onStartNextInSequence: () -> Unit = {},
    val onSkipNextInSequence: () -> Unit = {},
    val onStartTemplate: (templateId: String) -> Unit = {},
    val onChooseCatalogImport: () -> Unit = {},
    val onConfirmCatalogImport: (ImportConflictChoice) -> Unit = {},
    val onDismissCatalogImport: () -> Unit = {},
    val onChooseTemplateImport: () -> Unit = {},
    val onConfirmTemplateImport: (TemplateConflictChoice) -> Unit = {},
    val onDismissTemplateImport: () -> Unit = {},
)

private data class CatalogDeletion(val id: String, val name: String, val template: Boolean)

enum class ImportConflictChoice { SKIP, UPDATE, CREATE_NEW }
enum class TemplateConflictChoice { COPY, UPDATE }

@Composable
fun ProgramsScreen(
    state: ProgramsUiState,
    templateExercises: List<TemplateExerciseUi>,
    actions: ProgramsActions,
    modifier: Modifier = Modifier,
) {
    var section by remember { mutableStateOf(ProgramSection.TRAININGS) }
    var exerciseQuery by remember { mutableStateOf("") }
    var muscleFilter by remember { mutableStateOf<String?>(null) }
    var muscleFilterExpanded by remember { mutableStateOf(false) }
    var templateDialog by remember { mutableStateOf<TemplateDialog?>(null) }
    var exerciseDialog by remember { mutableStateOf<ExerciseDialog?>(null) }
    var templateExerciseDialog by remember { mutableStateOf<TemplateExerciseUi?>(null) }
    var editingTemplateId by remember { mutableStateOf<String?>(null) }
    var createSequenceDialog by remember { mutableStateOf(false) }
    var deletion by remember { mutableStateOf<CatalogDeletion?>(null) }
    val input = rememberInputDismissal()

    val activeTemplates = remember(state.templates) { state.templates.filterNot(ProgramTemplateUi::isArchived) }
    val selectedTemplate = activeTemplates.firstOrNull { it.id == state.selectedTemplateId } ?: activeTemplates.firstOrNull()
    val availableExercises = remember(state.exercises) { state.exercises.filterNot(CatalogExerciseUi::isArchived) }
    val muscles = remember(availableExercises) { availableExercises.mapNotNull(CatalogExerciseUi::primaryMuscle).distinct().sorted() }
    val activeMuscle = muscleFilter?.takeIf { it in muscles }
    val visibleExercises = remember(availableExercises, exerciseQuery, activeMuscle) {
        val query = exerciseQuery.trim()
        availableExercises.filter { exercise ->
            (activeMuscle == null || exercise.primaryMuscle == activeMuscle) &&
                (query.isEmpty() || exercise.name.contains(query, ignoreCase = true) ||
                    exercise.primaryMuscle?.contains(query, ignoreCase = true) == true ||
                    exercise.equipment?.contains(query, ignoreCase = true) == true)
        }
    }
    val activeSequence = state.sequences.firstOrNull { it.id == state.activeSequenceId }
        ?: state.sequences.firstOrNull { it.isActive }

    val editorTemplate = selectedTemplate?.takeIf { it.id == editingTemplateId }
    if (editorTemplate != null) {
        Column(
            modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FilledTonalButton(onClick = { editingTemplateId = null }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.program_editor_back))
            }
            Text(editorTemplate.name, style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.program_editor_autosave), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TemplateContents(
                template = editorTemplate,
                entries = templateExercises.sortedBy(TemplateExerciseUi::orderIndex),
                exercises = state.exercises.filterNot(CatalogExerciseUi::isArchived),
                onAdd = actions.onAddExerciseToTemplate,
                onEdit = { templateExerciseDialog = it },
                onRemove = actions.onRemoveExerciseFromTemplate,
                onMove = actions.onReorderTemplateExercise,
            )
        }
        templateExerciseDialog?.let { item ->
            TemplateExerciseEditorDialog(
                item = item,
                onDismiss = { templateExerciseDialog = null },
                onSubmit = { sets, repsMin, repsMax, weight, rest, increment ->
                    actions.onUpdateTemplateExercise(item.id, sets, repsMin, repsMax, weight, rest, increment)
                    templateExerciseDialog = null
                },
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().preferredFrameRate(FrameRateCategory.High).dismissInputOnBackgroundTap(input),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("program-title") {
            Text(
                stringResource(R.string.program_title),
                Modifier.testTag("program-screen-title"),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        item("program-tabs") {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ProgramSection.entries.forEach { tab ->
                    FilterChip(
                        selected = section == tab,
                        onClick = { input.dismiss(); section = tab },
                        colors = podhodFilterChipColors(),
                        label = { Text(stringResource(tab.label), maxLines = 2) },
                    )
                }
            }
        }
        when (section) {
            ProgramSection.QUEUE -> item("program-queue") {
                SequenceSection(
                    sequences = state.sequences,
                    templates = activeTemplates,
                    activeSequence = activeSequence,
                    onActivate = actions.onActivateSequence,
                    onCreate = { createSequenceDialog = true },
                    onRename = actions.onRenameSequence,
                    onAddTemplate = actions.onAddTemplateToSequence,
                    onRemoveTemplate = actions.onRemoveTemplateFromSequence,
                    onReorderEntry = actions.onReorderSequenceEntry,
                    onStartNext = actions.onStartNextInSequence,
                    onSkipNext = actions.onSkipNextInSequence,
                )
            }
            ProgramSection.TRAININGS -> {
                item("templates-heading") {
                    SectionHeading(
                        title = stringResource(R.string.program_templates_heading),
                        actionLabel = stringResource(R.string.program_template_create),
                        onAction = { templateDialog = TemplateDialog.Create },
                        importLabel = stringResource(R.string.program_import_templates),
                        onImport = actions.onChooseTemplateImport,
                    )
                }
                if (activeTemplates.isEmpty()) item("templates-empty") {
                    InfoCard(text = stringResource(R.string.program_templates_empty))
                }
                items(activeTemplates, key = { "template-" + it.id }) { template ->
                    Box(Modifier.animateItem(fadeInSpec = tween(200), fadeOutSpec = tween(180))) {
                        TemplateCard(
                            template = template,
                            selected = selectedTemplate?.id == template.id,
                            onSelect = { actions.onSelectTemplate(template.id) },
                            onEdit = { actions.onSelectTemplate(template.id); editingTemplateId = template.id },
                            onStart = { actions.onStartTemplate(template.id) },
                            onRename = { templateDialog = TemplateDialog.Rename(template.id, template.name) },
                            onDuplicate = { actions.onDuplicateTemplate(template.id) },
                            onDelete = { deletion = CatalogDeletion(template.id, template.name, template = true) },
                        )
                    }
                }
            }
            ProgramSection.EXERCISES -> {
                item("catalog-heading") {
                    SectionHeading(
                        title = stringResource(R.string.program_catalog_heading),
                        actionLabel = stringResource(R.string.program_exercise_create),
                        onAction = { exerciseDialog = ExerciseDialog.Create },
                        importLabel = stringResource(R.string.program_import_catalog),
                        onImport = actions.onChooseCatalogImport,
                    )
                }
                item("exercise-search") {
                    CompactSearchField(
                        value = exerciseQuery, onValueChange = { exerciseQuery = it },
                        label = stringResource(R.string.program_catalog_search),
                        modifier = Modifier.testTag("exercise-catalog-search"),
                    )
                }
                if (muscles.isNotEmpty()) item("exercise-filter") {
                    Box {
                        FilterChip(
                            selected = activeMuscle != null, onClick = { input.dismiss(); muscleFilterExpanded = true },
                            colors = podhodFilterChipColors(),
                            label = { Text(activeMuscle ?: stringResource(R.string.program_all_muscles)) },
                        )
                        DropdownMenu(expanded = muscleFilterExpanded, onDismissRequest = { muscleFilterExpanded = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.program_all_muscles)) },
                                onClick = { muscleFilter = null; muscleFilterExpanded = false })
                            muscles.forEach { muscle ->
                                DropdownMenuItem(text = { Text(muscle) },
                                    onClick = { muscleFilter = muscle; muscleFilterExpanded = false })
                            }
                        }
                    }
                }
                if (visibleExercises.isEmpty()) item("catalog-empty") {
                    InfoCard(text = stringResource(R.string.program_catalog_empty))
                }
                items(visibleExercises, key = { "exercise-" + it.id }) { exercise ->
                    Box(Modifier.animateItem(fadeInSpec = tween(200), fadeOutSpec = tween(180))) {
                        ExerciseCard(
                            exercise = exercise,
                            onEdit = { exerciseDialog = ExerciseDialog.Edit(exercise) },
                            onDelete = { deletion = CatalogDeletion(exercise.id, exercise.name, template = false) },
                        )
                    }
                }
            }
        }
    }

    deletion?.let { target ->
        AlertDialog(
            onDismissRequest = { deletion = null },
            title = { Text(stringResource(R.string.program_delete_title, target.name)) },
            text = {
                Text(stringResource(
                    if (target.template) R.string.program_delete_template_message else R.string.program_delete_exercise_message,
                ))
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    deletion = null
                    if (target.template) actions.onDeleteTemplate(target.id) else actions.onDeleteExercise(target.id)
                }) { Text(stringResource(R.string.program_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { deletion = null }) { Text(stringResource(R.string.dialog_close)) }
            },
        )
    }

    templateDialog?.let { dialog ->
        TemplateNameDialog(
            dialog = dialog,
            onDismiss = { templateDialog = null },
            onSubmit = { name ->
                when (dialog) {
                    TemplateDialog.Create -> actions.onCreateTemplate(name)
                    is TemplateDialog.Rename -> actions.onRenameTemplate(dialog.templateId, name)
                }
                templateDialog = null
            },
        )
    }
    exerciseDialog?.let { dialog ->
        ExerciseEditorDialog(
            dialog = dialog,
            onDismiss = { exerciseDialog = null },
            onSubmit = { name, mode, muscle, equipment, increment, rest, weightMeaning, unilateralMode ->
                when (dialog) {
                    ExerciseDialog.Create -> actions.onCreateExercise(name, mode, muscle, equipment, increment, rest, weightMeaning, unilateralMode)
                    is ExerciseDialog.Edit -> actions.onUpdateExercise(dialog.exercise.id, name, mode, muscle, equipment, increment, rest, weightMeaning, unilateralMode)
                }
                exerciseDialog = null
            },
        )
    }
    templateExerciseDialog?.let { item ->
        TemplateExerciseEditorDialog(
            item = item,
            onDismiss = { templateExerciseDialog = null },
            onSubmit = { sets, repsMin, repsMax, weight, rest, increment ->
                actions.onUpdateTemplateExercise(item.id, sets, repsMin, repsMax, weight, rest, increment)
                templateExerciseDialog = null
            },
        )
    }
    if (createSequenceDialog) {
        CreateSequenceDialog(
            templates = activeTemplates,
            onDismiss = { createSequenceDialog = false },
            onCreate = { title, ids ->
                actions.onCreateSequence(title, ids)
                createSequenceDialog = false
            },
        )
    }
    state.catalogImportPreview?.let { preview ->
        var choice by remember(preview) { mutableStateOf(ImportConflictChoice.SKIP) }
        AlertDialog(
            onDismissRequest = actions.onDismissCatalogImport,
            title = { Text(stringResource(R.string.program_import_preview_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.program_import_preview_summary, preview.total, preview.newCount, preview.conflictCount))
                    Text(stringResource(R.string.program_import_safe_note), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ImportConflictChoice.entries.forEach { option ->
                        FilterChip(selected = choice == option, onClick = { choice = option }, colors = podhodFilterChipColors(), label = { Text(stringResource(option.label())) })
                    }
                }
            },
            confirmButton = { Button(onClick = { actions.onConfirmCatalogImport(choice) }) { Text(stringResource(R.string.program_import_confirm)) } },
            dismissButton = { FilledTonalButton(onClick = actions.onDismissCatalogImport) { Text(stringResource(R.string.dialog_close)) } },
        )
    }
    state.templateImportPreview?.let { preview ->
        var choice by remember(preview) { mutableStateOf(TemplateConflictChoice.COPY) }
        AlertDialog(
            onDismissRequest = actions.onDismissTemplateImport,
            title = { Text(stringResource(R.string.program_template_import_preview_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.program_template_import_preview_summary, preview.templates, preview.conflicts, preview.newExercises, preview.reusedExercises))
                    Text(stringResource(R.string.program_template_import_safe_note), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TemplateConflictChoice.entries.forEach { option ->
                        FilterChip(selected = choice == option, onClick = { choice = option }, colors = podhodFilterChipColors(), label = { Text(stringResource(if (option == TemplateConflictChoice.COPY) R.string.program_template_import_copy else R.string.program_template_import_update)) })
                    }
                }
            },
            confirmButton = { Button(onClick = { actions.onConfirmTemplateImport(choice) }) { Text(stringResource(R.string.program_import_confirm)) } },
            dismissButton = { FilledTonalButton(onClick = actions.onDismissTemplateImport) { Text(stringResource(R.string.dialog_close)) } },
        )
    }
}

private fun ImportConflictChoice.label() = when (this) {
    ImportConflictChoice.SKIP -> R.string.program_import_skip
    ImportConflictChoice.UPDATE -> R.string.program_import_update
    ImportConflictChoice.CREATE_NEW -> R.string.program_import_create_new
}

@Composable
private fun SequenceSection(
    sequences: List<ProgramSequenceUi>,
    templates: List<ProgramTemplateUi>,
    activeSequence: ProgramSequenceUi?,
    onActivate: (String) -> Unit,
    onCreate: () -> Unit,
    onRename: (String, String) -> Unit,
    onAddTemplate: (String, String) -> Unit,
    onRemoveTemplate: (String, String) -> Unit,
    onReorderEntry: (String, String, Int) -> Unit,
    onStartNext: () -> Unit,
    onSkipNext: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var addTemplateExpanded by remember { mutableStateOf(false) }
    var editingTitle by remember(activeSequence?.id) { mutableStateOf<String?>(null) }
    var titleDraft by remember(activeSequence?.id, activeSequence?.title) {
        mutableStateOf(activeSequence?.title.orEmpty())
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeading(
            title = stringResource(R.string.program_sequence_heading),
            actionLabel = stringResource(R.string.program_sequence_create),
            onAction = onCreate,
        )
        if (activeSequence == null) {
            if (sequences.isEmpty()) {
                InfoCard(text = stringResource(R.string.program_sequence_none))
            } else {
                var expanded by remember { mutableStateOf(false) }
                var selectedId by remember(sequences) { mutableStateOf(sequences.first().id) }
                val selected = sequences.firstOrNull { it.id == selectedId } ?: sequences.first()
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.program_sequence_choose_existing), style = MaterialTheme.typography.bodyMedium)
                        Box {
                            FilledTonalButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(selected.title, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("⌄", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                sequences.forEach { sequence ->
                                    DropdownMenuItem(
                                        text = { Text(sequence.title) },
                                        onClick = { selectedId = sequence.id; expanded = false },
                                    )
                                }
                            }
                        }
                        FilledTonalButton(onClick = { onActivate(selected.id) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.program_sequence_activate))
                        }
                    }
                }
            }
        } else {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box {
                        FilledTonalButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = activeSequence.title,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text("⌄", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            sequences.forEach { sequence ->
                                DropdownMenuItem(
                                    text = { Text(sequence.title) },
                                    onClick = {
                                        expanded = false
                                        onActivate(sequence.id)
                                    },
                                )
                            }
                        }
                    }
                    val next = activeSequence.nextEntry
                    if (next == null) {
                        Text(stringResource(R.string.program_sequence_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(stringResource(R.string.program_next_workout, next.templateName), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = activeSequence.entries.map(ProgramSequenceEntryUi::templateName)
                                .joinToString(stringResource(R.string.program_sequence_separator)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!next.hasExercises) {
                            Text(
                                stringResource(R.string.program_sequence_empty_template),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(onClick = onStartNext, enabled = next.hasExercises, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.program_start_next))
                        }
                        FilledTonalButton(onClick = onSkipNext, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.program_skip_next))
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            modifier = Modifier.weight(1f),
                            onClick = { titleDraft = activeSequence.title; editingTitle = activeSequence.id },
                        ) { Text(stringResource(R.string.program_sequence_rename)) }
                        Box(modifier = Modifier.weight(1f)) {
                            FilledTonalButton(
                                onClick = { addTemplateExpanded = true },
                                enabled = templates.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.program_sequence_add_template), maxLines = 2, overflow = TextOverflow.Ellipsis) }
                            DropdownMenu(
                                expanded = addTemplateExpanded,
                                onDismissRequest = { addTemplateExpanded = false },
                            ) {
                                templates.forEach { template ->
                                    DropdownMenuItem(
                                        text = { Text(template.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                        onClick = {
                                            onAddTemplate(activeSequence.id, template.id)
                                            addTemplateExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                    activeSequence.entries.forEachIndexed { index, entry ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "${index + 1}. ${entry.templateName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    FilledTonalButton(
                                        modifier = Modifier.fillMaxWidth().testTag("sequence-entry-${entry.sequenceEntryId}-up"),
                                        onClick = { onReorderEntry(activeSequence.id, entry.sequenceEntryId, -1) },
                                        enabled = index > 0 && entry.sequenceEntryId.isNotBlank(),
                                    ) { Text(stringResource(R.string.program_move_up)) }
                                    FilledTonalButton(
                                        modifier = Modifier.fillMaxWidth().testTag("sequence-entry-${entry.sequenceEntryId}-down"),
                                        onClick = { onReorderEntry(activeSequence.id, entry.sequenceEntryId, 1) },
                                        enabled = index < activeSequence.entries.lastIndex && entry.sequenceEntryId.isNotBlank(),
                                    ) { Text(stringResource(R.string.program_move_down)) }
                                    FilledTonalButton(
                                        modifier = Modifier.fillMaxWidth().testTag("sequence-entry-${entry.sequenceEntryId}-remove"),
                                        onClick = { onRemoveTemplate(activeSequence.id, entry.sequenceEntryId) },
                                        enabled = entry.sequenceEntryId.isNotBlank(),
                                    ) { Text(stringResource(R.string.program_sequence_remove_template)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingTitle?.let { sequenceId ->
        AlertDialog(
            onDismissRequest = { editingTitle = null },
            title = { Text(stringResource(R.string.program_sequence_edit_title)) },
            text = {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    label = { Text(stringResource(R.string.program_sequence_name)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        onRename(sequenceId, titleDraft.trim())
                        editingTitle = null
                    },
                    enabled = titleDraft.isNotBlank(),
                ) { Text(stringResource(R.string.program_save)) }
            },
            dismissButton = {
                FilledTonalButton(onClick = { editingTitle = null }) { Text(stringResource(R.string.dialog_close)) }
            },
        )
    }
}

@Composable
private fun SectionHeading(
    title: String,
    actionLabel: String,
    onAction: () -> Unit,
    importLabel: String? = null,
    onImport: () -> Unit = {},
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilledTonalButton(onClick = onAction, shape = MaterialTheme.shapes.small) { Text(actionLabel) }
            if (importLabel != null) FilledTonalButton(onClick = onImport, shape = MaterialTheme.shapes.small) { Text(importLabel) }
        }
    }
}

@Composable
private fun TemplateCard(
    template: ProgramTemplateUi,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onStart: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    template.name,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onSelect).padding(vertical = 10.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                )
                WorkoutMenu(stringResource(R.string.program_item_actions, template.name)) { close ->
                    DropdownMenuItem(text = { Text(stringResource(R.string.program_edit)) }, onClick = { close(); onEdit() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.program_rename)) }, onClick = { close(); onRename() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.program_duplicate)) }, onClick = { close(); onDuplicate() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.program_delete), color = MaterialTheme.colorScheme.error) },
                        onClick = { close(); onDelete() })
                }
            }
            template.description?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = onStart, shape = MaterialTheme.shapes.small) { Text(stringResource(R.string.program_start_template)) }
        }
    }
}

@Composable
private fun TemplateContents(
    template: ProgramTemplateUi,
    entries: List<TemplateExerciseUi>,
    exercises: List<CatalogExerciseUi>,
    onAdd: (String, String) -> Unit,
    onEdit: (TemplateExerciseUi) -> Unit,
    onRemove: (String) -> Unit,
    onMove: (String, Int) -> Unit,
) {
    val largeFont = LocalDensity.current.fontScale >= 1.2f
    var addExpanded by remember(template.id) { mutableStateOf(false) }
        // Reusing the same exercise in multiple template positions is allowed (for example, a later variation).
        val availableExercises = exercises
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.program_contents, template.name), style = MaterialTheme.typography.titleMedium)
            Box(modifier = Modifier.align(Alignment.End)) {
                FilledTonalButton(onClick = { addExpanded = true }, enabled = availableExercises.isNotEmpty()) {
                    Text(stringResource(R.string.program_add_exercise))
                }
                DropdownMenu(expanded = addExpanded, onDismissRequest = { addExpanded = false }) {
                    availableExercises.forEach { exercise ->
                        DropdownMenuItem(
                            text = { Text(exercise.name) },
                            onClick = {
                                addExpanded = false
                                onAdd(template.id, exercise.id)
                            },
                        )
                    }
                }
            }
        }
        if (entries.isEmpty()) {
            InfoCard(text = stringResource(R.string.program_template_empty))
        }
        entries.forEachIndexed { index, item ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = stringResource(
                            R.string.program_template_exercise_summary,
                            item.targetWorkSets,
                            repsText(item.targetRepsMin, item.targetRepsMax),
                            if (item.measureMode == ExerciseMeasureMode.WEIGHT_REPS) {
                                item.defaultWeightGrams?.let { "${formatIncrement(it)} кг" }
                                    ?: stringResource(R.string.program_reps_unspecified)
                            } else {
                                stringResource(R.string.program_no_weight)
                            },
                            item.restSec?.let { stringResource(R.string.program_seconds_value, it) }
                                ?: stringResource(R.string.program_rest_use_exercise_default),
                            item.incrementGrams?.let { "${formatIncrement(it)} кг" }
                                ?: stringResource(R.string.program_use_exercise_default),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            var dragDistance by remember(item.id) { mutableStateOf(0f) }
                            val dragLabel = stringResource(R.string.program_drag_reorder, item.name)
                            Box(
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .pointerInput(item.id, index, entries.size) {
                                        detectDragGestures(
                                            onDragStart = { dragDistance = 0f },
                                            onDragEnd = { dragDistance = 0f },
                                            onDragCancel = { dragDistance = 0f },
                                        ) { change, dragAmount ->
                                            change.consume()
                                            dragDistance += dragAmount.y
                                            val threshold = 48.dp.toPx()
                                            if (dragDistance >= threshold && index < entries.lastIndex) {
                                                onMove(item.id, 1)
                                                dragDistance = 0f
                                            } else if (dragDistance <= -threshold && index > 0) {
                                                onMove(item.id, -1)
                                                dragDistance = 0f
                                            }
                                        }
                                    }
                                    .semantics {
                                        contentDescription = dragLabel
                                        role = Role.Button
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("↕", color = MaterialTheme.colorScheme.primary)
                            }
                            FilledTonalButton(onClick = { onMove(item.id, -1) }, enabled = index > 0) {
                                Text(stringResource(R.string.program_move_up))
                            }
                            FilledTonalButton(onClick = { onMove(item.id, 1) }, enabled = index < entries.lastIndex) {
                                Text(stringResource(R.string.program_move_down))
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            FilledTonalButton(onClick = { onEdit(item) }) { Text(stringResource(R.string.program_edit_defaults)) }
                            FilledTonalButton(onClick = { onRemove(item.id) }) { Text(stringResource(R.string.program_remove)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExerciseCard(exercise: CatalogExerciseUi, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier.weight(1f).clickable(role = Role.Button, onClick = onEdit).padding(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(exercise.name, style = MaterialTheme.typography.titleSmall)
                val details = listOfNotNull(exercise.primaryMuscle, exercise.equipment)
                if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(
                        R.string.program_exercise_summary,
                        stringResource(exercise.measureMode.labelResource()),
                        formatIncrement(exercise.defaultIncrementGrams),
                        exercise.defaultRestSec.takeIf { it > 0 }?.let { stringResource(R.string.program_seconds_value, it) }
                            ?: stringResource(R.string.program_rest_not_set),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            WorkoutMenu(stringResource(R.string.program_item_actions, exercise.name)) { close ->
                DropdownMenuItem(text = { Text(stringResource(R.string.program_edit)) }, onClick = { close(); onEdit() })
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.program_delete), color = MaterialTheme.colorScheme.error) },
                    onClick = { close(); onDelete() },
                )
            }
        }
    }
}

@Composable
private fun InfoCard(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(text, modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private sealed interface TemplateDialog {
    data object Create : TemplateDialog
    data class Rename(val templateId: String, val currentName: String) : TemplateDialog
}

private sealed interface ExerciseDialog {
    data object Create : ExerciseDialog
    data class Edit(val exercise: CatalogExerciseUi) : ExerciseDialog
}

@Composable
private fun TemplateNameDialog(dialog: TemplateDialog, onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    val initial = (dialog as? TemplateDialog.Rename)?.currentName.orEmpty()
    var name by remember(dialog) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (dialog is TemplateDialog.Create) R.string.program_template_create_title else R.string.program_template_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.program_template_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            FilledTonalButton(onClick = { onSubmit(name.trim()) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.program_save))
            }
        },
        dismissButton = { FilledTonalButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_close)) } },
    )
}

@Composable
private fun ExerciseEditorDialog(
    dialog: ExerciseDialog,
    onDismiss: () -> Unit,
    onSubmit: (String, ExerciseMeasureMode, String?, String?, Int, Int, String, String) -> Unit,
) {
    val current = (dialog as? ExerciseDialog.Edit)?.exercise
    var name by remember(dialog) { mutableStateOf(current?.name.orEmpty()) }
    var mode by remember(dialog) { mutableStateOf(current?.measureMode ?: ExerciseMeasureMode.WEIGHT_REPS) }
    var increment by remember(dialog) { mutableStateOf(current?.defaultIncrementGrams?.let(::formatIncrement) ?: "2,5") }
    var rest by remember(dialog) { mutableStateOf(current?.defaultRestSec?.takeIf { it > 0 }?.toString().orEmpty()) }
    var muscle by remember(dialog) { mutableStateOf(current?.primaryMuscle.orEmpty()) }
    var equipment by remember(dialog) { mutableStateOf(current?.equipment.orEmpty()) }
    var weightMeaning by remember(dialog) { mutableStateOf(current?.weightMeaning ?: "TOTAL_LOAD") }
    var unilateralMode by remember(dialog) { mutableStateOf(current?.unilateralMode ?: "SINGLE") }
    var invalidNumbers by remember(dialog) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (current == null) R.string.program_exercise_create_title else R.string.program_exercise_edit_title)) },
        text = {
            val input = rememberInputDismissal()
            Column(
                modifier = Modifier.dismissInputOnBackgroundTap(input).heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.exercise_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = muscle, onValueChange = { muscle = it }, label = { Text(stringResource(R.string.program_primary_muscle)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = equipment, onValueChange = { equipment = it }, label = { Text(stringResource(R.string.program_equipment)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.program_measure_mode), style = MaterialTheme.typography.labelLarge)
                ExerciseMeasureMode.entries.forEach { option ->
                    FilterChip(
                        selected = mode == option,
                        onClick = { input.dismiss(); mode = option },
                        colors = podhodFilterChipColors(),
                        label = { Text(stringResource(option.labelResource())) },
                    )
                }
                OutlinedNumberInput(
                    value = increment,
                    onValueChange = { increment = it },
                    label = stringResource(R.string.program_weight_increment_kg),
                    decimal = true,
                    input = input,
                )
                Text(stringResource(R.string.program_weight_meaning), style = MaterialTheme.typography.labelLarge)
                listOf("TOTAL_LOAD", "SINGLE").forEach { option ->
                    FilterChip(selected = weightMeaning == option, onClick = { input.dismiss(); weightMeaning = option }, colors = podhodFilterChipColors(), label = { Text(stringResource(if (option == "TOTAL_LOAD") R.string.program_total_load else R.string.program_single_implement)) })
                }
                Text(stringResource(R.string.program_unilateral_mode), style = MaterialTheme.typography.labelLarge)
                listOf("SINGLE", "PER_SIDE", "BILATERAL_PAIR").forEach { option ->
                    FilterChip(selected = unilateralMode == option, onClick = { input.dismiss(); unilateralMode = option }, colors = podhodFilterChipColors(), label = { Text(stringResource(when (option) { "PER_SIDE" -> R.string.program_per_side; "BILATERAL_PAIR" -> R.string.program_bilateral_pair; else -> R.string.program_single_movement })) })
                }
                OutlinedNumberInput(
                    value = rest,
                    onValueChange = { rest = it.filter(Char::isDigit) },
                    label = stringResource(R.string.program_rest_seconds),
                    hint = stringResource(R.string.program_rest_not_set),
                    input = input,
                )
                if (invalidNumbers) Text(stringResource(R.string.number_input_check_values), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            FilledTonalButton(
                onClick = {
                    val parsedIncrement = parseIncrementGrams(increment)
                    val parsedRest = if (rest.isBlank()) 0 else rest.toIntOrNull()
                    invalidNumbers = parsedIncrement == null || parsedIncrement <= 0 || parsedRest == null
                    if (!invalidNumbers && parsedIncrement != null && parsedRest != null) {
                        onSubmit(name.trim(), mode, muscle.trim().takeIf(String::isNotEmpty), equipment.trim().takeIf(String::isNotEmpty), parsedIncrement, parsedRest, weightMeaning, unilateralMode)
                    }
                },
                enabled = name.isNotBlank(),
            ) { Text(stringResource(R.string.program_save)) }
        },
        dismissButton = { FilledTonalButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_close)) } },
    )
}

@Composable
private fun TemplateExerciseEditorDialog(
    item: TemplateExerciseUi,
    onDismiss: () -> Unit,
    onSubmit: (Int, Int?, Int?, Int?, Int?, Int?) -> Unit,
) {
    var sets by remember(item.id) { mutableStateOf(item.targetWorkSets.toString()) }
    var repsMin by remember(item.id) { mutableStateOf(item.targetRepsMin?.toString().orEmpty()) }
    var repsMax by remember(item.id) { mutableStateOf(item.targetRepsMax?.toString().orEmpty()) }
    var weight by remember(item.id) { mutableStateOf(item.defaultWeightGrams?.let(::formatIncrement).orEmpty()) }
    var rest by remember(item.id) { mutableStateOf(item.restSec?.toString().orEmpty()) }
    var increment by remember(item.id) { mutableStateOf(item.incrementGrams?.let(::formatIncrement).orEmpty()) }
    var invalidNumbers by remember(item.id) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.program_edit_defaults_title, item.name)) },
        text = {
            val input = rememberInputDismissal()
            Column(
                modifier = Modifier.dismissInputOnBackgroundTap(input).heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IntegerField(sets, { sets = it }, R.string.program_target_sets, input)
                IntegerField(repsMin, { repsMin = it }, R.string.program_target_reps_min, input)
                IntegerField(repsMax, { repsMax = it }, R.string.program_target_reps_max, input)
                if (item.measureMode == ExerciseMeasureMode.WEIGHT_REPS) {
                    OutlinedNumberInput(
                        value = weight,
                        onValueChange = { value -> weight = value.filter { it.isDigit() || it == ',' || it == '.' } },
                        label = stringResource(R.string.program_target_weight_kg),
                        decimal = true,
                        input = input,
                        modifier = Modifier.fillMaxWidth().testTag("template-target-weight"),
                    )
                }
                IntegerField(rest, { rest = it }, R.string.program_rest_override, input)
                OutlinedNumberInput(
                    value = increment,
                    onValueChange = { increment = it },
                    label = stringResource(R.string.program_increment_override_kg),
                    decimal = true,
                    input = input,
                )
                if (invalidNumbers) Text(stringResource(R.string.number_input_check_values), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            FilledTonalButton(onClick = {
                val setCount = sets.toIntOrNull()?.takeIf { it in 1..100 }
                val min = repsMin.toIntOrNull()?.takeIf { it > 0 }
                val max = repsMax.toIntOrNull()?.takeIf { it > 0 }
                val checkWeight = item.measureMode == ExerciseMeasureMode.WEIGHT_REPS && weight.isNotBlank()
                val weightGrams = if (checkWeight) parseIncrementGrams(weight)?.takeIf { it >= 0 } else null
                val restSeconds = rest.toIntOrNull()?.takeIf { it >= 0 }
                val incrementGrams = parseIncrementGrams(increment)?.takeIf { it > 0 }
                invalidNumbers = setCount == null || (repsMin.isNotBlank() && min == null) ||
                    (repsMax.isNotBlank() && max == null) || (min != null && max != null && min > max) ||
                    (checkWeight && weightGrams == null) || (rest.isNotBlank() && restSeconds == null) ||
                    (increment.isNotBlank() && incrementGrams == null)
                if (!invalidNumbers && setCount != null) onSubmit(setCount, min, max, weightGrams, restSeconds, incrementGrams)
            }) { Text(stringResource(R.string.program_save)) }
        },
        dismissButton = { FilledTonalButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_close)) } },
    )
}

@Composable
private fun IntegerField(value: String, onValueChange: (String) -> Unit, label: Int, input: InputDismissal) {
    OutlinedNumberInput(
        value = value,
        onValueChange = { onValueChange(it.filter(Char::isDigit)) },
        label = stringResource(label),
        input = input,
    )
}

@Composable
private fun CreateSequenceDialog(
    templates: List<ProgramTemplateUi>,
    onDismiss: () -> Unit,
    onCreate: (String, List<String>) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(emptyList<String>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.program_sequence_create_title)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.program_sequence_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.program_sequence_choose_templates), style = MaterialTheme.typography.labelLarge)
                templates.forEach { template ->
                    val selected = template.id in selectedIds
                    FilterChip(
                        selected = selected,
                        onClick = {
                            selectedIds = if (selected) selectedIds - template.id else selectedIds + template.id
                        },
                        colors = podhodFilterChipColors(),
                        label = { Text(template.name) },
                    )
                }
                Text(stringResource(R.string.program_sequence_order_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            FilledTonalButton(
                onClick = { onCreate(title.trim(), selectedIds) },
                enabled = title.isNotBlank() && selectedIds.isNotEmpty(),
            ) { Text(stringResource(R.string.program_sequence_create)) }
        },
        dismissButton = { FilledTonalButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_close)) } },
    )
}

private fun ExerciseMeasureMode.labelResource(): Int = when (this) {
    ExerciseMeasureMode.WEIGHT_REPS -> R.string.program_measure_weight_reps
    ExerciseMeasureMode.REPS -> R.string.program_measure_reps
    ExerciseMeasureMode.DURATION -> R.string.program_measure_duration
}

@Composable
private fun repsText(min: Int?, max: Int?): String = when {
    min == null && max == null -> stringResource(R.string.program_reps_unspecified)
    min == null -> stringResource(R.string.program_reps_up_to, max ?: 0)
    max == null || min == max -> stringResource(R.string.program_reps_exact, min)
    else -> stringResource(R.string.program_reps_range, min, max)
}

private fun formatIncrement(grams: Int): String {
    val whole = grams / 1_000
    val remainder = (grams % 1_000) / 100
    return if (remainder == 0) whole.toString() else "$whole,$remainder"
}

private fun parseIncrementGrams(value: String): Int? {
    val grams = value.trim().replace(',', '.').toBigDecimalOrNull()
        ?.movePointRight(3) ?: return null
    return try { grams.intValueExact() } catch (_: ArithmeticException) { null }
}
