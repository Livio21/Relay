package dev.relay.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.settings.VisualizerDetail
import dev.relay.music.settings.VisualizerLook
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.rememberRelayReduceMotion
import dev.relay.music.ui.shaderBrush
import dev.relay.music.wallpaper.WallpaperAudioFrame
import dev.relay.music.wallpaper.WallpaperVisualizerMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/** What is sounding now. It is asked for only while something on the screen draws it. */
internal class Sound(val playing: Boolean, val frame: (() -> WallpaperAudioFrame)?)

internal val LocalSound = staticCompositionLocalOf { Sound(playing = false, frame = null) }

/**
 * The music's movement, shared by every picture of it: the bars and the wave as they are eased,
 * and a clock that runs faster while the music is loud. It stands still when nothing plays.
 */
internal class SoundMotion {
    val sound = WallpaperVisualizerMotion()
    val memory = SoundMemory()
    /** Seconds of flow, and how far the whole picture has turned. */
    var flow = START_AT; private set
    var bass = 0f; private set
    var middle = 0f; private set
    var treble = 0f; private set
    /** Changes with every step, so a drawing that reads it is drawn again. */
    var tick by mutableIntStateOf(0); private set

    /** Moves on by [elapsedMs]. Returns false once everything has come to rest. */
    fun step(target: WallpaperAudioFrame, elapsedMs: Long, playing: Boolean, calm: Boolean, look: VisualizerLook = USUAL_LOOK): Boolean {
        val heard = if (playing && !calm) target else WallpaperAudioFrame.Silent
        var moving = sound.step(heard, elapsedMs)
        moving = memory.step(heard.bands, elapsedMs.coerceIn(0, 200) / 1000f, look.reaction / 100f, look.beat / 100f) || moving
        val third = memory.levels.size / 3
        bass = average(0, third)
        middle = average(third, 2 * third)
        treble = average(2 * third, memory.levels.size)
        val pace = (if (calm) 0.35f else 0.55f + 1.1f * bass + 0.5f * middle) * look.speed / 100f
        if (playing) flow += pace * elapsedMs.coerceIn(0, 100) / 1000f
        tick++
        return playing || moving
    }

    private fun average(from: Int, until: Int): Float {
        var sum = 0f
        for (index in from until until) sum += memory.levels[index]
        return sum / (until - from)
    }
}

/** Runs a [SoundMotion] while music plays and the app is in view, about 30 times a second, or 60 when [smooth]. */
@Composable
internal fun rememberSoundMotion(
    look: VisualizerLook = USUAL_LOOK,
    smooth: Boolean = false,
    onDrawn: (tookMs: Long, wantedMs: Long) -> Unit = { _, _ -> },
    calm: Boolean = rememberRelayReduceMotion() || RelayPresentation.reducedMotion,
): SoundMotion {
    val source by rememberUpdatedState(LocalSound.current)
    val playing = source.playing
    val motion = remember { SoundMotion() }
    val shownLook by rememberUpdatedState(look)
    val drawn by rememberUpdatedState(onDrawn)
    LaunchedEffect(playing, calm, smooth) {
        var last = withFrameMillis { it }
        do {
            delay(if (smooth) SMOOTH_FRAME_MS else FRAME_MS)
            // No frames come while the app is out of view, so it costs nothing there.
            val now = withFrameMillis { it }
            val moving = motion.step(source.frame?.invoke() ?: WallpaperAudioFrame.Silent, now - last, playing, calm, shownLook)
            drawn(now - last, if (smooth) 17 else 33)
            last = now
        } while (moving)
    }
    return motion
}

/** How far the picture of the music has faded in over the cover, from 0 to 1. */
@Composable
internal fun rememberPictureFade(shown: Boolean): () -> Float {
    // Only a change of choice fades: a cover arrives here with its picture already on it.
    val fade = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(shown) { fade.animateTo(if (shown) 1f else 0f, tween(PICTURE_FADE_MS)) }
    return { fade.value }
}

/** The picture of the music is held back this much where the words and buttons lie on it. */
private const val BEHIND_TEXT = 0.5f

/**
 * The picture over the app's whole background, also behind the phone's own bars. It comes and goes
 * with the player, which is [shown] from 0 to 1, and costs nothing on the other pages.
 */
