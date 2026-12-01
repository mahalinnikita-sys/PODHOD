package ru.podhod.app.feature.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.Modifier
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ru.podhod.app.R
import ru.podhod.app.core.data.settings.PodhodSettingsDataStore
import ru.podhod.app.core.copy.CopyEvent
import ru.podhod.app.core.copy.CopyTone
import ru.podhod.app.core.copy.EmotionMessageCatalog
import ru.podhod.app.core.copy.MessageFrequency
import ru.podhod.app.core.design.PodhodThemeOption
import ru.podhod.app.feature.navigation.components.PodhodBottomBar
import ru.podhod.app.core.data.local.PodhodApplication
import ru.podhod.app.core.data.local.ProgramFailure
import ru.podhod.app.core.data.local.TemplateExerciseWithDefinition
import ru.podhod.app.core.backup.BackupImportPlan
import ru.podhod.app.feature.screens.SettingsScreen
import ru.podhod.app.core.timer.RestSignalSettings
import ru.podhod.app.core.timer.RestSignalMode
import ru.podhod.app.core.timer.RestVibrationIntensity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.podhod.app.feature.screens.TodayWorkoutScreen
import ru.podhod.app.feature.screens.exportTrainingReport
import ru.podhod.app.feature.screens.CatalogExerciseUi
import ru.podhod.app.feature.screens.ExerciseMeasureMode
import ru.podhod.app.feature.screens.ProgramSequenceEntryUi
import ru.podhod.app.feature.screens.ProgramSequenceUi
import ru.podhod.app.feature.screens.ProgramTemplateUi
import ru.podhod.app.feature.screens.ProgramsActions
import ru.podhod.app.feature.screens.ProgramsScreen
import ru.podhod.app.feature.screens.ProgramsUiState
import ru.podhod.app.feature.screens.TemplateExerciseUi
import ru.podhod.app.feature.screens.ProgressRoute
import ru.podhod.app.feature.screens.BackupPreviewUi
import ru.podhod.app.feature.screens.CatalogImportPreviewUi
import ru.podhod.app.feature.screens.ImportConflictChoice
import ru.podhod.app.feature.screens.TemplateConflictChoice
import ru.podhod.app.feature.screens.TemplateImportPreviewUi
import ru.podhod.app.core.importing.CatalogImportPlan
import ru.podhod.app.core.importing.ImportConflictPolicy
import ru.podhod.app.core.importing.TemplateImportPlan
import ru.podhod.app.core.importing.TemplateConflictPolicy

