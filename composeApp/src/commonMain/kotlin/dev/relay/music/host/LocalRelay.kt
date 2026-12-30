package dev.relay.music.host

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.relay.music.LibraryUiState
import dev.relay.music.RelayMessages
import dev.relay.music.lastfm.ScrobbleListenTimer
import dev.relay.music.lastfm.ScrobbleRule
import dev.relay.music.lyrics.LyricsApi
import dev.relay.music.lyrics.LyricsController
import dev.relay.music.lyrics.LyricsStore
import dev.relay.music.model.MetadataOverride
import dev.relay.music.model.Playlist
import dev.relay.music.model.SleepTimer
import dev.relay.music.model.SongInfo
import dev.relay.music.model.Track
import dev.relay.music.model.withMetadataOverride
import dev.relay.music.playback.QueueEdit
import dev.relay.music.playback.queueToStart
import dev.relay.music.playback.removeAllFromQueue
import dev.relay.music.playback.savedPlace
import dev.relay.music.playback.shuffledQueue
import dev.relay.music.playback.unshuffledQueue
import dev.relay.music.settings.RelaySettings
import dev.relay.music.playback.fromPicture
import dev.relay.music.playback.ordersLike
import dev.relay.music.playback.pictureSeed
import dev.relay.music.settings.activeShuffleProfile
import dev.relay.music.settings.withActiveShuffleProfile
import dev.relay.music.trackKey
import dev.relay.music.tracking.SecretPlace
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.Source
import okio.buffer
import okio.use

/** What Relay asks of the computer or iPhone it runs on when it plays the songs in a folder there. */
interface LocalDevice {
    val files: FileSystem
    /** For reading and writing files. */
    val io: CoroutineDispatcher
    val sourceId: String
    /** The folder with the songs until the person chooses another; null when there is none. */
    val musicFolder: Path?
    /** Endings, in small letters, of the files this device can play. */
    val playable: Set<String>

    fun uri(path: Path): String
    fun path(uri: String): Path

    /** What a song is known by from one start to the next. */
    fun songId(path: Path): String

    /** What the file says about itself. It may throw: the song is then listed under the file's name. */
    fun tags(path: Path): SongTags

    /** The picture's pixels as ARGB, made small, or null when it can't be read. */
    fun smallPixels(picture: ByteArray): IntArray?

    /** True where a deleted file goes to a Trash it can be taken out of. */
    val hasTrash: Boolean
    fun delete(path: Path): Boolean

    /** Opens a web page in the browser. False when that is impossible. */
    fun openPage(url: String): Boolean

    /** Where the sign-in to [service] is kept. */
    fun secretPlace(service: String): SecretPlace
}

