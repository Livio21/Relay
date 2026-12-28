package dev.relay.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.CoverTilt
import dev.relay.music.ui.COVER_MATERIAL_SHADER
import dev.relay.music.ui.LocalPlayerParallax
import dev.relay.music.ui.PhoneLevel
import dev.relay.music.ui.PhoneMovement
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.phoneCanMove
import dev.relay.music.ui.rememberRelayReduceMotion
import dev.relay.music.ui.shaderBrush
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlinx.coroutines.channels.Channel

/**
 * How a cover is turned: [x] from left to right and [y] from top to bottom, each from -1 to 1. The side
 * that is pressed sinks. [lightX] and [lightY] say how far the light has followed the finger.
 */
@Stable
internal class CoverMotion {
    var x by mutableFloatStateOf(0f); private set
    var y by mutableFloatStateOf(0f); private set
    var lightX by mutableFloatStateOf(0f); private set
    var lightY by mutableFloatStateOf(0f); private set
    private var goal = Offset.Zero
    private var lightGoal = Offset.Zero
    private var pressed = false
    /** Holds one message while there is somewhere to go, so nothing runs and nothing is drawn at rest. */
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** A finger or the mouse is at [at] on a cover of [size]. */
    fun press(at: Offset, size: Size) {
        if (size.minDimension <= 0f) return
        pressed = true
        val to = Offset((at.x / size.width * 2f - 1f).coerceIn(-1f, 1f), (at.y / size.height * 2f - 1f).coerceIn(-1f, 1f))
        go(to, to)
    }

    fun release() {
        pressed = false
        go(Offset.Zero, Offset.Zero)
    }

    /** The phone was tilted. The light stays where it is in the room, and a finger on the cover wins. */
    fun lean(x: Float, y: Float) {
        // A hand is never still, and a change this small can't be seen.
        if (pressed || (abs(x - goal.x) < SMALLEST_LEAN && abs(y - goal.y) < SMALLEST_LEAN)) return
        go(Offset(x, y), Offset.Zero)
    }

    private fun go(to: Offset, light: Offset) {
        goal = to
        lightGoal = light
        wake.trySend(Unit)
    }

    /** Moves on by [seconds]. Returns false once it has arrived. */
    fun step(seconds: Float): Boolean {
        val part = 1f - exp(-seconds.coerceIn(0f, 0.05f) / SETTLE_SECONDS)
        val left = abs(goal.x - x) + abs(goal.y - y) + abs(lightGoal.x - lightX) + abs(lightGoal.y - lightY)
        val arrived = left < 0.002f
        fun next(now: Float, to: Float) = if (arrived) to else now + (to - now) * part
        x = next(x, goal.x)
        y = next(y, goal.y)
        lightX = next(lightX, lightGoal.x)
        lightY = next(lightY, lightGoal.y)
        return !arrived
    }

    suspend fun run() {
        for (start in wake) {
            var last = withFrameNanos { it }
            do {
                val now = withFrameNanos { it }
                val moving = step((now - last) / 1e9f)
                last = now
            } while (moving)
        }
    }

    private companion object {
        /** It gets there in about a third of a second. */
        const val SETTLE_SECONDS = 0.075f
        const val SMALLEST_LEAN = 0.012f
    }
}

/**
 * A cover that turns under a finger, the mouse or with the phone, with the chosen material on it. It
 * only watches the touches, so taps, holds and slides work as before. [content] draws the cover
 * and passes its picture on, so the material lies on the picture and not on the room around it.
 */
