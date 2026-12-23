package dev.relay.music.wallpaper

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Everything about the wallpaper picture that is plain arithmetic: turning a capture into bars and
 * a wave, moving them smoothly, placing them, and filter colours. The Android wallpaper and the
 * in-app preview both draw from here, so the preview cannot drift from the real thing.
 */

const val VISUALIZER_BANDS = 24
const val VISUALIZER_WAVE_POINTS = 64

private const val LOWEST_BAND_HZ = 40f
private const val HIGHEST_BAND_HZ = 16_000f
private const val QUIETEST_DB = -42f
private const val LOUDEST_DB = -4f
/** Music carries far less energy up high, so the top band is lifted this much to stay visible. */
private const val TREBLE_LIFT_DB = 14f

/** What the player last heard, reduced to values from 0 to 1 (bands) and -1 to 1 (wave). */
class WallpaperAudioFrame(
    val bands: FloatArray = FloatArray(VISUALIZER_BANDS),
    val wave: FloatArray = FloatArray(VISUALIZER_WAVE_POINTS),
) {
    companion object {
        val Silent = WallpaperAudioFrame()
    }
}

/**
 * Bands spaced evenly by pitch, because evenly spaced frequencies put nearly all music in the
 * first bar. [fft] is Android's Visualizer layout: signed bytes, real and imaginary part per bin.
 */
fun visualizerBands(fft: ByteArray, samplingRateHz: Int, count: Int = VISUALIZER_BANDS): FloatArray {
    val lastBin = fft.size / 2 - 1
    if (lastBin < 1 || samplingRateHz <= 0) return FloatArray(count)
    val binHz = samplingRateHz.toFloat() / fft.size
    val top = minOf(HIGHEST_BAND_HZ, lastBin * binHz)
    var start = (LOWEST_BAND_HZ / binHz).toInt().coerceIn(1, lastBin)
    return FloatArray(count) { band ->
        val edgeHz = LOWEST_BAND_HZ * (top / LOWEST_BAND_HZ).coerceAtLeast(1f).pow((band + 1f) / count)
        val end = (edgeHz / binHz).toInt().coerceIn(minOf(start + 1, lastBin), lastBin)
        var peak = 0f
        for (bin in start..maxOf(start, end - 1)) {
            val real = fft[bin * 2].toFloat()
            val imaginary = fft[bin * 2 + 1].toFloat()
            peak = maxOf(peak, sqrt(real * real + imaginary * imaginary))
        }
        start = end
        if (peak < 1f) return@FloatArray 0f
        val lift = TREBLE_LIFT_DB * band / (count - 1).coerceAtLeast(1)
        val db = 20f * log10(peak / 128f) + lift
        ((db - QUIETEST_DB) / (LOUDEST_DB - QUIETEST_DB)).coerceIn(0f, 1f)
    }
}

/** Unsigned 8-bit samples to a short line that starts where the sound rises, so it stands still. */
fun visualizerWave(samples: ByteArray, count: Int = VISUALIZER_WAVE_POINTS): FloatArray {
    if (samples.size < 2) return FloatArray(count)
    fun value(index: Int) = ((samples[index].toInt() and 0xFF) - 128) / 128f
    val window = samples.size / 2
    val start = (1 until samples.size - window).firstOrNull { value(it - 1) < 0f && value(it) >= 0f } ?: 0
    return FloatArray(count) { point ->
        val from = start + window * point / count
        val to = maxOf(from + 1, start + window * (point + 1) / count)
        var sum = 0f
        for (index in from until to) sum += value(index)
        (sum / (to - from)).coerceIn(-1f, 1f)
    }
}

/** Captures arrive about 20 times a second; this carries the drawing between them. */
class WallpaperVisualizerMotion {
    val bands = FloatArray(VISUALIZER_BANDS)
    val wave = FloatArray(VISUALIZER_WAVE_POINTS)

    /** The loudness that gently scales the cover: the low third of the bands. */
    val pulse: Float get() = bands.take(VISUALIZER_BANDS / 3).average().toFloat()

