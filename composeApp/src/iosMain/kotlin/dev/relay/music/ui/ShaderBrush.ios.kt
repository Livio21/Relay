package dev.relay.music.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeShader
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder

internal actual fun shaderBrush(source: String): ((FloatArray) -> Brush)? {
    val effect = runCatching { RuntimeEffect.makeForShader(source) }.getOrNull() ?: return null
    val builder = RuntimeShaderBuilder(effect)
    return { numbers ->
        builder.uniform("v", numbers)
        ShaderBrush(builder.makeShader().asComposeShader())
    }
}