/** Relay on a computer or an iPhone: the library, the player and what is saved, joined for the screens. */
class LocalRelay(
    folder: Path,
    val device: LocalDevice,
    private val scope: CoroutineScope,
    val engine: LocalPlayerEngine,
) {
    val store = RelayStore(device.files, folder)
    private val reader = LocalLibrary(folder, device)
    private val data get() = store.data

    var settings by mutableStateOf(data.relaySettings())
        private set
    private var found by mutableStateOf(emptyList<Track>())
    private val details by derivedStateOf { data.details }

    /** The songs in the folder, with what was typed over their details. */
    val tracks by derivedStateOf { found.map { track -> details[trackKey(track)]?.let { track.withMetadataOverride(it.asOverride()) } ?: track } }
    val messages = RelayMessages()
    val tracking = LocalTracking(store, device, scope)
    private val started = TimeSource.Monotonic.markNow()
    private fun clockMs() = started.elapsedNow().inWholeMilliseconds
    var library by mutableStateOf<LibraryUiState>(LibraryUiState.Ready)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    /** What was found about songs that were asked about, by their ID. */
    var songInfo by mutableStateOf(emptyMap<String, SongInfo>())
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
    val musicRoot: Path? get() = data.musicRoot?.toPath() ?: device.musicFolder

    init {
        if (data.musicRoot == null) settings = settings.copy(storageRootUri = device.musicFolder?.let(device::uri))
    }

    fun start() {
        if (data.createdAtEpochMs == 0L) store.update { copy(createdAtEpochMs = epochMs()) }
        engine.setVolume(data.volume)
        engine.setPlaybackSpeed(settings.playbackSpeed)
        engine.setRepeatMode(data.queue.repeat)
        engine.setShuffleEnabled(data.queue.shuffle)
        readLibrary(restoreQueue = settings.resumeQueue)
        tracking.start()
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
                    if (error is CancellationException) throw error
                    library = LibraryUiState.Error(error.message ?: "Could not read the music folder.")
                },
            )
        }
    }

    fun changeMusicRoot(root: Path) {
        store.update { copy(musicRoot = root.toString()) }
        settings = settings.copy(storageRootUri = data.relaySettings().storageRootUri)
        clearQueue()
        found = emptyList()
        readLibrary()
    }

    fun changeSettings(changed: RelaySettings) {
        if (changed.playbackSpeed != settings.playbackSpeed) engine.setPlaybackSpeed(changed.playbackSpeed)
        val before = settings.activeShuffleProfile()
        settings = changed
        store.update { copy(settings = changed.toSaved()) }
        if (playback.shuffleEnabled && !changed.activeShuffleProfile().ordersLike(before)) shuffleQueue()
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

    fun shuffleFromPicture(picture: Source, profileId: String?) {
        val seed = runCatching { picture.use(::pictureSeed) }.getOrNull()
            ?: return messages.say("Relay couldn't read that picture. Try another one.")
        changeSettings(settings.withActiveShuffleProfile(settings.shuffleProfiles.fromPicture(seed, profileId)))
        changeShuffle(true)
        messages.say("Shuffling from your picture.")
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

    /** Deletes the files, and the songs leave the queue and the playlists. */
    fun delete(songs: List<Track>) {
        scope.launch {
            val gone = withContext(device.io) {
                songs.filter { track -> runCatching { device.delete(device.path(track.playbackUri)) }.getOrDefault(false) }.mapTo(hashSetOf(), ::trackKey)
            }
            if (gone.isNotEmpty()) {
                removeAllFromQueue(playback.queue, playback.currentIndex, gone)?.let { if (it.queue.isEmpty()) clearQueue() else applyQueueEdit(it) }
                startedOrder = startedOrder.filterNot { trackKey(it) in gone }
                found = found.filterNot { trackKey(it) in gone }
                store.update { without(gone) }
            }
            messages.say(deletedMessage(songs.size, gone.size, device.hasTrash), long = gone.size < songs.size)
        }
    }

    // Lyrics: what was saved here, otherwise the .lrc file beside the song.

    private val lyricsApi = LyricsApi()
    val lyrics = LyricsController(scope, SavedLyrics(), lyricsApi::fetch, say = { messages.say(it) })

    private inner class SavedLyrics : LyricsStore {
        override suspend fun read(track: Track): String? = data.lyrics[trackKey(track)] ?: withContext(device.io) {
            runCatching {
                val song = device.path(track.playbackUri)
                readText(song.parent!! / "${song.name.substringBeforeLast('.')}.lrc")
            }.getOrNull()
        }

        override suspend fun save(track: Track, text: String) {
            val key = trackKey(track)
            store.update { copy(lyrics = if (text.isEmpty()) lyrics - key else lyrics + (key to text)) }
        }
    }

    /** What a text file such as lyrics holds, or null when it is missing or far too long for that. */
    fun findSongInfo(track: Track) {
        if (track.id in songInfo) return
        scope.launch {
            val found = withContext(device.io) {
                runCatching { device.files.source(device.path(track.playbackUri)).buffer().use(::songFileInfo) }.getOrNull()
            }
            songInfo = songInfo + (track.id to (found ?: SongInfo()))
        }
    }

    fun readText(file: Path): String? = runCatching {
        val size = device.files.metadata(file).size ?: 0
        if (size < MAX_LYRICS_BYTES) device.files.read(file) { readUtf8() } else null
    }.getOrNull()

    // Sound and sleep

    fun playPause() = if (playback.isPlaying) engine.pause() else engine.play()

    fun changeVolume(by: Int) {
        store.update { copy(volume = (volume + by).coerceIn(0, 100)) }
        engine.setVolume(data.volume)
    }

    fun sleep(timer: SleepTimer) {
        sleeping?.cancel()
        sleepTimer = timer
        engine.stopAfterSong = timer == SleepTimer.END_OF_TRACK
        val wait = timer.durationMs ?: return
        sleepsAtMs = epochMs() + wait
        sleeping = scope.launch {
            delay(wait)
            engine.pause()
            sleepTimer = SleepTimer.OFF
        }
    }

    fun sleepLeftMs(): Long? = if (sleepTimer.durationMs == null) null else (sleepsAtMs - epochMs()).coerceAtLeast(0)

    /** Moves the time on, counts what was listened to, and saves now and then. */
    private suspend fun followSong() {
        var song = -1
        var heard = ScrobbleListenTimer()
        var counted = false
        var trackedSong = -1
        var step = 0
        while (true) {
            val state = playback
            val now = clockMs()
            positionMs = engine.livePositionMs()
            if (engine.songsStarted != song) {
                song = engine.songsStarted
                heard = ScrobbleListenTimer()
                counted = false
            }
            heard.setPlaying(state.isPlaying, now)
            val track = state.currentTrack
            if (trackedSong != song && tracking.songIs(track, now)) trackedSong = song
            tracking.playing(state.isPlaying, state.durationMs, now)
            if (!counted && track != null && ScrobbleRule.isEligible(state.durationMs, heard.listenedMs(now))) {
                counted = true
                store.update { withPlay(track, epochMs(), state.durationMs) }
            }
            if (sleepTimer == SleepTimer.END_OF_TRACK && !engine.stopAfterSong) sleepTimer = SleepTimer.OFF
            if (++step % SAVE_EVERY == 0) {
                rememberQueue()
                val latest = data
                withContext(device.io) { runCatching { store.write(latest) } }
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

    fun save() {
        rememberQueue()
        runCatching { store.write() }
    }

    fun close() {
        tracking.close(clockMs())
        lyricsApi.close()
        save()
        engine.release()
    }
}

fun deletedMessage(asked: Int, gone: Int, toTrash: Boolean): String {
    val refused = "Relay wasn't allowed to ${if (toTrash) "move" else "delete"}"
    val end = if (toTrash) " to the Trash." else "."
    val did = if (toTrash) "Moved" else "Deleted"
    return when {
        gone == 0 -> "$refused ${if (asked == 1) "this file" else "these files"}$end"
        gone < asked -> "$did $gone of $asked songs$end $refused the others."
        gone == 1 -> "$did 1 song$end"
        else -> "$did $gone songs$end"
    }
}

internal fun epochMs(): Long = Clock.System.now().toEpochMilliseconds()

private const val FOLLOW_MS = 100L
private const val IDLE_FOLLOW_MS = 200L
private const val SAVE_EVERY = 20
private const val MAX_LYRICS_BYTES = 256 * 1024L