    /** Moves toward [target] and returns true while anything is still visibly moving. */
    fun step(target: WallpaperAudioFrame, elapsedMs: Long): Boolean {
        var moving = false
        fun follow(values: FloatArray, goals: FloatArray, riseMs: Float, fallMs: Float) {
            for (index in values.indices) {
                val goal = goals.getOrElse(index) { 0f }
                val pace = if (abs(goal) > abs(values[index])) riseMs else fallMs
                values[index] += (goal - values[index]) * (1f - exp(-elapsedMs.coerceIn(0, 200) / pace))
                if (abs(values[index]) < 0.002f && goal == 0f) values[index] = 0f
                if (values[index] != 0f || goal != 0f) moving = true
            }
        }
        follow(bands, target.bands, riseMs = 30f, fallMs = 170f)
        follow(wave, target.wave, riseMs = 35f, fallMs = 60f)
        return moving
    }

    fun clear() {
        bands.fill(0f)
        wave.fill(0f)
    }
}

/** Bars stand on one line above the bottom edge and leave the lowest strip to gesture navigation. */
fun visualizerBarBounds(bands: FloatArray, canvasWidth: Float, canvasHeight: Float): List<WallpaperElementBounds> {
    val gap = canvasWidth / (bands.size * 3f + 1f)
    val floor = canvasHeight * 0.965f
    val thinnest = canvasHeight * 0.0015f
    return bands.mapIndexed { index, band ->
        val height = (canvasHeight * 0.17f * band.coerceIn(0f, 1f)).coerceAtLeast(thinnest)
        WallpaperElementBounds(left = gap * (index * 3 + 1), top = floor - height, width = gap * 2f, height = height)
    }
}

/** The wave as points across the full width; hosts join them with a curve. */
fun visualizerWavePoints(wave: FloatArray, canvasWidth: Float, canvasHeight: Float): List<Pair<Float, Float>> =
    wave.mapIndexed { index, value ->
        val across = index / (wave.size - 1).coerceAtLeast(1).toFloat()
        // Held at the edges, so the line enters and leaves the screen level.
        canvasWidth * across to canvasHeight * (0.88f - value * 0.075f * sin(across * PI.toFloat()))
    }

/** A still that shows what each style looks like where there is no music to follow. */
val SampleAudioFrame = WallpaperAudioFrame(
    bands = FloatArray(VISUALIZER_BANDS) { (0.78f - it * 0.021f) * (0.62f + 0.38f * sin(it * 1.9f + 0.6f)) },
    wave = FloatArray(VISUALIZER_WAVE_POINTS) { 0.55f * sin(it * 0.30f) + 0.25f * sin(it * 0.83f + 0.4f) },
)

/** The style that will really be drawn, or OFF. Microphone access and battery saver both gate it. */
val WallpaperPreset.activeVisualizer: WallpaperVisualizer
    get() = if (soundReactive && !batterySaver) visualizer else WallpaperVisualizer.OFF

/** One switch: a style needs sound, and turning sound off turns the style off with it. */
fun WallpaperPreset.withVisualizer(style: WallpaperVisualizer): WallpaperPreset =
    copy(visualizer = style, soundReactive = style != WallpaperVisualizer.OFF || soundReactive)

fun WallpaperPreset.withSoundReactive(on: Boolean): WallpaperPreset =
    copy(soundReactive = on, visualizer = if (on) visualizer else WallpaperVisualizer.OFF)

/** Showing titles also places the title and artist when the composition has none yet. */
fun WallpaperPreset.withMetadataShown(show: Boolean): WallpaperPreset {
    val hasText = elements.any { it is WallpaperElement.Title || it is WallpaperElement.Artist || it is WallpaperElement.Album }
    if (!show || hasText || elements.size + 2 > MAX_WALLPAPER_ELEMENTS) return copy(showMetadata = show)
    return copy(showMetadata = true, elements = elements + WallpaperElement.Title() + WallpaperElement.Artist())
}

