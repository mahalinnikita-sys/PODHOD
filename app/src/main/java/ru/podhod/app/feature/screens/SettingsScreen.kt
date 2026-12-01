package ru.podhod.app.feature.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ru.podhod.app.R
import ru.podhod.app.core.design.OutlinedNumberInput
import ru.podhod.app.core.design.dismissInputOnBackgroundTap
import ru.podhod.app.core.design.rememberInputDismissal
import ru.podhod.app.core.design.PodhodPalette
import ru.podhod.app.core.design.PodhodThemeOption
import ru.podhod.app.core.design.palette
import ru.podhod.app.core.design.podhodFilterChipColors
import ru.podhod.app.core.copy.CopyTone
import ru.podhod.app.core.copy.CopyEvent
import ru.podhod.app.core.timer.RestSignalSettings
import ru.podhod.app.core.timer.RestSignalMode
import ru.podhod.app.core.timer.RestVibrationIntensity
import ru.podhod.app.core.copy.EmotionMessageCatalog
import ru.podhod.app.core.copy.MessageFrequency

@Composable
fun SettingsScreen(
    selectedTheme: PodhodThemeOption,
    defaultRestSeconds: Int,
    restSignal: RestSignalSettings,
    signalHasVibrator: Boolean,
    onTestSignal: suspend (RestSignalSettings, Any) -> Unit,
    onStopTestSignal: (Any) -> Unit,
    onDefaultRestChanged: (Int) -> Unit,
    onRestModeChanged: (RestSignalMode) -> Unit,
    onRestIntensityChanged: (RestVibrationIntensity) -> Unit,
    onExportReport: (Uri) -> Unit,
    onThemeSelected: (PodhodThemeOption) -> Unit,
    copyTone: CopyTone,
    onCopyToneSelected: (CopyTone) -> Unit,
    messageFrequency: MessageFrequency,
    onMessageFrequencySelected: (MessageFrequency) -> Unit,
    backgroundRestNotificationsEnabled: Boolean,
    onBackgroundRestNotificationsChanged: (Boolean) -> Unit,
    onExportBackup: (Uri) -> Unit,
    onImportBackup: (Uri) -> Unit,
    backupBusy: Boolean,
    backupMessage: String?,
    backupPreview: BackupPreviewUi?,
    onConfirmBackupRestore: () -> Unit,
    onDismissBackupPreview: () -> Unit,
) {
    var expandedSection by rememberSaveable { mutableStateOf<String?>(null) }
    var restInput by rememberSaveable { mutableStateOf<String?>(null) }
    val reportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri -> uri?.let(onExportReport) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(onExportBackup) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(onImportBackup) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.settings_appearance_heading), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ThemePalettePicker(selectedTheme = selectedTheme, onThemeSelected = onThemeSelected)

        Text(stringResource(R.string.settings_communication), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SettingsGroup {
            SettingsRow(
                stringResource(R.string.settings_tone_short),
                stringResource(copyTone.labelResource()),
                modifier = Modifier.testTag("settings-tone-row"),
                onClick = { expandedSection = if (expandedSection == "tone") null else "tone" },
            )
            if (expandedSection == "tone") Column(Modifier.padding(horizontal = 12.dp)) {
                TonePicker(copyTone = copyTone, onSelected = onCopyToneSelected)
            }
            SettingsDivider()
            SettingsRow(
                stringResource(R.string.settings_frequency_short),
                stringResource(messageFrequency.labelResource()),
                modifier = Modifier.testTag("settings-frequency-row"),
                onClick = { expandedSection = if (expandedSection == "frequency") null else "frequency" },
            )
            if (expandedSection == "frequency") Column(Modifier.padding(horizontal = 12.dp)) {
                FrequencyPicker(frequency = messageFrequency, onSelected = onMessageFrequencySelected)
            }
            if (expandedSection == "tone" || expandedSection == "frequency") {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.settings_copy_preview), style = MaterialTheme.typography.labelLarge)
                    Text(
                        text = if (messageFrequency == MessageFrequency.OFF) stringResource(R.string.settings_copy_disabled_preview)
                        else EmotionMessageCatalog.message(messageFrequency.previewEvent(), copyTone),
                        modifier = Modifier.testTag("copy-live-preview-message"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(messageFrequency.descriptionResource()),
                        modifier = Modifier.testTag("copy-live-preview-frequency"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Text(stringResource(R.string.settings_training), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SettingsGroup {
            SettingsRow(
                stringResource(R.string.rest_timer_title),
                if (defaultRestSeconds > 0) stringResource(R.string.program_seconds_value, defaultRestSeconds) else stringResource(R.string.program_rest_not_set),
                enabled = !backupBusy,
                onClick = { restInput = defaultRestSeconds.takeIf { it > 0 }?.toString().orEmpty() },
            )
            SettingsDivider()
            SettingsRow(
                stringResource(R.string.settings_rest_signal),
                stringResource(restSignal.mode.label()),
                onClick = { expandedSection = if (expandedSection == "signal") null else "signal" },
            )
            if (expandedSection == "signal") RestSignalSettingsSection(
                signal = restSignal,
                backgroundEnabled = backgroundRestNotificationsEnabled,
                hasVibrator = signalHasVibrator,
                busy = backupBusy,
                onMode = onRestModeChanged,
                onIntensity = onRestIntensityChanged,
                onBackground = onBackgroundRestNotificationsChanged,
                onPreview = onTestSignal,
                onStopPreview = onStopTestSignal,
            )
        }

        Text(stringResource(R.string.settings_data), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SettingsGroup {
            SettingsRow(
                stringResource(R.string.settings_export_report),
                enabled = !backupBusy,
                onClick = { reportLauncher.launch("podhod_workouts_${java.time.LocalDate.now()}.txt") },
            )
            SettingsDivider()
            SettingsRow(
                stringResource(R.string.settings_backup_heading),
                enabled = !backupBusy,
                modifier = Modifier.testTag("backup-export"),
                onClick = { exportLauncher.launch("podhod_backup_${java.time.LocalDate.now()}.json") },
            )
            SettingsDivider()
            SettingsRow(
                stringResource(R.string.settings_restore_short),
                enabled = !backupBusy,
                modifier = Modifier.testTag("backup-import"),
                onClick = { importLauncher.launch(arrayOf("application/json")) },
            )
        }
        if (backupBusy) Text(stringResource(R.string.settings_backup_working), color = MaterialTheme.colorScheme.onSurfaceVariant)
        backupMessage?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text(
            stringResource(R.string.settings_data_local),
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }

    restInput?.let { input ->
        var invalidNumbers by rememberSaveable { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { restInput = null },
            title = { Text(stringResource(R.string.settings_default_rest)) },
            text = {
                val editing = rememberInputDismissal()
                Column(Modifier.dismissInputOnBackgroundTap(editing), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedNumberInput(
                        value = input,
                        onValueChange = { restInput = it.filter(Char::isDigit) },
                        label = stringResource(R.string.settings_rest_input_hint),
                        input = editing,
                    )
                    if (invalidNumbers) Text(stringResource(R.string.settings_rest_invalid), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(enabled = !backupBusy, onClick = {
                    val seconds = if (input.isBlank()) 0 else input.toIntOrNull()?.takeIf { it in 0..3_600 }
                    invalidNumbers = seconds == null
                    if (seconds != null) {
                        onDefaultRestChanged(seconds)
                        restInput = null
                    }
                }) { Text(stringResource(R.string.settings_apply)) }
            },
            dismissButton = { FilledTonalButton(onClick = { restInput = null }) { Text(stringResource(R.string.dialog_close)) } },
        )
    }

    backupPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = { if (!backupBusy) onDismissBackupPreview() },
            title = { Text(stringResource(R.string.settings_backup_preview_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.settings_backup_preview_summary,
                        preview.workoutCount,
                        preview.exerciseCount,
                        preview.templateCount,
                        preview.lastWorkoutDate ?: stringResource(R.string.settings_backup_no_dates),
                    ),
                )
            },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onConfirmBackupRestore,
                        enabled = !backupBusy,
                        modifier = Modifier.fillMaxWidth().testTag("backup-restore-confirm"),
                    ) { Text(stringResource(R.string.settings_backup_restore_replace)) }
                    FilledTonalButton(
                        onClick = onDismissBackupPreview,
                        enabled = !backupBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.dialog_close)) }
                }
            },
            dismissButton = {},
        )
    }
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
        Column { content() }
    }
}

