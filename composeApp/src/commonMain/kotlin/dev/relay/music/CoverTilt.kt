package dev.relay.music

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.CoverTurn
import dev.relay.music.ui.COVER_MATERIAL_SHADER
import dev.relay.music.ui.LocalPlayerParallax
import dev.relay.music.ui.PhoneLevel
import dev.relay.music.ui.PhoneMovement
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.phoneCanMove
import dev.relay.music.ui.depthEffect
import dev.relay.music.ui.rememberCoverDepth
import dev.relay.music.ui.rememberRelayReduceMotion
import dev.relay.music.ui.shaderBrush
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlinx.coroutines.channels.Channel

/**
 * How a cover is turned, in degrees: [x] from left to right and [y] from top to bottom. The side
 * that is pressed sinks. [lightX] and [lightY] say how far the light has followed the finger.
 */
@Stable
internal class CoverMotion {
    var x by mutableFloatStateOf(0f); private set
    var y by mutableFloatStateOf(0f); private set
    var lightX by mutableFloatStateOf(0f); private set
    var lightY by mutableFloatStateOf(0f); private set
    var touch = CoverTurn()
    var phone = CoverTurn()
    /** The one that moved the cover last says how far it turns and how quickly. */
    private var byTouch = true
    private var showing = false
    /** Where to go, each way from -1 to 1. */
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
        byTouch = true
        go(to, to)
    }

    fun release() {
        pressed = false
        go(Offset.Zero, Offset.Zero)
    }

    /** The phone was tilted. The light stays where it is in the room, and a finger on the cover wins. */
    fun lean(x: Float, y: Float) {
        // A hand is never still, and a change this small can't be seen.
        if (pressed || showing || (abs(x - goal.x) < SMALLEST_LEAN && abs(y - goal.y) < SMALLEST_LEAN)) return
        byTouch = false
        go(Offset(x, y), Offset.Zero)
    }

    /** Goes to the four corners and stops in each, so a new tilt and a new speed can both be seen. */
    suspend fun show(asTouch: Boolean) {
        showing = true
        try {
            for (corner in CORNERS) {
                if (pressed) return
                byTouch = asTouch
                go(corner, if (asTouch) corner else Offset.Zero)
                val from = withFrameNanos { it }
                do { val now = withFrameNanos { it } } while (!pressed && now - from < CORNER_NANOS)
            }
            if (!pressed) release()
        } finally {
            showing = false
        }
    }

    private fun go(to: Offset, light: Offset) {
        goal = to
        lightGoal = light
        wake.trySend(Unit)
    }

    /** Moves on by [seconds]. Returns false once it has arrived. */
    fun step(seconds: Float): Boolean {
        val turn = if (byTouch) touch else phone
        val part = 1f - exp(-seconds.coerceIn(0f, 0.05f) / settleSeconds(turn.speed))
        val to = goal * turn.degrees.toFloat()
        val left = (abs(to.x - x) + abs(to.y - y)) / turn.degrees + abs(lightGoal.x - lightX) + abs(lightGoal.y - lightY)
        val arrived = left < 0.002f
        fun next(now: Float, to: Float) = if (arrived) to else now + (to - now) * part
        x = next(x, to.x)
        y = next(y, to.y)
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
        /** At speed 50 it gets there in about a third of a second. */
        fun settleSeconds(speed: Int) = 0.1875f * 0.16f.pow(speed / 100f)
        val CORNERS = listOf(Offset(-0.9f, -0.8f), Offset(0.9f, -0.6f), Offset(0.8f, 0.9f), Offset(-0.9f, 0.7f))
        const val CORNER_NANOS = 700_000_000L
        const val SMALLEST_LEAN = 0.012f
    }
}

/** Asks the cover to show how it turns; each new [count] shows it again. */
internal data class CoverTrial(val asTouch: Boolean, val count: Int)

/**
 * A cover that turns under a finger, the mouse or with the phone, with the chosen material on it. It
 * only watches the touches, so taps, holds and slides work as before. [content] draws the cover
 * and passes its picture on, so the material lies on the picture and not on the room around it. On its
 * way to another page it keeps its material, its turn and all else that [content] draws.
 */
