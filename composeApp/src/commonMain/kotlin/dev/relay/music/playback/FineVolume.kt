package dev.relay.music.playback

import kotlin.math.ceil
import kotlin.math.pow

/** A volume of [percent] on a phone with fewer levels: the level at or above it, and what the player takes off. */
data class FineVolume(val percent: Int, val level: Int, val trim: Float)

fun fineVolume(percent: Int, max: Int): FineVolume {
    val wanted = percent.coerceIn(0, 100)
    val level = ceil(wanted * max / 100.0).toInt()
    if (level == 0) return FineVolume(wanted, 0, 1f)
    val below = level * 100.0 / max - wanted
    return FineVolume(wanted, level, 10.0.pow(-below * DB_PER_PERCENT / 20).toFloat())
}

/** Android's own curves change by about half a decibel for each percent. A little less never steps back at a new level. */
private const val DB_PER_PERCENT = 0.4
