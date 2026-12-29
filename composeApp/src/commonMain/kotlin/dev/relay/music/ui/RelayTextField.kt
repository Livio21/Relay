package dev.relay.music.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue

/**
 * Single-line text input with a preserved cursor/selection.
 *
 * The String-based BasicTextField overload loses selection when the caller recomposes with a
 * fresh value. That is what made fast typing land characters in the wrong place. Keeping a local
 * TextFieldValue makes the IME's selection authoritative while the caller still owns the text.
 */
@Composable
fun RelayTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = RelayType.Track,
    singleLine: Boolean = true,
    cursorBrush: Brush = SolidColor(RelayColors.Signal),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    interactionSource: MutableInteractionSource? = null,
) {
    var field by remember { mutableStateOf(TextFieldValue(value, selection = TextRange(value.length))) }

    // Accept external clears/imports without fighting the IME while the user is typing.
    LaunchedEffect(value) {
        if (field.text != value) {
            val cursor = field.selection.end.coerceIn(0, value.length)
            field = field.copy(text = value, selection = TextRange(cursor))
        }
    }

    BasicTextField(
        value = field,
        onValueChange = { next ->
            field = next
            if (next.text != value) onValueChange(next.text)
        },
        textStyle = textStyle,
        singleLine = singleLine,
        cursorBrush = cursorBrush,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        interactionSource = interactionSource,
        modifier = modifier,
    )
}
