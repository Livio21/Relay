package dev.relay.music

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import dev.relay.music.settings.VisualizerChange
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.settings.VisualizerColours
import dev.relay.music.settings.VisualizerDetail
import dev.relay.music.settings.VisualizerLook
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.depthIsDrawn
import dev.relay.music.ui.greyPicture
import dev.relay.music.ui.soundBrush
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay

/** Where a finger lies on a visualizer, and how much the picture bends towards it, from 0 to 1. */
internal class Finger {
    var at by mutableStateOf(Offset.Zero)
    var pull by mutableFloatStateOf(0f)

    /** Writes the finger for a shader whose middle is [center] and where 1 is [unit] pixels. [Finger.at] is a part of the size. */
    fun into(numbers: FloatArray, from: Int, center: Offset, unit: Float, up: Boolean, size: Size = Size(center.x * 2f, center.y * 2f)) {
        numbers[from] = (at.x * size.width - center.x) / unit
        numbers[from + 1] = (at.y * size.height - center.y) / unit * if (up) -1f else 1f
        numbers[from + 2] = pull
    }
}

internal val NoFinger = Finger()

/** These can be drawn without a shader, on phones before Android 13. */
private val PLAIN = setOf(VisualizerChoice.FLOW, VisualizerChoice.BARS, VisualizerChoice.STRINGS, VisualizerChoice.HALO)

/** The visualizers that this device can draw. */
internal val shownVisualizers: List<VisualizerChoice> =
    VisualizerChoice.entries.filter { it != VisualizerChoice.OFF && (depthIsDrawn || it in PLAIN) }

internal fun lookOf(choice: VisualizerChoice): VisualizerLook =
    RelayPresentation.looks.firstOrNull { it.visualizer == choice } ?: VisualizerLook(choice)

/** Three colours from dark to light. */
internal fun VisualizerLook.palette(accent: Color, cover: Color?): List<Color> = when (colours) {
    VisualizerColours.THEME -> around(accent)
    VisualizerColours.COVER -> around(cover ?: accent)
    VisualizerColours.OWN -> own.map { Color(it or (0xFF shl 24)) }
    else -> colours.argb.map { Color(it) }
}

private fun around(color: Color) =
    listOf(lerp(turnHue(color, 0.92f), Color.Black, 0.62f), color, lerp(turnHue(color, 0.1f), Color.White, 0.55f))

/** The flow squares its colours, so the light ones come first there. */
internal fun VisualizerLook.flowPalette(accent: Color, cover: Color?): List<Color> =
    if (colours == VisualizerColours.THEME) flowColours(accent, cover) else palette(accent, cover).let { (dark, middle, light) -> listOf(middle, light, dark) }

/** The visualizer to show now: the chosen one, or one of the next when the user lets them change by themselves. */
@Composable
internal fun rememberShownVisualizer(chosen: VisualizerChoice, change: VisualizerChange, song: String?, playing: Boolean): VisualizerChoice {
    var further by remember(chosen, change) { mutableIntStateOf(0) }
    val songs = remember(chosen, change) { arrayOf(song) }
    LaunchedEffect(chosen, change, song) {
        if (change == VisualizerChange.SONG && song != null && songs[0] != null && songs[0] != song) further++
        if (song != null) songs[0] = song
    }
    LaunchedEffect(chosen, change, playing) {
        while (change == VisualizerChange.MINUTE && playing) {
            delay(1.minutes)
            further++
        }
    }
    return nextVisualizer(chosen, further)
}

/** [by] places after this one, around and around. One that can't be drawn here becomes the bars. */
internal fun nextVisualizer(from: VisualizerChoice, by: Int, all: List<VisualizerChoice> = shownVisualizers): VisualizerChoice {
    if (from == VisualizerChoice.OFF) return from
    val at = all.indexOf(from)
    return if (at < 0) VisualizerChoice.BARS else all[(at + by).mod(all.size)]
}

