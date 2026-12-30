package dev.relay.music

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.relay.music.haptics.HapticAction
import dev.relay.music.player.TurnPoint
import dev.relay.music.settings.SeekColour
import dev.relay.music.settings.SeekStyle
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.readableOn
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Where the finger holds the song, so that the bar and the time can follow it before the song does. */
internal class SeekHold {
    /** The place under the finger while it slides. */
    var held by mutableStateOf<Float?>(null)
    /** The place the song was sent to, until playback is there. */
    var sent by mutableStateOf<Float?>(null)
    val place: Float? get() = held ?: sent
}

/** A hold for the song that plays. The next song starts with a new one, so a finger never moves a song it didn't touch. */
@Composable
internal fun rememberSeekHold(player: PlayerFunctions): SeekHold {
    val hold = remember(player.playback.currentTrack?.let(::trackKey)) { SeekHold() }
    val newest by rememberUpdatedState(player)
    LaunchedEffect(hold, hold.sent) {
        val sent = hold.sent ?: return@LaunchedEffect
        withTimeoutOrNull(LONGEST_WAIT_MS.milliseconds) {
            while (abs(newest.positionMs - sent * newest.playback.durationMs) > CLOSE_ENOUGH_MS) delay(50.milliseconds)
        }
        hold.sent = null
    }
    return hold
}

/**
 * The seek bar with the times under it. While a finger slides, only the bar and the time follow it; the song
 * jumps once, when the finger lifts. The whole height takes the finger, not only the line.
 */
@Composable
internal fun PlayerProgress(
    player: PlayerFunctions,
    modifier: Modifier = Modifier,
    text: Boolean = true,
    hold: SeekHold = rememberSeekHold(player),
    /** Draws the line, for a layout with one of its own. */
    line: @Composable (known: Boolean, large: Boolean, fraction: () -> Float) -> Unit = { known, large, fraction -> SeekLine(known, large, fraction = fraction) },
) {
    val newest by rememberUpdatedState(player)
    val tick = rememberTicks(HapticAction.SEEK_TICK, everyMs = 150)
    val known = player.playback.durationMs > 0
    var pressed by remember { mutableStateOf(false) }
    fun send(place: Float) {
        newest.turnTo(TurnPoint.POSITION, place)
        hold.held = null
        hold.sent = place
    }
    val touch = if (!known) Modifier else Modifier
        .pointerInput(hold) {
            detectTapGestures(
                onPress = {
                    pressed = true
                    tryAwaitRelease()
                    pressed = false
                },
                onTap = { send((it.x / size.width).coerceIn(0f, 1f)) },
            )
        }
        .pointerInput(hold) {
            fun follow(x: Float) {
                hold.held = (x / size.width).coerceIn(0f, 1f)
                tick()
            }
            detectHorizontalDragGestures(
                onDragStart = { follow(it.x) },
                onDragEnd = { hold.held?.let(::send) },
                onDragCancel = { hold.held = null },
            ) { change, _ ->
                change.consume()
                follow(change.position.x)
            }
        }
    Column(
        modifier.then(touch).turnSemantics(player, TurnPoint.POSITION).turnsWithKeys(player, TurnPoint.POSITION),
        verticalArrangement = Arrangement.Center,
    ) {
        line(known, pressed || hold.held != null) { hold.place ?: player.fraction(TurnPoint.POSITION) }
        if (text) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TimeNow(player, RelayType.Utility, hold = hold)
            BasicText(formatDuration(player.playback.durationMs), style = RelayType.Utility)
        }
    }
}

/** How far the song is, only to look at. */
@Composable
internal fun ProgressLine(player: PlayerFunctions, modifier: Modifier = Modifier) {
    val inset = if (RelayPresentation.seekStyle == SeekStyle.FLAT) 0.dp else 16.dp
    Column(
        modifier.semantics {
            contentDescription = player.label(TurnPoint.POSITION)
            stateDescription = player.reading(TurnPoint.POSITION)
            progressBarRangeInfo = ProgressBarRangeInfo(player.fraction(TurnPoint.POSITION), 0f..1f, 0)
        }.padding(horizontal = inset),
        verticalArrangement = Arrangement.Center,
    ) { SeekLine { player.fraction(TurnPoint.POSITION) } }
}

/** The line itself, the way the listener chose it. The handle may draw past the line's own height. */
@Composable
internal fun SeekLine(
    handle: Boolean = false,
    large: Boolean = false,
    thickness: Dp = RelayPresentation.seekThickness.dp.dp,
    height: Dp = 12.dp,
    fraction: () -> Float,
) {
    val still = rememberRelayReduceMotion()
    val grown by animateFloatAsState(if (large) 1.2f else 1f, if (still) snap() else tween(120))
    val style = RelayPresentation.seekStyle
    val colour = seekColour()
    val rest = RelayColors.Paper.copy(alpha = 0.25f)
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val thick = thickness.toPx()
        val at = fraction().coerceIn(0f, 1f)
        when {
            style == SeekStyle.FLAT -> {
                piece(rest, 0f, size.width, thick, round = false)
                piece(colour, 0f, size.width * at, thick, round = false)
            }
            style == SeekStyle.ROUND || !handle -> {
                piece(rest, 0f, size.width, thick)
                if (at > 0f) piece(colour, 0f, maxOf(size.width * at, thick), thick)
            }
            else -> {
                val wide = (thick + 2.dp.toPx()) * grown
                val left = (size.width - wide) * at
                val gap = 4.dp.toPx()
                piece(colour, 0f, left - gap, thick)
                piece(rest, left + wide + gap, size.width, thick)
                piece(colour, left, left + wide, (thick + 10.dp.toPx()) * grown)
            }
        }
    }
}

/** One rounded or square piece of the line, from [from] to [to], in the middle of the height. */
private fun DrawScope.piece(colour: Color, from: Float, to: Float, high: Float, round: Boolean = true) {
    if (to <= from) return
    val corner = if (round) minOf(high, to - from) / 2 else 0f
    drawRoundRect(colour, Offset(from, (size.height - high) / 2), Size(to - from, high), CornerRadius(corner))
}

private fun seekColour(): Color = when (RelayPresentation.seekColour) {
    SeekColour.ACCENT -> RelayColors.Signal
    SeekColour.WHITE -> RelayColors.Paper
    // A grey cover has no colour of its own.
    SeekColour.COVER -> RelayPresentation.coverColor?.readableOn(listOf(RelayColors.Ink, RelayColors.Panel)) ?: RelayColors.Signal
}

private const val LONGEST_WAIT_MS = 2_000
private const val CLOSE_ENOUGH_MS = 1_500
