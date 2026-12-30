package dev.relay.music.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeShader
import kotlin.concurrent.Volatile
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder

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
