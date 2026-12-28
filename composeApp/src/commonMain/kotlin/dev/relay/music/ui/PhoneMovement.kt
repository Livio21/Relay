package dev.relay.music.ui

import androidx.compose.runtime.Composable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** True where Relay runs on something that is held in the hand and can tell how it is turned. */
internal expect val phoneCanMove: Boolean

/**
 * Reports how the phone is turned while this is on the screen and the app is in front: the nine numbers
 * of its rotation, the screen's own quarter turns and the time in seconds. Nothing is read otherwise.
 */
@Composable
internal expect fun PhoneMovement(onTurned: (rotation: FloatArray, quarterTurns: Int, seconds: Double) -> Unit)

/**
 * How far the phone has been tilted away from the way it is being held. A new way of holding it
 * becomes level after a few seconds.
 */
internal class PhoneLevel {
    private val right = FloatArray(3)
    private val top = FloatArray(3)
    private var last = Double.NaN

    /** Left to right in [x] and top to bottom in [y], each from -1 to 1. */
    var x = 0f; private set
    var y = 0f; private set

    fun turned(rotation: FloatArray, quarterTurns: Int, seconds: Double) {
        if (last.isNaN()) {
            for (row in 0..2) {
                right[row] = rotation[row * 3]
                top[row] = rotation[row * 3 + 1]
            }
        }
        var across = 0f
        var up = 0f
        for (row in 0..2) {
            across += right[row] * rotation[row * 3 + 2]
            up += top[row] * rotation[row * 3 + 2]
        }
        val turn = quarterTurns * PI.toFloat() / 2f
        x = ((across * cos(turn) - up * sin(turn)) / FULL_TILT).coerceIn(-1f, 1f)
        y = (-(across * sin(turn) + up * cos(turn)) / FULL_TILT).coerceIn(-1f, 1f)
        val part = if (last.isNaN()) 0f else 1f - exp(-(seconds - last).coerceIn(0.0, 0.1) / LEVEL_SECONDS).toFloat()
        last = seconds
        follow(right, rotation, 0, part)
        follow(top, rotation, 1, part)
    }

    private fun follow(level: FloatArray, rotation: FloatArray, column: Int, part: Float) {
        var length = 0f
        for (row in 0..2) {
            level[row] += (rotation[row * 3 + column] - level[row]) * part
            length += level[row] * level[row]
        }
        length = sqrt(length)
        if (length > 0f) for (row in 0..2) level[row] /= length
    }

    private companion object {
        /** The sine of the angle, about 20 degrees, at which the cover has turned all the way. */
        const val FULL_TILT = 0.35f
        const val LEVEL_SECONDS = 3.0
    }
}
