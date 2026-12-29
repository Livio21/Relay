package dev.relay.music.desktop

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.relay.music.LibraryUiState
import dev.relay.music.RelayMessages
import dev.relay.music.lastfm.ScrobbleListenTimer
import dev.relay.music.lastfm.ScrobbleRule
import dev.relay.music.model.MetadataOverride
import dev.relay.music.model.Playlist
import dev.relay.music.model.SleepTimer
import dev.relay.music.model.Track
import dev.relay.music.model.withMetadataOverride
import dev.relay.music.playback.QueueEdit
import dev.relay.music.playback.queueToStart
import dev.relay.music.playback.removeAllFromQueue
import dev.relay.music.playback.savedPlace
import dev.relay.music.playback.shuffledQueue
import dev.relay.music.playback.unshuffledQueue
import dev.relay.music.settings.RelaySettings
import dev.relay.music.settings.activeShuffleProfile
import dev.relay.music.trackKey
import java.io.File
import java.net.URI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Relay on a computer: the library, the player and what is saved, joined for the window that shows them. */
internal class DesktopRelay(
    folder: File,
    private val scope: CoroutineScope,
    val engine: DesktopPlayerEngine = DesktopPlayerEngine(),
) {
    val store = DesktopStore(folder)
    private val reader = DesktopLibrary(folder)
    private val data get() = store.data

    var settings by mutableStateOf(data.relaySettings())
        private set
    private var found by mutableStateOf(emptyList<Track>())
    private val details by derivedStateOf { data.details }

    /** The songs in the folder, with what was typed over their details. */
    val tracks by derivedStateOf { found.map { track -> details[trackKey(track)]?.let { track.withMetadataOverride(it.asOverride()) } ?: track } }
    val messages = RelayMessages()
    var library by mutableStateOf<LibraryUiState>(LibraryUiState.Ready)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var sleepTimer by mutableStateOf(SleepTimer.OFF)
        private set
    private var sleepsAtMs = 0L
    private var sleeping: Job? = null
    private var reading: Job? = null

    // The order the queue was started in, to return to when shuffle is turned off.
    private var startedOrder = emptyList<Track>()
    private val playback get() = engine.state.value

    private val byKey by derivedStateOf { tracks.associateBy(::trackKey) }
    val playlists by derivedStateOf { data.playlists.map { list -> Playlist(list.id, list.name, list.songs.count(byKey::containsKey)) } }
    val playlistTracks by derivedStateOf { data.playlists.associate { it.id to it.songs.mapNotNull(byKey::get) } }
    val flags by derivedStateOf { data.flags.mapValues { it.value.asFlags() } }
    val listeningEvents by derivedStateOf { data.plays.map(SavedPlay::asEvent) }
    val musicRoot: File? get() = data.musicRoot?.let(::File) ?: File(System.getProperty("user.home"), "Music").takeIf(File::isDirectory)

    fun start() {
        if (data.createdAtEpochMs == 0L) store.update { copy(createdAtEpochMs = System.currentTimeMillis()) }
        engine.setVolume(data.volume)
        engine.setPlaybackSpeed(settings.playbackSpeed)
        engine.setRepeatMode(data.queue.repeat)
        engine.setShuffleEnabled(data.queue.shuffle)
        readLibrary(restoreQueue = settings.resumeQueue)
        scope.launch { followSong() }
    }

    fun readLibrary(restoreQueue: Boolean = false) {
        reading?.cancel()
        val root = musicRoot
        if (root == null) {
            library = LibraryUiState.StorageRequired
            return
        }
        reading = scope.launch {
            runCatching { reader.tracks(root) }.fold(
                onSuccess = { songs ->
                    found = songs
                    library = LibraryUiState.Ready
                    if (restoreQueue) restoreQueue()
                },
                onFailure = { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    library = LibraryUiState.Error(error.message ?: "Could not read the music folder.")
                },
            )
        }
    }

    fun changeMusicRoot(root: File) {
        store.update { copy(musicRoot = root.absolutePath) }
        settings = settings.copy(storageRootUri = root.toURI().toString())
        clearQueue()
        found = emptyList()
        readLibrary()
    }

    fun changeSettings(changed: RelaySettings) {
        if (changed.playbackSpeed != settings.playbackSpeed) engine.setPlaybackSpeed(changed.playbackSpeed)
        settings = changed
        store.update { copy(settings = changed.toSaved()) }
    }

    // The queue

    fun startQueue(list: List<Track>, index: Int) {
        startedOrder = list
        val start = queueToStart(list, index, playback.shuffleEnabled, settings.activeShuffleProfile())
        engine.setQueue(start.queue, start.currentIndex)
    }

    /** Songs added to an empty queue start to play, as on the phone. */
    fun applyQueueEdit(edit: QueueEdit?) {
        edit ?: return
        if (playback.queue.isEmpty()) engine.setQueue(edit.queue, edit.currentIndex.coerceAtLeast(0))
        else engine.rearrangeQueue(edit.queue, edit.currentIndex)
    }

    fun shuffleQueue() {
        if (playback.queue.size < 2) return
        engine.rearrangeQueue(shuffledQueue(playback.queue, playback.currentIndex, settings.activeShuffleProfile()), 0)
    }

    fun changeShuffle(on: Boolean) {
        if (on == playback.shuffleEnabled) return
        engine.setShuffleEnabled(on)
        if (on) {
            startedOrder = playback.queue
            shuffleQueue()
        } else if (playback.queue.isNotEmpty()) {
            applyQueueEdit(unshuffledQueue(playback.queue, playback.currentIndex, startedOrder))
        }
    }

    fun clearQueue() = engine.setQueue(emptyList(), -1, playWhenReady = false)

    fun saveQueue(name: String) = store.update { withPlaylist(name, playback.queue.map(::trackKey)) }

    private fun restoreQueue() {
        val saved = data.queue
        if (playback.queue.isNotEmpty()) return
        val place = savedPlace(saved.songs, saved.currentIndex, saved.positionMs, byKey::get) ?: return
        startedOrder = saved.startedOrder.mapNotNull(byKey::get)
        engine.setQueue(place.queue, place.currentIndex, playWhenReady = false, startPositionMs = place.positionMs)
    }

    private fun queueNow() = SavedQueue(
        songs = playback.queue.map(::trackKey),
        currentIndex = playback.currentIndex,
        positionMs = engine.livePositionMs(),
        shuffle = playback.shuffleEnabled,
        repeat = playback.repeatMode,
        startedOrder = if (playback.shuffleEnabled) startedOrder.map(::trackKey) else emptyList(),
    )

    // Playlists

    private fun exists(key: String) = byKey.containsKey(key)
    fun addToPlaylist(id: Long, songs: List<Track>) = store.update { changePlaylist(id) { it.adding(songs.map(::trackKey)) } }
    fun removePlaylistEntry(id: Long, index: Int) = store.update { changePlaylist(id) { it.removingAt(index, ::exists) } }
    fun movePlaylistEntry(id: Long, from: Int, to: Int) = store.update { changePlaylist(id) { it.moving(from, to, ::exists) } }

    fun insertPlaylistEntry(id: Long, index: Int, track: Track) = store.update { changePlaylist(id) { it.inserting(index, trackKey(track), ::exists) } }

    /** Puts back a queue that was cleared. Songs added since then come after it. */
    fun bringBackQueue(songs: List<Track>, index: Int, positionMs: Long, playing: Boolean) {
        val since = playback.queue
        engine.setQueue(songs + since, index.coerceAtLeast(0), playWhenReady = playing, startPositionMs = positionMs)
    }

    // Details and files

    fun saveDetails(track: Track, edits: MetadataOverride) = changeDetails(track, "Saved the details of") { withDetails(it, edits) }
    fun resetDetails(track: Track) = changeDetails(track, "Took back the changes to") { copy(details = details - it) }

    private fun changeDetails(track: Track, did: String, change: SavedData.(String) -> SavedData) {
        val key = trackKey(track)
        val before = data.details[key]
        store.update { change(key) }
        showDetailsInQueue()
        messages.say("$did ${byKey[key]?.title ?: track.title}.") {
            store.update { copy(details = if (before == null) details - key else details + (key to before)) }
            showDetailsInQueue()
        }
    }

    private fun showDetailsInQueue() {
        if (playback.queue.isNotEmpty()) engine.rearrangeQueue(playback.queue.map { byKey[trackKey(it)] ?: it }, playback.currentIndex)
    }

    /** Moves the files to the Trash, and the songs leave the queue and the playlists. */
    fun trash(songs: List<Track>, toTrash: (File) -> Boolean) {
        scope.launch {
            val gone = withContext(Dispatchers.IO) {
                songs.filter { track -> runCatching { toTrash(File(URI(track.playbackUri))) }.getOrDefault(false) }.mapTo(hashSetOf(), ::trackKey)
            }
            if (gone.isNotEmpty()) {
                removeAllFromQueue(playback.queue, playback.currentIndex, gone)?.let { if (it.queue.isEmpty()) clearQueue() else applyQueueEdit(it) }
                startedOrder = startedOrder.filterNot { trackKey(it) in gone }
                found = found.filterNot { trackKey(it) in gone }
                store.update { without(gone) }
            }
            messages.say(trashMessage(songs.size, gone.size), long = gone.size < songs.size)
        }
    }

    // Lyrics: what was saved here, otherwise the .lrc file beside the song.

    var lyricsKey by mutableStateOf<String?>(null)
        private set
    var lyrics by mutableStateOf<String?>(null)
        private set

    fun loadLyrics(track: Track) {
        val key = trackKey(track)
        if (key == lyricsKey) return
        lyricsKey = key
        lyrics = data.lyrics[key]
        if (lyrics == null) scope.launch {
            val beside = withContext(Dispatchers.IO) {
                runCatching {
                    val song = File(URI(track.playbackUri))
                    song.resolveSibling("${song.nameWithoutExtension}.lrc").takeIf { it.isFile && it.length() < MAX_LYRICS_BYTES }?.readText()
                }.getOrNull()
            }
            if (lyricsKey == key && lyrics == null) lyrics = beside
        }
    }

    fun saveLyrics(track: Track, text: String) {
        val key = trackKey(track)
        val clean = text.trim().takeIf { it.isNotEmpty() }
        lyricsKey = key
        lyrics = clean
        store.update { copy(lyrics = if (clean == null) lyrics - key else lyrics + (key to clean)) }
    }

    // Volume and sleep

    fun changeVolume(by: Int) {
        store.update { copy(volume = (volume + by).coerceIn(0, 100)) }
        engine.setVolume(data.volume)
    }

    fun sleep(timer: SleepTimer) {
        sleeping?.cancel()
        sleepTimer = timer
        engine.stopAfterSong = timer == SleepTimer.END_OF_TRACK
        val wait = timer.durationMs ?: return
        sleepsAtMs = System.currentTimeMillis() + wait
        sleeping = scope.launch {
            delay(wait)
            engine.pause()
            sleepTimer = SleepTimer.OFF
        }
    }

    fun sleepLeftMs(): Long? = if (sleepTimer.durationMs == null) null else (sleepsAtMs - System.currentTimeMillis()).coerceAtLeast(0)

    /** Moves the time on, counts what was listened to, and saves now and then. */
    private suspend fun followSong() {
        var song = -1
        var heard = ScrobbleListenTimer()
        var counted = false
        var step = 0
        while (true) {
            val state = playback
            val now = System.nanoTime() / 1_000_000
            positionMs = engine.livePositionMs()
            if (engine.songsStarted != song) {
                song = engine.songsStarted
                heard = ScrobbleListenTimer()
                counted = false
            }
            heard.setPlaying(state.isPlaying, now)
            val track = state.currentTrack
            if (!counted && track != null && ScrobbleRule.isEligible(state.durationMs, heard.listenedMs(now))) {
                counted = true
                store.update { withPlay(track, System.currentTimeMillis(), state.durationMs) }
            }
            if (sleepTimer == SleepTimer.END_OF_TRACK && !engine.stopAfterSong) sleepTimer = SleepTimer.OFF
            if (++step % SAVE_EVERY == 0) {
                rememberQueue()
                val latest = data
                withContext(Dispatchers.IO) { runCatching { store.write(latest) } }
            }
            delay(if (state.isPlaying) FOLLOW_MS else IDLE_FOLLOW_MS)
        }
    }

    /** Until the library is read, the queue in the file is still the one to come back to. */
    private fun rememberQueue() {
        if (reading?.isActive == true && playback.queue.isEmpty()) return
        val queue = queueNow()
        if (queue != data.queue) store.update { copy(queue = queue) }
    }

    fun close() {
        rememberQueue()
        runCatching { store.write() }
        engine.release()
    }
}

internal fun trashMessage(asked: Int, moved: Int): String = when {
    moved == 0 -> "The computer wouldn't let Relay move ${if (asked == 1) "this file" else "these files"} to the Trash."
    moved < asked -> "Moved $moved of $asked songs to the Trash. The computer wouldn't let Relay move the others."
    moved == 1 -> "Moved 1 song to the Trash."
    else -> "Moved $moved songs to the Trash."
}

private const val FOLLOW_MS = 100L
private const val IDLE_FOLLOW_MS = 200L
private const val SAVE_EVERY = 20
private const val MAX_LYRICS_BYTES = 256 * 1024
