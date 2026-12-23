package dev.relay.music.ui

import android.os.Build
import coil3.Image
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap

internal actual fun ImageRequest.Builder.readablePixels(): ImageRequest.Builder = allowHardware(false)

internal actual fun Image.argbPixels(): IntArray? = runCatching {
    IntArray(width * height).also { toBitmap().getPixels(it, 0, width, 0, 0, width, height) }
}.getOrNull()

/** Blurs need Android 12. */
internal actual val blurIsDrawn: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
