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
import kotlin.math.ceil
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
 * Three things keep it from jumping. The window stays an HDR one on every page as long as HDR is chosen, since
 * a screen can blink when that changes. The screen is asked for more room in small steps. And the light
 * comes in slowly and is gone before the screen takes the room back.
 */
@Composable
internal fun CoverBrightness(shown: Boolean) {
    val chosen = RelayPresentation.coverHdr?.takeIf { screenHasHdr() }
    val wanted = chosen?.takeIf { shown } ?: 1f
    val level = animateFloatAsState(wanted, tween(if (wanted > 1f) LIGHT_IN_MS else LIGHT_OUT_MS))
    val room = animateFloatAsState(wanted, if (wanted > 1f) tween(LIGHT_IN_MS / 2) else tween(ROOM_OUT_MS, delayMillis = LIGHT_OUT_MS))
    val asked by remember { derivedStateOf { roomToAsk(room.value) } }
    var allowed by remember { mutableStateOf(1f) }
    // Some screens report a new brightness in one jump.
    val given = animateFloatAsState(allowed, tween(GIVEN_MS))
    BrightWindow(asked.takeIf { chosen != null || it > 1f }) { allowed = it.coerceIn(1f, MOST_ROOM) }
    LaunchedEffect(Unit) { snapshotFlow { screenValue(1f + (minOf(level.value, given.value) - 1f) * RelayPresentation.beatLight) }.collect { RelayPresentation.coverBrightest = it } }
    DisposableEffect(Unit) { onDispose { RelayPresentation.coverBrightest = 1f } }
}

/** Every new amount makes the phone arrange the window again, so it goes in tenths, always enough for [timesWhite]. */
internal fun roomToAsk(timesWhite: Float) = if (timesWhite <= 1.001f) 1f else ceil(timesWhite * 10f - 0.01f) / 10f

/** Out is about as quick as the cover's way to another page. */
private const val LIGHT_IN_MS = 900
private const val LIGHT_OUT_MS = 350
private const val ROOM_OUT_MS = 900
private const val GIVEN_MS = 250
private const val MOST_ROOM = 10f

/** The number a screen's own scale has for [timesWhite], from normal white up. */
internal fun screenValue(timesWhite: Float) = if (timesWhite <= 1f) 1f else 1.055f * timesWhite.pow(1f / 2.4f) - 0.055f
