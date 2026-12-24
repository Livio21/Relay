package dev.relay.music.playback

import dev.relay.music.player.HoldPoint
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToInt

/** Fast sound is shrill, so it is turned down as it speeds up. */
fun windVolume(speed: Float): Float = (1f - 0.09f * (abs(speed) - 1f)).coerceIn(0.35f, 1f)

/**
 * A song played as a tape that somebody winds by hand. Its speed never jumps: from the speed the
 * music had ([restSpeed]) it gathers pace either way, passing through standstill to run backwards,
 * and after [letGo] it eases back to that speed, sounding all the while. Times are those of [memory].
 */
class TapeWind(
    private var memory: SoundMemory,
    fromUs: Long,
    private val firstUs: Long,
    private val lastUs: Long,
    private val restSpeed: Float,
) {
    private var place = fromUs.toDouble()
    private var wanted = restSpeed
    private var easeS = GATHER_S
    // The wanted speed goes through two soft steps, so the change itself starts and ends gently too.
    private var pull = restSpeed
    private var played = 0L
    private var noise = 1
    private var hiss = 0f

    var speed = restSpeed
        private set
    val placeUs: Long get() = place.toLong()
    val settled: Boolean get() = wanted == restSpeed && speed == restSpeed

    fun hold(direction: HoldPoint) {
        wanted = if (direction == HoldPoint.WIND_FORWARD) WIND_TOP else -WIND_TOP
        easeS = GATHER_S
    }

    fun letGo() {
        wanted = restSpeed
        easeS = SETTLE_S
    }

    /** Goes on from a copy of the sound around here, before the memory moves to another place. */
    fun keepOwnSound(lengthUs: Long) {
        memory = memory.excerpt(placeUs - 50_000, lengthUs)
    }

    /** Fills [out] with left and right samples at [rate]. */
    fun fill(out: ShortArray, rate: Int) {
        val soft = 1f - exp(-1f / (rate * easeS))
        for (frame in 0 until out.size / 2) {
            pull += (wanted - pull) * soft
            speed += (pull - speed) * soft
            if (wanted == restSpeed && abs(speed - restSpeed) < 0.02f && abs(pull - restSpeed) < 0.02f) {
                pull = restSpeed
                speed = restSpeed
            }
            brake()
            val step = speed * 1_000_000.0 / rate
            // Averaging what is passed over keeps the speed-up from turning into harsh noise.
            val parts = ceil(abs(speed)).toInt().coerceAtLeast(1)
            val volume = windVolume(speed) * (played / (rate * FADE_IN_S)).coerceAtMost(1f)
            noise = noise * 1_103_515_245 + 12_345
            hiss += ((noise shr 16) / 32_768f - hiss) * 0.18f
            val tape = hiss * 200f * (abs(speed) - 1f).coerceAtLeast(0f)
            for (channel in 0..1) {
                var sum = 0f
                for (part in 0 until parts) sum += memory.between(place + step * part / parts, channel)
                out[frame * 2 + channel] = (sum / parts * volume + tape).roundToInt().coerceIn(-32_768, 32_767).toShort()
            }
            place = (place + step).coerceIn(firstUs.toDouble(), maxOf(firstUs, lastUs).toDouble())
            played++
        }
    }

    /** Close to either end of the song, or of what has been read so far, the tape slows down. */
    private fun brake() {
        if (wanted == restSpeed) return
        val leftUs = if (speed >= 0) minOf(lastUs, memory.endUs) - place else place - firstUs
        val most = (leftUs / 1_000_000.0 * BRAKE_PER_S).toFloat().coerceIn(0f, WIND_TOP)
        if (abs(speed) > most) {
            speed = if (speed >= 0) most else -most
            if (abs(pull) > most + 1f) pull = speed
        }
    }

    companion object {
        const val WIND_TOP = 8f
        private const val GATHER_S = 0.32f
        private const val SETTLE_S = 0.08f
        private const val FADE_IN_S = 0.03f
        private const val BRAKE_PER_S = 5.0
    }
}
