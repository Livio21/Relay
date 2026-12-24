package dev.relay.music.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush

internal actual fun shaderBrush(source: String): ((FloatArray) -> Brush)? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    // A phone maker's driver that rejects the shader gets the plain drawing as well.
    val shader = runCatching { RuntimeShader(source) }.getOrNull() ?: return null
    val brush = ShaderBrush(shader)
    return { numbers ->
        shader.setFloatUniform("v", numbers)
        brush
    }
}