@Composable
internal fun PictureBehindPlayer(choice: VisualizerChoice, shown: () -> Float) {
    val newest by rememberUpdatedState(shown)
    val inView by remember { derivedStateOf { newest() > 0f } }
    val fade = rememberPictureFade(choice != VisualizerChoice.OFF)
    if (inView) SoundPicture(choice, Modifier.fillMaxSize(), strength = { newest() * fade() * BEHIND_TEXT })
}

/**
 * The chosen picture of the music, filling its place. [overCover] keeps the cover under it in sight:
 * the flow then only adds its light to it.
 */
@Composable
internal fun SoundPicture(choice: VisualizerChoice, modifier: Modifier = Modifier, overCover: Boolean = false, strength: () -> Float = { 1f }) {
    if (choice == VisualizerChoice.OFF) return
    // One that takes the place of another fades in. The first one fades with its place.
    val first = remember { choice }
    val arrived = remember(choice) { Animatable(if (choice == first) 1f else 0f) }
    LaunchedEffect(arrived) { arrived.animateTo(1f, tween(PICTURE_FADE_MS)) }
    PictureIn(if (overCover) VisualizerPlace.COVER else VisualizerPlace.BEHIND, choice, modifier) { strength() * arrived.value }
}

/** Where a visualizer is: on the cover, behind the player, or alone on the whole screen. */
internal enum class VisualizerPlace { COVER, BEHIND, WHOLE }

@Composable
internal fun PictureIn(place: VisualizerPlace, choice: VisualizerChoice, modifier: Modifier, finger: Finger = NoFinger, strength: () -> Float) {
    if (choice != VisualizerChoice.FLOW) {
        VisualizerPicture(choice, place, modifier, finger, strength)
        return
    }
    val overCover = place == VisualizerPlace.COVER
    val look = lookOf(choice)
    val motion = rememberSoundMotion(look, smooth = place == VisualizerPlace.WHOLE && RelayPresentation.visualizerDetail != VisualizerDetail.BATTERY)
    val accent = RelayColors.Signal
    val ground = RelayColors.Ink
    val brush = remember { shaderBrush(FLOW_SHADER) }
    val colours = remember(look, accent, RelayPresentation.coverColor) { look.flowPalette(accent, RelayPresentation.coverColor) }
    val dark = if (place == VisualizerPlace.BEHIND) ground else Color.Black
    val light: GraphicsLayerScope.() -> Unit = {
        alpha = strength() * if (overCover) LIGHT_ON_COVER else 1f
        if (overCover) blendMode = BlendMode.Screen
    }
    if (brush != null) {
        FlowPicture(brush, motion, colours, dark, look.shownAmount, finger, modifier, light)
        val brighter by remember { derivedStateOf { RelayPresentation.coverBrightest > 1f } }
        if (overCover && brighter) BrightFlow(motion, colours, look.shownAmount, modifier, strength)
    } else RibbonPicture(motion, colours, dark, modifier.graphicsLayer(light))
}

/** Low bars behind a page's title: plain, in the theme's colour, and faint enough to read over. */
@Composable
internal fun TitleSoundPicture(modifier: Modifier = Modifier) {
    val motion = rememberSoundMotion()
    val accent = RelayColors.Signal
    Canvas(modifier) {
        motion.tick
        bars(motion.sound.bands, accent.copy(alpha = 0.26f), size.height * 0.7f, floor = size.height)
    }
}

internal fun DrawScope.bars(bands: FloatArray, color: Color, tallest: Float, floor: Float = (size.height + tallest) / 2f) {
    val gap = size.width / (bands.size * 4 + 1)
    bands.forEachIndexed { index, band ->
        val height = tallest * band.coerceIn(0f, 1f)
        if (height > 0.5f) drawRect(color, Offset(gap * (index * 4 + 1), floor - height), Size(gap * 3f, height))
    }
}

/**
 * The shader is worked out for one in nine of the screen's pixels and then enlarged. The picture
 * has no sharp edges to lose, and the phone does a ninth of the work.
 */
@Composable
private fun FlowPicture(brush: (FloatArray) -> Brush, motion: SoundMotion, colours: List<Color>, ground: Color, own: Int, finger: Finger, modifier: Modifier, light: GraphicsLayerScope.() -> Unit) {
    val numbers = remember { FloatArray(FLOW_NUMBERS) }
    Canvas(modifier.enlarged(FLOW_SCALE, light)) { drawFlow(brush, numbers, motion, colours + ground, own, finger) }
}

