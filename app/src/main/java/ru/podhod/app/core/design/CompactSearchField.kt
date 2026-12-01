package ru.podhod.app.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.podhod.app.R

@Composable
internal fun CompactSearchField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val dismissal = rememberInputDismissal()
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { dismissal.dismiss() }),
        decorationBox = { input ->
            Row(
                Modifier.background(colors.surfaceContainerHigh, RoundedCornerShape(18.dp))
                    .heightIn(min = 50.dp).padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Canvas(Modifier.size(16.dp)) {
                    val center = Offset(size.width * 0.42f, size.height * 0.42f)
                    drawCircle(colors.onSurfaceVariant, size.minDimension * 0.29f, center, style = Stroke(1.5.dp.toPx()))
                    drawLine(colors.onSurfaceVariant, Offset(size.width * 0.64f, size.height * 0.64f),
                        Offset(size.width * 0.9f, size.height * 0.9f), 1.5.dp.toPx(), StrokeCap.Round)
                }
                Box(Modifier.weight(1f).padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)) {
                    if (value.isEmpty()) Text(
                        label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    input()
                }
                if (value.isNotEmpty()) {
                    val clear = stringResource(R.string.search_clear)
                    IconButton(onClick = { onValueChange("") }, modifier = Modifier.semantics { contentDescription = clear }) {
                        Canvas(Modifier.size(14.dp)) {
                            val width = 1.5.dp.toPx()
                            drawLine(colors.onSurfaceVariant, Offset.Zero, Offset(size.width, size.height), width, StrokeCap.Round)
                            drawLine(colors.onSurfaceVariant, Offset(size.width, 0f), Offset(0f, size.height), width, StrokeCap.Round)
                        }
                    }
                }
            }
        },
    )
}
