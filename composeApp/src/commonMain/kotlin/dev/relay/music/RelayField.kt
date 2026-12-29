package dev.relay.music

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayTextField
import dev.relay.music.ui.RelayType

/** What gets typed, which decides the keyboard. */
internal enum class FieldKind(val options: KeyboardOptions) {
    NAME(KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done)),
    SEARCH(KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search)),

    /** Addresses, keys and ids, where a corrected word is a wrong one. */
    ADDRESS(KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done)),
    NUMBER(KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done)),
}

/**
 * Relay's text field: its name above, a [hint] while it is empty, a line that takes the accent colour while
 * it is in use, and a cross that empties it. The keyboard's own button does [onDone] and puts the keyboard away.
 */
@Composable
internal fun RelayField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String = "",
    kind: FieldKind = FieldKind.NAME,
    /** Off where the hint already says what the field is for. */
    named: Boolean = true,
    description: String = label.lowercase(),
    onDone: (() -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val focus = LocalFocusManager.current
    val done: () -> Unit = {
        focus.clearFocus()
        onDone?.invoke()
    }
    Column(modifier.padding(top = if (named) 12.dp else 0.dp)) {
        if (named) BasicText(label.lowercase(), style = RelayType.Kicker.copy(color = if (focused) RelayColors.Signal else RelayType.Kicker.color))
        val line = if (focused) RelayColors.Signal else RelayColors.Line
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).drawBehind {
                drawLine(line, Offset(0f, size.height), Offset(size.width, size.height), (if (focused) 2.dp else 1.dp).toPx())
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && hint.isNotEmpty()) BasicText(hint, style = RelayType.Track.copy(color = RelayColors.Muted), maxLines = 1)
                RelayTextField(
                    value,
                    onValueChange,
                    Modifier.fillMaxWidth().padding(vertical = 12.dp).semantics { contentDescription = description },
                    keyboardOptions = kind.options,
                    keyboardActions = KeyboardActions(onDone = { done() }, onSearch = { done() }),
                    interactionSource = source,
                )
            }
            if (value.isNotEmpty()) RelayIconButton(RelayIcons.Close, "Empty $description", { onValueChange("") }, tint = RelayColors.Muted)
        }
    }
}