@Composable
private fun SettingsDivider() = HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun SettingsRow(
    label: String,
    value: String? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        if (value != null) Text(
            value,
            Modifier.weight(0.8f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
        )
        Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TonePicker(copyTone: CopyTone, onSelected: (CopyTone) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CopyTone.entries.forEach { tone ->
            FilterChip(
                selected = copyTone == tone,
                onClick = { onSelected(tone) },
                label = { Text(stringResource(tone.labelResource()), maxLines = 3) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("copy-tone-${tone.storageKey}"),
                colors = podhodFilterChipColors(),
            )
        }
    }
}

@Composable
private fun FrequencyPicker(frequency: MessageFrequency, onSelected: (MessageFrequency) -> Unit) {
    val rows = MessageFrequency.entries.chunked(2)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { option ->
                    FilterChip(
                        selected = frequency == option,
                        onClick = { onSelected(option) },
                        label = { Text(stringResource(option.labelResource()), maxLines = 2) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("message-frequency-${option.storageKey}"),
                        colors = podhodFilterChipColors(),
                    )
                }
            }
        }
    }
}

private fun CopyTone.labelResource(): Int = when (this) {
    CopyTone.FRIENDLY -> R.string.copy_tone_friendly
    CopyTone.SERIOUS -> R.string.copy_tone_serious
    CopyTone.ENCOURAGING -> R.string.copy_tone_encouraging
    CopyTone.FIZRUK -> R.string.copy_tone_fizruk
}

