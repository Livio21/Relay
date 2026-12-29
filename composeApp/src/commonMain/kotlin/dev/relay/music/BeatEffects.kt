package dev.relay.music

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.settings.Appearance
import dev.relay.music.ui.PhoneMovement
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.phoneCanMove
import dev.relay.music.ui.rememberRelayReduceMotion
import dev.relay.music.ui.screenHasHdr
import dev.relay.music.wallpaper.WallpaperAudioFrame
import kotlin.math.abs
import kotlinx.coroutines.delay

/**
 * Low notes tap the phone and lift the HDR shine, each only when it is chosen. It works while now playing
 * is [shown] and a song plays, and waits while the phone lies flat, where a table would rattle.
 */
@Composable
internal fun BeatEffects(appearance: Appearance, shown: Boolean) {
    val sound by rememberUpdatedState(LocalSound.current)
    val haptics = LocalRelayHaptics.current
    val still = rememberRelayReduceMotion() || appearance.reducedMotion
    val taps = appearance.beatTaps && haptics.canTapBeats
    val lights = appearance.beatLight && appearance.coverHdr && !still && screenHasHdr()
    val wanted = shown && sound.playing && sound.frame != null && (taps || lights)
    var flat by remember { mutableStateOf(false) }
    if (wanted && phoneCanMove) {
        val level = remember { FlatPhone() }
        PhoneMovement { rotation, _, seconds -> flat = level.isFlat(rotation[8], seconds) }
    }
    val strength by rememberUpdatedState(appearance.beatStrengthPercent / 100f)
    LaunchedEffect(wanted && !flat, taps, lights) {
        val active = wanted && !flat
        val finder = BeatFinder()
        var last = withFrameMillis { it }
        // Without a beat to follow, the light goes back to its full brightness just as slowly, and then this ends.
        while (active || RelayPresentation.beatLight < 1f) {
            delay(LISTEN_MS)
            // No frames come while the app is out of view, so nothing taps or lights up there.
            val now = withFrameMillis { it }
            val bass = if (active) (sound.frame?.invoke() ?: WallpaperAudioFrame.Silent).bass else 0f
            if (active && taps) {
                val beat = finder.beat(bass, now)
                if (beat > 0f) haptics.tapBeat(beat * strength)
            }
            val aim = if (active && lights) 1f - strength * (1f - lightFor(bass)) else 1f
            RelayPresentation.beatLight = nextLight(RelayPresentation.beatLight, aim, now - last)
            last = now
        }
    }
    DisposableEffect(Unit) { onDispose { RelayPresentation.beatLight = 1f } }
}

/** The lowest notes, up to about 130 Hz, from 0 to 1. */
internal val WallpaperAudioFrame.bass: Float
    get() = if (bands.size < BASS_BANDS) 0f else (0 until BASS_BANDS).sumOf { bands[it].toDouble() }.toFloat() / BASS_BANDS

/** Finds where a low note starts: a clear rise from the quietest moment since the last one. */
internal class BeatFinder {
    private var quietest = 1f
    private var average = 0f
    private var lastBeat = Long.MIN_VALUE / 2

    /** How strong the beat that starts now is, from 0 to 1, or 0 when none does. */
    fun beat(bass: Float, nowMs: Long): Float {
        average += (bass - average) * AVERAGE_PART
        quietest = minOf(quietest, bass)
        val rise = bass - quietest
        if (rise < LEAST_RISE || bass < LEAST_BASS || bass < average || nowMs - lastBeat < LEAST_GAP_MS) return 0f
        lastBeat = nowMs
        quietest = bass
        return (rise / FULL_RISE).coerceIn(LEAST_RISE / FULL_RISE, 1f)
    }

    private companion object {
        const val AVERAGE_PART = 0.03f
        const val LEAST_RISE = 0.1f
        const val FULL_RISE = 0.4f
        const val LEAST_BASS = 0.25f
        const val LEAST_GAP_MS = 250L
    }
}

/** Tells when the phone has been lying flat for a moment, on its back or on its face. */
internal class FlatPhone {
    private var since = Double.NaN
    private var flat = false

    /** [up] is how much the screen faces the ceiling, from 1 to -1 for the floor. */
    fun isFlat(up: Float, seconds: Double): Boolean {
        val level = abs(up)
        when {
            level < LEAVES_FLAT -> { since = Double.NaN; flat = false }
            level < FLAT -> if (!flat) since = Double.NaN
            since.isNaN() -> since = seconds
            seconds - since >= FLAT_SECONDS -> flat = true
        }
        return flat
    }

    private companion object {
        /** The cosines of about 10 and 14 degrees, apart so that it doesn't flicker between the two. */
        const val FLAT = 0.985f
        const val LEAVES_FLAT = 0.97f
        const val FLAT_SECONDS = 1.0
    }
}

/** How much of the light a low note asks for. */
private fun lightFor(bass: Float) = ((bass - 0.35f) / 0.5f).coerceIn(0f, 1f)

/**
 * The light may never go from one end to the other quicker than [LIGHT_MS], whatever the music does and
 * however it is set, because quick flashes can bring on a seizure.
 */
internal fun nextLight(now: Float, aim: Float, elapsedMs: Long): Float {
    val most = elapsedMs.coerceIn(0L, 100L) / LIGHT_MS
    return (now + (aim - now).coerceIn(-most, most)).coerceIn(0f, 1f)
}

private const val LIGHT_MS = 1_000f
private const val LISTEN_MS = 24L
private const val BASS_BANDS = 5