@Composable
internal fun TiltingCover(cover: String?, modifier: Modifier, whole: Boolean, content: @Composable BoxScope.((Painter) -> Unit) -> Unit) {
    val material = RelayPresentation.coverMaterial
    val degrees = RelayPresentation.coverTilt.degrees
    val turns = cover != null && RelayPresentation.coverTilt != CoverTilt.OFF && !rememberRelayReduceMotion() && !RelayPresentation.reducedMotion
    val surface = LocalFlowSurface.current
    val parallax by rememberUpdatedState(LocalPlayerParallax.current)
    // Not while pages slide: the cover is on its way then and has to arrive flat.
    val inView by remember(surface) { derivedStateOf { surface?.resting != false && abs(parallax()) < 0.5f } }
    val motion = remember { CoverMotion() }
    if (turns) LaunchedEffect(motion) { motion.run() }
    if (turns && inView && phoneCanMove && RelayPresentation.coverFollowsPhone) {
        val level = remember { PhoneLevel() }
        PhoneMovement { rotation, quarterTurns, seconds ->
            level.turned(rotation, quarterTurns, seconds)
            motion.lean(level.x, level.y)
        }
    }
    LaunchedEffect(turns, inView) { if (!turns || !inView) motion.release() }
    var picture by remember(cover) { mutableStateOf<Painter?>(null) }
    val watch = if (!turns) Modifier else Modifier.pointerInput(motion) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.first()
                val over = if (change.type == PointerType.Mouse) event.type != PointerEventType.Exit else change.pressed
                if (over && inView) motion.press(change.position, Size(size.width.toFloat(), size.height.toFloat())) else motion.release()
            }
        }
    }
    Box(modifier.then(watch)) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                if (!turns) return@graphicsLayer
                rotationY = motion.x * degrees
                rotationX = -motion.y * degrees
                cameraDistance = CAMERA_WIDTHS * size.width / CAMERA_UNIT
            },
        ) {
            content { picture = it }
            val shape = picture?.intrinsicSize
            if (cover != null && shape != null && material != CoverMaterial.NONE) {
                val place = if (whole && shape.isSpecified && shape.minDimension > 0f) Modifier.align(Alignment.Center).aspectRatio(shape.width / shape.height) else Modifier.fillMaxSize()
                MaterialOnCover(material, RelayPresentation.coverShine.amount, degrees, motion, { surface?.coverIsAway == true }, place)
            }
        }
    }
}

@Composable
private fun MaterialOnCover(material: CoverMaterial, shine: Float, degrees: Float, motion: CoverMotion, away: () -> Boolean, modifier: Modifier) {
    val hides = remember { shaderBrush(COVER_MATERIAL_SHADER) }
    val lights = remember { shaderBrush(COVER_MATERIAL_SHADER) }
    // It starts at nothing, so a cover that has just travelled here is seen arriving first.
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) { fade.animateTo(1f, tween(FADE_MS)) }
    val strength = { if (away()) 0f else fade.value }
    if (hides == null || lights == null) return PlainShine(shine, motion, modifier.graphicsLayer { alpha = strength() })
    @Composable
    fun Pass(brush: (FloatArray) -> Brush, light: Boolean) {
        val numbers = remember { FloatArray(9) }
        Canvas(
            modifier.graphicsLayer {
                alpha = strength()
                if (light) blendMode = BlendMode.Plus
                // Kept as a picture, so it is only worked out again when the cover turns.
                compositingStrategy = CompositingStrategy.Offscreen
            },
        ) {
            numbers[0] = size.width
            numbers[1] = size.height
            numbers[2] = motion.x * degrees * RADIANS
            numbers[3] = motion.y * degrees * RADIANS
            numbers[4] = motion.lightX
            numbers[5] = motion.lightY
            numbers[6] = material.number.toFloat()
            numbers[7] = shine
            numbers[8] = if (light) 1f else 0f
            drawRect(brush(numbers))
        }
    }
    Pass(hides, light = false)
    Pass(lights, light = true)
}

/** One soft band of light, for phones that can't run the materials. */
@Composable
private fun PlainShine(shine: Float, motion: CoverMotion, modifier: Modifier) = Canvas(modifier.clipToBounds()) {
    val middle = Offset(size.width * (0.4f + 0.5f * motion.x), size.height * (0.4f + 0.5f * motion.y))
    val reach = Offset(size.width, size.height) * 0.3f
    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.2f * shine), Color.Transparent), middle - reach, middle + reach))
}

/** The eye is this many cover widths away. */
private const val CAMERA_WIDTHS = 1.9f
/** Compose counts the distance of its camera in steps of 72 pixels. */
private const val CAMERA_UNIT = 72f
private const val RADIANS = PI.toFloat() / 180f
private const val FADE_MS = 350
