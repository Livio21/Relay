package dev.relay.music.ui

import androidx.compose.ui.graphics.Brush

/**
 * Compiles a shader written in the subset that Android's AGSL and Skia's SkSL share. Its numbers
 * come in as one array named `v`. Null where the platform can't run one, which is every Android
 * version before 13.
 */
internal expect fun shaderBrush(source: String): ((FloatArray) -> Brush)?
