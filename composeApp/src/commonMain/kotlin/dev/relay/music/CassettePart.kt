package dev.relay.music

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import dev.relay.music.player.PressPoint
import dev.relay.music.player.TurnPoint
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first

/**
 * How the two reels of a tape turn. The tape runs at one speed, so a full reel turns slower than an
 * empty one, and the reels follow the song: up to speed, down again, and backwards while it winds back.
 */
internal class ReelMotion {
    var left by mutableFloatStateOf(0f)
        private set
    var right by mutableFloatStateOf(0f)
        private set
    /** How fast the tape runs: 1 while the song plays as it is. */
    var speed = 0f
        private set
    private var seenMs = -1L
    private var sinceSeen = 0f
    private var winding = 0f

    /** Moves on by [elapsedMs]. Returns false once the reels have come to rest. */
    fun step(elapsedMs: Float, positionMs: Long, played: Float, playing: Boolean): Boolean {
        sinceSeen += elapsedMs
        if (positionMs != seenMs) {
            // While the song winds its position comes many times a second, otherwise far less often.
            winding = if (seenMs >= 0 && sinceSeen in 1f..WINDS_WITHIN_MS) ((positionMs - seenMs) / sinceSeen).coerceIn(-8f, 8f) else 0f
            seenMs = positionMs
            sinceSeen = 0f
        } else if (sinceSeen > WINDS_WITHIN_MS) {
            winding = 0f
        }
        val wanted = if (winding != 0f) winding else if (playing) 1f else 0f
        speed += (wanted - speed) * (1f - exp(-elapsedMs / 110f))
        if (abs(wanted - speed) < 0.01f) speed = wanted
        val run = speed * TAPE_SPEED * elapsedMs / 1000f * 180f / PI.toFloat()
        left = (left - run / packRadius(1f - played)).mod(360f)
        right = (right - run / packRadius(played)).mod(360f)
        return speed != 0f || playing
    }

    companion object {
        private const val WINDS_WITHIN_MS = 120f
        private const val TAPE_SPEED = 90f

        /** The tape's area shrinks evenly as it plays, so its radius follows a square root. */
        fun packRadius(tape: Float) = sqrt(EMPTY_PACK * EMPTY_PACK + tape.coerceIn(0f, 1f) * (FULL_PACK * FULL_PACK - EMPTY_PACK * EMPTY_PACK))
    }
}

// The drawing's own measures: a tape is 268 wide and 172 high.
private const val WIDTH = 268f
private const val HEIGHT = 172f
private const val HUB_LEFT = 77f
private const val HUB_RIGHT = WIDTH - HUB_LEFT
private const val HUB_Y = 87f
private const val EMPTY_PACK = 21f
private const val FULL_PACK = 62f
private val WINDOW = Rect(54f, 64f, WIDTH - 54f, 110f)
private val LABEL = Rect(13f, 11f, WIDTH - 13f, 127f)
private const val COVER = 42f

private val TAPE = Color(0xFF35231B)
private val HUB = Color(0xFFEDE8DC)
private val PAPER = Color(0xFFF3EEE2)
private val PRINT = Color(0xFF26231F)

