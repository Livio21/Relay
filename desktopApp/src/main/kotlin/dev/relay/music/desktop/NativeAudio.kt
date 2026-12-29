package dev.relay.music.desktop

import dev.relay.music.host.LocalAudio
import java.io.File
import java.net.URI

internal class NativeAudio : LocalAudio {
    private var handle = create().also { check(it != 0L) { "Could not open an audio device." } }

    @Synchronized override fun load(uri: String): Boolean {
        val file = runCatching { File(URI(uri)) }.getOrNull()?.takeIf(File::isFile) ?: return false
        return handle != 0L && load(handle, file.path.toByteArray() + 0)
    }

    @Synchronized override fun play() { if (handle != 0L) play(handle) }
    @Synchronized override fun pause() { if (handle != 0L) pause(handle) }
    @Synchronized override fun seekTo(positionMs: Long) { if (handle != 0L) seek(handle, positionMs.coerceAtLeast(0)) }
    @Synchronized override fun positionMs(): Long = if (handle == 0L) 0 else position(handle)
    @Synchronized override fun durationMs(): Long = if (handle == 0L) 0 else duration(handle)
    @Synchronized override fun ended(): Boolean = handle != 0L && ended(handle)
    @Synchronized override fun setPlaybackSpeed(speed: Float) { if (handle != 0L) speed(handle, speed.coerceIn(0.5f, 2f)) }
    @Synchronized override fun setVolume(volume: Float) { if (handle != 0L) volume(handle, volume.coerceIn(0f, 1f)) }
    override val soundRate: Int @Synchronized get() = if (handle == 0L) 0 else soundRate(handle)
    @Synchronized override fun latestSound(frames: ShortArray): Long = if (handle == 0L) 0 else sound(handle, frames)
    @Synchronized override fun close() { if (handle != 0L) destroy(handle); handle = 0L }

    private external fun create(): Long
    private external fun destroy(handle: Long)
    private external fun load(handle: Long, path: ByteArray): Boolean
    private external fun play(handle: Long)
    private external fun pause(handle: Long)
    private external fun seek(handle: Long, positionMs: Long)
    private external fun position(handle: Long): Long
    private external fun duration(handle: Long): Long
    private external fun ended(handle: Long): Boolean
    private external fun speed(handle: Long, speed: Float)
    private external fun volume(handle: Long, volume: Float)
    private external fun soundRate(handle: Long): Int
    private external fun sound(handle: Long, frames: ShortArray): Long

    companion object {
        init {
            val name = System.mapLibraryName("relay_audio")
            val library = NativeAudio::class.java.getResourceAsStream("/native/$name")
                ?: error("Relay's audio library is missing.")
            val temporary = File.createTempFile("relay_audio", name).apply { deleteOnExit() }
            library.use { input -> temporary.outputStream().use(input::copyTo) }
            System.load(temporary.absolutePath)
        }
    }
}