@Composable
fun PodhodNavigation(
    settings: PodhodSettingsDataStore,
    selectedTheme: PodhodThemeOption,
    openRest: Boolean = false,
    onRestOpened: () -> Unit = {},
) {
    val navController = rememberNavController()
    val currentDestination = navController.currentBackStackEntryAsState().value?.destination
    val snackbarHostState = remember { SnackbarHostState() }
    var activeWorkout by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val backgroundRestNotificationsEnabled by settings.backgroundRestNotificationsEnabled.collectAsState(initial = true)
    val copyTone by settings.copyTone.collectAsState(initial = CopyTone.FRIENDLY)
    val messageFrequency by settings.messageFrequency.collectAsState(initial = MessageFrequency.USUAL)
    val defaultRestSeconds by settings.defaultRestSeconds.collectAsState(initial = 0)
    val restSignal by settings.restSignal.collectAsState(initial = RestSignalSettings(RestSignalMode.VIBRATION, RestVibrationIntensity.NORMAL))

    LaunchedEffect(openRest) {
        if (openRest) {
            navController.navigate(PodhodTab.Today.route) {
                popUpTo(navController.graph.startDestinationId)
                launchSingleTop = true
            }
            onRestOpened()
        }
    }

    fun showEmotion(event: CopyEvent) {
        if (EmotionMessageCatalog.isShown(event, messageFrequency)) {
            scope.launch { snackbarHostState.showSnackbar(settings.nextEmotionMessage(event, copyTone)) }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (!activeWorkout || currentDestination?.route != PodhodTab.Today.route) PodhodBottomBar(
                selectedRoute = PodhodTab.entries.firstOrNull { tab ->
                    currentDestination?.hierarchy?.any { it.route == tab.route } == true
                }?.route ?: PodhodTab.Today.route,
                onTabSelected = { tab ->
                    navController.navigate(tab.route) {
                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
            )
        },
    ) { insets ->
        NavHost(
            navController = navController,
            startDestination = PodhodTab.Today.route,
            modifier = Modifier.padding(insets),
            enterTransition = { fadeIn(tween(220)) },
            exitTransition = { fadeOut(tween(200)) },
        ) {
            composable(PodhodTab.Today.route) {
                val app = LocalContext.current.applicationContext as PodhodApplication
                var welcomeEvent by remember { mutableStateOf<CopyEvent?>(null) }
                var welcomeClaimed by remember { mutableStateOf(false) }
                LaunchedEffect(settings, messageFrequency) {
                    val event = if (java.time.LocalTime.now().hour >= 18 || java.time.LocalTime.now().hour < 5) {
                        CopyEvent.WELCOME_EVENING
                    } else CopyEvent.WELCOME
                    welcomeEvent = event
                    if (!welcomeClaimed && messageFrequency != MessageFrequency.OFF) {
                        welcomeClaimed = settings.claimWelcome(java.time.LocalDate.now(), messageFrequency)
                    }
                }
                val welcomeMessage = welcomeEvent?.takeIf {
                    welcomeClaimed && EmotionMessageCatalog.isShown(it, messageFrequency)
                }?.let { EmotionMessageCatalog.message(it, copyTone) }
                TodayWorkoutScreen(
                    repository = app.workouts,
                    programs = app.programs,
                    history = app.history,
                    onOpenProgram = { navController.navigate(PodhodTab.Program.route) { launchSingleTop = true } },
                    onActiveWorkoutChanged = { activeWorkout = it },
                    defaultRestSeconds = defaultRestSeconds,
                    vibrationEnabled = restSignal.mode.vibration && app.restTimers.previewSignal.hasVibrator(),
                    onDeleteFinishedSession = app.history::deleteFinishedSession,
                    awaitRecovery = app::awaitRecovery,
                    onRestAction = app.restTimers::command,
                    welcomeMessage = welcomeMessage,
                    emptyHistoryMessage = if (EmotionMessageCatalog.isShown(CopyEvent.NO_HISTORY, messageFrequency)) {
                        EmotionMessageCatalog.message(CopyEvent.NO_HISTORY, copyTone)
                    } else null,
                    onEmotionEvent = ::showEmotion,
                )
            }
            composable(PodhodTab.Progress.route) {
                val app = LocalContext.current.applicationContext as PodhodApplication
                ProgressRoute(
                    history = app.history,
                    workouts = app.workouts,
                    onWorkoutStarted = {
                        showEmotion(CopyEvent.WORKOUT_START)
                        navController.navigate(PodhodTab.Today.route) { launchSingleTop = true }
                    },
                    onMessage = { message ->
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    },
                    onEmotionEvent = ::showEmotion,
                )
            }
            composable(PodhodTab.Program.route) {
                val app = LocalContext.current.applicationContext as PodhodApplication
                val templates by remember(app) { app.programs.templates() }.collectAsState(initial = emptyList())
                val catalog by app.programs.exercises().collectAsState(initial = emptyList())
                val sequenceRows by app.programs.sequenceRows().collectAsState(initial = emptyList())
                var selectedTemplateId by remember { mutableStateOf<String?>(null) }
                var programBusy by remember { mutableStateOf(false) }
                var catalogImportPlan by remember { mutableStateOf<CatalogImportPlan?>(null) }
                var templateImportPlan by remember { mutableStateOf<TemplateImportPlan?>(null) }
                val catalogImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) scope.launch {
                        programBusy = true
                        try {
                            val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                                ?: error("Не удалось прочитать файл")
                            catalogImportPlan = app.catalogImport.preview(json)
                        } catch (failure: Exception) {
                            snackbarHostState.showSnackbar(failure.message ?: resources.getString(R.string.save_error_message))
                        } finally { programBusy = false }
                    }
                }
                val templateImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) scope.launch {
                        programBusy = true
                        try {
                            val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                                ?: error("Не удалось прочитать файл")
                            templateImportPlan = app.templateImport.preview(json)
                        } catch (failure: Exception) {
                            snackbarHostState.showSnackbar(failure.message ?: resources.getString(R.string.save_error_message))
                        } finally { programBusy = false }
                    }
                }
                LaunchedEffect(templates) {
                    if (selectedTemplateId == null || templates.none { it.templateId == selectedTemplateId && !it.isArchived }) {
                        selectedTemplateId = templates.firstOrNull { !it.isArchived }?.templateId
                    }
                }
                val selectedTemplate = selectedTemplateId ?: templates.firstOrNull { !it.isArchived }?.templateId
                val selectedTemplateExercises by remember(app.programs, selectedTemplate) {
                    selectedTemplate?.let(app.programs::templateExercises) ?: flowOf(emptyList())
                }.collectAsState(initial = emptyList())

                val sequenceGroups = remember(sequenceRows) {
                    sequenceRows.groupBy { it.sequenceId }.values.map { rows ->
                        val first = rows.first()
                        val allEntries = rows.filter { it.sequenceEntryId != null }
                        val activeEntries = allEntries.filter { it.templateArchived != true }
                        val nextOriginal = allEntries.getOrNull(first.nextIndex.coerceIn(0, (allEntries.size - 1).coerceAtLeast(0)))
                        val nextAvailableId = nextOriginal?.sequenceEntryId
                            ?: allEntries.asSequence().drop(first.nextIndex.coerceAtLeast(0)).firstOrNull { it.templateArchived != true }?.sequenceEntryId
                            ?: allEntries.firstOrNull { it.templateArchived != true }?.sequenceEntryId
                        val uiEntries = activeEntries.mapNotNull { row ->
                            val templateId = row.templateId ?: return@mapNotNull null
                            val templateName = row.templateName ?: return@mapNotNull null
                            ProgramSequenceEntryUi(
                                templateId = templateId,
                                templateName = templateName,
                                sequenceEntryId = row.sequenceEntryId ?: return@mapNotNull null,
                                hasExercises = (row.templateExerciseCount ?: 0) > 0,
                            )
                        }
                        val nextIndex = activeEntries.indexOfFirst { it.sequenceEntryId == nextAvailableId }.coerceAtLeast(0)
                        ProgramSequenceUi(first.sequenceId, first.title, uiEntries, nextIndex, first.isActive)
                    }
                }
                val templateExercises = remember(selectedTemplateExercises) {
                    selectedTemplateExercises.map { item -> item.toTemplateExerciseUi() }
                }
                val templateUiItems = remember(templates) {
                    templates.map { item ->
                        ProgramTemplateUi(
                            id = item.templateId,
                            name = item.name,
                            description = item.description,
                            isArchived = item.isArchived,
                            starterCode = item.name.substringBefore(" ·").takeIf { it in setOf("A", "B", "C") },
                        )
                    }
                }
                val catalogUiItems = remember(catalog) {
                    catalog.map { item ->
                        CatalogExerciseUi(
                            id = item.exerciseId,
                            name = item.name,
                            measureMode = when (item.measureMode) {
                                "REPS" -> ExerciseMeasureMode.REPS
                                "DURATION" -> ExerciseMeasureMode.DURATION
                                else -> ExerciseMeasureMode.WEIGHT_REPS
                            },
                            defaultIncrementGrams = item.defaultIncrementGrams,
                            defaultRestSec = item.defaultRestSec,
                            isArchived = item.isArchived,
                            primaryMuscle = item.primaryMuscle,
                            equipment = item.equipment,
                            weightMeaning = item.weightMeaning,
                            unilateralMode = item.unilateralMode,
                        )
                    }
                }
                val uiState = ProgramsUiState(
                    templates = templateUiItems,
                    exercises = catalogUiItems,
                    sequences = sequenceGroups,
                    activeSequenceId = sequenceGroups.firstOrNull(ProgramSequenceUi::isActive)?.id,
                    selectedTemplateId = selectedTemplate,
                    catalogImportPreview = catalogImportPlan?.let { CatalogImportPreviewUi(it.items.size, it.newCount, it.conflictCount) },
                    templateImportPreview = templateImportPlan?.let { TemplateImportPreviewUi(it.items.size, it.conflictCount, it.newExerciseCount, it.reusedExerciseCount) },
                )

                fun runProgramAction(afterSuccess: () -> Unit = {}, action: suspend () -> Unit) {
                    if (programBusy) return
                    programBusy = true
                    scope.launch {
                        try {
                            action()
                            afterSuccess()
                            snackbarHostState.currentSnackbarData?.dismiss()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: ProgramFailure) {
                            snackbarHostState.showSnackbar(resources.getString(failure.messageRes))
                        } catch (_: Exception) {
                            snackbarHostState.showSnackbar(resources.getString(R.string.save_error_message))
                        } finally {
                            programBusy = false
                        }
                    }
                }

                ProgramsScreen(
                    state = uiState,
                    templateExercises = templateExercises,
                    actions = ProgramsActions(
                        onCreateTemplate = { name -> runProgramAction { app.programs.createTemplate(name) } },
                        onRenameTemplate = { id, name -> runProgramAction { app.programs.renameTemplate(id, name, null) } },
                        onDuplicateTemplate = { id -> runProgramAction { app.programs.duplicateTemplate(id) } },
                        onDeleteTemplate = { id -> runProgramAction { app.programs.deleteTemplate(id) } },
                        onSelectTemplate = { selectedTemplateId = it },
                        onCreateExercise = { name, mode, muscle, equipment, increment, rest, weightMeaning, unilateralMode ->
                            runProgramAction {
                                app.programs.createExercise(
                                    name,
                                    measureMode = mode.name,
                                    primaryMuscle = muscle,
                                    equipment = equipment,
                                    incrementGrams = increment,
                                    restSec = rest,
                                    weightMeaning = weightMeaning,
                                    unilateralMode = unilateralMode,
                                )
                            }
                        },
                        onUpdateExercise = { id, name, mode, muscle, equipment, increment, rest, weightMeaning, unilateralMode ->
                            runProgramAction {
                                app.programs.updateExercise(
                                    exerciseId = id,
                                    name = name,
                                    measureMode = mode.name,
                                    primaryMuscle = muscle,
                                    equipment = equipment,
                                    incrementGrams = increment,
                                    restSec = rest,
                                    weightMeaning = weightMeaning,
                                    unilateralMode = unilateralMode,
                                )
                            }
                        },
                        onDeleteExercise = { id -> runProgramAction { app.programs.deleteExercise(id) } },
                        onAddExerciseToTemplate = { templateId, exerciseId ->
                            runProgramAction { app.programs.addExerciseToTemplate(templateId, exerciseId) }
                        },
                        onUpdateTemplateExercise = { id, sets, repsMin, repsMax, weight, rest, increment ->
                            runProgramAction {
                                app.programs.updateTemplateExercise(
                                    id,
                                    sets,
                                    repsMin,
                                    repsMax,
                                    weight,
                                    rest,
                                    increment,
                                )
                            }
                        },
                        onRemoveExerciseFromTemplate = { id -> runProgramAction { app.programs.removeExerciseFromTemplate(id) } },
                        onReorderTemplateExercise = { id, direction ->
                            runProgramAction {
                                selectedTemplate?.let { app.programs.reorderTemplateExercise(it, id, direction) }
                            }
                        },
                        onActivateSequence = { id -> runProgramAction { app.programs.activateSequence(id) } },
                        onCreateSequence = { title, ids -> runProgramAction { app.programs.createSequence(title, ids) } },
                        onRenameSequence = { id, title -> runProgramAction { app.programs.renameSequence(id, title) } },
                        onAddTemplateToSequence = { sequenceId, templateId ->
                            runProgramAction { app.programs.addTemplateToSequence(sequenceId, templateId) }
                        },
                        onRemoveTemplateFromSequence = { sequenceId, entryId ->
                            runProgramAction { app.programs.removeTemplateFromSequence(sequenceId, entryId) }
                        },
                        onReorderSequenceEntry = { sequenceId, entryId, direction ->
                            runProgramAction { app.programs.reorderSequenceEntry(sequenceId, entryId, direction) }
                        },
                        onStartNextInSequence = {
                            runProgramAction(
                                action = { app.programs.startNextInSequence() },
                                afterSuccess = {
                                    showEmotion(CopyEvent.WORKOUT_START)
                                    navController.navigate(PodhodTab.Today.route) { launchSingleTop = true }
                                },
                            )
                        },
                        onSkipNextInSequence = { runProgramAction { app.programs.skipNextInSequence() } },
                        onStartTemplate = { id ->
                            runProgramAction(
                                action = { app.programs.startTemplate(id) },
                                afterSuccess = {
                                    showEmotion(CopyEvent.WORKOUT_START)
                                    navController.navigate(PodhodTab.Today.route) { launchSingleTop = true }
                                },
                            )
                        },
                        onChooseCatalogImport = { if (!programBusy) catalogImportLauncher.launch(arrayOf("application/json", "text/plain")) },
                        onDismissCatalogImport = { catalogImportPlan = null },
                        onConfirmCatalogImport = { choice ->
                            catalogImportPlan?.let { plan ->
                                runProgramAction(
                                    afterSuccess = { catalogImportPlan = null },
                                    action = {
                                        val result = app.catalogImport.apply(plan, when (choice) {
                                            ImportConflictChoice.SKIP -> ImportConflictPolicy.SKIP
                                            ImportConflictChoice.UPDATE -> ImportConflictPolicy.UPDATE
                                            ImportConflictChoice.CREATE_NEW -> ImportConflictPolicy.CREATE_NEW
                                        })
                                        snackbarHostState.showSnackbar(resources.getString(R.string.program_import_result, result.added, result.updated, result.skipped))
                                    },
                                )
                            }
                        },
                        onChooseTemplateImport = { if (!programBusy) templateImportLauncher.launch(arrayOf("application/json", "text/plain")) },
                        onDismissTemplateImport = { templateImportPlan = null },
                        onConfirmTemplateImport = { choice ->
                            templateImportPlan?.let { plan ->
                                runProgramAction(
                                    afterSuccess = { templateImportPlan = null },
                                    action = {
                                        val result = app.templateImport.apply(plan, if (choice == TemplateConflictChoice.COPY) TemplateConflictPolicy.COPY else TemplateConflictPolicy.UPDATE)
                                        snackbarHostState.showSnackbar(resources.getString(R.string.program_template_import_result, result.createdTemplates, result.updatedTemplates, result.createdExercises, result.reusedExercises))
                                    },
                                )
                            }
                        },
                    ),
                )
            }
            composable(PodhodTab.Settings.route) {
                val app = LocalContext.current.applicationContext as PodhodApplication
                var backupBusy by remember { mutableStateOf(false) }
                var backupMessage by remember { mutableStateOf<String?>(null) }
                var backupPlan by remember { mutableStateOf<BackupImportPlan?>(null) }
                fun runBackupOperation(action: suspend () -> Unit, successMessage: String) {
                    if (backupBusy) return
                    backupBusy = true
                    backupMessage = null
                    scope.launch {
                        try {
                            action()
                            backupMessage = successMessage
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            backupMessage = failure.message ?: resources.getString(R.string.settings_backup_error)
                        } finally {
                            backupBusy = false
                        }
                    }
                }
                SettingsScreen(
                    selectedTheme = selectedTheme,
                    defaultRestSeconds = defaultRestSeconds,
                    restSignal = restSignal,
                    onTestSignal = { prefs, id -> withContext(Dispatchers.IO) { app.restTimers.previewSignal.play(prefs, id) } },
                    onStopTestSignal = app.restTimers.previewSignal::stop,
                    signalHasVibrator = app.restTimers.previewSignal.hasVibrator(),
                    onRestModeChanged = { mode ->
                        runBackupOperation(
                            action = { settings.setRestSignalMode(mode) },
                            successMessage = resources.getString(R.string.settings_rest_saved),
                        )
                    },
                    onRestIntensityChanged = { intensity ->
                        runBackupOperation(
                            action = { settings.setRestVibrationIntensity(intensity) },
                            successMessage = resources.getString(R.string.settings_rest_saved),
                        )
                    },
                    onDefaultRestChanged = { value ->
                        runBackupOperation(
                            action = { settings.setDefaultRestSeconds(value) },
                            successMessage = resources.getString(R.string.settings_rest_saved),
                        )
                    },
                    onExportReport = { uri ->
                        runBackupOperation(
                            action = { app.awaitRecovery(); app.history.exportTrainingReport(context, uri) },
                            successMessage = resources.getString(R.string.settings_report_done),
                        )
                    },
                    copyTone = copyTone,
                    onCopyToneSelected = { tone -> scope.launch { settings.setCopyTone(tone) } },
                    messageFrequency = messageFrequency,
                    onMessageFrequencySelected = { frequency -> scope.launch { settings.setMessageFrequency(frequency) } },
                    backgroundRestNotificationsEnabled = backgroundRestNotificationsEnabled,
                    onThemeSelected = { theme ->
                        scope.launch {
                            try {
                                settings.setTheme(theme)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                snackbarHostState.showSnackbar(resources.getString(R.string.settings_theme_save_error))
                            }
                        }
                    },
                    onBackgroundRestNotificationsChanged = { enabled ->
                        scope.launch {
                            try {
                                settings.setBackgroundRestNotificationsEnabled(enabled)
                                app.refreshRestAlarm()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                snackbarHostState.showSnackbar(resources.getString(R.string.save_error_message))
                            }
                        }
                    },
                    onExportBackup = { uri ->
                        runBackupOperation(
                            action = { app.awaitRecovery(); app.backupRestore.exportTo(uri) },
                            successMessage = resources.getString(R.string.settings_backup_export_done),
                        )
                    },
                    onImportBackup = { uri ->
                        runBackupOperation(
                            action = { app.awaitRecovery(); backupPlan = app.backupRestore.readImport(uri) },
                            successMessage = resources.getString(R.string.settings_backup_preview_ready),
                        )
                    },
                    backupBusy = backupBusy,
                    backupMessage = backupMessage,
                    backupPreview = backupPlan?.preview?.let { preview ->
                        BackupPreviewUi(
                            workoutCount = preview.workoutCount,
                            exerciseCount = preview.exerciseCount,
                            templateCount = preview.templateCount,
                            lastWorkoutDate = preview.latestWorkoutAtEpochMs?.let {
                                java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
                            },
                        )
                    },
                    onConfirmBackupRestore = {
                        val plan = backupPlan
                        if (plan != null) runBackupOperation(
                            action = {
                                app.awaitRecovery()
                                app.backupRestore.restore(plan)
                                backupPlan = null
                                app.refreshRestAlarm()
                            },
                            successMessage = resources.getString(R.string.settings_backup_restore_done),
                        )
                    },
                    onDismissBackupPreview = { backupPlan = null },
                )
            }
        }
    }
}

private fun TemplateExerciseWithDefinition.toTemplateExerciseUi(): TemplateExerciseUi = TemplateExerciseUi(
    id = templateExercise.templateExerciseId,
    exerciseId = templateExercise.exerciseId,
    name = exercise.name,
    measureMode = when (exercise.measureMode) {
        "REPS" -> ExerciseMeasureMode.REPS
        "DURATION" -> ExerciseMeasureMode.DURATION
        else -> ExerciseMeasureMode.WEIGHT_REPS
    },
    orderIndex = templateExercise.orderIndex,
    targetWorkSets = templateExercise.targetWorkSets,
    targetRepsMin = templateExercise.targetRepsMin,
    targetRepsMax = templateExercise.targetRepsMax,
    defaultWeightGrams = templateExercise.defaultWeightGrams,
    restSec = templateExercise.restSec,
    incrementGrams = templateExercise.perExerciseIncrementGrams,
    isArchived = exercise.isArchived,
)
