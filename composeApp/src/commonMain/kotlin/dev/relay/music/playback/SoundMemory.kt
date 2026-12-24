package dev.relay.music.playback

import dev.relay.music.wallpaper.WallpaperAudioFrame
import dev.relay.music.wallpaper.visualizerBands
import dev.relay.music.wallpaper.visualizerWave
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The last stretch of the music as it was sent to the speaker, so it can be wound back audibly and
 * drawn by the visualisers. It is stereo at about 22 kHz, lives in memory only and never leaves the app.
 * Not safe for several threads by itself; the host that fills it holds the lock.
 */
class SoundMemory(seconds: Int = 60) {
    private val capacity = seconds * TARGET_RATE
    private val samples by lazy { ShortArray(capacity * 2) }
    private var written = 0L
    private var kept = 0

    var rate = 0
        private set
    var endUs = 0L
        private set
    val startUs: Long get() = endUs - framesToUs(kept.toLong())

    private fun framesToUs(frames: Long) = if (rate == 0) 0L else frames * 1_000_000L / rate

    fun clear() {
        kept = 0
        endUs = 0
    }

    /**
     * Adds [frames] frames that belong at [timeUs]. Sound that jumps back into what is kept replaces
     * it from there on; a jump to anywhere else starts afresh, so two places never run together.
     */
    fun add(timeUs: Long, frames: Int, channels: Int, sampleRate: Int, sample: (frame: Int, channel: Int) -> Int) {
        val step = (sampleRate / TARGET_RATE).coerceAtLeast(1)
        val newRate = sampleRate / step
        if (frames < step || channels < 1) return
        if (newRate != rate || timeUs > endUs + GAP_US || timeUs < startUs) {
            rate = newRate
            kept = 0
        } else if (timeUs < endUs - OVERLAP_US) {
            val dropped = ((endUs - timeUs) * rate / 1_000_000L).coerceAtMost(kept.toLong())
            written -= dropped
            kept -= dropped.toInt()
        }
        val right = if (channels > 1) 1 else 0
        for (frame in 0 until frames / step) {
            var leftSum = 0
            var rightSum = 0
            for (part in 0 until step) {
                leftSum += sample(frame * step + part, 0)
                rightSum += sample(frame * step + part, right)
            }
            val at = (written % capacity).toInt() * 2
            samples[at] = (leftSum / step).toShort()
            samples[at + 1] = (rightSum / step).toShort()
            written++
        }
        kept = (kept + frames / step).coerceAtMost(capacity)
        endUs = timeUs + frames * 1_000_000L / sampleRate
    }

    fun holds(timeUs: Long) = kept > 0 && timeUs in startUs until endUs

    /** One channel's sample at [timeUs], or 0 where nothing is kept. */
    fun at(timeUs: Long, channel: Int): Int {
        val back = (endUs - timeUs) * rate / 1_000_000L
        if (back < 1 || back > kept) return 0
        return samples[((written - back) % capacity).toInt() * 2 + channel].toInt()
    }

    /** What the visualisers draw for the moment [timeUs]. */
    fun frameAt(timeUs: Long): WallpaperAudioFrame {
        val first = timeUs - framesToUs(WINDOW.toLong())
        if (rate == 0 || !holds(first) || !holds(timeUs)) return WallpaperAudioFrame.Silent
        val from = written - (endUs - first) * rate / 1_000_000L
        val mono = FloatArray(WINDOW) {
            val at = ((from + it) % capacity).toInt() * 2
            (samples[at] + samples[at + 1]) / 65_536f
        }
        // The same bytes Android's own capture gives, so one set of maths draws the wallpaper and the player.
        val wave = ByteArray(WINDOW) { (mono[it] * 128f + 128f).roundToInt().coerceIn(0, 255).toByte() }
        return WallpaperAudioFrame(visualizerBands(spectrum(mono), rate), visualizerWave(wave))
    }

    private companion object {
        const val TARGET_RATE = 22_050
        const val GAP_US = 60_000L
        const val OVERLAP_US = 20_000L
        const val WINDOW = 1_024
    }
}