/** Draws what follows [times] smaller and then enlarges it. */
internal fun Modifier.enlarged(times: Int, light: GraphicsLayerScope.() -> Unit): Modifier =
    clipToBounds().layout { measurable, constraints ->
        val small = measurable.measure(Constraints.fixed(constraints.maxWidth / times + 1, constraints.maxHeight / times + 1))
        layout(constraints.maxWidth, constraints.maxHeight) {
            // One small layer does it all: a second one of the whole screen would cost more than the shader.
            small.placeWithLayer(0, 0) {
                light()
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = times.toFloat()
                scaleY = times.toFloat()
                compositingStrategy = CompositingStrategy.Offscreen
            }
        }
    }

/** The brightest threads of the flow once more, brighter than normal white. Not kept as a small picture, see [MaterialOnCover]. */
@Composable
private fun BrightFlow(motion: SoundMotion, colours: List<Color>, own: Int, modifier: Modifier, strength: () -> Float) {
    val brush = remember { shaderBrush(FLOW_SHADER) } ?: return
    val numbers = remember { FloatArray(FLOW_NUMBERS) }
    Canvas(modifier.clipToBounds()) {
        numbers[18] = RelayPresentation.coverBrightest
        numbers[19] = strength()
        drawFlow(brush, numbers, motion, colours + Color.Black, own)
    }
}

private fun DrawScope.drawFlow(brush: (FloatArray) -> Brush, numbers: FloatArray, motion: SoundMotion, colours: List<Color>, own: Int, finger: Finger = NoFinger) {
    motion.tick
    numbers[0] = size.width
    numbers[1] = size.height
    numbers[2] = motion.flow
    numbers[3] = motion.bass
    numbers[4] = motion.middle
    numbers[5] = motion.treble
    // The usual four folds bend it as much as it always did.
    numbers[20] = 0.4f + 0.15f * own
    numbers[21] = motion.memory.kick
    finger.into(numbers, 22, center, size.minDimension / 2f, up = false)
    colours.forEachIndexed { index, color ->
        numbers[6 + index * 3] = color.red
        numbers[7 + index * 3] = color.green
        numbers[8 + index * 3] = color.blue
    }
    drawRect(brush(numbers))
}

