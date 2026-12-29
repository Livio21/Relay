package dev.relay.music.host

import dev.relay.music.model.Track
import dev.relay.music.playback.PlaybackState
import dev.relay.music.playback.PlayerEngine
import dev.relay.music.playback.RepeatMode
import dev.relay.music.playback.SoundMemory
import dev.relay.music.wallpaper.WallpaperAudioFrame
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** One song at a time, from a file on this device. Its functions may be called from any thread. */
interface LocalAudio : AutoCloseable {
    /** Opens the song at a file URI, and answers false when it can't. */
    fun load(uri: String): Boolean
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun positionMs(): Long
    fun durationMs(): Long
    fun setPlaybackSpeed(speed: Float)
    fun ended(): Boolean = durationMs() > 0 && positionMs() >= durationMs()

    /** From 0 to 1, for Relay alone; the device's own volume stays as it is. */
    fun setVolume(volume: Float) = Unit

    /** Frames per second of what [latestSound] gives. */
    val soundRate: Int get() = 0

    /** Fills [frames] with the newest sound, left and right in turn, and answers how many frames there have been in all. */
    fun latestSound(frames: ShortArray): Long = 0
}

/** Plays a queue of songs that are files on this device, one after the other. */
class LocalPlayerEngine(audioFactory: () -> LocalAudio) : PlayerEngine {
    private val audio: LocalAudio?
    private val lock = newLock()
    private var loaded = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutableState: MutableStateFlow<PlaybackState>
    override val state: StateFlow<PlaybackState>
        get() = mutableState

    private val soundLock = newLock()
    private val sound = SoundMemory(seconds = 2)
    private val newestSound = ShortArray(SOUND_FRAMES * 2)
    private var soundTotal = 0L

    /** Lets the song that is on finish, then stops there. */
    @Volatile
    var stopAfterSong = false

    /** Counts every time a song starts from a file, so a song on repeat counts as a new play. */
    @Volatile
    var songsStarted = 0
        private set

    init {
        val audioResult = runCatching(audioFactory)
        audio = audioResult.getOrNull()
        mutableState = MutableStateFlow(
            PlaybackState(error = audioResult.exceptionOrNull()?.usefulMessage()?.let { "Sound is unavailable: $it" }),
        )
        scope.launch {
            while (true) {
                delay(POLL_MS)
                pollPlayback()
            }
        }
    }

