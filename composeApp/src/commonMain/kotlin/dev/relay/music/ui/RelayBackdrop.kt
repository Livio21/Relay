package dev.relay.music.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import dev.relay.music.extension.ThemeBackground
import dev.relay.music.settings.BackgroundChoice
import dev.relay.music.settings.TintStrength
import dev.relay.music.wallpaper.CoverSample
import dev.relay.music.wallpaper.luma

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
    parallax: () -> Float = { 0f },
) {
    val still = RelayPresentation.backgroundChoice == BackgroundChoice.STILL
    // The ambient cover lags the swiping page. Scale gives the shifted layer an overflow margin.
    val ambientLayer = if (still) Modifier else Modifier.graphicsLayer {
        translationX = parallax() * size.width * RelayParallax.AMBIENT
        scaleX = 1.3f
        scaleY = 1.3f
    }
    val ownPicture = RelayPresentation.ownPicture
    Box(modifier.clipToBounds().background(RelayColors.Ink)) {
        if (ownPicture != null) ShadedPicture(ownPicture, ambientLayer.matchParentSize()) else when (RelayPresentation.shownBackground) {
            ThemeBackground.NONE -> Unit
            ThemeBackground.ARTWORK_BLEED -> CoverTint(artworkUri, strength, ambientLayer.matchParentSize())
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

@Composable
private fun CoverTint(artworkUri: String?, strength: () -> Float, modifier: Modifier) {
    val context = LocalPlatformContext.current
    // The old colour stays until the next cover has loaded, so nothing flashes between songs.
    var shown by remember { mutableStateOf<Pair<String, CoverSample>?>(null) }
    LaunchedEffect(artworkUri) {
        shown = artworkUri?.let { uri -> loadCoverSample(context, uri)?.let { uri to it } }
    }
    val inkLuma = RelayColors.Ink.let { 255f * (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) }
    Crossfade(shown, modifier, tween(TINT_FADE_MS), label = "cover tint") { cover ->
        if (cover != null) {
            AsyncImage(
                model = cover.first,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = tintOpacity(strength(), cover.second, inkLuma) }
                    .blur(36.dp),
            )
        }
    }
}

/** Below this share of white, orange text keeps three times the background's brightness. */
private const val MOST_GLARE = 0.24f
private const val TINT_FADE_MS = 900
/** The second darkening layer that a theme's own picture always had. */
private const val PICTURE_SHADE = 0.72f
