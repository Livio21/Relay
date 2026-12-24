package dev.relay.music.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import dev.relay.music.extension.ThemeBackground
import dev.relay.music.settings.BackgroundChoice
import dev.relay.music.settings.TintStrength
import dev.relay.music.wallpaper.CoverSample
import dev.relay.music.wallpaper.luma
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.round
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How much of the cover's colour shows behind each kind of page. Deeper pages show more. */
internal enum class TintPlace(private val soft: Float, private val strong: Float) {
    LIBRARY(0.30f, 0.45f),
    PLAYING(0.45f, 0.60f),
    LYRICS(0.60f, 0.75f);

    fun strength(choice: TintStrength): Float = when (choice) {
        TintStrength.LIGHT -> soft / 2f
        TintStrength.SOFT -> soft
        TintStrength.STRONG -> strong
    }
}

/** False where the platform ignores blurs, which would leave a sharp cover behind the text. */
internal expect val blurIsDrawn: Boolean

/**
 * Opacity of the blurred cover over the theme's background colour. Covers close to the text's own
 * brightness are held back further, so text stays readable over any of them.
 */
internal fun tintOpacity(strength: Float, cover: CoverSample, inkLuma: Float): Float {
    val darkTheme = inkLuma < 128f
    fun glare(luma: Float) = if (darkTheme) luma else 255f - luma
    val brightness = if (glare(luma(cover.average)) > 150f) 0.5f else 0.8f
    val steps = listOf(0.125f, 0.375f, 0.625f, 0.875f)
    val worst = steps.maxOf { down -> steps.maxOf { across -> glare(luma(cover.at(across, down))) } }
    return minOf(strength * brightness, MOST_GLARE * 255f / worst.coerceAtLeast(1f))
}

/**
 * The one background behind every page, the section menu and the small player: the theme's plain
 * colour, its picture, or the current cover as a soft blurred colour. It is always opaque.
 */
@Composable
internal fun RelayBackdrop(
    artworkUri: String?,
    strength: () -> Float,
    modifier: Modifier = Modifier,
    parallax: () -> Float = LocalAmbientParallax.current,
) {
    val still = RelayPresentation.backgroundChoice == BackgroundChoice.STILL
    // A picture has edges, so it sways within an overflow margin where a cover's colours go on.
    val ambientLayer = if (still) Modifier else Modifier.graphicsLayer {
        translationX = -sin(parallax() * PICTURE_SWAY) * size.width * RelayParallax.AMBIENT
        scaleX = 1.3f
        scaleY = 1.3f
    }
    val ownPicture = RelayPresentation.ownPicture
    Box(modifier.clipToBounds().background(RelayColors.Ink)) {
        if (ownPicture != null) ShadedPicture(ownPicture, ambientLayer.matchParentSize()) else when (RelayPresentation.shownBackground) {
            ThemeBackground.NONE -> Unit
            ThemeBackground.ARTWORK_BLEED -> CoverTint(artworkUri, strength, if (still) ({ 0f }) else parallax, Modifier.matchParentSize())
            // Pack assets resolve through the host-owned store; a missing file falls back safely.
            ThemeBackground.ASSET -> {
                val picture = localThemeImage(
                    RelayPresentation.assetResolver(RelayPresentation.activePackId, RelayPresentation.backgroundAsset),
                )
                if (picture == null) {
                    Box(Modifier.matchParentSize().background(RelayColors.Panel))
                } else {
                    ShadedPicture(picture, ambientLayer.matchParentSize())
                }
            }
        }
    }
}

/** A picture behind text, with enough of the theme's plain colour over it to read on. */
@Composable
private fun ShadedPicture(uri: String, modifier: Modifier) {
    AsyncImage(
        model = uri,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.drawWithContent {
            drawContent()
            drawRect(RelayColors.Ink.copy(alpha = PICTURE_SHADE))
        },
    )
}

/**
 * The cover's colours as one small soft picture. It is softened once per song and then only moved,
 * so a sliding page costs nothing extra, and it is mirrored at its edges, so it can follow the
 * pages in one direction for ever without a seam or a jump.
 */