private fun MessageFrequency.labelResource(): Int = when (this) {
    MessageFrequency.OFF -> R.string.copy_frequency_off
    MessageFrequency.RARE -> R.string.copy_frequency_rare
    MessageFrequency.USUAL -> R.string.copy_frequency_usual
    MessageFrequency.OFTEN -> R.string.copy_frequency_often
}

private fun MessageFrequency.previewEvent(): CopyEvent = when (this) {
    MessageFrequency.OFF -> CopyEvent.WELCOME
    MessageFrequency.RARE -> CopyEvent.WORKOUT_COMPLETE
    MessageFrequency.USUAL -> CopyEvent.WORKOUT_START
    MessageFrequency.OFTEN -> CopyEvent.SET_RECORDED
}

private fun MessageFrequency.descriptionResource(): Int = when (this) {
    MessageFrequency.OFF -> R.string.copy_frequency_description_off
    MessageFrequency.RARE -> R.string.copy_frequency_description_rare
    MessageFrequency.USUAL -> R.string.copy_frequency_description_usual
    MessageFrequency.OFTEN -> R.string.copy_frequency_description_often
}

data class BackupPreviewUi(
    val workoutCount: Int,
    val exerciseCount: Int,
    val templateCount: Int,
    val lastWorkoutDate: String?,
)

@Composable
private fun ThemePalettePicker(
    selectedTheme: PodhodThemeOption,
    onThemeSelected: (PodhodThemeOption) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = stringResource(selectedTheme.titleResource())
    val paletteLabel = stringResource(R.string.settings_palette_label)
    val expandedDescription = stringResource(
        if (expanded) R.string.theme_list_expanded else R.string.theme_list_collapsed,
    )

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .semantics {
                    role = Role.Button
                    stateDescription = expandedDescription
                    contentDescription = "$paletteLabel — $selectedName"
                }
                .testTag("theme_picker_toggle"),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = buildAnnotatedString {
                        append(paletteLabel)
                        withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) {
                            append(" — ")
                            append(selectedName)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (expanded) "⌃" else "⌄",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 280.dp, max = 328.dp)
                .heightIn(max = 420.dp)
                .testTag("theme_picker_menu"),
        ) {
            PodhodThemeOption.entries.forEach { option ->
                val selected = selectedTheme == option
                ThemePaletteRow(
                    option = option,
                    selected = selected,
                    onClick = {
                        expanded = false
                        onThemeSelected(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun ThemePaletteRow(
    option: PodhodThemeOption,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val name = stringResource(option.titleResource())
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .testTag("theme_option_${option.name}")
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        PaletteSamples(option.palette(), name)
        Text(
            text = if (selected) "✓" else "",
            modifier = Modifier
                .size(24.dp)
                .semantics { if (selected) contentDescription = name },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun PaletteSamples(palette: PodhodPalette, themeName: String) {
    val previewDescription = stringResource(R.string.theme_preview_accessibility, themeName)
    Row(
        modifier = Modifier.semantics {
            contentDescription = previewDescription
        },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(palette.background, palette.surface, palette.accent).forEachIndexed { index, color ->
            Surface(
                modifier = Modifier
                    .size(width = 13.dp, height = 20.dp)
                    .testTag("theme_sample_${index + 1}_${themeName}"),
                shape = MaterialTheme.shapes.small,
                color = color,
            ) {}
        }
    }
}

private fun PodhodThemeOption.titleResource(): Int = when (this) {
    PodhodThemeOption.QUIET_FOREST -> R.string.theme_name_quiet_forest
    PodhodThemeOption.GRAPHITE -> R.string.theme_name_graphite
    PodhodThemeOption.WARM_LIGHT -> R.string.theme_name_warm_light
    PodhodThemeOption.CAPPUCCINO -> R.string.theme_name_cappuccino
    PodhodThemeOption.LAVENDER_MIST -> R.string.theme_name_lavender_mist
    PodhodThemeOption.BLUE_DUSK -> R.string.theme_name_blue_dusk
    PodhodThemeOption.LOCKER -> R.string.theme_name_locker
}
