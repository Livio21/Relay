package dev.relay.music.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.relay.music.extension.builtInThemePacks
import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.MetadataOverride
import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags
import dev.relay.music.model.withEdits
import dev.relay.music.playback.MissingShuffleValue
import dev.relay.music.playback.RepeatMode
import dev.relay.music.playback.ShuffleGrouping
import dev.relay.music.playback.ShuffleProfile
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.RelaySettings
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Everything Relay keeps on this computer apart from the music itself. Songs are named by their track key. */
@Serializable
internal data class SavedData(
    val musicRoot: String? = null,
    val desktopWidth: Int = 1280,
    val desktopHeight: Int = 800,
    val volume: Int = 100,
    val profileName: String = "",
    val createdAtEpochMs: Long = 0,
    val settings: SavedSettings = SavedSettings(),
    val liked: Set<String> = emptySet(),
    val flags: Map<String, SavedFlags> = emptyMap(),
    val playlists: List<SavedPlaylist> = emptyList(),
    val lyrics: Map<String, String> = emptyMap(),
    /** What was typed over the details in the files, which stay as they are. */
    val details: Map<String, SavedDetails> = emptyMap(),
    val queue: SavedQueue = SavedQueue(),
    val plays: List<SavedPlay> = emptyList(),
)

/** The part of [RelaySettings] this version of Relay uses. */
@Serializable
internal data class SavedSettings(
    val resumeQueue: Boolean = true,
    val playbackSpeed: Float = 1f,
    val shuffleProfiles: List<SavedShuffle> = emptyList(),
    val activeShuffleProfileId: String = "default",
    val activeThemePackId: String? = null,
    val appearance: Appearance = Appearance(),
)

@Serializable
internal data class SavedShuffle(
    val id: String,
    val name: String,
    val rules: List<ShuffleGrouping> = emptyList(),
    val missingValue: MissingShuffleValue = MissingShuffleValue.LAST,
    val seed: Long? = null,
    val seedLabel: String? = null,
    val seedSalt: String = "",
)

@Serializable
internal data class SavedFlags(val hidden: Boolean = false, val pinned: Boolean = false, val archived: Boolean = false)

@Serializable
internal data class SavedDetails(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val artworkUri: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
) {
    fun asOverride() = MetadataOverride(title, artist, album, albumArtist, artworkUri, trackNumber = trackNumber, discNumber = discNumber)
}

@Serializable
internal data class SavedPlaylist(val id: Long, val name: String, val songs: List<String> = emptyList())

@Serializable
internal data class SavedQueue(
    val songs: List<String> = emptyList(),
    val currentIndex: Int = -1,
    val positionMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    /** The order before shuffle, to go back to. */
    val startedOrder: List<String> = emptyList(),
)

@Serializable
internal data class SavedPlay(
    val sourceId: String,
    val trackId: String,
    val at: Long,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long? = null,
) {
    fun asEvent() = ListeningEvent(sourceId, trackId, at, title, artist, album, durationMs)
}

internal fun RelaySettings.toSaved() = SavedSettings(
    resumeQueue = resumeQueue,
    playbackSpeed = playbackSpeed,
    shuffleProfiles = shuffleProfiles.map { SavedShuffle(it.id, it.name, it.rules, it.missingValue, it.seed, it.seedLabel, it.seedSalt) },
    activeShuffleProfileId = activeShuffleProfileId,
    activeThemePackId = activeThemePackId,
    appearance = appearance,
)

internal fun SavedData.relaySettings() = RelaySettings(
    resumeQueue = settings.resumeQueue,
    playbackSpeed = settings.playbackSpeed.coerceIn(0.5f, 2f),
    shuffleProfiles = settings.shuffleProfiles
        .map { ShuffleProfile(it.id, it.name, it.rules, it.missingValue, it.seed, it.seedLabel, it.seedSalt) }
        .ifEmpty { listOf(ShuffleProfile()) },
    activeShuffleProfileId = settings.activeShuffleProfileId,
    storageRootUri = musicRoot?.let { File(it).toURI().toString() },
    activeThemePackId = settings.activeThemePackId?.takeIf { id -> builtInThemePacks.any { it.id == id } },
    appearance = settings.appearance,
)

internal fun SavedFlags.asFlags() = TrackFlags(hidden, pinned, archived)

internal fun SavedData.withFlags(keys: List<String>, change: (TrackFlags) -> TrackFlags) = copy(
    flags = flags + keys.associateWith { key ->
        change(flags[key]?.asFlags() ?: TrackFlags()).let { SavedFlags(it.hidden, it.pinned, it.archived) }
    },
)