@Composable
internal fun TiltingCover(
    cover: String?,
    modifier: Modifier,
    whole: Boolean,
    material: CoverMaterial = RelayPresentation.coverMaterial,
    wear: Float = RelayPresentation.coverWear,
    depth: Boolean = false,
    trial: CoverTrial? = null,
    content: @Composable BoxScope.((Painter) -> Unit) -> Unit,
) {
    val touch = RelayPresentation.coverTouch
    val phone = RelayPresentation.coverPhone
    val followsPhone = phoneCanMove && phone.on
    val turns = cover != null && (touch.on || followsPhone) && !rememberRelayReduceMotion() && !RelayPresentation.reducedMotion
    val surface = LocalFlowSurface.current
    val parallax by rememberUpdatedState(LocalPlayerParallax.current)
    // Not while pages slide: the cover is on its way then and has to arrive flat.
    val inView by remember(surface) { derivedStateOf { surface?.resting != false && abs(parallax()) < 0.5f } }
    val motion = remember { CoverMotion() }
    SideEffect {
        motion.touch = touch
        motion.phone = phone
    }
    if (turns) LaunchedEffect(motion) { motion.run() }
    if (turns && trial != null) LaunchedEffect(trial) { motion.show(trial.asTouch) }
    if (turns && inView && followsPhone) {
        val level = remember { PhoneLevel() }
        PhoneMovement { rotation, quarterTurns, seconds ->
            level.turned(rotation, quarterTurns, seconds)
            motion.lean(level.x, level.y)
        }
    }
    LaunchedEffect(turns, inView, followsPhone) { if (!turns || !inView || !followsPhone) motion.release() }
    var picture by remember(cover) { mutableStateOf<Painter?>(null) }
    val watch = if (!turns || !touch.on) Modifier else Modifier.pointerInput(motion) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.first()
                val over = if (change.type == PointerType.Mouse) event.type != PointerEventType.Exit else change.pressed
                if (over && inView) motion.press(change.position, Size(size.width.toFloat(), size.height.toFloat())) else motion.release()
            }
        }
    }
    val look = rememberGraphicsLayer()
    val front = rememberCoverDepth(cover, depth && turns)
    val bend = remember(front) { front?.let(::depthEffect) }
    val numbers = remember { FloatArray(4) }
    Box(modifier.then(watch).movingCover(cover, picture, main = true, whole = whole, look = look).keepLook(look)) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                if (!turns) return@graphicsLayer
                rotationY = motion.x
                rotationX = -motion.y
                cameraDistance = CAMERA_WIDTHS * size.width / CAMERA_UNIT
            },
        ) {
            val shape = picture?.intrinsicSize
            // Only when the picture fills its place, or the depths would lie beside what they belong to.
            val fills = shape != null && shape.isSpecified && shape.minDimension > 0f && abs(shape.width / shape.height - 1f) < 0.03f
            Box(
                if (bend == null || !fills) Modifier.fillMaxSize() else Modifier.fillMaxSize().graphicsLayer {
                    val aside = motion.x / DEPTH_DEGREES
                    val down = -motion.y / DEPTH_DEGREES
                    if (abs(aside) + abs(down) < 0.004f) return@graphicsLayer
                    numbers[0] = aside.coerceIn(-1f, 1f) * DEPTH_REACH
                    numbers[1] = down.coerceIn(-1f, 1f) * DEPTH_REACH
                    numbers[2] = size.width
                    numbers[3] = size.height
                    renderEffect = bend(numbers)
                    clip = true
                },
            ) { content { picture = it } }
            if (cover != null && shape != null && (material != CoverMaterial.NONE || wear > 0f)) {
                val place = if (whole && shape.isSpecified && shape.minDimension > 0f) Modifier.align(Alignment.Center).aspectRatio(shape.width / shape.height) else Modifier.fillMaxSize()
                MaterialOnCover(material, RelayPresentation.coverShine, wear, wearPattern(cover), motion, place)
            }
        }
    }
}

@Composable
private fun MaterialOnCover(material: CoverMaterial, shine: Float, wear: Float, pattern: Float, motion: CoverMotion, modifier: Modifier) {
    val hides = remember { shaderBrush(COVER_MATERIAL_SHADER) }
    val lights = remember { shaderBrush(COVER_MATERIAL_SHADER) }
    if (hides == null || lights == null) return if (material == CoverMaterial.NONE) Unit else PlainShine(shine, motion, modifier)
    val brighter by remember { derivedStateOf { RelayPresentation.coverBrightest > 1f } }
    val brights = remember { shaderBrush(COVER_MATERIAL_SHADER) }
    val dirt = remember { shaderBrush(COVER_MATERIAL_SHADER) }
    @Composable
    fun Pass(brush: (FloatArray) -> Brush, light: Boolean, bright: Boolean = false, dirty: Boolean = false) {
        val numbers = remember { FloatArray(11) }
        Canvas(
            modifier.graphicsLayer {
                if (light) blendMode = BlendMode.Plus
                // Kept as a picture, so it is only worked out again when the cover turns. The brightest
                // light isn't: a kept picture may hold no more than the brightness it was made for.
                if (!bright) compositingStrategy = CompositingStrategy.Offscreen
            },
        ) {
            numbers[0] = size.width
            numbers[1] = size.height
            // Dirt looks the same from every side. Not asking for the turn here keeps its picture for good.
            if (!dirty) {
                numbers[2] = motion.x * RADIANS
                numbers[3] = motion.y * RADIANS
                numbers[4] = motion.lightX
                numbers[5] = motion.lightY
            }
            numbers[6] = material.number.toFloat()
            numbers[7] = shine
            numbers[8] = if (dirty) -1f else if (bright) 1f + RelayPresentation.coverBrightest else if (light) 1f else 0f
            numbers[9] = wear
            numbers[10] = pattern
            drawRect(brush(numbers))
        }
    }
    Pass(hides, light = false)
    Pass(lights, light = true)
    // Added light ends at normal white on phones, so this is laid over the cover and not added to it.
    if (brighter && brights != null) Pass(brights, light = false, bright = true)
    if (wear > 0f && material != CoverMaterial.NONE && dirt != null) Pass(dirt, light = false, dirty = true)
}

/** An album's cover is worn in the same places every time it is seen. */
internal fun wearPattern(cover: String): Float = (cover.hashCode() and 0x3FF) / 8f

/** One soft band of light, for phones that can't run the materials. */
@Composable
private fun PlainShine(shine: Float, motion: CoverMotion, modifier: Modifier) = Canvas(modifier.clipToBounds()) {
    fun way(turned: Float) = 0.4f + 0.5f * (turned / 9f).coerceIn(-1f, 1f)
    val middle = Offset(size.width * way(motion.x), size.height * way(motion.y))
    val reach = Offset(size.width, size.height) * 0.3f
    drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.2f * shine), Color.Transparent), middle - reach, middle + reach))
}

/** The eye is this many cover widths away. */
private const val CAMERA_WIDTHS = 1.9f
/** Compose counts the distance of its camera in steps of 72 pixels. */
private const val CAMERA_UNIT = 72f
/** The front of a cover with depth moves this many cover widths, and does so when turned by [DEPTH_DEGREES]. */
private const val DEPTH_REACH = 0.03f
private const val DEPTH_DEGREES = 9f
private const val RADIANS = PI.toFloat() / 180f