/** The same idea without a shader: a few wide, see-through ribbons that sway with the music. */
@Composable
private fun RibbonPicture(motion: SoundMotion, colours: List<Color>, ground: Color, modifier: Modifier) {
    val path = remember { Path() }
    Canvas(modifier.fillMaxSize().clipToBounds()) {
        motion.tick
        drawRect(ground)
        for (ribbon in 0 until RIBBONS) {
            val color = colours[ribbon % colours.size]
            val lift = 0.10f + 0.16f * (if (ribbon % 2 == 0) motion.bass else motion.middle)
            for (layer in 0 until 3) {
                path.rewind()
                for (point in 0..RIBBON_POINTS) {
                    val across = point / RIBBON_POINTS.toFloat()
                    val phase = motion.flow * (0.5f + ribbon * 0.13f) + ribbon * 1.7f + layer * 0.16f
                    val sway = sin(across * 5f + phase) + 0.6f * cos(across * 8.3f - phase * 0.7f)
                    val x = size.width * across
                    val y = size.height * (0.5f + 0.13f * (ribbon - RIBBONS / 2) + sway * lift)
                    if (point == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color.copy(alpha = 0.16f), style = Stroke(size.minDimension * (0.02f + 0.05f * layer), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/** The accent, the cover's own colour and one that stands apart from both. */
internal fun flowColours(accent: Color, cover: Color?): List<Color> {
    val second = cover?.takeIf { distance(it, accent) > 0.35f } ?: turnHue(accent, 0.13f)
    return listOf(accent, second, turnHue(accent, 0.55f))
}

private fun distance(one: Color, other: Color) =
    abs(one.red - other.red) + abs(one.green - other.green) + abs(one.blue - other.blue)

/** The same strength of colour, [by] of the way around the colour circle. */
internal fun turnHue(color: Color, by: Float): Color {
    val high = max(color.red, max(color.green, color.blue))
    val low = min(color.red, min(color.green, color.blue))
    val range = high - low
    val hue = when {
        range == 0f -> 0f
        high == color.red -> ((color.green - color.blue) / range + 6f) % 6f
        high == color.green -> (color.blue - color.red) / range + 2f
        else -> (color.red - color.green) / range + 4f
    } * 60f
    // A grey accent still gets some colour, or the picture would have none.
    return Color.hsv((hue + by * 360f) % 360f, if (high == 0f) 0.6f else max(range / high, 0.45f), max(high, 0.7f))
}

private val USUAL_LOOK = VisualizerLook()
private val FRAME_MS = 26.milliseconds
private val SMOOTH_FRAME_MS = 9.milliseconds
private const val FLOW_SCALE = 3
internal const val FLOW_NUMBERS = 25
/** Enough to glow, and the cover can still be made out everywhere. */
private const val LIGHT_ON_COVER = 0.6f
private const val PICTURE_FADE_MS = 700
private const val START_AT = 20f
private const val RIBBONS = 5
private const val RIBBON_POINTS = 48

/**
 * Light bending through slow water: the plane is folded over itself a few times, each fold pushed
 * by the one before, and thin bright threads are left where the folds meet. Low notes swell the
 * middle, middle notes loosen the folds and high notes sharpen the threads.
 */
internal const val FLOW_SHADER = """
uniform float v[25];
// 18 is above 1 when only the brightest threads are wanted, and says how bright they get. 19 is their strength.
// 20 is how far the folds bend it, and 21 jumps up on a beat.
// 22 and 23 are where a finger is, and 24 how much it pulls.

half4 main(float2 at) {
    float2 size = float2(v[0], v[1]);
    float time = v[2];
    float bass = v[3];
    float middle = v[4];
    float treble = v[5];
    float3 one = float3(v[6], v[7], v[8]);
    float3 two = float3(v[9], v[10], v[11]);
    float3 three = float3(v[12], v[13], v[14]);
    float2 p = (at - 0.5 * size) / min(size.x, size.y) * 2.0;
    float2 finger = p - float2(v[22], v[23]);
    p -= finger * v[24] * 0.75 * exp(-dot(finger, finger) * 3.0);

    float away = length(p);
    float turn = 0.13 * time + (1.1 + 0.8 * bass) * sin(0.21 * time) * exp(-0.7 * away);
    p = float2(p.x * cos(turn) - p.y * sin(turn), p.x * sin(turn) + p.y * cos(turn));
    p *= 1.0 - (0.34 * bass + 0.16 * v[21]) * exp(-1.4 * away * away);

    float3 threads = float3(0.0);
    float3 smoke = float3(0.0);
    float2 q = p * 1.7;
    for (int i = 0; i < 6; i++) {
        float n = float(i);
        q += v[20] * (0.58 + 0.22 * middle) * float2(
            sin(1.35 * q.y + 0.47 * time + 1.3 * n),
            cos(1.15 * q.x - 0.39 * time + 2.1 * n));
        float wave = sin(q.x + 0.6 * sin(1.4 * q.y + 0.3 * time));
        float along = 0.5 + 0.5 * sin(0.9 * q.y + 0.31 * time + 1.05 * n);
        float3 colour = mix(one, two, smoothstep(0.35, 0.65, along));
        colour = mix(colour, three, smoothstep(0.55, 0.95, 0.5 + 0.5 * sin(0.7 * q.x - 0.23 * time + 2.1 * n)));
        colour *= colour;
        float thin = 0.045 - 0.022 * treble;
        threads += colour * (0.02 + 0.04 * bass) / (abs(wave) + thin);
        smoke += colour * pow(0.5 + 0.5 * wave, 3.0);
    }
    float3 light = smoke * (0.13 + 0.16 * bass) + threads * (0.75 + 0.5 * bass);
    light *= 1.0 - 0.45 * smoothstep(0.8, 2.6, away);
    // Mixed lights turn grey, so some of the colour is given back.
    light = max(mix(float3((light.r + light.g + light.b) / 3.0), light, 1.45), float3(0.0));
    light = 1.0 - exp(-1.7 * light);
    float amount = clamp(max(light.r, max(light.g, light.b)), 0.0, 1.0);
    if (v[18] > 1.0) {
        float shows = smoothstep(0.72, 1.0, amount) * v[19] * min((v[18] - 1.0) / 0.1, 1.0);
        return half4(half3(mix(light / max(amount, 0.001), float3(1.0), 0.35) * v[18] * shows), half(shows));
    }
    float3 ground = float3(v[15], v[16], v[17]);
    return half4(half3(mix(ground, light, smoothstep(0.0, 0.4, amount))), 1.0);
}
"""