/** The tape: a paper label with the song on it, and two reels that turn and trade tape as it plays. */
@Composable
internal fun CassettePart(player: PlayerFunctions) {
    val motion = remember { ReelMotion() }
    val newest by rememberUpdatedState(player)
    val still = rememberRelayReduceMotion()
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect
        var before = 0L
        while (true) {
            val now = withFrameNanos { it }
            val turning = before == 0L ||
                motion.step((now - before) / 1_000_000f, newest.positionMs, newest.fraction(TurnPoint.POSITION), newest.playback.isPlaying)
            before = now
            if (!turning) {
                // At rest it costs nothing, until the song plays or winds again.
                snapshotFlow { newest.positionMs to newest.playback.isPlaying }.drop(1).first()
                before = 0L
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().turnSemantics(player, TurnPoint.POSITION), contentAlignment = Alignment.Center) {
        val unit = minOf(maxWidth / WIDTH, maxHeight / HEIGHT)
        Box(Modifier.size(unit * WIDTH, unit * HEIGHT)) {
            val stripe = RelayColors.Signal
            Canvas(Modifier.fillMaxSize()) { reels(unit.toPx(), motion, player.fraction(TurnPoint.POSITION)) }
            // Everything that never moves is kept as one picture, so a frame only turns the reels under it.
            Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { shell(unit.toPx(), stripe) }
            RelayCover(
                player.cover,
                Modifier
                    .absoluteOffset(unit * (LABEL.left + 5), unit * (LABEL.top + 5))
                    .size(unit * COVER)
                    .coverPress(player, PressPoint.LYRICS),
                description = "Album cover for ${player.album}",
                main = true,
                whole = true,
            )
            val density = LocalDensity.current
            val larger = density.fontScale.coerceIn(1f, 1.2f)
            fun style(size: Float, color: Color = PRINT, align: TextAlign = TextAlign.Start): TextStyle = RelayType.Track.copy(
                color = color,
                fontSize = with(density) { (unit * size * larger).toSp() },
                lineHeight = TextUnit.Unspecified,
                textAlign = align,
            )
            val left = LABEL.left + COVER + 13
            val room = Modifier.width(unit * (LABEL.right - left - 8))
            RelayMarqueeText(player.title, style(16f), Modifier.absoluteOffset(unit * left, unit * (LABEL.top + 3)).then(room))
            RelayMarqueeText(player.artist, style(12f, PRINT.copy(alpha = 0.72f)), Modifier.absoluteOffset(unit * left, unit * (LABEL.top + 28)).then(room))
            val times = style(9.5f, PRINT.copy(alpha = 0.8f))
            Box(Modifier.absoluteOffset(unit * (LABEL.left + 8), unit * 111f)) { TimeNow(player, times) }
            BasicText(
                formatDuration(player.playback.durationMs),
                style = times.copy(textAlign = TextAlign.End),
                modifier = Modifier.absoluteOffset(unit * (LABEL.right - 68), unit * 111f).width(unit * 60f),
            )
        }
    }
}

/** What shows through the window: the dark inside, the two packs of tape and the hubs that carry them. */
private fun DrawScope.reels(u: Float, motion: ReelMotion, played: Float) {
    val inside = WINDOW.inflate(3f)
    drawRect(Color(0xFF0B0A0A), inside.topLeft * u, inside.size * u)
    // Tape reaches past the window, and only the window shows it.
    drawContext.canvas.save()
    drawContext.canvas.clipRect(inside.left * u, inside.top * u, inside.right * u, inside.bottom * u)
    reel(Offset(HUB_LEFT, HUB_Y) * u, ReelMotion.packRadius(1f - played), motion.left, u)
    reel(Offset(HUB_RIGHT, HUB_Y) * u, ReelMotion.packRadius(played), motion.right, u)
    drawContext.canvas.restore()
}

private fun DrawScope.reel(at: Offset, pack: Float, angle: Float, u: Float) {
    drawCircle(TAPE, pack * u, at)
    // The wound edge of the tape catches the light in rings.
    var ring = EMPTY_PACK + 3f
    while (ring < pack) {
        drawCircle(Color.White.copy(alpha = if (ring.toInt() % 3 == 0) 0.07f else 0.035f), ring * u, at, style = Stroke(0.7f * u))
        ring += 5f
    }
    drawCircle(Color.White.copy(alpha = 0.16f), pack * u, at, style = Stroke(0.8f * u))
    drawCircle(Color(0xFFB9B3A5), 17.4f * u, at)
    drawCircle(HUB, 16.6f * u, at)
    drawCircle(Color(0xFF100F0F), 10.6f * u, at)
    rotate(angle, at) {
        repeat(6) { tooth ->
            rotate(tooth * 60f, at) {
                drawRect(HUB, at + Offset(-1.7f * u, -11.4f * u), Size(3.4f * u, 4.9f * u))
                drawRect(Color.Black.copy(alpha = 0.22f), at + Offset(0.7f * u, -11.4f * u), Size(1f * u, 4.9f * u))
            }
        }
        // One mark on the hub, so the eye can follow a slow turn.
        drawCircle(Color(0xFF8D8778), 1.3f * u, at + Offset(0f, -13.8f * u))
    }
}

private operator fun Size.times(u: Float) = Size(width * u, height * u)

/** The still part: the shell with light from the upper left, its screws and holes, the paper and the glass. */
private fun DrawScope.shell(u: Float, stripe: Color) {
    fun Rect.round(corner: Float) = RoundRect(Rect(left * u, top * u, right * u, bottom * u), CornerRadius(corner * u))
    val body = Rect(0f, 0f, WIDTH, HEIGHT)
    val opening = Path().apply { addRoundRect(WINDOW.round(23f)) }
    val front = Path().apply {
        fillType = PathFillType.EvenOdd
        addRoundRect(body.round(9f))
        addRoundRect(WINDOW.round(23f))
    }
    drawPath(
        front,
        Brush.linearGradient(
            0f to Color(0xFF4A4C50), 0.28f to Color(0xFF2E3033), 0.7f to Color(0xFF212225), 1f to Color(0xFF151618),
            start = Offset.Zero,
            end = Offset(size.width * 0.8f, size.height),
        ),
    )
    // The edge is bevelled: light above, shade below.
    val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.06f), Color.Black.copy(alpha = 0.5f)))
    drawPath(Path().apply { addRoundRect(body.deflate(0.7f).round(8.4f)) }, rim, style = Stroke(1.4f * u))
    drawPath(Path().apply { addRoundRect(body.deflate(4f).round(6f)) }, Color.Black.copy(alpha = 0.28f), style = Stroke(0.8f * u))

    // The raised part at the lower edge, where the tape meets the player.
    val block = Path().apply {
        moveTo(58f * u, 172f * u); lineTo(65f * u, 135f * u); lineTo((WIDTH - 65f) * u, 135f * u); lineTo((WIDTH - 58f) * u, 172f * u); close()
    }
    drawPath(block, Brush.verticalGradient(listOf(Color(0xFF3B3D41), Color(0xFF1F2023)), startY = 135f * u, endY = size.height))
    drawPath(block, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.3f), Color.Transparent), startY = 135f * u, endY = size.height), style = Stroke(1f * u))
    listOf(84f, WIDTH - 84f).forEach { hole(Offset(it, 158f), 4.6f, u) }
    listOf(108f, WIDTH - 108f).forEach { x ->
        drawRoundRect(Color(0xFF08080A), Offset((x - 3.6f) * u, 156f * u), Size(7.2f * u, 7.2f * u), CornerRadius(1.2f * u))
    }

    // The paper label, with the window cut out of it.
    val paper = Path().apply {
        fillType = PathFillType.EvenOdd
        addRoundRect(LABEL.round(4f))
        addRoundRect(WINDOW.inflate(1.6f).round(24.6f))
    }
    drawPath(Path().apply { fillType = PathFillType.EvenOdd; addRoundRect(LABEL.translate(0.6f, 1.4f).round(4f)); addRoundRect(WINDOW.round(23f)) }, Color.Black.copy(alpha = 0.35f))
    drawPath(paper, Brush.linearGradient(listOf(PAPER, Color(0xFFE5DECD)), Offset.Zero, Offset(0f, LABEL.bottom * u)))
    clipPath(paper) {
        // Lines to write on, and three printed bands beside the window.
        listOf(33f, 54f).forEach { y -> drawRect(PRINT.copy(alpha = 0.2f), Offset((LABEL.left + COVER + 12) * u, y * u), Size((LABEL.width - COVER - 20) * u, 0.6f * u)) }
        listOf(stripe, stripe.copy(alpha = 0.62f), stripe.copy(alpha = 0.32f)).forEachIndexed { index, colour ->
            drawRect(colour, Offset(LABEL.left * u, (72f + index * 11f) * u), Size(LABEL.width * u, 8f * u))
        }
        drawPath(Path().apply { addRoundRect(WINDOW.inflate(5f).round(28f)) }, Color(0xFFECE5D6))
    }

    // The glass over the reels: a scale, a shade from the upper edge and one slanted reflection.
    clipPath(opening) {
        val middle = WINDOW.center.x
        repeat(9) { index ->
            val x = middle + (index - 4) * 5f
            val tall = if (index % 4 == 0) 7f else 4f
            drawRect(Color.White.copy(alpha = 0.4f), Offset((x - 0.3f) * u, (WINDOW.bottom - 3f - tall) * u), Size(0.6f * u, tall * u))
        }
        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent), WINDOW.top * u, (WINDOW.top + 11f) * u), WINDOW.topLeft * u, WINDOW.size * u)
        val glare = Path().apply {
            moveTo(118f * u, WINDOW.top * u); lineTo(158f * u, WINDOW.top * u); lineTo(134f * u, WINDOW.bottom * u); lineTo(94f * u, WINDOW.bottom * u); close()
        }
        drawPath(glare, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.03f)), Offset(118f * u, WINDOW.top * u), Offset(134f * u, WINDOW.bottom * u)))
    }
    drawPath(opening, Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.White.copy(alpha = 0.5f)), WINDOW.top * u, WINDOW.bottom * u), style = Stroke(1.1f * u))

    screw(Offset(7f, 7f), 22f, u)
    screw(Offset(WIDTH - 7f, 7f), 64f, u)
    screw(Offset(8f, HEIGHT - 9f), 101f, u)
    screw(Offset(WIDTH - 8f, HEIGHT - 9f), 140f, u)
    screw(Offset(WIDTH / 2, 145f), 47f, u)
}

private fun DrawScope.hole(at: Offset, radius: Float, u: Float) {
    drawCircle(Color.White.copy(alpha = 0.22f), radius * u, (at + Offset(0f, 0.8f)) * u)
    drawCircle(Color(0xFF08080A), radius * u, at * u)
}

private fun DrawScope.screw(at: Offset, turn: Float, u: Float) {
    val place = at * u
    drawCircle(Color.Black.copy(alpha = 0.55f), 4.2f * u, place)
    drawCircle(Brush.linearGradient(listOf(Color(0xFFD5D7DA), Color(0xFF74777C)), place - Offset(3f, 3f) * u, place + Offset(3f, 3f) * u), 3.3f * u, place)
    rotate(turn, place) {
        drawRect(Color(0xFF2A2B2E), place + Offset(-2.4f, -0.5f) * u, Size(4.8f * u, 1f * u))
        drawRect(Color(0xFF2A2B2E), place + Offset(-0.5f, -2.4f) * u, Size(1f * u, 4.8f * u))
    }
}
