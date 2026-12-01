package ru.podhod.app.core.design

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import ru.podhod.app.R

internal class InputDismissal(
    private val focus: FocusManager,
    private val keyboard: SoftwareKeyboardController?,
) {
    fun dismiss() {
        focus.clearFocus()
        keyboard?.hide()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberInputDismissal(): InputDismissal {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val input = remember(focus, keyboard) { InputDismissal(focus, keyboard) }
    val imeVisible = WindowInsets.isImeVisible
    var wasVisible by remember { mutableStateOf(false) }
    // Android gets Back first while the IME is visible. Clear the remaining focus after it closes.
    LaunchedEffect(imeVisible) {
        if (wasVisible && !imeVisible) input.dismiss()
        wasVisible = imeVisible
    }
    return input
}

@Composable
internal fun Modifier.dismissInputOnBackgroundTap(input: InputDismissal): Modifier {
    val current by rememberUpdatedState(input)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = true, pass = PointerEventPass.Final)
            // Observing an unhandled tap leaves field clicks, buttons and scroll gestures intact.
            if (waitForUpOrCancellation(PointerEventPass.Final) != null) current.dismiss()
        }
    }
}

@Composable
internal fun OutlinedNumberInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    input: InputDismissal,
    modifier: Modifier = Modifier.fillMaxWidth(),
    decimal: Boolean = false,
    hint: String = stringResource(R.string.number_input_placeholder),
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(label) },
        placeholder = { Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { input.dismiss() }),
    )
}
