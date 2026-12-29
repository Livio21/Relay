package dev.relay.music

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlin.math.roundToInt

internal const val OFF_ALPHA = 0.35f
private val KNOB = 16.dp

/** In a sheet a settings row looks like the options around it. */
internal val LocalInSheet = staticCompositionLocalOf { false }

/** The look every settings row shares. What stands at its end says what a tap does. */
@Composable
private fun RowLook(label: String, enabled: Boolean, press: Modifier, end: @Composable () -> Unit) {
    val inSheet = LocalInSheet.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (inSheet) 48.dp else 64.dp)
            .then(press)
            .alpha(if (enabled) 1f else OFF_ALPHA)
            .then(if (inSheet) Modifier.padding(horizontal = 16.dp) else Modifier.padding(vertical = 8.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            label.lowercase(),
            style = if (inSheet) RelayType.Track else RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp),
            maxLines = 2,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        end()
    }
    if (!inSheet) Rule()
}

/** A row that opens something, which is what its arrow says. */
@Composable
internal fun SettingRow(label: String, value: String, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    val haptics = LocalRelayHaptics.current
    RowLook(
        label,
        enabled,
        Modifier
            .semantics {
                contentDescription = description
                stateDescription = value
            }
            .clickable(enabled, role = Role.Button) {
                haptics.perform(HapticAction.TRANSPORT_PRESS)
                onClick()
            },
    ) {
        BasicText(
            value,
            style = RelayType.Metadata.copy(color = RelayColors.Signal),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 180.dp),
        )
        RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
    }
}

/** Only the drawing: the row around it is what gets pressed. */
@Composable
internal fun RelaySwitch(on: Boolean) {
    val still = rememberRelayReduceMotion()
    val at by animateFloatAsState(if (on) 1f else 0f, if (still) snap() else tween(140))
    val track by animateColorAsState(if (on) RelayColors.Signal else RelayColors.Ink.copy(alpha = 0f), if (still) snap() else tween(140))
    Box(
        Modifier.size(44.dp, 24.dp).background(track).border(2.dp, if (on) RelayColors.Signal else RelayColors.Muted),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.offset { IntOffset((6.dp + 20.dp * at).roundToPx(), 0) }
                .size(12.dp).background(if (on) RelayColors.Ink else RelayColors.Paper),
        )
    }
}

/** On or off, and nothing else. */
@Composable
internal fun SwitchRow(label: String, on: Boolean, description: String = label.lowercase(), enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val haptics = LocalRelayHaptics.current
    RowLook(
        label,
        enabled,
        Modifier.semantics { contentDescription = description }.toggleable(on, enabled, Role.Switch) {
            haptics.perform(HapticAction.TRANSPORT_PRESS)
            onChange(it)
        },
    ) { RelaySwitch(on) }
}

/** One of several. The row shows the one in use and opens the whole list. */
@Composable
internal fun <T> PickerRow(
    label: String,
    options: List<T>,
    selected: T,
    description: String,
    title: String = label,
    enabled: Boolean = true,
    name: (T) -> String,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    SettingRow(label, name(selected).lowercase(), description, enabled) { open = true }
    if (open) PickerSheet(title, options, selected, name, { open = false }, onSelect)
}

/** The list a [PickerRow] opens. Choosing closes it. */
@Composable
internal fun <T> PickerSheet(title: String, options: List<T>, selected: T?, name: (T) -> String, onDismiss: () -> Unit, onSelect: (T) -> Unit) =
    RelaySheet(title.lowercase(), onDismiss) { close ->
        options.forEach { option ->
            TickRow(name(option).lowercase(), option == selected) {
                onSelect(option)
                close()
            }
        }
    }

/** One of several choices in a sheet, with a tick on the one in use. */
@Composable
internal fun TickRow(label: String, selected: Boolean, description: String = label, enabled: Boolean = true, onChoose: () -> Unit) {
    val haptics = LocalRelayHaptics.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .semantics { contentDescription = description }
            .selectable(selected, enabled, Role.RadioButton) {
                haptics.perform(HapticAction.TRANSPORT_PRESS)
                onChoose()
            }
            .alpha(if (enabled) 1f else OFF_ALPHA)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            label,
            style = RelayType.Track.copy(color = if (selected) RelayColors.Signal else RelayColors.Paper),
            modifier = Modifier.weight(1f),
        )
        if (selected) RelayIcon(RelayIcons.Check, null, tint = RelayColors.Signal, size = 20.dp)
    }
}

/**
 * An amount: tap or drag along it, or use the arrow keys. It moves in steps, so a new value is saved a few
 * times during a drag and not at every pixel.
 */
@Composable
internal fun StepSlider(name: String, reading: String, value: Int, range: IntRange, step: Int, enabled: Boolean = true, onChange: (Int) -> Unit) {
    val current by rememberUpdatedState(value)
    val save by rememberUpdatedState(onChange)
    var width by remember { mutableIntStateOf(0) }
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val room = range.last - range.first
    fun moveTo(to: Float) {
        val next = (range.first + ((to - range.first) / step).roundToInt() * step).coerceIn(range)
        if (next != current) save(next)
    }
    fun moveToFinger(x: Float) {
        if (width > 0) moveTo(range.first + room * x / width)
    }
    val moved = if (!enabled) Modifier else Modifier
        .pointerInput(range, step) { detectTapGestures { moveToFinger(it.x) } }
        .dragAlong(::moveToFinger)
        .stepKeys { moveTo((current + it * step).toFloat()) }
        .focusable(interactionSource = source)
    Setting("$name  $reading", enabled) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .onSizeChanged { width = it.width }
                .then(moved)
                .semantics {
                    contentDescription = name
                    stateDescription = reading
                    progressBarRangeInfo = ProgressBarRangeInfo(current.toFloat(), range.first.toFloat()..range.last.toFloat(), room / step - 1)
                    if (enabled) setProgress { moveTo(it); true } else disabled()
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val fraction = ((value - range.first) / room.toFloat()).coerceIn(0f, 1f)
            Bar(3.dp) { fraction }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Box(
                    Modifier.padding(start = (maxWidth - KNOB) * fraction).size(KNOB)
                        .background(if (focused) RelayColors.Signal else RelayColors.Paper),
                )
            }
        }
    }
}

/** Left and down lower a value, right and up raise it. [onStep] gets -1 or 1. */
internal fun Modifier.stepKeys(onStep: (Int) -> Unit): Modifier = onKeyEvent {
    val by = when (it.key) {
        Key.DirectionLeft, Key.DirectionDown -> -1
        Key.DirectionRight, Key.DirectionUp -> 1
        else -> return@onKeyEvent false
    }
    if (it.type == KeyEventType.KeyDown) onStep(by)
    true
}
