package dev.relay.music.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap

internal actual val depthIsDrawn: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

internal actual fun depthEffect(depth: ImageBitmap): ((FloatArray) -> RenderEffect)? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    val shader = runCatching { RuntimeShader(COVER_DEPTH_SHADER) }.getOrNull() ?: return null
    val depths = BitmapShader(depth.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    depths.filterMode = BitmapShader.FILTER_MODE_LINEAR
    shader.setInputShader("depth", depths)
    shader.setFloatUniform("side", depth.width.toFloat())
    return { numbers ->
        shader.setFloatUniform("v", numbers)
        android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "cover").asComposeRenderEffect()
    }
}

internal actual fun greyPicture(argb: IntArray, side: Int): ImageBitmap =
    Bitmap.createBitmap(argb, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
