package ru.podhod.app.feature.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.podhod.app.R

@Composable
internal fun WorkoutSetKindSelector(kind: String, enabled: Boolean, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SetKindOption(
            stringResource(R.string.set_kind_warmup),
            selected = kind == "WARMUP",
            enabled = enabled,
            modifier = Modifier.weight(1f).fillMaxHeight().testTag("workout-kind-warmup"),
        ) { onSelect("WARMUP") }
        SetKindOption(
            stringResource(R.string.set_kind_work),
            selected = kind == "WORK",
            enabled = enabled,
            modifier = Modifier.weight(1f).fillMaxHeight().testTag("workout-kind-work"),
        ) { onSelect("WORK") }
    }
}

@Composable
private fun SetKindOption(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onSelect: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val background by animateColorAsState(
        if (selected) scheme.surfaceContainerHighest else scheme.surfaceContainerLow,
        tween(durationMillis = 170),
        label = "Set kind background",
    )
    val accent by animateColorAsState(
        if (selected) scheme.primary else scheme.primary.copy(alpha = 0f),
        tween(durationMillis = 170),
        label = "Set kind selection",
    )
    val labelColor by animateColorAsState(
        if (selected) scheme.onSurface else scheme.onSurfaceVariant,
        tween(durationMillis = 170),
        label = "Set kind label",
    )
    Row(
        modifier.heightIn(min = 48.dp)
            .clip(shape)
            .background(background)
            .border(2.dp, accent, shape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectionCheck(accent)
        Text(label, style = MaterialTheme.typography.labelLarge, color = labelColor, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SelectionCheck(color: Color) {
    Canvas(Modifier.size(14.dp)) {
        val check = Path().apply {
            moveTo(size.width * 0.18f, size.height * 0.52f)
            lineTo(size.width * 0.42f, size.height * 0.75f)
            lineTo(size.width * 0.84f, size.height * 0.28f)
        }
        drawPath(check, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