/** A windowed Fourier transform as signed bytes, real and imaginary part per bin; a full tone reaches about 128. */
internal fun spectrum(samples: FloatArray): ByteArray {
    val size = samples.size
    val real = FloatArray(size)
    val imaginary = FloatArray(size)
    val bits = size.countTrailingZeroBits()
    for (index in 0 until size) {
        var reversed = 0
        for (bit in 0 until bits) if (index shr bit and 1 == 1) reversed = reversed or (1 shl (bits - 1 - bit))
        real[reversed] = samples[index] * (0.5f - 0.5f * cos(2f * PI.toFloat() * index / size))
    }
    var span = 2
    while (span <= size) {
        val angle = -2f * PI.toFloat() / span
        for (offset in 0 until span / 2) {
            val turnReal = cos(angle * offset)
            val turnImaginary = sin(angle * offset)
            var top = offset
            while (top < size) {
                val bottom = top + span / 2
                val r = real[bottom] * turnReal - imaginary[bottom] * turnImaginary
                val i = real[bottom] * turnImaginary + imaginary[bottom] * turnReal
                real[bottom] = real[top] - r
                imaginary[bottom] = imaginary[top] - i
                real[top] += r
                imaginary[top] += i
                top += span
            }
        }
        span *= 2
    }
    val scale = 128f * 4f / size
    return ByteArray(size) {
        val value = if (it % 2 == 0) real[it / 2] else imaginary[it / 2]
        (value * scale).roundToInt().coerceIn(-128, 127).toByte()
    }
}

/** How fast the tape runs after being held for [heldMs]: it starts gently and gathers speed. */
fun windSpeed(heldMs: Long): Float {
    val t = (heldMs / WIND_RAMP_MS).coerceIn(0f, 1f)
    return WIND_START + (WIND_TOP - WIND_START) * t * t * (3f - 2f * t)
}

/** Fast sound is shrill, so it is turned down as it speeds up. */
fun windVolume(speed: Float): Float = (1f - 0.09f * (speed - 1f)).coerceIn(0.35f, 1f)

private const val WIND_START = 1.6f
private const val WIND_TOP = 8f
private const val WIND_RAMP_MS = 2_600f

/**
 * Plays a [SoundMemory] backwards from [fromUs], as a tape does when it is wound back. Past the kept
 * stretch only the sound of the running tape is left.
 */
class TapeRewind(private val memory: SoundMemory, private val fromUs: Long, private val furthestUs: Long) {
    private var woundUs = 0.0
    private var played = 0L
    private var noise = 1
    private var hiss = 0f

    val woundBackUs: Long get() = woundUs.toLong()
    val atStart: Boolean get() = woundUs >= furthestUs

    /** Fills [out] with left and right samples at [rate]. */
    fun fill(out: ShortArray, rate: Int) {
        for (frame in 0 until out.size / 2) {
            val speed = windSpeed(played * 1_000L / rate)
            val stepUs = speed * 1_000_000.0 / rate
            val atUs = fromUs - woundUs.toLong()
            // Averaging what is passed over keeps the speed-up from turning into harsh noise.
            val parts = speed.roundToInt().coerceAtLeast(1)
            val volume = windVolume(speed) * (played / (rate * 0.04f)).coerceAtMost(1f)
            noise = noise * 1_103_515_245 + 12_345
            hiss += ((noise shr 16) / 32_768f - hiss) * 0.18f
            val tape = if (atStart) 0f else hiss * 240f * speed
            for (channel in 0..1) {
                var sum = 0
                for (part in 0 until parts) sum += memory.at(atUs - (stepUs * part / parts).toLong(), channel)
                val music = if (atStart) 0f else sum.toFloat() / parts
                out[frame * 2 + channel] = (music * volume + tape).roundToInt().coerceIn(-32_768, 32_767).toShort()
            }
            if (!atStart) woundUs = (woundUs + stepUs).coerceAtMost(furthestUs.toDouble())
            played++
        }
    }
}