/** 4x5 colour matrices with offsets in 0..255, the layout both Android and Compose use. */
fun ArtworkFilter.colorMatrix(): FloatArray? = when (this) {
    is ArtworkFilter.Grayscale -> {
        val keep = 1f - amount
        fun row(channel: Int) = FloatArray(5) { input ->
            if (input < 3) LUMINANCE[input] * amount + (if (input == channel) keep else 0f) else 0f
        }
        row(0) + row(1) + row(2) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
    }
    is ArtworkFilter.Duotone -> {
        fun channel(argb: Long, index: Int) = ((argb shr (16 - index * 8)) and 0xFF).toFloat()
        fun row(index: Int): FloatArray {
            val low = channel(shadowColorArgb, index)
            val high = channel(highlightColorArgb, index)
            return FloatArray(5) { input ->
                when (input) {
                    in 0..2 -> amount * LUMINANCE[input] * (high - low) / 255f + (if (input == index) 1f - amount else 0f)
                    4 -> amount * low
                    else -> 0f
                }
            }
        }
        row(0) + row(1) + row(2) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
    }
    is ArtworkFilter.BrightnessContrast -> {
        val offset = (1f - contrast) * 128f + brightness * 255f
        fun row(index: Int) = FloatArray(5) { if (it == index) contrast else if (it == 4) offset else 0f }
        row(0) + row(1) + row(2) + floatArrayOf(0f, 0f, 0f, 1f, 0f)
    }
    is ArtworkFilter.Blur, is ArtworkFilter.Vignette, is ArtworkFilter.Grain -> null
}

/** One matrix that does [first] and then [second]. */
fun thenColorMatrix(first: FloatArray, second: FloatArray): FloatArray = FloatArray(20) { index ->
    val row = index / 5
    val column = index % 5
    (0 until 4).sumOf { (second[row * 5 + it] * first[it * 5 + column]).toDouble() }.toFloat() +
        if (column == 4) second[row * 5 + 4] else 0f
}

private val LUMINANCE = floatArrayOf(0.2126f, 0.7152f, 0.0722f)

/** Blur works on a copy this wide, so the setting means the same on every cover and screen. */
const val BLUR_WORKING_WIDTH = 240

fun blurWorkingRadius(filter: ArtworkFilter.Blur): Int = (filter.radius * 0.6f).toInt().coerceIn(1, 15)

/** Three box passes each way, which is indistinguishable from a Gaussian blur. */
fun softBlur(pixels: IntArray, width: Int, height: Int, radius: Int) {
    if (radius < 1 || width < 1 || height < 1) return
    val line = IntArray(maxOf(width, height))
    repeat(3) {
        for (y in 0 until height) boxBlurLine(pixels, y * width, 1, width, radius, line)
        for (x in 0 until width) boxBlurLine(pixels, x, width, height, radius, line)
    }
}

private fun boxBlurLine(pixels: IntArray, offset: Int, step: Int, length: Int, radius: Int, line: IntArray) {
    for (index in 0 until length) line[index] = pixels[offset + index * step]
    var red = 0
    var green = 0
    var blue = 0
    fun add(index: Int, sign: Int) {
        val color = line[index.coerceIn(0, length - 1)]
        red += sign * ((color shr 16) and 0xFF)
        green += sign * ((color shr 8) and 0xFF)
        blue += sign * (color and 0xFF)
    }
    for (index in -radius..radius) add(index, 1)
    val size = radius * 2 + 1
    for (index in 0 until length) {
        pixels[offset + index * step] = (0xFF shl 24) or ((red / size) shl 16) or ((green / size) shl 8) or (blue / size)
        add(index + radius + 1, 1)
        add(index - radius, -1)
    }
}

/** Dark text on light pictures and light text on dark ones. */
fun prefersDarkText(argb: Int): Boolean = luma(argb) > 150f

/** How bright a colour looks, from 0 to 255. */
fun luma(argb: Int): Float =
    (((argb shr 16) and 0xFF) * 299 + ((argb shr 8) and 0xFF) * 587 + (argb and 0xFF) * 114) / 1_000f

/** A tiny copy of a cover, enough to know its colours. Pixels are ARGB, row by row. */
class CoverSample(val width: Int, val height: Int, private val pixels: IntArray) {
    init { require(width > 0 && height > 0 && pixels.size == width * height) }

    val average: Int by lazy { averageArgb(pixels.asIterable()) }

    fun at(across: Float, down: Float): Int {
        val x = (across * width).toInt().coerceIn(0, width - 1)
        val y = (down * height).toInt().coerceIn(0, height - 1)
        return pixels[y * width + x]
    }

