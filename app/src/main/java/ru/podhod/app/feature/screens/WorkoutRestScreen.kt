package ru.podhod.app.feature.screens

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import ru.podhod.app.R
import ru.podhod.app.core.data.local.RestTimerEntity

@Composable
internal fun WorkoutRestScreen(
    timer: RestTimerEntity,
    exerciseName: String?,
    nextSet: String?,
    nextSetFromHistory: Boolean,
    vibrationEnabled: Boolean,
    workoutActive: Boolean,
    busy: Boolean,
    onAdjust: (Int) -> Unit,
    onToggle: (Boolean) -> Unit,
    onCloseRest: () -> Unit,
    onResumeWorkout: () -> Unit,
) {
    val completed = timer.status == "COMPLETED"
    val running = timer.status == "RUNNING"
    val colors = MaterialTheme.colorScheme

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.let {
                it.setDimAmount(0f)
                it.setWindowAnimations(R.style.PodhodRestWindowAnimation)
                WindowCompat.getInsetsController(it, it.decorView).apply {
                    isAppearanceLightStatusBars = colors.background.luminance() > 0.5f
                    isAppearanceLightNavigationBars = colors.background.luminance() > 0.5f
                }
            }
        }
        Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val viewportHeight = maxHeight
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = viewportHeight).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    exerciseName?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center) }
                    Text(
                        stringResource(if (completed) R.string.rest_timer_done_title else R.string.rest_timer_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    RestCountdown(timer)
                    if (completed) {
                        Button(
                            onClick = onCloseRest,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("rest-timer-finish"),
                            shape = MaterialTheme.shapes.small,
                        ) { Text(stringResource(R.string.rest_timer_finish)) }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { onAdjust(-30) },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                                shape = MaterialTheme.shapes.small,
                            ) { Text(stringResource(R.string.rest_timer_minus_30)) }
                            FilledTonalButton(
                                onClick = { onAdjust(30) },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                                shape = MaterialTheme.shapes.small,
                            ) { Text(stringResource(R.string.rest_timer_plus_30)) }
                        }
                        if (!running && !workoutActive) Text(
                            stringResource(R.string.rest_timer_waiting_for_workout),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(
                            onClick = { if (!workoutActive) onResumeWorkout() else onToggle(running) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("rest-timer-toggle"),
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(stringResource(when {
                                !workoutActive -> R.string.workout_continue
                                running -> R.string.rest_timer_pause
                                else -> R.string.rest_timer_resume
                            }))
                        }
                        FilledTonalButton(onClick = onCloseRest, enabled = !busy, shape = MaterialTheme.shapes.small) {
                            Text(stringResource(R.string.rest_timer_skip))
                        }
                    }
                    if (nextSet != null) {
                        HorizontalDivider(color = colors.outlineVariant)
                        Text(stringResource(R.string.rest_timer_next_set), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        Text(nextSet, style = MaterialTheme.typography.titleMedium)
                        if (nextSetFromHistory) Text(stringResource(R.string.set_prefilled_from_history), style = MaterialTheme.typography.bodySmall)
                    }
                    if (vibrationEnabled) Text(stringResource(R.string.settings_vibration_enabled), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun RestCountdown(timer: RestTimerEntity) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val running = timer.status == "RUNNING"
    val completed = timer.status == "COMPLETED"
    var seconds by remember(timer) { mutableIntStateOf(if (running) remainingSeconds(timer) else timer.remainingSec) }
    LaunchedEffect(timer, lifecycle) {
        if (!running) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            do {
                val remainingMs = (timer.deadlineElapsedRealtimeMs - SystemClock.elapsedRealtime()).coerceAtLeast(0)
                seconds = ((remainingMs + 999) / 1_000).toInt()
                if (remainingMs > 0) delay(((remainingMs - 1) % 1_000) + 1)
            } while (remainingMs > 0)
        }
    }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { (seconds.toFloat() / timer.durationSec.coerceAtLeast(1)).coerceIn(0f, 1f) },
            modifier = Modifier.widthIn(max = 230.dp).fillMaxWidth().aspectRatio(1f),
            strokeWidth = 6.dp,
            color = colors.primary,
            trackColor = colors.surfaceContainerHigh,
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(R.string.rest_timer_value, seconds / 60, seconds % 60),
                style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold),
                color = colors.primary,
            )
            if (!completed) Text(
                stringResource(if (running) R.string.rest_timer_remaining else R.string.workout_paused),
                color = colors.onSurfaceVariant,
            )
        }
    }
}

private fun remainingSeconds(timer: RestTimerEntity): Int =
    (((timer.deadlineElapsedRealtimeMs - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 999) / 1_000).toInt()


