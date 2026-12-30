package dev.relay.music.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import java.util.concurrent.ConcurrentHashMap

/**
 * Reading a long shader takes several frames, so each is read once and used by every cover. A drawing keeps
 * the numbers it was made with, so one shader can draw many things.
 */
private val shaders = ConcurrentHashMap<String, Result<RuntimeShader>>()

/** Waits when another thread is reading the same shader, which is quicker than reading it again. */
internal fun sharedShader(source: String): RuntimeShader? =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) null
    // A phone maker's driver that rejects the shader gets the plain drawing as well.
    else shaders.computeIfAbsent(source) { runCatching { RuntimeShader(it) } }.getOrNull()

internal actual fun shaderBrush(source: String): ((FloatArray) -> Brush)? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    val shader = sharedShader(source) ?: return null
    val brush = ShaderBrush(shader)
    return { numbers ->
        shader.setFloatUniform("v", numbers)
        brush
    }
}
