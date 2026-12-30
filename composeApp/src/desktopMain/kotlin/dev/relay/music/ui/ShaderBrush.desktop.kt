package dev.relay.music.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeShader
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import java.util.concurrent.ConcurrentHashMap

/** Reading a long shader takes several frames, so each is read once and used by every cover. */
private val effects = ConcurrentHashMap<String, Result<RuntimeEffect>>()

internal actual fun shaderBrush(source: String): ((FloatArray) -> Brush)? {
    val effect = effects.getOrPut(source) { runCatching { RuntimeEffect.makeForShader(source) } }.getOrNull() ?: return null
    val builder = RuntimeShaderBuilder(effect)
    return { numbers ->
        builder.uniform("v", numbers)
        ShaderBrush(builder.makeShader().asComposeShader())
    }
}
