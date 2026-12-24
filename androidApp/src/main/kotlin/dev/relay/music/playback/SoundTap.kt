package dev.relay.music.playback

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import dev.relay.music.wallpaper.WallpaperAudioFrame
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Stands between the player and the speaker and remembers the last minute of sound with its time.
 * Nothing in the sound changes, and because Relay reads its own output no microphone access is needed.
 */
@UnstableApi
internal class SoundTap(sink: AudioSink) : ForwardingAudioSink(sink) {
    private val memory = SoundMemory()
    private var format: Format? = null
    private var lastTimeUs = C.TIME_UNSET
    @Volatile private var heard = Heard(0, 0)

    private class Heard(val timeUs: Long, val atMs: Long)

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        format = inputFormat.takeIf { it.sampleMimeType == MimeTypes.AUDIO_RAW && sampleReader(it.pcmEncoding) != null }
        super.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        // A buffer that did not fit yet is offered again, and must be remembered only once.
        if (presentationTimeUs != lastTimeUs) {
            lastTimeUs = presentationTimeUs
            format?.let { remember(buffer, presentationTimeUs, it) }
        }
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long = super.getCurrentPositionUs(sourceEnded).also {
        if (it != AudioSink.CURRENT_POSITION_NOT_SET) heard = Heard(it, SystemClock.elapsedRealtime())
    }

    override fun flush() {
        lastTimeUs = C.TIME_UNSET
        super.flush()
    }

    /** Another song starts at the same times, so nothing of the last one may stay. */
    fun forget() = synchronized(memory) { memory.clear() }

    val heardUs: Long get() = heard.timeUs

    /** Where the wound tape is while it sounds in the player's place. */
    @Volatile var woundUs: Long? = null

    fun <T> read(block: (SoundMemory) -> T): T = synchronized(memory) { block(memory) }

    fun frameNow(): WallpaperAudioFrame {
        woundUs?.let { at -> return read { it.frameAt(at) } }
        val last = heard
        val sinceMs = (SystemClock.elapsedRealtime() - last.atMs).coerceIn(0, 100)
        return read { it.frameAt(last.timeUs + sinceMs * 1_000) }
    }

    private fun remember(buffer: ByteBuffer, timeUs: Long, format: Format) {
        val read = sampleReader(format.pcmEncoding) ?: return
        val sampleBytes = when (format.pcmEncoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            else -> 4
        }
        val start = buffer.position()
        val frameBytes = sampleBytes * format.channelCount
        val data = buffer.duplicate().order(ByteOrder.nativeOrder())
        synchronized(memory) {
            memory.add(timeUs, buffer.remaining() / frameBytes, format.channelCount, format.sampleRate) { frame, channel ->
                read(data, start + frame * frameBytes + channel * sampleBytes)
            }
        }
    }

    /** Reads one sample as 16 bits, or null for sound that is not plain samples. */
    private fun sampleReader(encoding: Int): ((ByteBuffer, Int) -> Int)? = when (encoding) {
        C.ENCODING_PCM_16BIT -> { data, at -> data.getShort(at).toInt() }
        C.ENCODING_PCM_24BIT -> { data, at -> (data.get(at + 2).toInt() shl 8) or (data.get(at + 1).toInt() and 0xFF) }
        C.ENCODING_PCM_32BIT -> { data, at -> data.getInt(at) shr 16 }
        C.ENCODING_PCM_FLOAT -> { data, at -> (data.getFloat(at) * 32_767f).toInt().coerceIn(-32_768, 32_767) }
        else -> null
    }
}

/** Builds the player's usual sound output with a [SoundTap] in front of it. */
@UnstableApi
internal class TappedRenderersFactory(context: Context, private val onTap: (SoundTap) -> Unit) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink? =
        super.buildAudioSink(context, enableFloatOutput, enableAudioOutputPlaybackParams)?.let { SoundTap(it).also(onTap) }
}
