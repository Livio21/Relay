package dev.relay.music.wallpaper

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import coil3.compose.AsyncImage
import dev.relay.music.model.Track
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.ui.rememberCoverSample
import kotlin.random.Random

/** The song and clock a wallpaper shows, so previews and the editor agree. */
internal data class WallpaperMoment(
    val track: Track?,
    val clock: String,
    /** Read while drawing. */
    val progress: () -> Float,
)

/**
 * The wallpaper as Android draws it, small enough for a settings page. Placement, filters, text
 * colours and visualisers come from the same functions as the real one in AlbumWallpaperService.
 */
@Composable
internal fun WallpaperPicture(preset: WallpaperPreset, moment: WallpaperMoment, modifier: Modifier = Modifier) {
    val artworkUri = moment.track?.artworkUri
    val rawCover = rememberCoverSample(artworkUri)
    val cover = remember(rawCover, preset.filters) { rawCover?.filtered(preset.filters) }
    BoxWithConstraints(modifier.clipToBounds().background(Color(preset.backgroundArgb(cover)))) {
        val width = maxWidth
        val height = maxHeight
        // Type is sized for a whole phone screen, so a small preview shrinks it to match.
        val scale = height / PHONE_HEIGHT
        fun boundsOf(element: WallpaperElement) = wallpaperElementBounds(element.layout, width.value, height.value)
        fun colorOn(bounds: WallpaperElementBounds) =
            if (prefersDarkText(preset.colorBehind(bounds, width.value, height.value, cover))) Color(0xFF101010) else Color.White
        preset.elements.filterIsInstance<WallpaperElement.Artwork>().forEach { element ->
            WallpaperCover(preset, artworkUri, Modifier.placed(boundsOf(element)).alpha(element.layout.opacity), width)
        }
        val names = moment.track?.resolveEffectiveMetadata()?.display
        preset.elements.forEach { element ->
            val bounds = boundsOf(element)
            val color = colorOn(bounds)
            val text = when (element) {
                is WallpaperElement.Title -> names?.title.takeIf { preset.showMetadata }
                is WallpaperElement.Artist -> names?.artist.takeIf { preset.showMetadata }
                is WallpaperElement.Album -> names?.album.takeIf { preset.showMetadata }
                is WallpaperElement.Clock -> moment.clock
                is WallpaperElement.Artwork, is WallpaperElement.Progress -> null
            }
            if (!text.isNullOrBlank()) WallpaperText(text, element.layout, bounds, color, scale)
            if (element is WallpaperElement.Progress && moment.track != null) {
                Canvas(Modifier.placed(bounds).alpha(element.layout.opacity)) {
                    drawRect(color.copy(alpha = 0.35f))
                    drawRect(color, size = Size(size.width * moment.progress().coerceIn(0f, 1f), size.height))
                }
            }
        }
        val style = preset.activeVisualizer
        if (style != WallpaperVisualizer.OFF) {
            val color = colorOn(WallpaperElementBounds(0f, height.value * 0.8f, width.value, height.value * 0.2f))
            Canvas(Modifier.fillMaxSize()) { drawVisualizer(style, SampleAudioFrame, color, scale) }
        }
    }
}

@Composable
private fun WallpaperCover(preset: WallpaperPreset, uri: String?, modifier: Modifier, canvasWidth: Dp) {
    if (uri == null) return
    val colorFilter = remember(preset.filters) {
        preset.filters.mapNotNull(ArtworkFilter::colorMatrix)
            .reduceOrNull { first, second -> thenColorMatrix(first, second) }
            ?.let { ColorFilter.colorMatrix(ColorMatrix(it)) }
    }
    val blur = preset.filters.filterIsInstance<ArtworkFilter.Blur>().firstOrNull { it.radius > 0f }
    Box(modifier.clipToBounds()) {
        AsyncImage(
            model = uri,
            contentDescription = null,
            contentScale = if (preset.canvas.artworkFit == WallpaperArtworkFit.FILL) ContentScale.Crop else ContentScale.Fit,
            colorFilter = colorFilter,
            // Compose turns a radius into a softer blur than box passes do, hence the last factor.
            modifier = Modifier.fillMaxSize()
                .then(if (blur == null) Modifier else Modifier.blur(canvasWidth * (blurWorkingRadius(blur).toFloat() / BLUR_WORKING_WIDTH) * 1.7f)),
        )
        Canvas(Modifier.fillMaxSize()) {
            preset.filters.forEach { filter ->
                if (filter is ArtworkFilter.Vignette) drawVignette(filter.strength)
                if (filter is ArtworkFilter.Grain) drawGrain(filter)
            }
        }
    }
}

