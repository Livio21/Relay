package dev.relay.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import coil3.compose.LocalPlatformContext
import dev.relay.music.settings.AccentChoice
import dev.relay.music.settings.SeekColour
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.settings.VisualizerColours
import dev.relay.music.wallpaper.CoverSample
import kotlin.math.sqrt

/** How far apart two colours are in brightness, from 1 (the same) to 21 (black and white). */
internal fun contrast(first: Color, second: Color): Float {
    val a = first.luminance() + 0.05f
    val b = second.luminance() + 0.05f
    return maxOf(a, b) / minOf(a, b)
}

/** This colour, moved towards white or black until it can be read on every one of [backgrounds]. */
internal fun Color.readableOn(backgrounds: List<Color>): Color {
    fun reads(color: Color) = backgrounds.all { contrast(color, it) >= READABLE_CONTRAST }
    val target = listOf(Color.White, Color.Black).maxBy { end -> backgrounds.minOf { contrast(end, it) } }
    return (0..STEPS).map { lerp(this, target, it / STEPS.toFloat()) }.firstOrNull(::reads) ?: target
}

/**
 * The strongest colour in the cover: vivid pixels are grouped by hue, and a small bright area can
 * win over a large dull one. Null for covers that are grey all over.
 */
internal fun CoverSample.strongestColor(): Color? {
    val groups = Array(HUES) { FloatArray(5) }
    for (y in 0 until height) for (x in 0 until width) {
        val color = Color(at((x + 0.5f) / width, (y + 0.5f) / height))
        val most = maxOf(color.red, color.green, color.blue)
        val least = minOf(color.red, color.green, color.blue)
        val vivid = most - least
        if (vivid < DULL) continue
        val sixth = when (most) {
            color.red -> (color.green - color.blue) / vivid + 6f
            color.green -> (color.blue - color.red) / vivid + 2f
            else -> (color.red - color.green) / vivid + 4f
        }
        val group = groups[(sixth / 6f * HUES + 0.5f).toInt() % HUES]
        group[0] += color.red * vivid
        group[1] += color.green * vivid
        group[2] += color.blue * vivid
        group[3] += vivid
        group[4] += 1f
    }
    val pixels = (width * height).toFloat()
    val best = groups.filter { it[4] / pixels >= SMALLEST_SHARE }
        .maxByOrNull { it[3] / it[4] * sqrt(it[4] / pixels) } ?: return null
    return Color(best[0] / best[3], best[1] / best[3], best[2] / best[3])
}

/** The cover's colour, dark enough for white text and icons to stand on. */
fun darkFromCover(cover: CoverSample): Color {
    val color = cover.strongestColor() ?: Color(cover.average)
    return (0..STEPS).map { lerp(color, Color.Black, it / STEPS.toFloat()) }.first { contrast(it, Color.White) >= READABLE_CONTRAST }
}

/** Keeps what follows the cover up to date: the accent colour, and what the shown [visualizer] takes from it. The old ones stay until the next have loaded. */
@Composable
internal fun CoverAccent(artworkUri: String?, visualizer: VisualizerChoice = VisualizerChoice.OFF) {
    val wanted = RelayPresentation.accentChoice == AccentChoice.COVER || RelayPresentation.seekColour == SeekColour.COVER ||
        RelayPresentation.looks.any { it.visualizer == visualizer && it.colours == VisualizerColours.COVER }
    val picture = visualizer == VisualizerChoice.KALEIDO || visualizer == VisualizerChoice.HALO
    val context = LocalPlatformContext.current
    LaunchedEffect(wanted, artworkUri) {
        if (wanted) RelayPresentation.coverColor = artworkUri?.let { loadCoverSample(context, it) }?.strongestColor()
    }
    LaunchedEffect(picture, artworkUri) {
        RelayPresentation.coverPicture = if (picture) artworkUri?.let { loadCoverPicture(context, it) } else null
    }
}

/** The contrast that small text needs. */
private const val READABLE_CONTRAST = 4.5f
private const val STEPS = 25
private const val HUES = 12
private const val DULL = 0.2f
private const val SMALLEST_SHARE = 0.03f
