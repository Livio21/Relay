package dev.relay.music.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlin.math.pow

/** True where the screen can show more than normal white and Relay can choose how much. */
@Composable
internal expect fun screenHasHdr(): Boolean

/**
 * Asks for up to [times] normal white in Relay's window, or puts the window back to normal when it is
 * null. [onAllowed] hears how many times white the screen gives, which changes with its brightness.
 */
@Composable
internal expect fun BrightWindow(times: Float?, onAllowed: (Float) -> Unit)

/**
 * Lets the light on covers go above white while a page with the big cover is [shown] and HDR is chosen.
 * The light fades before the window goes back to normal, so neither can be seen to jump.
 */
@Composable
internal fun CoverBrightness(shown: Boolean) {
    val chosen = RelayPresentation.coverHdr?.takeIf { shown && screenHasHdr() }
    val level = animateFloatAsState(chosen ?: 1f, tween(400))
    val lit by remember { derivedStateOf { level.value > 1f } }
    var allowed by remember { mutableStateOf(1f) }
    // The window is asked for the whole amount at once, and not again for every step of the fade.
    var asked by remember { mutableStateOf(1f) }
    if (chosen != null) asked = chosen
    BrightWindow(asked.takeIf { chosen != null || lit }) { allowed = it }
    LaunchedEffect(Unit) { snapshotFlow { screenValue(1f + (minOf(level.value, allowed) - 1f) * RelayPresentation.beatLight) }.collect { RelayPresentation.coverBrightest = it } }
    DisposableEffect(Unit) { onDispose { RelayPresentation.coverBrightest = 1f } }
}

/** The number a screen's own scale has for [timesWhite], from normal white up. */
internal fun screenValue(timesWhite: Float) = if (timesWhite <= 1f) 1f else 1.055f * timesWhite.pow(1f / 2.4f) - 0.055f