/** Every visualizer but the flow, which has a drawing of its own. */
@Composable
internal fun VisualizerPicture(choice: VisualizerChoice, place: VisualizerPlace, modifier: Modifier, finger: Finger, strength: () -> Float) {
    val look = lookOf(choice)
    val detail = RelayPresentation.visualizerDetail
    val dense = LocalDensity.current.density >= 2f
    val pace = remember(choice, place, detail, dense) {
        when (detail) {
            VisualizerDetail.SHARP -> DrawingPace(1, 1)
            VisualizerDetail.BATTERY -> DrawingPace(3, 3)
            VisualizerDetail.AUTO -> if (dense) DrawingPace(2, 4) else DrawingPace(1, 3)
        }
    }
    var scale by remember(pace) { mutableIntStateOf(pace.scale) }
    val motion = rememberSoundMotion(
        look,
        smooth = place == VisualizerPlace.WHOLE && detail != VisualizerDetail.BATTERY,
        onDrawn = { took, wanted -> if (pace.drew(took, wanted)) scale = pace.scale },
    )
    val accent = RelayColors.Signal
    val coverColor = RelayPresentation.coverColor
    val colours = remember(look, accent, coverColor) { look.palette(accent, coverColor) }
    val ground = if (place == VisualizerPlace.BEHIND) RelayColors.Ink else Color.Black
    // On the cover the picture under it stays in sight.
    val veil = if (place == VisualizerPlace.COVER) 0.62f else 1f
    val brush = remember(choice) { visualizerShader(choice)?.let(::soundBrush) }
    if (brush == null) {
        Canvas(modifier.graphicsLayer { alpha = strength() }.clipToBounds()) {
            motion.tick
            drawRect(ground.copy(alpha = veil))
            plainPicture(choice, look.shownAmount, motion, colours)
        }
        return
    }
    val cover = RelayPresentation.coverPicture ?: remember(colours) { pictureOf(colours) }
    val numbers = remember { FloatArray(VISUALIZER_NUMBERS) }
    Canvas(modifier.enlarged(scale) { alpha = strength() }) {
        motion.tick
        fillNumbers(numbers, look, place, motion, colours, ground, veil, finger)
        drawRect(brush(numbers, motion.memory.picture(motion.sound.wave), cover))
    }
}

private fun DrawScope.fillNumbers(
    numbers: FloatArray,
    look: VisualizerLook,
    place: VisualizerPlace,
    motion: SoundMotion,
    colours: List<Color>,
    ground: Color,
    veil: Float,
    finger: Finger,
) {
    val choice = look.visualizer
    val tall = size.height > size.width * 1.3f
    // Behind the player the middle is where the cover is.
    val middle = Offset(size.width / 2f, size.height * if (place == VisualizerPlace.BEHIND && tall) 0.42f else 0.5f)
    val unit = size.minDimension / 2f
    numbers[0] = size.width
    numbers[1] = size.height
    numbers[2] = middle.x
    numbers[3] = middle.y
    numbers[4] = unit
    numbers[5] = motion.flow
    numbers[6] = motion.bass
    numbers[7] = motion.middle
    numbers[8] = motion.treble
    numbers[9] = motion.memory.kick
    numbers[10] = motion.memory.energy
    numbers[11] = look.shownAmount * when (choice) {
        VisualizerChoice.HALO -> 0.01f
        VisualizerChoice.HILLS -> 0.1f
        else -> 1f
    }
    numbers[12] = motion.memory.rowPart
    // The ring only holds the cover where no other cover is on the screen.
    numbers[13] = if (if (choice == VisualizerChoice.HALO) place == VisualizerPlace.WHOLE else tall) 1f else 0f
    colours.forEachIndexed { index, color ->
        numbers[14 + index * 3] = color.red
        numbers[15 + index * 3] = color.green
        numbers[16 + index * 3] = color.blue
    }
    numbers[23] = ground.red
    numbers[24] = ground.green
    numbers[25] = ground.blue
    numbers[26] = veil
    finger.into(numbers, 27, middle, unit, up = true, size = size)
    motion.memory.bursts.copyInto(numbers, 30)
    val wide = choice == VisualizerChoice.BARS || choice == VisualizerChoice.STRINGS
    numbers[46] = if (wide) maxOf(1f, size.width / size.height) else 1f
}

