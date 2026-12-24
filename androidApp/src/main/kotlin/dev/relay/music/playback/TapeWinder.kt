package dev.relay.music.playback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.relay.music.player.HoldPoint
import kotlin.concurrent.thread

/**
 * Winds the song like a tape while an arrow is held. Forward, the player itself runs faster and
 * higher. Backward, the last minute of sound is played in reverse, and the song is moved once, on
 * release. Either way it gathers speed, and the music comes back in softly where it was let go.
 * Every call belongs on the main thread.
 */
@UnstableApi
internal class TapeWinder(
    private val player: ExoPlayer,
    private val handler: Handler,
    private val tap: () -> SoundTap?,
    private val normalSpeed: () -> Float,
    private val setVolume: (Float) -> Unit,
) {
    private var direction: HoldPoint? = null
    private var wasPlaying = false
    private var startedAtMs = 0L
    private var fromMs = 0L
    private var rewind: Rewind? = null
    val winding: Boolean get() = direction != null

    fun wind(to: HoldPoint?) {
        if (to == direction) return
        if (direction != null) stop()
        if (to != null && player.currentMediaItem != null) start(to)
    }

    private fun start(to: HoldPoint) {
        handler.removeCallbacks(settle)
        direction = to
        wasPlaying = player.playWhenReady
        startedAtMs = SystemClock.elapsedRealtime()
        fromMs = player.currentPosition
        if (to == HoldPoint.WIND_FORWARD) {
            LivePlayback.wound = WindPlace(wasPlaying, null)
            speedUp()
            // What was already queued for the speaker would play on at the old speed for half a second.
            player.seekTo(fromMs)
            player.play()
        } else {
            LivePlayback.wound = WindPlace(wasPlaying, fromMs)
            val source = tap()
            val heardUs = source?.heardUs ?: 0
            player.pause()
            rewind = Rewind(source, heardUs, fromMs, player.audioSessionId).also { it.start() }
        }
        handler.postDelayed(tick, TICK_MS)
    }

    private val tick = object : Runnable {
        override fun run() {
            if (direction == HoldPoint.WIND_FORWARD) speedUp() else rewind?.let { LivePlayback.wound = WindPlace(wasPlaying, fromMs - it.woundBackMs) }
            handler.postDelayed(this, if (direction == HoldPoint.WIND_FORWARD) SPEED_STEP_MS else TICK_MS)
        }
    }

    private fun speedUp() {
        val speed = windSpeed(SystemClock.elapsedRealtime() - startedAtMs)
        if (player.playbackParameters.speed != speed) player.playbackParameters = PlaybackParameters(speed, speed)
        setVolume(windVolume(speed))
    }

    private fun stop() {
        handler.removeCallbacks(tick)
        val back = rewind
        val target = if (back != null) (fromMs - back.woundBackMs).coerceAtLeast(0) else player.currentPosition
        back?.stop()
        rewind = null
        direction = null
        setVolume(0f)
        LivePlayback.wound = WindPlace(wasPlaying, target)
        player.playbackParameters = PlaybackParameters(normalSpeed())
        player.seekTo(target)
        player.playWhenReady = wasPlaying
        settledSteps = 0
        handler.post(settle)
    }

    private var settledSteps = 0
    private val settle = object : Runnable {
        override fun run() {
            settledSteps++
            setVolume(settledSteps / SETTLE_STEPS.toFloat())
            if (settledSteps < SETTLE_STEPS) handler.postDelayed(this, TICK_MS) else LivePlayback.wound = null
        }
    }

    /** The song changed or the service ends: nothing is moved any more. */
    fun abandon() {
        if (direction == null) return
        handler.removeCallbacks(tick)
        rewind?.stop()
        rewind = null
        direction = null
        player.playbackParameters = PlaybackParameters(normalSpeed())
        player.playWhenReady = wasPlaying
        setVolume(1f)
        LivePlayback.wound = null
    }

    private class Rewind(private val source: SoundTap?, heardUs: Long, fromMs: Long, private val session: Int) {
        private val rate = source?.read { it.rate }?.takeIf { it > 0 } ?: 22_050
        private val tape = source?.read { TapeRewind(it, heardUs, fromMs * 1_000) } ?: TapeRewind(SoundMemory(), 0, fromMs * 1_000)
        @Volatile private var running = true
        @Volatile var woundBackMs = 0L
            private set

        fun start() {
            thread(name = "relay-rewind", priority = Thread.MAX_PRIORITY) {
                runCatching { play() }
            }
        }

        fun stop() {
            running = false
        }

        private fun play() {
            val chunk = ShortArray(rate / 50 * 2)
            val needed = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
                )
                .setBufferSizeInBytes(maxOf(needed, chunk.size * 2 * 2))
                .setSessionId(session)
                .build()
            try {
                track.play()
                while (running) {
                    if (source != null) source.read { tape.fill(chunk, rate) } else tape.fill(chunk, rate)
                    woundBackMs = tape.woundBackUs / 1_000
                    if (track.write(chunk, 0, chunk.size) < 0) return
                }
                track.setVolume(0f)
            } finally {
                track.release()
            }
        }
    }

    private companion object {
        const val TICK_MS = 30L
        const val SPEED_STEP_MS = 160L
        const val SETTLE_STEPS = 7
    }
}
