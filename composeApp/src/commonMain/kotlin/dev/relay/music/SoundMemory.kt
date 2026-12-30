package dev.relay.music

import androidx.compose.ui.graphics.ImageBitmap
import dev.relay.music.ui.greyPicture
import dev.relay.music.wallpaper.VISUALIZER_BANDS
import dev.relay.music.wallpaper.WallpaperAudioFrame
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * What a visualizer needs to know about the music beyond this moment: every band measured against
 * how loud the song has been, the last two seconds of them, their peaks and the beats. Quiet and
 * loud songs move the picture about the same.
 */
internal class SoundMemory(seed: Int = 7) {
    val levels = FloatArray(VISUALIZER_BANDS)
    val peaks = FloatArray(VISUALIZER_BANDS)
    /** How loud it has been over the last second or so. */
    var energy = 0f; private set
    /** 1 when a beat starts, and gone after about half a second. */
    var kick = 0f; private set
    /** The last few beats: where across, where up, how long ago in seconds and how strong. */
    val bursts = FloatArray(BURSTS * 4) { if (it % 4 == 2) LONG_AGO else 0f }
    /** How far it is to the next row of the history, from 0 to 1. */
    val rowPart: Float get() = sinceRow / ROW_SECONDS

    private val random = Random(seed)
    private val rows = IntArray(SOUND_SIDE * SOUND_SIDE) { OPAQUE }
    private var loudest = LEAST_LOUD
    private var sinceRow = 0f
    private var sinceSound = LONG_AGO
    private var sinceBeat = LONG_AGO
    private var averageBass = 0f
    private var quietestBass = 1f
    private var nextBurst = 0

    /** Moves on by [seconds]. Returns false once nothing of the sound is left. [reaction] and [beat] are 1 for the usual strength. */
    fun step(bands: FloatArray, seconds: Float, reaction: Float = 1f, beat: Float = 1f): Boolean {
        loudest = maxOf(bands.maxOrNull() ?: 0f, loudest - LOUDEST_FALL * seconds, LEAST_LOUD)
        var most = 0f
        for (index in levels.indices) {
            val heard = bands.getOrElse(index) { 0f }.coerceIn(0f, 1f)
            // The floor fades out, so that silence is nothing at all.
            val part = ((heard - loudest + REACH) / REACH).coerceIn(0f, 1f).pow(1.25f) * min(1f, heard * 10f)
            val aim = min(1.2f, part * reaction)
            levels[index] += (aim - levels[index]) * (1f - exp(-seconds / if (aim > levels[index]) RISE else FALL))
            if (levels[index] < 0.002f && aim == 0f) levels[index] = 0f
            peaks[index] = maxOf(levels[index], peaks[index] - PEAK_FALL * seconds)
            most = maxOf(most, peaks[index])
        }
        energy += (min(1f, 1.5f * levels.average().toFloat()) - energy) * min(1f, 3f * seconds)
        if (energy < 0.002f && most == 0f) energy = 0f
        findBeat(seconds, beat)
        for (burst in 0 until BURSTS) bursts[burst * 4 + 2] = min(LONG_AGO, bursts[burst * 4 + 2] + seconds)

        sinceRow += seconds
        // After a long pause between two drawings there is nothing to remember.
        repeat(min(HISTORY, (sinceRow / ROW_SECONDS).toInt())) {
            rows.copyInto(rows, SOUND_SIDE * 2, SOUND_SIDE, SOUND_SIDE * HISTORY)
            writeRow(1) { across -> across.of(levels) }
        }
        sinceRow %= ROW_SECONDS
        sinceSound = if (most > 0f || energy > 0f || kick > 0f) 0f else min(LONG_AGO, sinceSound + seconds)
        return sinceSound < HISTORY * ROW_SECONDS + 0.1f
    }

    private fun findBeat(seconds: Float, beat: Float) {
        val bass = (0 until 5).sumOf { levels[it].toDouble() }.toFloat() / 5f
        averageBass += (bass - averageBass) * min(1f, 1.8f * seconds)
        quietestBass = min(quietestBass, bass)
        kick *= exp(-seconds / 0.2f)
        if (kick < 0.004f) kick = 0f
        sinceBeat = min(LONG_AGO, sinceBeat + seconds)
        val rise = bass - quietestBass
        if (rise < 0.1f || bass < 0.25f || bass < averageBass || sinceBeat < 0.28f) return
        quietestBass = bass
        sinceBeat = 0f
        val strength = (rise / 0.4f).coerceIn(0.3f, 1f) * beat
        if (strength <= 0f) return
        kick = maxOf(kick, min(1.4f, strength))
        val turn = random.nextFloat() * 6.28318f
        val away = random.nextFloat() * 0.55f
        bursts[nextBurst * 4] = cos(turn) * away
        bursts[nextBurst * 4 + 1] = sin(turn) * away * 1.5f
        bursts[nextBurst * 4 + 2] = 0f
        bursts[nextBurst * 4 + 3] = min(1.2f, strength)
        nextBurst = (nextBurst + 1) % BURSTS
    }

    /**
     * Everything with a place across as one small grey picture, because a shader can look up any
     * place in a picture but not in its numbers. The newest sound is at the top, then the history,
     * and the last two rows are the wave and the peaks.
     */
    fun picture(wave: FloatArray): ImageBitmap {
        writeRow(0) { it.of(levels) }
        writeRow(HISTORY) { it.of(wave) * 0.5f + 0.5f }
        writeRow(HISTORY + 1) { it.of(peaks) }
        return greyPicture(rows, SOUND_SIDE)
    }

    private inline fun writeRow(row: Int, value: (Float) -> Float) {
        for (column in 0 until SOUND_SIDE) {
            val grey = (value((column + 0.5f) / SOUND_SIDE) * 255f + 0.5f).toInt().coerceIn(0, 255)
            rows[row * SOUND_SIDE + column] = OPAQUE or grey * 0x010101
        }
    }

    /** The value this far across, in between two when it falls there. */
    private fun Float.of(values: FloatArray): Float {
        val at = (this * values.size - 0.5f).coerceIn(0f, values.size - 1f)
        val index = at.toInt()
        return values[index] + (values[min(index + 1, values.size - 1)] - values[index]) * (at - index)
    }

    internal companion object {
        const val SOUND_SIDE = 64
        const val HISTORY = 62
        const val BURSTS = 4
        const val LONG_AGO = 9f
        private const val OPAQUE = 0xFF shl 24
        private const val ROW_SECONDS = 1f / 30f
        private const val RISE = 0.014f
        private const val FALL = 0.2f
        private const val PEAK_FALL = 0.35f
        /** Bands come as 0 to 1 over 38 dB. The picture shows the loudest 36 dB of the song. */
        private const val REACH = 36f / 38f
        private const val LOUDEST_FALL = 1.6f / 38f
        private const val LEAST_LOUD = 0.35f
    }
}

/** How coarse a visualizer is drawn: it gets coarser when the pictures come too slowly, and stays that way until it is opened again. */
internal class DrawingPace(private val finest: Int, private val coarsest: Int) {
    var scale = finest; private set
    private var late = 0f

    /** [tookMs] since the last picture, where [wantedMs] was meant. Returns true when the scale changed. */
    fun drew(tookMs: Long, wantedMs: Long): Boolean {
        // One long wait is something else, like a page opening. Only many in a row count.
        late += ((if (tookMs > wantedMs * 1.6f) 1f else 0f) - late) * 0.05f
        if (late < 0.6f || scale >= coarsest) return false
        late = 0f
        scale++
        return true
    }
}