    override fun setQueue(tracks: List<Track>, startIndex: Int, playWhenReady: Boolean, startPositionMs: Long): Unit = lock.holding {
        val previous = mutableState.value
        if (tracks.isEmpty() || startIndex !in tracks.indices) {
            loaded = false
            audio?.pause()
            mutableState.value = PlaybackState(repeatMode = previous.repeatMode, shuffleEnabled = previous.shuffleEnabled)
            return
        }
        val backend = audio ?: run {
            mutableState.value = previous.copy(error = previous.error ?: "Sound is unavailable.")
            return
        }
        val track = tracks[startIndex]
        loaded = backend.load(track.playbackUri)
        if (!loaded) {
            backend.pause()
            mutableState.value = previous.copy(
                queue = tracks,
                currentIndex = startIndex,
                isPlaying = false,
                positionMs = 0,
                durationMs = 0,
                bufferedPositionMs = 0,
                error = "Could not open ${track.title.ifBlank { "this song" }}.",
            )
            return
        }
        songsStarted++
        val duration = backend.durationMs().coerceAtLeast(0)
        val position = startPositionMs.coerceIn(0, duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
        backend.seekTo(position)
        if (playWhenReady) backend.play() else backend.pause()
        mutableState.value = previous.copy(
            queue = tracks,
            currentIndex = startIndex,
            isPlaying = playWhenReady,
            positionMs = position,
            durationMs = duration,
            bufferedPositionMs = duration,
            error = null,
        )
    }

    /** The queue around the song that is on, which plays on without a gap. */
    fun rearrangeQueue(tracks: List<Track>, currentIndex: Int): Unit = lock.holding {
        val current = mutableState.value
        val same = current.currentTrack?.playbackUri
        if (loaded && same != null && tracks.getOrNull(currentIndex)?.playbackUri == same) {
            mutableState.value = current.copy(queue = tracks, currentIndex = currentIndex)
        } else {
            setQueue(tracks, currentIndex, playWhenReady = current.isPlaying)
        }
    }

    override fun play(): Unit = lock.holding {
        if (mutableState.value.currentTrack == null || audio == null) return
        if (!loaded) return setQueue(mutableState.value.queue, mutableState.value.currentIndex, playWhenReady = true)
        if (mutableState.value.durationMs > 0 && mutableState.value.positionMs >= mutableState.value.durationMs) {
            audio.seekTo(0)
        }
        audio.play()
        mutableState.value = mutableState.value.copy(isPlaying = true, positionMs = audio.positionMs())
    }

    override fun pause(): Unit = lock.holding {
        audio?.pause()
        mutableState.value = mutableState.value.copy(isPlaying = false, positionMs = audio?.positionMs() ?: 0)
    }

    override fun seekTo(positionMs: Long): Unit = lock.holding {
        val state = mutableState.value
        if (state.currentTrack == null || audio == null) return
        val position = positionMs.coerceIn(0, state.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE)
        audio.seekTo(position)
        mutableState.value = state.copy(positionMs = position)
    }

    override fun seekToIndex(index: Int): Unit = lock.holding {
        val current = mutableState.value
        if (index in current.queue.indices) setQueue(current.queue, index, playWhenReady = current.isPlaying)
    }

    override fun skipNext() = move(1)
    override fun skipPrevious() = move(-1)

    override fun setRepeatMode(mode: RepeatMode): Unit = lock.holding {
        mutableState.value = mutableState.value.copy(repeatMode = mode)
    }

    override fun setShuffleEnabled(enabled: Boolean): Unit = lock.holding {
        mutableState.value = mutableState.value.copy(shuffleEnabled = enabled)
    }

    override fun setPlaybackSpeed(speed: Float): Unit = lock.holding {
        audio?.setPlaybackSpeed(speed)
    }

    fun setVolume(percent: Int) {
        audio?.setVolume(percent / 100f)
    }

    /** Where the song is now. The state only tells where it was when something last changed. */
    fun livePositionMs(): Long = audio?.positionMs() ?: 0

    /** What is sounding now, for the pictures of the music. */
    fun soundFrame(): WallpaperAudioFrame {
        val backend = audio?.takeIf { mutableState.value.isPlaying } ?: return WallpaperAudioFrame.Silent
        soundLock.holding {
            val rate = backend.soundRate
            val total = backend.latestSound(newestSound)
            if (rate == 0 || total == 0L) return WallpaperAudioFrame.Silent
            val added = (total - soundTotal).coerceIn(0, SOUND_FRAMES.toLong()).toInt()
            val first = SOUND_FRAMES - added
            sound.add((total - added) * 1_000_000 / rate, added, 2, rate) { frame, channel ->
                newestSound[(first + frame) * 2 + channel].toInt()
            }
            soundTotal = total
            return sound.frameAt(sound.endUs - 1_000)
        }
    }

    override fun release(): Unit = lock.holding {
        scope.cancel()
        audio?.close()
    }

    fun pollPlayback(): Unit = lock.holding {
        val backend = audio ?: return
        val current = mutableState.value
        if (!current.isPlaying || current.currentTrack == null) return
        if (!backend.ended()) return
        val target = completionTarget(current.currentIndex, current.queue.size, current.repeatMode)
        if (target == null || stopAfterSong) {
            stopAfterSong = false
            backend.pause()
            mutableState.value = current.copy(isPlaying = false, positionMs = current.durationMs)
            return
        }
        // A song that can't be opened is passed over, once around the queue at most.
        var next: Int? = target
        repeat(current.queue.size) {
            setQueue(current.queue, next ?: return, playWhenReady = true)
            if (loaded) return
            next = completionTarget(mutableState.value.currentIndex, current.queue.size, current.repeatMode)
        }
    }

    private fun move(delta: Int): Unit = lock.holding {
        val current = mutableState.value
        val target = manualMoveTarget(current.currentIndex, current.queue.size, delta, current.repeatMode == RepeatMode.ALL) ?: return
        setQueue(current.queue, target, playWhenReady = current.isPlaying)
    }
}

fun completionTarget(currentIndex: Int, queueSize: Int, repeatMode: RepeatMode): Int? = when {
    currentIndex !in 0 until queueSize -> null
    repeatMode == RepeatMode.ONE -> currentIndex
    currentIndex + 1 < queueSize -> currentIndex + 1
    repeatMode == RepeatMode.ALL -> 0
    else -> null
}

fun manualMoveTarget(currentIndex: Int, queueSize: Int, delta: Int, wrap: Boolean): Int? {
    if (currentIndex !in 0 until queueSize || queueSize == 0) return null
    val target = currentIndex + delta
    if (target in 0 until queueSize) return target
    if (!wrap) return null
    return ((target % queueSize) + queueSize) % queueSize
}

private fun Throwable.usefulMessage(): String =
    generateSequence(this) { it.cause }.mapNotNull { it.message?.takeIf(String::isNotBlank) }.firstOrNull()
        ?: this::class.simpleName.orEmpty().ifBlank { "unknown native audio error" }

/** How soon the next song follows after one ends. */
private const val POLL_MS = 50L
private const val SOUND_FRAMES = 8_192
