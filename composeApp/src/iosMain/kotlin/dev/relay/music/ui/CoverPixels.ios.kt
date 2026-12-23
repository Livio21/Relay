package dev.relay.music.ui

import androidx.compose.ui.graphics.asComposeImageBitmap
import coil3.Image
import coil3.request.ImageRequest
import coil3.toBitmap

internal actual fun ImageRequest.Builder.readablePixels(): ImageRequest.Builder = this

internal actual fun Image.argbPixels(): IntArray? = runCatching {
    IntArray(width * height).also { toBitmap().asComposeImageBitmap().readPixels(it) }
}.getOrNull()

internal actual val blurIsDrawn: Boolean = true
