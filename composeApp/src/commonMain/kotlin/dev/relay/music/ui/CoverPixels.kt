package dev.relay.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import coil3.Image
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Precision
import androidx.compose.ui.graphics.ImageBitmap
import dev.relay.music.VISUALIZER_COVER_SIDE
import dev.relay.music.wallpaper.CoverSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Asks for pixels that code can read; Android otherwise keeps decoded images on the GPU. */
internal expect fun ImageRequest.Builder.readablePixels(): ImageRequest.Builder

/** Row by row ARGB pixels, or null when the platform cannot read them. */
internal expect fun Image.argbPixels(): IntArray?

/** The cover's colours, or null until it has loaded. */
@Composable
internal fun rememberCoverSample(uri: String?): CoverSample? {
    val context = LocalPlatformContext.current
    val sample by produceState<CoverSample?>(null, uri) {
        value = null
        value = uri?.let { loadCoverSample(context, it) }
    }
    return sample
}

internal suspend fun loadCoverSample(context: PlatformContext, uri: String): CoverSample? {
    val request = ImageRequest.Builder(context).data(uri).size(COVER_SAMPLE_SIZE).precision(Precision.EXACT).readablePixels().build()
    val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image ?: return null
    return image.argbPixels()?.let { CoverSample(image.width, image.height, it) }
}

/** The middle of the cover as a small square, for a shader. */
internal suspend fun loadCoverPicture(context: PlatformContext, uri: String): ImageBitmap? {
    val request = ImageRequest.Builder(context).data(uri).size(VISUALIZER_COVER_SIDE).precision(Precision.INEXACT).readablePixels().build()
    val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image ?: return null
    return withContext(Dispatchers.Default) {
        image.argbPixels()?.let { greyPicture(middleSquare(it, image.width, image.height, VISUALIZER_COVER_SIDE), VISUALIZER_COVER_SIDE) }
    }
}

/** The middle of a picture, [side] by [side] and without see-through parts. */
internal fun middleSquare(argb: IntArray, width: Int, height: Int, side: Int): IntArray {
    val shortest = minOf(width, height)
    return IntArray(side * side) { at ->
        val x = (width - shortest) / 2 + at % side * shortest / side
        val y = (height - shortest) / 2 + at / side * shortest / side
        (0xFF shl 24) or argb[y * width + x]
    }
}

/**
 * What stands in front on the cover as a grey picture, or null when it can't be told, drawn or isn't [wanted].
 * With a [LocalDepthFinder] it starts as Relay's guess and changes once the finder has answered.
 */
@Composable
internal fun rememberCoverDepth(uri: String?, wanted: Boolean): ImageBitmap? {
    val context = LocalPlatformContext.current
    val finder = LocalDepthFinder.current
    val depth by produceState<ImageBitmap?>(null, uri, wanted, finder) {
        value = null
        if (uri == null || !wanted || !depthIsDrawn) return@produceState
        // Stretched to a square when it isn't one, like the numbers that the shader looks up.
        val side = if (finder == null) DEPTH_SIDE * 2 else FINDER_COVER_SIDE
        val request = ImageRequest.Builder(context).data(uri).size(side).precision(Precision.INEXACT).readablePixels().build()
        val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image ?: return@produceState
        withContext(Dispatchers.Default) {
            val argb = image.argbPixels() ?: return@withContext
            val small = squared(argb, image.width, image.height)
            value = coverDepth(small)?.let(::depthPicture)
            val found = finder?.find(argb, image.width, image.height) ?: return@withContext
            value = if (found.isEmpty()) null else depthPicture(heldDepth(found, small))
        }
    }
    return depth
}

private fun depthPicture(depths: FloatArray): ImageBitmap =
    greyPicture(IntArray(depths.size) { (depths[it] * 255f).toInt().coerceIn(0, 255) * 0x010101 or (0xFF shl 24) }, if (depths.size == FOUND_SIDE * FOUND_SIDE) FOUND_SIDE else DEPTH_SIDE)

/** The picture as [DEPTH_SIDE] by [DEPTH_SIDE] spots, each the average of what it covers. */
internal fun squared(argb: IntArray, width: Int, height: Int): IntArray = IntArray(DEPTH_SIDE * DEPTH_SIDE) { at ->
    val column = at % DEPTH_SIDE
    val row = at / DEPTH_SIDE
    val left = column * width / DEPTH_SIDE
    val top = row * height / DEPTH_SIDE
    val right = maxOf(left + 1, (column + 1) * width / DEPTH_SIDE)
    val bottom = maxOf(top + 1, (row + 1) * height / DEPTH_SIDE)
    var r = 0; var g = 0; var b = 0
    for (y in top until bottom) for (x in left until right) {
        val pixel = argb[y * width + x]
        r += pixel shr 16 and 255; g += pixel shr 8 and 255; b += pixel and 255
    }
    val count = (right - left) * (bottom - top)
    (0xFF shl 24) or (r / count shl 16) or (g / count shl 8) or b / count
}

private const val COVER_SAMPLE_SIZE = 32

/** What a finder looks at. Depth Anything works on squares of this size. */
private const val FINDER_COVER_SIDE = 518