@Composable
private fun CoverTint(artworkUri: String?, strength: () -> Float, parallax: () -> Float, modifier: Modifier) {
    val context = LocalPlatformContext.current
    // The old colour stays until the next cover has loaded, so nothing flashes between songs.
    var shown by remember { mutableStateOf<SoftCover?>(null) }
    LaunchedEffect(artworkUri) {
        shown = artworkUri?.let { uri -> loadCoverSample(context, uri)?.let { SoftCover(uri, it, softened(it)) } }
    }
    val inkLuma = RelayColors.Ink.let { 255f * (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) }
    Crossfade(shown, modifier, tween(TINT_FADE_MS), label = "cover tint") { cover ->
        if (cover != null) Canvas(Modifier.fillMaxSize()) {
            val opacity = tintOpacity(strength(), cover.sample, inkLuma)
            // Whole pixels, so the mirrored copies meet without a hairline between them.
            val side = round(max(size.width, size.height) * 1.3f)
            val left = round((size.width - side) / 2f - parallax() * size.width * RelayParallax.AMBIENT)
            val first = floor(-left / side).toInt()
            for (tile in first..first + 1) {
                val x = left + tile * side
                if (x >= size.width) continue
                withTransform({
                    translate(x, (size.height - side) / 2f)
                    if (tile.mod(2) == 1) scale(-1f, 1f, Offset(side / 2f, 0f))
                    scale(side / SOFT_SIZE, side / SOFT_SIZE, Offset.Zero)
                }) { drawImage(cover.picture, alpha = opacity, filterQuality = FilterQuality.Low) }
            }
        }
    }
}

private class SoftCover(val uri: String, val sample: CoverSample, val picture: ImageBitmap)

/** [sample] enlarged to [SOFT_SIZE] and blurred, so that stretching it over a screen shows no steps. */
internal suspend fun softened(sample: CoverSample): ImageBitmap = withContext(Dispatchers.Default) {
    val pixels = SOFT_SIZE * SOFT_SIZE
    val channels = List(3) { channel ->
        var plane = FloatArray(pixels) { index ->
            val argb = sample.at((index % SOFT_SIZE + 0.5f) / SOFT_SIZE, (index / SOFT_SIZE + 0.5f) / SOFT_SIZE)
            (argb shr (16 - channel * 8) and 0xFF) / 255f
        }
        repeat(3) { plane = plane.averaged(1).averaged(SOFT_SIZE) }
        plane
    }
    ImageBitmap(SOFT_SIZE, SOFT_SIZE).also { picture ->
        val canvas = ComposeCanvas(picture)
        val paint = Paint()
        for (index in 0 until pixels) {
            paint.color = Color(channels[0][index], channels[1][index], channels[2][index])
            val x = (index % SOFT_SIZE).toFloat()
            val y = (index / SOFT_SIZE).toFloat()
            canvas.drawRect(x, y, x + 1f, y + 1f, paint)
        }
    }
}

/** Each value averaged with its neighbours along rows ([step] 1) or columns ([step] = the width). */
private fun FloatArray.averaged(step: Int): FloatArray {
    val source = this
    return FloatArray(size) { index ->
        val place = if (step == 1) index % SOFT_SIZE else index / SOFT_SIZE
        val start = index - place * step
        var sum = 0f
        for (near in place - SOFT_REACH..place + SOFT_REACH) sum += source[start + near.coerceIn(0, SOFT_SIZE - 1) * step]
        sum / (2 * SOFT_REACH + 1)
    }
}

private const val SOFT_SIZE = 48
private const val SOFT_REACH = 1
/** Six sections make one full sway. */
private const val PICTURE_SWAY = 1.0471976f

/** Below this share of white, orange text keeps three times the background's brightness. */
private const val MOST_GLARE = 0.24f
private const val TINT_FADE_MS = 900
/** The second darkening layer that a theme's own picture always had. */
private const val PICTURE_SHADE = 0.72f
