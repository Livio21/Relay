package dev.relay.music.player

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Counts even steps while a finger goes round a wheel. Places are given from the wheel's centre.
 * Near the centre a small move is a large angle, so nothing is counted closer than [quiet].
 */
class TurnCounter(private val stepDegrees: Float = WHEEL_STEP_DEGREES) {
    private var quiet = 0f
    private var before: Offset? = null
    private var beforeMs = 0L
    private var collected = 0f
    private var degreesPerSecond = 0f

    /** How far the finger has turned the wheel since the first touch, clockwise, for drawing it. */
    var turned = 0f
        private set

    /** Fast turns cover more ground in long songs and long lists: 1, 2 or 4 times as much. */
    val pace: Int
        get() = when {
            degreesPerSecond < 420f -> 1
            degreesPerSecond < 840f -> 2
            else -> 4
        }

    fun begin(at: Offset, timeMs: Long, quietRadius: Float) {
        quiet = quietRadius
        before = at.takeIf { it.getDistance() >= quiet }
        beforeMs = timeMs
        collected = 0f
        degreesPerSecond = 0f
    }

    /** Whole steps since the last call, clockwise above zero. */
    fun moveTo(at: Offset, timeMs: Long): Int {
        val from = before
        // A finger that cuts across the centre goes on from where it comes out, without a jump.
        before = at.takeIf { it.getDistance() >= quiet }
        if (from == null || before == null) {
            beforeMs = timeMs
            return 0
        }
        val by = turnedDegrees(from, at)
        val took = timeMs - beforeMs
        beforeMs = timeMs
        if (took > 0) degreesPerSecond += (abs(by) * 1000f / took - degreesPerSecond) * 0.3f
        turned += by
        collected += by
        val steps = (collected / stepDegrees).toInt()
        collected -= steps * stepDegrees
        return steps
    }
}

const val WHEEL_STEP_DEGREES = 12f

/** How far a finger went round a centre, clockwise, between two points given from that centre. */
fun turnedDegrees(from: Offset, to: Offset): Float {
    val turned = (atan2(to.y, to.x) - atan2(from.y, from.x)) * 180f / PI.toFloat()
    return when {
        turned > 180f -> turned - 360f
        turned < -180f -> turned + 360f
        else -> turned
    }
}
