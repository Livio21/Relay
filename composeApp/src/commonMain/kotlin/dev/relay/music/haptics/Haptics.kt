package dev.relay.music.haptics

import androidx.compose.runtime.staticCompositionLocalOf

/** Interactions that can produce haptic feedback. */
enum class HapticAction {
    TRANSPORT_PRESS,
    SELECT_TRACK,
    SEEK_TICK,
    QUEUE_REORDER,
    FAVORITE,
    TAB_CHANGE,
    WHEEL_TICK,
    KEY_DOWN,
    KEY_UP,
    /** A control was held long enough for its second function. */
    HOLD,
}

/**
 * Named vibration shapes from the host's bounded catalog. Themes may map actions to these;
 * they never supply raw timing or amplitude data.
 */
enum class HapticPattern { NONE, CLICK, DOUBLE_CLICK, TICK, THUD, RISE, SOFT }

enum class HapticIntensity { OFF, SUBTLE, MEDIUM, STRONG }

/** A concrete feedback request after defaults, overrides, and intensity were applied. */
data class ResolvedHaptic(val pattern: HapticPattern, val amplitude: Int)

fun HapticAction.defaultPattern(): HapticPattern = when (this) {
    HapticAction.TRANSPORT_PRESS, HapticAction.SELECT_TRACK, HapticAction.KEY_DOWN -> HapticPattern.CLICK
    HapticAction.SEEK_TICK, HapticAction.TAB_CHANGE, HapticAction.WHEEL_TICK -> HapticPattern.TICK
    HapticAction.QUEUE_REORDER, HapticAction.KEY_UP -> HapticPattern.SOFT
    HapticAction.FAVORITE -> HapticPattern.DOUBLE_CLICK
    HapticAction.HOLD -> HapticPattern.THUD
}

private const val AMPLITUDE_SUBTLE = 112
private const val AMPLITUDE_MEDIUM = 180
private const val AMPLITUDE_STRONG = 255

fun HapticIntensity.amplitude(): Int = when (this) {
    HapticIntensity.OFF -> 0
    HapticIntensity.SUBTLE -> AMPLITUDE_SUBTLE
    HapticIntensity.MEDIUM -> AMPLITUDE_MEDIUM
    HapticIntensity.STRONG -> AMPLITUDE_STRONG
}

/**
 * Resolves one interaction into a concrete haptic, or null when feedback is off.
 * A themed override replaces the default pattern per action; NONE silences that action.
 */
fun resolveHaptic(
    action: HapticAction,
    overridePattern: HapticPattern?,
    intensity: HapticIntensity,
): ResolvedHaptic? {
    if (intensity == HapticIntensity.OFF) return null
    val pattern = overridePattern ?: action.defaultPattern()
    if (pattern == HapticPattern.NONE) return null
    val amplitude = intensity.amplitude()
    if (amplitude <= 0) return null
    return ResolvedHaptic(pattern, amplitude)
}

/** Platform haptic output. Shared UI calls this; hosts decide how (or whether) to vibrate. */
fun interface Haptics {
    fun perform(action: HapticAction)

    /** True where a tap can be made soft enough to go along with the music. */
    val canTapBeats: Boolean get() = false

    /** One soft tap for a low note, with a [strength] from 0 to 1. */
    fun tapBeat(strength: Float) = Unit
}

object DisabledHaptics : Haptics {
    override fun perform(action: HapticAction) = Unit
}

/** Provided by the platform entry point; defaults to disabled so desktop needs no wiring. */
val LocalRelayHaptics = staticCompositionLocalOf<Haptics> { DisabledHaptics }
