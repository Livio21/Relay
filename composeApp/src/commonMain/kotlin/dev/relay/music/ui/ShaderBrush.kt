package dev.relay.music.ui

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import dev.relay.music.FLOW_SHADER

/**
 * Compiles a shader written in the subset that Android's AGSL and Skia's SkSL share. Its numbers
 * come in as one array named `v`. Null where the platform can't run one, which is every Android
 * version before 13.
 */
internal expect fun shaderBrush(source: String): ((FloatArray) -> Brush)?

/** Reads the longest shaders ahead of the first cover. Meant for a thread that draws nothing. */
internal fun prepareShaders() = listOf(COVER_MATERIAL_SHADER, FLOW_SHADER).forEach { shaderBrush(it) }

/** Like [shaderBrush], for a shader that also looks things up in two square pictures: first `sound`, then `cover`. */
internal expect fun soundBrush(source: String): ((FloatArray, ImageBitmap, ImageBitmap) -> Brush)?
