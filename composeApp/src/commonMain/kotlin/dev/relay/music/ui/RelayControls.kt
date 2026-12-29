package dev.relay.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** What a button is for, which decides how it looks. */
internal enum class ActionKind { NORMAL, MAIN, DELETE, QUIET }

/** What a control stands on, so that its reaction shows there. */
internal enum class ReactionGround {
    /** The page or a panel. */
    PAGE,

    /** A fill in the accent colour. */
    ACCENT,

    /** A button that deletes. It fills itself while it is pressed. */
    DANGER,

    /** A cover, or a key that moves by itself: nothing is laid over it. */
    PICTURE,
}

internal enum class ReactionShape { SQUARE, BUTTON, ROUND }

/**
 * How every control answers a finger, the mouse and the keyboard. [RelayTheme] hands it to all of them
 * as the local indication, so a plain `clickable` has it too. [sinks] makes the control a little smaller
 * while it is pressed, and [still] leaves out all movement.
 */
internal data class RelayReaction(
    val ground: ReactionGround = ReactionGround.PAGE,
    val shape: ReactionShape = ReactionShape.SQUARE,
    val sinks: Boolean = false,
    val still: Boolean = false,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = ReactionNode(interactionSource, this)
}

private class ReactionNode(private val source: InteractionSource, private val look: RelayReaction) : Modifier.Node(), DrawModifierNode {
    private val press = Animatable(0f)
    private var pressing: Job? = null
    private var releasing: Job? = null
    private var hovers = 0
    private var pressed = false
    private var outlined = false
    private var focusedAt: TimeMark? = null

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { change ->
                when (change) {
                    is PressInteraction.Press -> down()
                    is PressInteraction.Release, is PressInteraction.Cancel -> up()
                    is HoverInteraction.Enter -> hovers++
                    is HoverInteraction.Exit -> hovers = maxOf(0, hovers - 1)
                    is FocusInteraction.Focus -> {
                        focusedAt = TimeSource.Monotonic.markNow()
                        outlined = !pressed
                    }
                    is FocusInteraction.Unfocus -> outlined = false
                }
                invalidateDraw()
            }
        }
    }

    override fun onDetach() {
        hovers = 0
        pressed = false
        outlined = false
    }

    private fun down() {
        pressed = true
        // A click also moves the focus here. The outline is for those who came with the keyboard.
        if (focusedAt?.let { it.elapsedNow() < CLICK_FOCUS } == true) outlined = false
        releasing?.cancel()
        pressing = coroutineScope.launch { press.animateTo(1f, tween(if (look.still) 0 else PRESS_IN_MS)) }
    }

    /** A quick tap still shows: the way back starts once the way in is done. */
    private fun up() {
        pressed = false
        val before = pressing
        releasing = coroutineScope.launch {
            before?.join()
            press.animateTo(0f, tween(if (look.still) 0 else PRESS_OUT_MS))
        }
    }

    override fun ContentDrawScope.draw() {
        val down = press.value
        val shrink = if (look.sinks && !look.still) SINK * down else 0f
        // The colour shrinks with the control, or it would stand out around the border.
        scale(1f - shrink) {
            this@draw.drawContent()
            this@draw.fill(hoverFill(), if (hovers > 0) 1f - down else 0f)
            this@draw.fill(pressFill(), down)
        }
        if (outlined) outline()
    }

    private fun hoverFill(): Color = when (look.ground) {
        ReactionGround.PAGE -> RelayColors.Paper.copy(alpha = 0.09f)
        ReactionGround.ACCENT -> RelayColors.Paper.copy(alpha = 0.12f)
        ReactionGround.DANGER -> RelayColors.Danger.copy(alpha = 0.12f)
        ReactionGround.PICTURE -> Color.Transparent
    }

    private fun pressFill(): Color = when (look.ground) {
        ReactionGround.PAGE -> RelayColors.Signal.copy(alpha = 0.26f)
        ReactionGround.ACCENT -> RelayColors.Ink.copy(alpha = 0.22f)
        ReactionGround.DANGER -> Color.Transparent
        // Without movement a cover that can be pressed has to show it some other way.
        ReactionGround.PICTURE -> if (look.sinks && look.still) RelayColors.Ink.copy(alpha = 0.22f) else Color.Transparent
    }

    private fun ContentDrawScope.fill(colour: Color, amount: Float) {
        if (amount <= 0f || colour.alpha <= 0f) return
        when (look.shape) {
            ReactionShape.ROUND -> drawCircle(colour, alpha = amount)
            ReactionShape.SQUARE -> drawRect(colour, alpha = amount)
            ReactionShape.BUTTON -> drawRoundRect(colour, cornerRadius = CornerRadius(RelayChrome.buttonRadius.toPx()), alpha = amount)
        }
    }

    /** Inside the control's own edge, because lists and panels cut off what is outside. */
    private fun ContentDrawScope.outline() {
        val width = 2.dp.toPx()
        val colour = if (look.ground == ReactionGround.ACCENT) RelayColors.Paper else RelayColors.Signal
        val inside = Size(size.width - width, size.height - width)
        if (inside.minDimension <= 0f) return
        when (look.shape) {
            ReactionShape.ROUND -> drawCircle(colour, radius = inside.minDimension / 2, style = Stroke(width))
            ReactionShape.SQUARE -> drawRect(colour, Offset(width / 2, width / 2), inside, style = Stroke(width))
            ReactionShape.BUTTON ->
                drawRoundRect(colour, Offset(width / 2, width / 2), inside, CornerRadius(RelayChrome.buttonRadius.toPx()), Stroke(width))
        }
    }
}

private const val PRESS_IN_MS = 60
private const val PRESS_OUT_MS = 220
private const val SINK = 0.03f
private val CLICK_FOCUS = 300.milliseconds

/** Names that keep their capitals, or their own way of writing them, in the text of a button. */
private val KEPT_WORDS = listOf("LAN", "QR", "URL", "LRC", "MB", "GB", "KB").associateWith { it } + mapOf("LAST.FM" to "Last.fm", "RELAY" to "Relay", "MS" to "ms")
private val WORD = Regex("[A-Z][A-Z.]*[A-Z]|[A-Z]")

/**
 * The text of a button as ordinary writing: "SAVE NAME" becomes "Save name". Text that already has small
 * letters is left as it is, because it holds a name or was written that way.
 */
internal fun buttonText(label: String): String {
    if (label.any(Char::isLowerCase)) return label
    val written = WORD.replace(label) { KEPT_WORDS[it.value] ?: it.value.lowercase() }
    val first = written.indexOfFirst(Char::isLetter)
    // "-100 ms" begins with a figure, so its first letter is not the start of the text.
    if (first < 0 || written.take(first).any(Char::isDigit)) return written
    return written.replaceRange(first, first + 1, written[first].uppercase())
}
