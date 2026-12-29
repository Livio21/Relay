@file:OptIn(ExperimentalForeignApi::class)

package dev.relay.music.phone

import dev.relay.music.host.LocalAudio
import dev.relay.music.host.holding
import dev.relay.music.host.newLock
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ShortVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive
import platform.Foundation.NSURL

/** Relay's sound code in C (audio/relay_audio.h), handed over by the app's Swift part. */
interface SoundOutput {
    fun load(path: String): Boolean
    /** False when the iPhone doesn't let Relay sound now, as during a call. */
    fun playSound(): Boolean
    fun pause()
    fun seek(ms: Long)
    fun position(): Long
    fun duration(): Long
    fun ended(): Boolean
    fun speed(speed: Float)
    fun soundRate(): Int
    fun sound(into: CPointer<ShortVar>, frames: Int): Long
    fun close()
}

/** [onRefused] is called when a song should play and the iPhone doesn't allow it. */
internal class PhoneAudio(private val output: SoundOutput, private val onRefused: () -> Unit) : LocalAudio {
    private val lock = newLock()
    private var open = true

    private inline fun <T> ifOpen(otherwise: T, use: SoundOutput.() -> T): T = lock.holding { if (open) output.use() else otherwise }

    override fun load(uri: String): Boolean = NSURL.URLWithString(uri)?.path?.let { ifOpen(false) { load(it) } } ?: false

    override fun play() {
        // Playback is the kind of sound that goes on with the screen locked and the silent switch on.
        val session = AVAudioSession.sharedInstance()
        val allowed = session.setCategory(AVAudioSessionCategoryPlayback, error = null) && session.setActive(true, error = null)
        if (!allowed || !ifOpen(false) { playSound() }) onRefused()
    }

    override fun pause() = ifOpen(Unit) { pause() }
    override fun seekTo(positionMs: Long) = ifOpen(Unit) { seek(positionMs.coerceAtLeast(0)) }
    override fun positionMs(): Long = ifOpen(0) { position() }
    override fun durationMs(): Long = ifOpen(0) { duration() }
    override fun ended(): Boolean = ifOpen(false) { ended() }
    override fun setPlaybackSpeed(speed: Float) = ifOpen(Unit) { speed(speed.coerceIn(0.5f, 2f)) }
    override val soundRate: Int get() = ifOpen(0) { soundRate() }
    override fun latestSound(frames: ShortArray): Long =
        frames.usePinned { pinned -> ifOpen(0) { sound(pinned.addressOf(0), frames.size / 2) } }

    override fun close() = ifOpen(Unit) {
        open = false
        close()
    }
}
