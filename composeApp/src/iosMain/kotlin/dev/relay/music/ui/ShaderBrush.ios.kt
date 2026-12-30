package dev.relay.music.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeShader
import androidx.compose.ui.graphics.asSkiaBitmap
import kotlin.concurrent.Volatile
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode

/** Reading a long shader takes several frames, so each is read once and used by every cover. */
@Volatile
private var effects = emptyMap<String, Result<RuntimeEffect>>()

internal actual fun shaderBrush(source: String): ((FloatArray) -> Brush)? {
    val effect = (effects[source] ?: runCatching { RuntimeEffect.makeForShader(source) }.also { effects = effects + (source to it) }).getOrNull() ?: return null
    val builder = RuntimeShaderBuilder(effect)
    return { numbers ->
        builder.uniform("v", numbers)
        ShaderBrush(builder.makeShader().asComposeShader())
    }
}

internal actual fun soundBrush(source: String): ((FloatArray, ImageBitmap, ImageBitmap) -> Brush)? {
    val effect = runCatching { RuntimeEffect.makeForShader(source) }.getOrNull() ?: return null
    val builder = RuntimeShaderBuilder(effect)
    var shownCover: ImageBitmap? = null
    return { numbers, sound, cover ->
        builder.uniform("v", numbers)
        builder.child("sound", smooth(sound))
        if (shownCover !== cover) {
            builder.child("cover", smooth(cover))
            shownCover = cover
        }
        ShaderBrush(builder.makeShader().asComposeShader())
    }
}

private fun smooth(picture: ImageBitmap) =
    picture.asSkiaBitmap().makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR)
