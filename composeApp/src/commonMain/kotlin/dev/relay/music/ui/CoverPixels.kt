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
import dev.relay.music.wallpaper.CoverSample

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

private const val COVER_SAMPLE_SIZE = 32
