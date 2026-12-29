package dev.relay.music.ui

import androidx.compose.runtime.Composable

@Composable
internal actual fun screenHasHdr(): Boolean = false

@Composable
internal actual fun BrightWindow(times: Float?, onAllowed: (Float) -> Unit) = Unit
