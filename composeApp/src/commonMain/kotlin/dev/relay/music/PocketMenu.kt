package dev.relay.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.playback.RepeatMode
import dev.relay.music.player.PressPoint
import dev.relay.music.settings.VisualizerChoice

/** What the pocket player's menu can reach beyond the song that is playing. */
internal class PocketLibrary(
    val tracks: List<Track> = emptyList(),
    val albums: List<AlbumGroup> = emptyList(),
    val artists: List<ArtistGroup> = emptyList(),
    val autoLists: Map<AutoList, List<Track>> = emptyMap(),
    val playlists: List<Playlist> = emptyList(),
    /** The songs of the playlists opened so far. */
    val playlistTracks: Map<Long, List<Track>> = emptyMap(),
    val onOpenPlaylist: (Long) -> Unit = {},
    val onPlay: (List<Track>, Int) -> Unit = { _, _ -> },
    val onPlayPlaylist: (Long, Int) -> Unit = { _, _ -> },
    val onShuffleAll: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    val onOpenLibrary: () -> Unit = {},
    /** Goes back to the standard player. */
    val onLeave: () -> Unit = {},
)

internal enum class PocketPage(val title: String, val list: AutoList? = null) {
    HOME("menu"),
    NOW("now playing"),
    MUSIC("music"),
    ARTISTS("artists"),
    ARTIST("artist"),
    ALBUMS("albums"),
    ALBUM("album"),
    SONGS("songs"),
    LIKED("liked songs", AutoList.LIKED),
    ADDED("recently added", AutoList.ADDED),
    PLAYED("recently played", AutoList.PLAYED),
    PLAYLISTS("playlists"),
    PLAYLIST("playlist"),
    SETTINGS("settings"),
}

/** One open page of the menu: which one, whose songs it shows, and where the highlight stands. */
internal data class PocketSpot(val page: PocketPage, val key: String = "", val index: Int = 0, val top: Int = 0)

/** One line of the menu. It opens another page, does something, or both. */
internal class PocketRow(
    val text: String,
    val value: String = "",
    val opens: PocketSpot? = null,
    val playing: Boolean = false,
    val does: () -> Unit = {},
)

/** Where the listener is in the menu. Turning moves the highlight, the centre opens, and back goes one page up. */
internal class PocketMenu(spots: List<PocketSpot> = listOf(PocketSpot(PocketPage.HOME))) {
    var spots by mutableStateOf(spots)
        private set
    val spot: PocketSpot get() = spots.last()

    /** Moves the highlight and keeps it among the [shown] lines in view. Returns false at either end. */
    fun turn(steps: Int, count: Int, shown: Int): Boolean {
        val to = (spot.index.toLong() + steps).coerceIn(0, maxOf(count - 1, 0).toLong()).toInt()
        if (to == spot.index) return false
        pointAt(to, count, shown)
        return true
    }

    fun pointAt(index: Int, count: Int, shown: Int) {
        val top = spot.top.coerceIn(index - shown + 1, index).coerceIn(0, maxOf(count - shown, 0))
        spots = spots.dropLast(1) + spot.copy(index = index, top = top)
    }

    /** Moves the lines in view, as a finger on the screen does. The highlight comes along only when it has to. */
    fun scroll(lines: Int, count: Int, shown: Int) {
        val top = (spot.top + lines).coerceIn(0, maxOf(count - shown, 0))
        spots = spots.dropLast(1) + spot.copy(top = top, index = spot.index.coerceIn(top, top + shown - 1))
    }

    fun open(to: PocketSpot) {
        // Now playing always lies on the page it was opened from, and only once.
        if (to.page == PocketPage.NOW && spot.page == PocketPage.NOW) return
        spots = spots + to
    }

    fun back(): Boolean {
        if (spots.size < 2) return false
        spots = spots.dropLast(1)
        return true
    }

    fun home() {
        spots = spots.take(1)
    }

    companion object {
        val Saver = listSaver<PocketMenu, String>(
            save = { menu -> menu.spots.flatMap { listOf(it.page.name, it.key, it.index.toString(), it.top.toString()) } },
            restore = { saved ->
                PocketMenu(saved.chunked(4).map { (page, key, index, top) -> PocketSpot(PocketPage.valueOf(page), key, index.toInt(), top.toInt()) })
            },
        )
    }
}

/** How many lines one step moves: short lists go line by line, long ones faster the faster the wheel turns. */
internal fun pocketStride(count: Int, pace: Int): Int = when {
    count <= 14 -> 1
    count <= 150 -> pace
    else -> pace * pace
}

/** Lines that are made only when they are read, because a library has thousands of songs and the screen shows a few. */
private fun <T> List<T>.lines(line: (Int, T) -> PocketRow): List<PocketRow> = object : AbstractList<PocketRow>() {
    override val size get() = this@lines.size
    override fun get(index: Int) = line(index, this@lines[index])
}