/** Stands in for a cover: the three colours in soft squares. */
private fun pictureOf(colours: List<Color>): ImageBitmap = greyPicture(
    IntArray(VISUALIZER_COVER_SIDE * VISUALIZER_COVER_SIDE) { at ->
        val x = at % VISUALIZER_COVER_SIDE / VISUALIZER_COVER_SIDE.toFloat()
        val y = at / VISUALIZER_COVER_SIDE / VISUALIZER_COVER_SIDE.toFloat()
        val part = 0.5f + 0.25f * sin(x * 9f + 2f * y) + 0.25f * cos(y * 11f - 3f * x)
        (if (part < 0.5f) lerp(colours[0], colours[1], part * 2f) else lerp(colours[1], colours[2], part * 2f - 1f)).toArgb()
    },
    VISUALIZER_COVER_SIDE,
)

/** The simpler drawings, for phones that can't run the shaders. */
private fun DrawScope.plainPicture(choice: VisualizerChoice, amount: Int, motion: SoundMotion, colours: List<Color>) {
    val levels = motion.memory.levels
    when (choice) {
        VisualizerChoice.STRINGS -> strings(amount, motion, colours)
        VisualizerChoice.HALO -> {
            val ring = size.minDimension / 2f * amount / 100f
            val rays = levels.size * 2
            for (ray in 0 until rays) {
                val band = if (ray < levels.size) ray else rays - 1 - ray
                val turn = (ray + 0.5f) / rays * 2f * PI.toFloat()
                val way = Offset(sin(turn), -cos(turn))
                val length = size.minDimension * (0.015f + 0.24f * levels[band])
                drawLine(shade(colours, band / (levels.size - 1f)), center + way * ring, center + way * (ring + length), size.minDimension * 0.012f, StrokeCap.Round)
            }
        }
        else -> {
            val tallest = size.height * if (size.height > size.width) 0.5f else 0.8f
            val floor = (size.height + tallest) / 2f
            val brush = Brush.verticalGradient(colours.reversed(), floor - tallest, floor)
            val count = if (choice == VisualizerChoice.BARS) amount else levels.size
            val gap = size.width / (count * 4 + 1)
            for (bar in 0 until count) {
                val band = bar * levels.size / count
                val height = tallest * levels[band].coerceAtMost(1f)
                val left = gap * (bar * 4 + 1)
                if (height > 0.5f) drawRect(brush, Offset(left, floor - height), Size(gap * 3f, height))
                if (motion.memory.peaks[band] > 0f) drawRect(colours[2], Offset(left, floor - tallest * motion.memory.peaks[band].coerceAtMost(1f) - gap), Size(gap * 3f, gap / 2f))
            }
        }
    }
}

private fun DrawScope.strings(count: Int, motion: SoundMotion, colours: List<Color>) {
    val path = Path()
    val thickness = size.minDimension * 0.006f
    val wave = motion.sound.wave
    for (string in 0 until count) {
        val part = (string + 0.5f) / count
        val loud = motion.memory.levels[(part * 0.85f * motion.memory.levels.size).toInt()]
        val level = size.height * (0.5f - (part - 0.5f) * 0.7f)
        val reach = size.height * (0.01f + 0.11f * loud)
        path.rewind()
        for (point in wave.indices) {
            val across = point / (wave.size - 1f)
            val sway = 0.5f * wave[point] + 0.5f * sin(across * (4f + string) + motion.flow * (0.9f + 0.13f * string))
            // Held at both edges, so each string enters and leaves level.
            val y = level - sway * reach * sin(across * PI.toFloat())
            if (point == 0) path.moveTo(0f, y) else path.lineTo(size.width * across, y)
        }
        val color = shade(colours, part)
        drawPath(path, color.copy(alpha = 0.22f), style = Stroke(thickness * 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, color, style = Stroke(thickness, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun shade(colours: List<Color>, part: Float) =
    if (part < 0.5f) lerp(colours[0], colours[1], part * 2f) else lerp(colours[1], colours[2], part * 2f - 1f)
