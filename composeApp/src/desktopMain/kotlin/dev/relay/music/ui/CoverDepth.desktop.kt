package dev.relay.music.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode

internal actual val depthIsDrawn: Boolean = true

internal actual fun depthEffect(depth: ImageBitmap): ((FloatArray) -> RenderEffect)? {
    val effect = runCatching { RuntimeEffect.makeForShader(COVER_DEPTH_SHADER) }.getOrNull() ?: return null
    val builder = RuntimeShaderBuilder(effect)
    builder.child("depth", depth.asSkiaBitmap().makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR))
    builder.uniform("side", depth.width.toFloat())
    return { numbers ->
        builder.uniform("v", numbers)
        ImageFilter.makeRuntimeShader(builder, "cover", null).asComposeRenderEffect()
    }
}

internal actual fun greyPicture(argb: IntArray, side: Int): ImageBitmap {
    val bytes = ByteArray(argb.size * 4) { (argb[it / 4] shr it % 4 * 8).toByte() }
    return Bitmap().apply { installPixels(ImageInfo(side, side, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), bytes, side * 4) }.asComposeImageBitmap()
}