private fun DrawScope.drawVignette(strength: Float) = drawRect(
    Brush.radialGradient(
        0.45f to Color.Transparent,
        1f to Color.Black.copy(alpha = 0.86f * strength),
        center = center,
        radius = size.maxDimension * 0.72f,
    ),
)

private fun DrawScope.drawGrain(filter: ArtworkFilter.Grain) {
    if (filter.strength <= 0f) return
    val random = Random(filter.seed)
    listOf(Color.White, Color.Black).forEach { color ->
        val points = List((3_000 * filter.strength).toInt()) { Offset(random.nextFloat() * size.width, random.nextFloat() * size.height) }
        drawPoints(points, PointMode.Points, color, strokeWidth = 1f, cap = StrokeCap.Square, alpha = 0.32f * filter.strength)
    }
}

@Composable
private fun WallpaperText(text: String, layout: WallpaperElementLayout, bounds: WallpaperElementBounds, color: Color, scale: Float) {
    val size = min(
        bounds.height.dp * 0.82f,
        when (layout.font) {
            WallpaperFont.METADATA -> 14.dp
            WallpaperFont.BODY -> 18.dp
            WallpaperFont.TITLE -> 26.dp
            WallpaperFont.DISPLAY -> 40.dp
        } * scale,
    )
    BasicText(
        text = text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            color = color,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (layout.font == WallpaperFont.TITLE || layout.font == WallpaperFont.DISPLAY) FontWeight.Bold else FontWeight.Normal,
            fontSize = with(LocalDensity.current) { size.toSp() },
            textAlign = when (layout.alignment) {
                WallpaperTextAlignment.START -> TextAlign.Start
                WallpaperTextAlignment.CENTER -> TextAlign.Center
                WallpaperTextAlignment.END -> TextAlign.End
            },
        ),
        modifier = Modifier.placed(bounds).alpha(layout.opacity),
    )
}

private fun DrawScope.drawVisualizer(style: WallpaperVisualizer, frame: WallpaperAudioFrame, color: Color, scale: Float) = when (style) {
    WallpaperVisualizer.OFF -> Unit
    WallpaperVisualizer.BARS -> visualizerBarBounds(frame.bands, size.width, size.height).forEach {
        drawRect(color, Offset(it.left, it.top), Size(it.width, it.height), alpha = 0.75f)
    }
    WallpaperVisualizer.WAVE -> {
        val points = visualizerWavePoints(frame.wave, size.width, size.height)
        val path = Path().apply {
            moveTo(points.first().first, points.first().second)
            points.zipWithNext { from, to -> quadraticTo(from.first, from.second, (from.first + to.first) / 2f, (from.second + to.second) / 2f) }
            lineTo(points.last().first, points.last().second)
        }
        drawPath(path, color, alpha = 0.84f, style = Stroke((2.5f * scale).coerceAtLeast(1f).dp.toPx(), join = StrokeJoin.Round))
    }
}

internal fun Modifier.placed(bounds: WallpaperElementBounds): Modifier =
    absoluteOffset(bounds.left.dp, bounds.top.dp).size(bounds.width.dp, bounds.height.dp)

private val PHONE_HEIGHT = 850.dp
