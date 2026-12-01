package ru.podhod.app.feature.screens

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import ru.podhod.app.R
import ru.podhod.app.core.timer.RestSignalMode
import ru.podhod.app.core.timer.RestSignalPlayer
import ru.podhod.app.core.timer.RestSignalSettings
import ru.podhod.app.core.timer.RestTimerAlarmScheduler
import ru.podhod.app.core.timer.RestVibrationIntensity

@Composable
internal fun RestSignalSettingsSection(
    signal: RestSignalSettings,
    backgroundEnabled: Boolean,
    hasVibrator: Boolean,
    busy: Boolean,
    onMode: (RestSignalMode) -> Unit,
    onIntensity: (RestVibrationIntensity) -> Unit,
    onBackground: (Boolean) -> Unit,
    onPreview: suspend (RestSignalSettings, Any) -> Unit,
    onStopPreview: (Any) -> Unit,
) {
    val context = LocalContext.current
    val scheduler = remember(context) { RestTimerAlarmScheduler(context) }
    var exact by remember { mutableStateOf(scheduler.canScheduleExact()) }
    var notifications by remember { mutableStateOf(scheduler.notificationsAllowed()) }
    var limited by remember { mutableStateOf(context.isSignalRestricted()) }
    var previewId by remember { mutableStateOf<Any?>(null) }
    var settingsUnavailable by remember { mutableStateOf(false) }
    LifecycleResumeEffect(scheduler) {
        exact = scheduler.canScheduleExact()
        notifications = scheduler.notificationsAllowed()
        limited = context.isSignalRestricted()
        onPauseOrDispose { }
    }
    LaunchedEffect(previewId) {
        val id = previewId ?: return@LaunchedEffect
        onPreview(signal, id)
        delay(RestSignalPlayer.MAX_PLAYBACK_MS)
        if (previewId == id) previewId = null
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifications = scheduler.notificationsAllowed()
    }
    var requestedNotifications by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.rest_signal_mode_title), style = MaterialTheme.typography.titleSmall)
        Column(Modifier.selectableGroup()) {
            RestSignalMode.entries.forEach { option ->
                RadioOption(stringResource(option.label()), signal.mode == option, !busy) { onMode(option) }
            }
        }
        if (signal.mode.vibration) {
            Text(stringResource(R.string.rest_signal_intensity_title), style = MaterialTheme.typography.titleSmall)
            Column(Modifier.selectableGroup()) {
                RestVibrationIntensity.entries.forEach { option ->
                    RadioOption(
                        stringResource(option.label()),
                        signal.intensity == option,
                        !busy,
                        option,
                    ) { onIntensity(option) }
                }
            }
            if (!hasVibrator) Text(stringResource(R.string.rest_signal_no_vibrator), style = MaterialTheme.typography.bodySmall)
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val label = stringResource(R.string.rest_signal_background)
            Text(label, Modifier.weight(1f))
            Switch(
                checked = backgroundEnabled,
                enabled = !busy,
                onCheckedChange = onBackground,
                modifier = Modifier.testTag("background_rest_notifications_toggle")
                    .semantics { contentDescription = label },
            )
        }
        if (backgroundEnabled) {
            val status = when {
                !exact -> R.string.rest_signal_needs_permission
                limited -> R.string.rest_signal_system_restricted
                else -> R.string.rest_signal_permissions_ready
            }
            Text(stringResource(status), style = MaterialTheme.typography.labelLarge)
            Text(
                stringResource(if (exact) R.string.rest_signal_system_note else R.string.rest_signal_inexact_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (Build.MANUFACTURER.equals("Samsung", ignoreCase = true)) {
                Text(stringResource(R.string.rest_signal_samsung), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!exact && Build.VERSION.SDK_INT >= 31) {
                FilledTonalButton(onClick = {
                    settingsUnavailable = !context.openSystemSettings(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null)),
                    )
                }) { Text(stringResource(R.string.rest_signal_exact_settings)) }
            }
        }
        if (!notifications) {
            Text(stringResource(R.string.rest_signal_notifications_optional), style = MaterialTheme.typography.bodySmall)
            FilledTonalButton(onClick = {
                if (Build.VERSION.SDK_INT >= 33 && !requestedNotifications &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    requestedNotifications = true
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    settingsUnavailable = !context.openSystemSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }
            }) { Text(stringResource(R.string.rest_signal_notifications_settings)) }
        }
        if (settingsUnavailable) Text(stringResource(R.string.rest_signal_settings_unavailable), style = MaterialTheme.typography.bodySmall)
        val currentPreview = previewId
        FilledTonalButton(
            onClick = {
                if (currentPreview == null) {
                    previewId = Any()
                } else {
                    onStopPreview(currentPreview)
                    previewId = null
                }
            },
            enabled = currentPreview != null || !busy && (signal.mode.sound || signal.mode.vibration && hasVibrator),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(if (currentPreview == null) R.string.settings_test_signal else R.string.settings_stop_signal))
        }
    }
}

@Composable
private fun RadioOption(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    pattern: RestVibrationIntensity? = null,
    onSelect: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 48.dp).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, enabled = enabled, onClick = null)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label)
            if (pattern != null) {
                Text(stringResource(pattern.description()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                Canvas(Modifier.fillMaxWidth(0.8f).height(14.dp)) {
                    val scale = size.width / 4_500f
                    drawLine(color.copy(alpha = 0.35f), Offset(0f, size.height), Offset(size.width, size.height))
                    val height = size.height * (0.35f + pattern.ordinal * 0.3f)
                    repeat(pattern.pulses) { index ->
                        val start = index * (pattern.pulseMs + pattern.gapMs) * scale
                        drawRect(color, Offset(start, size.height - height), Size(pattern.pulseMs * scale, height))
                    }
                }
            }
        }
    }
}

internal fun RestSignalMode.label(): Int = when (this) {
    RestSignalMode.VIBRATION -> R.string.rest_signal_mode_vibration
    RestSignalMode.BOTH -> R.string.rest_signal_mode_both
    RestSignalMode.SOUND -> R.string.rest_signal_mode_sound
    RestSignalMode.OFF -> R.string.rest_signal_mode_off
}

private fun RestVibrationIntensity.label(): Int = when (this) {
    RestVibrationIntensity.SOFT -> R.string.rest_signal_soft
    RestVibrationIntensity.NORMAL -> R.string.rest_signal_normal
    RestVibrationIntensity.STRONG -> R.string.rest_signal_strong
}

private fun RestVibrationIntensity.description(): Int = when (this) {
    RestVibrationIntensity.SOFT -> R.string.rest_signal_soft_desc
    RestVibrationIntensity.NORMAL -> R.string.rest_signal_normal_desc
    RestVibrationIntensity.STRONG -> R.string.rest_signal_strong_desc
}

private fun Context.isSignalRestricted(): Boolean =
    (Build.VERSION.SDK_INT >= 28 && getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true) ||
        (getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) ||
        getSystemService(NotificationManager::class.java)?.currentInterruptionFilter.let {
            it != null && it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        }

private fun Context.openSystemSettings(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
