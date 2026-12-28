package dev.relay.music.ui

import androidx.compose.runtime.Composable

internal actual val phoneCanMove: Boolean = false

@Composable
internal actual fun PhoneMovement(onTurned: (rotation: FloatArray, quarterTurns: Int, seconds: Double) -> Unit) = Unit
