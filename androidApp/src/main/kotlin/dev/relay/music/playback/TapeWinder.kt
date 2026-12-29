package dev.relay.music.playback

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import dev.relay.music.player.HoldPoint
import kotlin.concurrent.thread

/**
 * Winds the song like a tape while an arrow is held. What is heard is a [TapeWind] of its own, from
 * the moment the hold takes until the music runs at its own speed again. The player is silent under
 * it: forward it rushes ahead only to read the song, and once the tape has settled it is moved to the
 * place the tape is about to reach and the two are blended. So nothing stops, jumps or clicks.
 * Every call belongs on the main thread.
 */
@UnstableApi
internal class TapeWinder(
    private val player: ExoPlayer,
    private val handler: Handler,
    private val tap: () -> SoundTap?,
    private val normalSpeed: () -> Float,
    private val setVolume: (Float) -> Unit,
    /** How loud the player plays this song, so the tape is no louder. */
    private val songVolume: () -> Float,
) {
    private enum class Stage { TAKE_OVER, WIND, SETTLE, MEET, BLEND }

    private var stage = Stage.TAKE_OVER
    private var deck: Deck? = null
    private var direction: HoldPoint? = null
    private var wasPlaying = false
    private var fromMs = 0L
    private var fromUs = 0L
    private var lastUs = 0L
    private var meetMs = 0L
    private var ticks = 0
    private var volume = 1f
    val winding: Boolean get() = deck != null

    fun wind(to: HoldPoint?) {
        if (to == direction) return
        direction = to
        if (to == null) {
            deck?.letGo()
            if (stage == Stage.TAKE_OVER || stage == Stage.WIND) enter(Stage.SETTLE)
            return
        }
        // Held again before the player was moved, the same tape simply turns around.
        val running = deck?.takeIf { stage == Stage.SETTLE }
        if (running != null) {
            running.hold(to)
            enter(Stage.WIND)
            run(to)
        } else {
            finish()
            direction = to
            start(to)
        }
    }

    private fun start(to: HoldPoint) {
        val source = tap()
        if (source == null || player.currentMediaItem == null) {
            direction = null
            return
        }
        wasPlaying = player.playWhenReady
        fromMs = player.currentPosition
        fromUs = source.heardUs
        val length = player.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE / 4_000
        lastUs = fromUs + (length - fromMs - END_MS).coerceAtLeast(0) * 1_000
        deck = Deck(source, fromUs, fromUs - fromMs * 1_000, lastUs, if (wasPlaying) normalSpeed() else 0f, player.audioSessionId, songVolume())
            .also { it.hold(to); it.start() }
        report()
        enter(Stage.TAKE_OVER)
        handler.post(tick)
    }

    private fun enter(next: Stage) {
        stage = next
        ticks = 0
    }

    private fun mix(level: Float) {
        volume = level.coerceIn(0f, 1f)
        setVolume(volume)
    }

    /** Sets the silent player to work for the tape: ahead of it when winding forward, else resting. */
    private fun run(to: HoldPoint) {
        if (to == HoldPoint.WIND_FORWARD) {
            player.playbackParameters = PlaybackParameters(TapeWind.WIND_TOP)
            player.play()
        } else {
            player.pause()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val deck = deck ?: return
            ticks++
            when (stage) {
                Stage.TAKE_OVER -> if (deck.sounding || ticks > PATIENCE) {
                    mix(volume - BLEND_STEP)
                    if (volume == 0f) {
                        enter(Stage.WIND)
                        direction?.let(::run)
                    }
                }
                Stage.WIND -> if (player.playWhenReady && deck.readToUs >= lastUs) player.pause()
                Stage.SETTLE -> {
                    if (volume > 0f) mix(volume - BLEND_STEP)
                    else if (player.playWhenReady && (deck.leadUs > ENOUGH_US || deck.readToUs >= lastUs)) player.pause()
                    if (deck.settled && volume == 0f) meet(deck)
                }
                Stage.MEET -> {
                    val near = placeMs(deck) >= meetMs - START_MS
                    if (near && player.playbackState == Player.STATE_READY && !player.playWhenReady) player.play()
                    if (player.isPlaying && player.currentPosition > meetMs || ticks > MEET_PATIENCE) {
                        player.play()
                        enter(Stage.BLEND)
                    }
                }
                Stage.BLEND -> {
                    mix(volume + BLEND_STEP)
                    deck.level = (1f - volume) * songVolume()
                    if (volume == 1f) return finish()
                }
            }
            report()
            handler.postDelayed(this, TICK_MS)
        }
    }

    private fun meet(deck: Deck) {
        deck.keepOwnSound()
        player.pause()
        player.playbackParameters = PlaybackParameters(normalSpeed())
        meetMs = placeMs(deck) + if (wasPlaying) (AHEAD_MS * normalSpeed()).toLong() else 0L
        player.seekTo(meetMs)
        if (wasPlaying) enter(Stage.MEET) else finish()
    }

    private fun placeMs(deck: Deck) = (fromMs + (deck.placeUs - fromUs) / 1_000).coerceAtLeast(0)

    private fun report() {
        val deck = deck ?: return
        LivePlayback.wound = WindPlace(wasPlaying, placeMs(deck), deck.speed)
        tap()?.woundUs = if (stage.ordinal < Stage.MEET.ordinal) deck.placeUs else null
    }

    private fun finish() {
        handler.removeCallbacks(tick)
        deck?.stop()
        deck = null
        direction = null
        tap()?.woundUs = null
        LivePlayback.wound = null
        mix(1f)
    }

    /** The song changed or the service ends: nothing is moved any more. With [silent] the music doesn't go on either. */
    fun abandon(silent: Boolean = false) {
        if (deck == null) return
        finish()
        player.playbackParameters = PlaybackParameters(normalSpeed())
        player.playWhenReady = wasPlaying && !silent
    }

    /** The tape on a speaker line of its own. */
    private class Deck(private val source: SoundTap, fromUs: Long, firstUs: Long, lastUs: Long, restSpeed: Float, private val session: Int, @Volatile var level: Float) {
        private val rate = source.read { it.rate }.takeIf { it > 0 } ?: 22_050
        private val tape = source.read { TapeWind(it, fromUs, firstUs, lastUs, restSpeed) }
        @Volatile private var running = true
        @Volatile var sounding = false
            private set

        val placeUs: Long get() = source.read { tape.placeUs }
        val speed: Float get() = source.read { tape.speed }
        val settled: Boolean get() = source.read { tape.settled }
        val readToUs: Long get() = source.read { it.endUs }
        val leadUs: Long get() = source.read { it.endUs - tape.placeUs }

        fun hold(to: HoldPoint) = source.read { tape.hold(to) }
        fun letGo() = source.read { tape.letGo() }
        fun keepOwnSound() = source.read { tape.keepOwnSound(OWN_SOUND_US) }

        fun start() {
            thread(name = "relay-tape", priority = Thread.MAX_PRIORITY) { runCatching { play() } }
        }

        fun stop() {
            running = false
        }

        private fun play() {
            val chunk = ShortArray(rate / 100 * 2)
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
                var heard = 1f
                while (running) {
                    source.read { tape.fill(chunk, rate) }
                    // The level glides within the chunk, so turning it down makes no steps.
                    val next = level
                    for (at in chunk.indices) chunk[at] = (chunk[at] * (heard + (next - heard) * at / chunk.size)).toInt().toShort()
                    heard = next
                    if (track.write(chunk, 0, chunk.size) < 0) return
                    if (track.playbackHeadPosition > 0) sounding = true
                }
                track.setVolume(0f)
            } finally {
                track.release()
            }
        }
    }

    private companion object {
        const val TICK_MS = 15L
        const val BLEND_STEP = 0.17f
        const val AHEAD_MS = 260L
        const val START_MS = 40L
        const val END_MS = 1_000L
        const val ENOUGH_US = 2_000_000L
        const val OWN_SOUND_US = 3_000_000L
        /** After so many ticks a line that reports nothing is taken as it is. */
        const val PATIENCE = 20
        const val MEET_PATIENCE = 170
    }
}
