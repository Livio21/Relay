package dev.relay.music.playback

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dev.relay.music.model.Track
import dev.relay.music.playback.PlaybackState
import dev.relay.music.playback.PlayerEngine
import dev.relay.music.playback.RepeatMode
import dev.relay.music.player.HoldPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executor

class AndroidPlayerEngine(context: Context) : PlayerEngine {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor(mainHandler::post)
    private val mutableState = MutableStateFlow(PlaybackState())
    private val controllerFuture = MediaController.Builder(
        appContext,
        SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java)),
    ).setListener(
        object : MediaController.Listener {
            override fun onDisconnected(controller: MediaController) {
                if (!released) {
                    mutableState.update {
                        it.copy(isPlaying = false, error = "Playback service disconnected.")
                    }
                }
            }
        },
    ).buildAsync()

    private var controller: MediaController? = null
    private var requestedQueue = emptyList<Track>()
    private var requestedIndex = -1
    private var requestedPositionMs = 0L
    private var restoreRequest: RestoreRequest? = null
    private var shouldPlay = false
    private var released = false

    override val state: StateFlow<PlaybackState> = mutableState.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish(player)
        }
    }

    private val positionTicker = object : Runnable {
        override fun run() {
            controller?.let(::publish)
            scheduleTicker(controller?.isPlaying == true)
        }
    }

    private fun scheduleTicker(playing: Boolean) {
        mainHandler.removeCallbacks(positionTicker)
        val winding = LivePlayback.wind.value != null || LivePlayback.wound != null
        if (playing || winding) mainHandler.postDelayed(positionTicker, if (winding) WINDING_REFRESH_MS else POSITION_REFRESH_MS)
    }

    /** Winds like a tape while an arrow is held; null lets go. */
    fun wind(direction: HoldPoint?) {
        if (controller?.currentMediaItem == null && direction != null) return
        LivePlayback.wind.value = direction
        scheduleTicker(true)
    }

    init {
        controllerFuture.addListener(
            {
                runCatching { controllerFuture.get() }
                    .onSuccess { connectedController ->
                        if (released) {
                            connectedController.release()
                        } else {
                            controller = connectedController
                            connectedController.addListener(playerListener)
                            if (requestedIndex in requestedQueue.indices) {
                                applyQueue(connectedController)
                            } else if (connectedController.mediaItemCount == 0) {
                                restoreRequest?.let { request ->
                                    setQueue(
                                        tracks = request.tracks,
                                        startIndex = request.startIndex,
                                        playWhenReady = false,
                                        startPositionMs = request.positionMs,
                                    )
                                }
                            } else {
                                adoptSessionQueue(connectedController)
                                publish(connectedController)
                            }
                        }
                    }
                    .onFailure {
                        if (!released) {
                            mutableState.update {
                                it.copy(error = "Could not connect to playback service.")
                            }
                        }
                    }
            },
            mainExecutor,
        )
    }

    override fun setQueue(
        tracks: List<Track>,
        startIndex: Int,
        playWhenReady: Boolean,
        startPositionMs: Long,
    ) {
        if (tracks.isEmpty()) {
            requestedQueue = emptyList()
            requestedIndex = -1
            requestedPositionMs = 0L
            shouldPlay = false
            controller?.apply {
                clearMediaItems()
                stop()
            }
            mutableState.value = PlaybackState(
                shuffleEnabled = mutableState.value.shuffleEnabled,
                repeatMode = mutableState.value.repeatMode,
            )
            rememberQueue()
            return
        }
        if (startIndex !in tracks.indices) {
            mutableState.update { it.copy(error = "The selected track is unavailable.") }
            return
        }

        LivePlayback.stoppedBecause = null
        requestedQueue = tracks.toList()
        requestedIndex = startIndex
        requestedPositionMs = startPositionMs.coerceAtLeast(0)
        restoreRequest = null
        shouldPlay = playWhenReady
        mutableState.value = PlaybackState(
            queue = requestedQueue,
            currentIndex = requestedIndex,
            isPlaying = playWhenReady,
            positionMs = requestedPositionMs,
            durationMs = requestedQueue[requestedIndex].durationMs ?: 0,
            shuffleEnabled = mutableState.value.shuffleEnabled,
            repeatMode = mutableState.value.repeatMode,
        )
        rememberQueue()
        controller?.let(::applyQueue)
    }

    override fun play() {
        shouldPlay = true
        controller?.playOrTryAgain()
    }

    override fun pause() {
        shouldPlay = false
        controller?.pause()
    }

    override fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0))
        mutableState.update { it.copy(positionMs = positionMs.coerceAtLeast(0)) }
    }

    override fun seekToIndex(index: Int) {
        if (index !in mutableState.value.queue.indices) return
        requestedIndex = index
        requestedPositionMs = 0
        controller?.seekTo(index, 0)
        controller?.leaveFailedSong()
        mutableState.update { it.copy(currentIndex = index, positionMs = 0) }
    }

    override fun skipNext() {
        controller?.seekToNextMediaItem()
        controller?.leaveFailedSong()
    }

    override fun skipPrevious() {
        controller?.seekToPreviousMediaItem()
        controller?.leaveFailedSong()
    }

    override fun setRepeatMode(mode: RepeatMode) {
        mutableState.update { it.copy(repeatMode = mode) }
        controller?.repeatMode = mode.forPlayer()
    }

    override fun setShuffleEnabled(enabled: Boolean) {
        // Relay orders the queue itself (MainActivity.setShuffleEnabled). ExoPlayer's own shuffle
        // would mix that order a second time, so only the flag changes here.
        mutableState.update { it.copy(shuffleEnabled = enabled) }
        rememberQueue()
    }

    override fun setPlaybackSpeed(speed: Float) {
        controller?.setPlaybackSpeed(speed.coerceIn(0.5f, 2f))
    }

    override fun release() {
        if (released) return
        released = true
        mainHandler.removeCallbacks(positionTicker)
        controller?.removeListener(playerListener)
        MediaController.releaseFuture(controllerFuture)
        controller = null
    }

    fun restoreQueueIfIdle(tracks: List<Track>, startIndex: Int, positionMs: Long) {
        if (tracks.isEmpty() || startIndex !in tracks.indices) return
        val request = RestoreRequest(tracks, startIndex, positionMs.coerceAtLeast(0))
        val connectedController = controller
        if (connectedController == null) {
            restoreRequest = request
        } else if (connectedController.mediaItemCount == 0 && requestedQueue.isEmpty()) {
            setQueue(request.tracks, request.startIndex, playWhenReady = false, startPositionMs = request.positionMs)
        }
    }

    /** Shows newer song details. Only the texts and covers change, so what is playing goes on untouched. */
    fun refreshMetadata(libraryTracks: List<Track>) {
        val before = requestedQueue
        val refreshed = before.withDetailsFrom(libraryTracks)
        if (refreshed == before) return
        requestedQueue = refreshed
        rememberQueue()
        mutableState.update { it.copy(queue = refreshed) }
        val connected = controller?.takeIf { it.mediaItemCount == refreshed.size } ?: return
        val changed = refreshed.indices.filterNot { refreshed[it].sameInSession(before[it]) }
        if (changed.isEmpty()) return
        if (changed.size <= SINGLE_UPDATES) {
            changed.forEach { connected.replaceMediaItem(it, refreshed[it].asMediaItem()) }
            return
        }
        val items = refreshed.map(Track::asMediaItem)
        val playing = connected.currentMediaItemIndex
        connected.replaceMediaItems(playing + 1, items.size, items.drop(playing + 1))
        connected.replaceMediaItems(0, playing, items.take(playing))
        if (playing in changed) connected.replaceMediaItem(playing, items[playing])
    }

    /** Rebuilds this engine's queue from the media session that outlived the activity. */
    private fun adoptSessionQueue(controller: MediaController) {
        if (requestedQueue.isNotEmpty() || controller.mediaItemCount == 0) return
        val known = lastQueue.takeIf { queue ->
            queue.size == controller.mediaItemCount && queue.indices.all { controller.getMediaItemAt(it).mediaId == queue[it].mediaId() }
        }
        val adopted = known ?: (0 until controller.mediaItemCount).mapNotNull { index ->
            controller.getMediaItemAt(index).asTrack()
        }
        if (adopted.size != controller.mediaItemCount) return
        requestedQueue = adopted
        requestedIndex = controller.currentMediaItemIndex.coerceIn(0, adopted.lastIndex)
        requestedPositionMs = controller.currentPosition.coerceAtLeast(0)
        mutableState.value = PlaybackState(
            queue = adopted,
            currentIndex = requestedIndex,
            isPlaying = controller.isPlayingOrAboutTo(),
            positionMs = requestedPositionMs,
            durationMs = adopted[requestedIndex].durationMs ?: 0,
            shuffleEnabled = mutableState.value.shuffleEnabled || known != null && lastShuffle,
        )
        rememberQueue()
    }

    /** Kept with the process: the session gives back its songs without the addresses they play from. */
    private fun rememberQueue() {
        lastQueue = requestedQueue
        lastShuffle = mutableState.value.shuffleEnabled
    }

    private fun applyQueue(controller: MediaController) {
        // Chosen before the service was there, such as the mode Relay was left in.
        controller.repeatMode = mutableState.value.repeatMode.forPlayer()
        if (reorderAroundCurrent(controller)) return
        controller.setMediaItems(requestedQueue.map(Track::asMediaItem), requestedIndex, requestedPositionMs)
        controller.prepare()
        if (shouldPlay) controller.play() else controller.pause()
    }

    /**
     * When the song that is playing stays the current one, only the songs around it are replaced, so
     * shuffling or editing the queue does not interrupt the sound. False when it needs a fresh start.
     */
    private fun reorderAroundCurrent(controller: MediaController): Boolean {
        val playing = controller.currentMediaItemIndex
        val items = requestedQueue.map(Track::asMediaItem)
        val samePlace = kotlin.math.abs(controller.currentPosition - requestedPositionMs) < SAME_PLACE_MS
        val stays = playing in 0 until controller.mediaItemCount &&
            controller.playbackState in listOf(Player.STATE_READY, Player.STATE_BUFFERING) &&
            controller.currentMediaItem?.mediaId == items[requestedIndex].mediaId
        if (!stays || !samePlace) return false
        controller.replaceMediaItems(playing + 1, controller.mediaItemCount, items.drop(requestedIndex + 1))
        controller.replaceMediaItems(0, playing, items.take(requestedIndex))
        if (shouldPlay) controller.play() else controller.pause()
        return true
    }

    private fun publish(player: Player) {
        val previous = mutableState.value
        val wound = LivePlayback.wound
        val currentIndex = player.currentMediaItemIndex.takeIf { it in previous.queue.indices } ?: -1
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it >= 0 }
            ?: previous.queue.getOrNull(currentIndex)?.durationMs
            ?: 0
        mutableState.value = previous.copy(
            currentIndex = currentIndex,
            isPlaying = wound?.wasPlaying ?: player.isPlayingOrAboutTo(),
            positionMs = (wound?.positionMs ?: player.currentPosition).coerceAtLeast(0),
            durationMs = duration,
            bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0),
            repeatMode = when (player.repeatMode) {
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                else -> RepeatMode.OFF
            },
            shuffleEnabled = previous.shuffleEnabled,
            error = LivePlayback.stoppedBecause,
        )
        scheduleTicker(player.isPlaying)
    }

    /** After a stop at a song that can't be played, choosing another one is also asking to hear it. */
    private fun Player.leaveFailedSong() {
        if (LivePlayback.stoppedBecause != null) playOrTryAgain()
    }

    /** Loading the next part of a song is still playing it; only then do the button and an edit keep it going. */
    private fun Player.isPlayingOrAboutTo() = isPlaying ||
        playWhenReady && playbackState == Player.STATE_BUFFERING && playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE

    private data class RestoreRequest(
        val tracks: List<Track>,
        val startIndex: Int,
        val positionMs: Long,
    )

    private companion object {
        /** The queue of this process, for a screen that is opened again while the music plays on. */
        var lastQueue = emptyList<Track>()
        var lastShuffle = false
        const val SINGLE_UPDATES = 20
        const val SAME_PLACE_MS = 1_500L
        const val POSITION_REFRESH_MS = 500L
        const val WINDING_REFRESH_MS = 33L
    }
}

internal fun RepeatMode.forPlayer() = when (this) {
    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
}
