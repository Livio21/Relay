package dev.relay.music.ui

import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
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

internal actual fun soundBrush(source: String): ((FloatArray, ImageBitmap, ImageBitmap) -> Brush)? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    val shader = runCatching { RuntimeShader(source) }.getOrNull() ?: return null
    val brush = ShaderBrush(shader)
    var shownCover: ImageBitmap? = null
    return { numbers, sound, cover ->
        shader.setFloatUniform("v", numbers)
        shader.setInputShader("sound", smooth(sound))
        if (shownCover !== cover) {
            shader.setInputShader("cover", smooth(cover))
            shownCover = cover
        }
        brush
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun smooth(picture: ImageBitmap) = BitmapShader(picture.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    .apply { filterMode = BitmapShader.FILTER_MODE_LINEAR }