/** The lines of a page. Empty for now playing, which has a screen of its own. */
internal fun pocketRows(spot: PocketSpot, player: PlayerFunctions): List<PocketRow> {
    val library = player.pocket
    val playingKey = player.track?.let(::trackKey)
    val now = PocketSpot(PocketPage.NOW)
    fun songs(tracks: List<Track>, play: (Int) -> Unit = { library.onPlay(tracks, it) }) = tracks.lines { index, track ->
        PocketRow(track.resolveEffectiveMetadata().display.title, opens = now, playing = trackKey(track) == playingKey) { play(index) }
    }
    fun page(page: PocketPage, value: String = "") = PocketRow(page.title, value, PocketSpot(page))
    fun albums(albums: List<AlbumGroup>) = albums.lines { _, it -> PocketRow(it.title, it.trackCount.toString(), PocketSpot(PocketPage.ALBUM, it.key)) }
    return when (spot.page) {
        PocketPage.NOW -> emptyList()
        PocketPage.HOME -> listOf(
            page(PocketPage.NOW),
            page(PocketPage.MUSIC),
            page(PocketPage.PLAYLISTS),
            PocketRow("shuffle songs", opens = now, does = library.onShuffleAll),
            PocketRow("lyrics") { player.press(PressPoint.LYRICS) },
            page(PocketPage.SETTINGS),
        )
        PocketPage.MUSIC -> listOf(
            page(PocketPage.ARTISTS, library.artists.size.toString()),
            page(PocketPage.ALBUMS, library.albums.size.toString()),
            page(PocketPage.SONGS, library.tracks.size.toString()),
        ) + PocketPage.entries.filter { it.list != null }.map { page(it, library.autoLists[it.list].orEmpty().size.toString()) }
        PocketPage.ARTISTS -> library.artists.lines { _, it -> PocketRow(it.name, opens = PocketSpot(PocketPage.ARTIST, it.key)) }
        PocketPage.ARTIST -> library.artists.firstOrNull { it.key == spot.key }?.let { artist ->
            // Songs without an album stay reachable through the first line.
            listOf(PocketRow("play all", artist.trackCount.toString(), now) { library.onPlay(artist.tracks, 0) }) + albums(artist.albums)
        }.orEmpty()
        PocketPage.ALBUMS -> albums(library.albums)
        PocketPage.ALBUM -> library.albums.firstOrNull { it.key == spot.key }?.let { songs(it.tracks) }.orEmpty()
        PocketPage.SONGS -> songs(library.tracks)
        PocketPage.LIKED, PocketPage.ADDED, PocketPage.PLAYED -> songs(library.autoLists[spot.page.list].orEmpty())
        PocketPage.PLAYLISTS -> library.playlists.map { list ->
            PocketRow(list.name, list.trackCount.toString(), PocketSpot(PocketPage.PLAYLIST, list.id.toString())) { library.onOpenPlaylist(list.id) }
        }
        PocketPage.PLAYLIST -> spot.key.toLongOrNull()?.let { id ->
            library.playlistTracks[id]?.let { tracks -> songs(tracks) { library.onPlayPlaylist(id, it) } }
        }.orEmpty()
        PocketPage.SETTINGS -> {
            val visualizer = player.held.visualizer
            listOfNotNull(
                PocketRow("shuffle", if (player.playback.shuffleEnabled) "on" else "off") { player.press(PressPoint.SHUFFLE) },
                PocketRow("repeat", player.playback.repeatMode.pocketName) { player.press(PressPoint.REPEAT) },
                PocketRow("visualiser", visualizer.label) {
                    player.held.onVisualizer?.invoke((listOf(VisualizerChoice.OFF) + shownVisualizers).let { it[(it.indexOf(visualizer) + 1) % it.size] })
                }.takeIf { player.held.onVisualizer != null },
                PocketRow("sleep timer", player.options.sleepValue) { player.showSheet(PlayerSheet.SLEEP) }
                    .takeIf { player.heldSheet(PressPoint.PLAY_PAUSE) != null },
                PocketRow("all settings", does = library.onOpenSettings),
                PocketRow("standard player", does = library.onLeave),
            )
        }
    }
}

/** The page's name, or the name of whose songs it shows. */
internal fun pocketTitle(spot: PocketSpot, library: PocketLibrary): String = when (spot.page) {
    PocketPage.ARTIST -> library.artists.firstOrNull { it.key == spot.key }?.name
    PocketPage.ALBUM -> library.albums.firstOrNull { it.key == spot.key }?.title
    PocketPage.PLAYLIST -> library.playlists.firstOrNull { it.id.toString() == spot.key }?.name
    else -> null
} ?: spot.page.title

/** What an empty page says. A playlist that isn't loaded yet is not an empty one. */
internal fun pocketEmpty(spot: PocketSpot, library: PocketLibrary): String =
    if (spot.page == PocketPage.PLAYLIST && spot.key.toLongOrNull() !in library.playlistTracks) "loading" else "nothing here yet"

private val RepeatMode.pocketName: String get() = name.lowercase()