/** Puts [edits] over what was already typed for [key]. An emptied field goes back to what the file says. */
internal fun SavedData.withDetails(key: String, edits: MetadataOverride): SavedData {
    val all = (details[key]?.asOverride() ?: MetadataOverride()).withEdits(edits)
        .run { SavedDetails(title, artist, album, albumArtist, artworkUri, trackNumber, discNumber) }
    return copy(details = if (all == SavedDetails()) details - key else details + (key to all))
}

/** Forgets songs whose files went to the Trash. What was heard stays in the insights. */
internal fun SavedData.without(keys: Set<String>) = copy(
    liked = liked - keys,
    flags = flags - keys,
    lyrics = lyrics - keys,
    details = details - keys,
    playlists = playlists.map { it.copy(songs = it.songs - keys) },
)

internal fun SavedData.withLiked(keys: List<String>, on: Boolean) = copy(liked = if (on) liked + keys else liked - keys.toSet())

/** A new playlist with a name that isn't blank; the same song goes in once. */
internal fun SavedData.withPlaylist(name: String, songs: List<String> = emptyList()): SavedData {
    val title = name.trim().take(100).ifBlank { return this }
    val id = (playlists.maxOfOrNull { it.id } ?: 0) + 1
    return copy(playlists = playlists + SavedPlaylist(id, title, songs.distinct()))
}

internal fun SavedData.changePlaylist(id: Long, change: (SavedPlaylist) -> SavedPlaylist) =
    copy(playlists = playlists.map { if (it.id == id) change(it) else it })

internal fun SavedPlaylist.adding(keys: List<String>) = copy(songs = (songs + keys).distinct())

/** Takes the entry at [index] of the songs that [exists] says are still there; missing ones stay for when they return. */
internal fun SavedPlaylist.removingAt(index: Int, exists: (String) -> Boolean): SavedPlaylist {
    val key = songs.filter(exists).getOrNull(index) ?: return this
    return copy(songs = songs - key)
}

/** Puts [key] back as row [index] of the songs that [exists] says are there. */
internal fun SavedPlaylist.inserting(index: Int, key: String, exists: (String) -> Boolean): SavedPlaylist {
    if (key in songs) return this
    val place = songs.filter(exists).getOrNull(index)?.let(songs::indexOf) ?: songs.size
    return copy(songs = songs.toMutableList().apply { add(place, key) })
}

internal fun SavedPlaylist.moving(from: Int, to: Int, exists: (String) -> Boolean): SavedPlaylist {
    val shown = songs.filter(exists)
    val key = shown.getOrNull(from) ?: return this
    val place = shown.getOrNull(to)?.let(songs::indexOf) ?: return this
    return copy(songs = (songs - key).toMutableList().apply { add(place.coerceAtMost(size), key) })
}

internal fun SavedData.withPlay(track: Track, atEpochMs: Long, durationMs: Long) = copy(
    plays = (plays + SavedPlay(track.sourceId, track.id, atEpochMs, track.title, track.artist, track.album, durationMs)).takeLast(MAX_PLAYS),
)

/** Keeps [SavedData] in one readable file. Call it from the window's own thread; [write] may run on any. */
internal class DesktopStore(private val folder: File) {
    private val file = File(folder, "relay.json")
    private var written: SavedData? = null

    var data by mutableStateOf(read())
        private set

    fun update(change: SavedData.() -> SavedData) {
        data = data.change()
    }

    /** Writes beside the file first, so a crash in the middle never costs what was saved before. */
    @Synchronized
    fun write(latest: SavedData = data) {
        if (latest == written) return
        folder.mkdirs()
        val fresh = File(folder, "relay.json.new")
        fresh.writeText(json.encodeToString(latest))
        Files.move(fresh.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        written = latest
    }

    private fun read(): SavedData {
        if (!file.isFile) return SavedData()
        return runCatching { json.decodeFromString<SavedData>(file.readText()) }.getOrElse {
            // Kept aside instead of written over, so nothing is lost for good.
            file.copyTo(File(folder, "relay-unreadable.json"), overwrite = true)
            SavedData()
        }
    }
}

/** Where a Mac app keeps its own files, and the usual place elsewhere. RELAY_HOME moves it, for tests. */
internal fun relayFolder(): File {
    System.getenv("RELAY_HOME")?.let { return File(it) }
    val home = File(System.getProperty("user.home"))
    return if (isMac) File(home, "Library/Application Support/Relay") else File(home, ".local/share/relay")
}

internal val isMac = System.getProperty("os.name").startsWith("Mac")

internal val json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

private const val MAX_PLAYS = 20_000