    /** The same cover after a colour filter, so text colours match what is really shown. */
    fun filtered(filters: List<ArtworkFilter>): CoverSample {
        val matrices = filters.mapNotNull(ArtworkFilter::colorMatrix)
        if (matrices.isEmpty()) return this
        return CoverSample(width, height, IntArray(pixels.size) { matrices.fold(pixels[it], ::applyColorMatrix) })
    }
}

private fun averageArgb(colors: Iterable<Int>): Int {
    var red = 0L
    var green = 0L
    var blue = 0L
    var count = 0
    colors.forEach {
        red += (it shr 16) and 0xFF
        green += (it shr 8) and 0xFF
        blue += it and 0xFF
        count++
    }
    if (count == 0) return 0xFF shl 24
    return (0xFF shl 24) or ((red / count).toInt() shl 16) or ((green / count).toInt() shl 8) or (blue / count).toInt()
}

private fun applyColorMatrix(argb: Int, matrix: FloatArray): Int {
    val red = ((argb shr 16) and 0xFF).toFloat()
    val green = ((argb shr 8) and 0xFF).toFloat()
    val blue = (argb and 0xFF).toFloat()
    fun channel(row: Int) = (matrix[row * 5] * red + matrix[row * 5 + 1] * green + matrix[row * 5 + 2] * blue + matrix[row * 5 + 4])
        .toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
}

fun WallpaperPreset.backgroundArgb(cover: CoverSample?): Int = when (canvas.background) {
    WallpaperCanvasBackground.SOLID -> canvas.solidColorArgb.toInt()
    WallpaperCanvasBackground.ARTWORK_AVERAGE -> cover?.average ?: WallpaperCanvas().solidColorArgb.toInt()
}

/** The colour behind [bounds] once the canvas and the cover are drawn. */
fun WallpaperPreset.colorBehind(
    bounds: WallpaperElementBounds,
    canvasWidth: Float,
    canvasHeight: Float,
    cover: CoverSample?,
    target: WallpaperVisibility = WallpaperVisibility.BOTH,
): Int {
    val artwork = if (cover == null) emptyList() else elements.filter { it is WallpaperElement.Artwork && it.layout.visibility.includes(target) }
    fun colorAt(x: Float, y: Float): Int = artwork.fold(backgroundArgb(cover)) { below, element ->
        val frame = wallpaperElementBounds(element.layout, canvasWidth, canvasHeight)
        val image = coverPlacement(frame, cover!!.width.toFloat() / cover.height, canvas.artworkFit)
        val across = (x - image.left) / image.width
        val down = (y - image.top) / image.height
        val inside = x in frame.left..(frame.left + frame.width) && y in frame.top..(frame.top + frame.height) && across in 0f..1f && down in 0f..1f
        if (inside) blendArgb(below, cover.at(across, down), element.layout.opacity) else below
    }
    return averageArgb((0 until 5).flatMap { column ->
        (0 until 3).map { row ->
            colorAt(
                (bounds.left + bounds.width * (column + 0.5f) / 5f).coerceIn(0f, canvasWidth),
                (bounds.top + bounds.height * (row + 0.5f) / 3f).coerceIn(0f, canvasHeight),
            )
        }
    })
}

/** Where the whole cover lands so that it fills or fits [frame], centred. */
fun coverPlacement(frame: WallpaperElementBounds, coverRatio: Float, fit: WallpaperArtworkFit): WallpaperElementBounds {
    val widthLed = (coverRatio > frame.width / frame.height) == (fit == WallpaperArtworkFit.FIT)
    val width = if (widthLed) frame.width else frame.height * coverRatio
    val height = if (widthLed) frame.width / coverRatio else frame.height
    return WallpaperElementBounds(frame.left + (frame.width - width) / 2f, frame.top + (frame.height - height) / 2f, width, height)
}

private fun blendArgb(below: Int, above: Int, opacity: Float): Int {
    fun channel(shift: Int): Int {
        val from = (below shr shift) and 0xFF
        return (from + (((above shr shift) and 0xFF) - from) * opacity).toInt().coerceIn(0, 255) shl shift
    }
    return (0xFF shl 24) or channel(16) or channel(8) or channel(0)
}
