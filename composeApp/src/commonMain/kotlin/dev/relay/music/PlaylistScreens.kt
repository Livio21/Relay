package dev.relay.music

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.music.haptics.HapticAction
import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
import dev.relay.music.playback.PLAY_ALL
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayType

/** What can be done with a playlist as a whole. The list, its own page and the desktop share it. */
internal class PlaylistActions(
    val onPlay: (Playlist) -> Unit,
    val onRename: (Playlist, String) -> Unit,
    val onDelete: (Playlist) -> Unit,
    /** Its songs, or null while they are still being read. */
    val songsOf: (Playlist) -> List<Track>? = { null },
    /** Asks for the songs, when a menu needs them. */
    val onLoad: (Playlist) -> Unit = {},
    val onPlayNext: (List<Track>) -> Unit = {},
    val onEnqueue: (List<Track>) -> Unit = {},
)

@Composable
internal fun PlaylistDetailScreen(
    playlist: Playlist,
    tracks: List<Track>?,
    playingTrackKey: String?,
    onPlayTrack: (Int) -> Unit,
    onRemoveEntry: (Int) -> Unit,
    /** From one place in the playlist to another. */
    onMoveEntry: (Int, Int) -> Unit,
    onAddTracks: () -> Unit,
    actions: PlaylistActions,
    /** Plays the songs in the order they are shown, when that isn't the playlist's own. */
    onPlaySorted: (List<Track>, Int) -> Unit = { _, _ -> },
    songs: SongActions? = null,
    onFavoriteToggle: ((Track) -> Unit)? = null,
) {
    var editing by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf(false) }
    var query by remember(playlist.id) { mutableStateOf("") }
    val loadedTracks = tracks.orEmpty()
    var sort by remember(playlist.id) { mutableStateOf<LibrarySort?>(null) }
    var sorting by remember { mutableStateOf(false) }
    val sorted = remember(loadedTracks, sort) { sortedPlaylistEntries(loadedTracks, sort) }
    val visibleEntries = remember(sorted, query) { sorted.matching(query) }
    fun play(entry: IndexedValue<Track>?) {
        if (sort == null) onPlayTrack(entry?.index ?: PLAY_ALL)
        else onPlaySorted(sorted.map { it.value }, if (entry == null) PLAY_ALL else sorted.indexOf(entry))
    }
    val list = rememberLazyListState()
    val order = rememberRowOrder(loadedTracks)
    val changes = editing && loadedTracks.isNotEmpty()
    WithSongOptions(songs, Modifier.fillMaxSize()) { hold -> StripPage(
        search = StripSearch("search playlist", query) {
            query = it
            if (it.isNotBlank()) editing = false
        }.takeIf { loadedTracks.isNotEmpty() },
        inset = 16.dp,
        buttons = { SortButton(sort.playlistLabel, "playlist") { sorting = true } },
    ) { controls ->
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().scrollsFor(order, list), contentPadding = PaddingValues(bottom = LocalStripRoom.current)) {
            item(key = "header") {
                Column {
                    CollectionHeader(
                        artworkUri = loadedTracks.firstOrNull()?.artworkUri,
                        title = playlist.name,
                        subtitle = "PLAYLIST",
                        meta = when {
                            tracks == null -> "LOADING…"
                            loadedTracks.isEmpty() -> "EMPTY PLAYLIST"
                            else -> trackCountLabel(loadedTracks.size).uppercase()
                        },
                        playDescription = "Play playlist ${playlist.name}",
                        onPlay = { play(null) },
                        canPlay = loadedTracks.isNotEmpty(),
                    )
                    Rule()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TransportAction("ADD TRACKS", "Add library tracks to ${playlist.name}", true, onAddTracks, Modifier.weight(1f))
                        TransportAction(
                            label = if (changes) "DONE" else "EDIT",
                            description = if (changes) "Finish editing" else "Reorder or remove tracks",
                            enabled = loadedTracks.isNotEmpty() && (editing || query.isBlank()),
                            onClick = {
                                // Songs can only be moved in the playlist's own order.
                                sort = null
                                editing = !editing
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TransportAction("OPTIONS", "Options for ${playlist.name}", true, { options = true }, Modifier.weight(1f))
                    }
                    if (loadedTracks.isNotEmpty()) controls()
                    if (tracks != null && visibleEntries.isEmpty()) BasicText(
                        if (tracks.isEmpty()) "No tracks in this playlist yet. Add some from your library." else "No tracks match this search.",
                        style = RelayType.Metadata,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(visibleEntries, key = { "${it.index}-${trackKey(it.value)}" }) { entry ->
                val index = entry.index
                val track = entry.value
                TrackOrderRow(
                    index = index,
                    track = track,
                    active = playingTrackKey == trackKey(track),
                    editing = changes,
                    order = order,
                    isLast = index == loadedTracks.lastIndex,
                    listName = playlist.name,
                    onPlay = { play(entry) },
                    onRemove = { onRemoveEntry(index) },
                    onMove = onMoveEntry,
                    onHold = hold?.let { { it(heldSong(track, RemoveFrom("remove from this playlist") { onRemoveEntry(index) })) } },
                    end = onFavoriteToggle?.let { toggle ->
                        {
                            val liked = trackKey(track) in songs?.favourites.orEmpty()
                            RelayIconButton(
                                if (liked) RelayIcons.HeartFilled else RelayIcons.Heart,
                                if (liked) "Remove ${track.title} from liked" else "Add ${track.title} to liked",
                                { toggle(track) },
                                tint = if (liked) RelayColors.Signal else RelayColors.Muted,
                                size = 20.dp,
                                hapticAction = HapticAction.FAVORITE,
                            )
                        }
                    },
                )
            }
        }
    } }
    if (options) PlaylistOptionsMenu(playlist, actions, onOpen = null) { options = false }
    if (sorting) PickerSheet("sort by", listOf(null) + LibrarySort.entries, sort, { it.playlistLabel }, { sorting = false }) {
        sort = it
        if (it != null) editing = false
    }
}

@Composable
internal fun PlaylistScreen(
    playlists: List<Playlist>,
    autoLists: Map<AutoList, List<Track>>,
    onOpenAuto: (AutoList) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    actions: PlaylistActions,
    onSelect: (Long) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    var menuPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(PlaylistSort.OWN) }
    var sorting by remember { mutableStateOf(false) }
    val search = Search(query)
    val shownAuto = autoLists.filterKeys { search.matches(it.title) }
    val shown = remember(playlists, query, sort) { playlistsView(playlists, query, sort) }
    StripPage(
        search = StripSearch("search playlists", query) { query = it }.takeIf { playlists.isNotEmpty() },
        inset = 16.dp,
        buttons = { SortButton(sort.label, "playlists") { sorting = true } },
    ) { controls -> Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = LocalStripRoom.current)) {
        if (playlists.isNotEmpty() && LocalLandscape.current) {
            controls()
            Rule()
        }
        if (shownAuto.isEmpty() && shown.isEmpty()) {
            BasicText("No playlists match this search.", style = RelayType.Metadata, modifier = Modifier.padding(16.dp))
        }
        shownAuto.forEach { (list, songs) ->
            PlaylistListRow(
                title = list.title,
                meta = trackCountLabel(songs.size),
                description = "Open ${list.title} tracks",
                leading = { RelayIcon(list.icon, null, tint = RelayColors.Signal, size = 20.dp) },
                onClick = { onOpenAuto(list) },
            )
            Rule()
        }
        shown.forEach { playlist ->
            PlaylistListRow(
                title = playlist.name,
                meta = trackCountLabel(playlist.trackCount),
                description = "Open playlist ${playlist.name}",
                onClick = { onSelect(playlist.id) },
                onOptions = { menuPlaylist = playlist },
            )
            Rule()
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .semantics(mergeDescendants = true) { contentDescription = "Create a new playlist" }
                .clickable(role = Role.Button) { creating = true }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RelayIcon(RelayIcons.Add, null, tint = RelayColors.Signal, size = 22.dp)
            BasicText("new playlist", style = PlaylistName.copy(color = RelayColors.Signal), modifier = Modifier.padding(start = 12.dp))
        }
    } }
    if (sorting) PickerSheet("sort by", PlaylistSort.entries, sort, { it.label }, { sorting = false }) { sort = it }
    if (creating) PlaylistNameSheet("New playlist", "CREATE PLAYLIST", "", onCreatePlaylist) { creating = false }
    menuPlaylist?.let { playlist ->
        PlaylistOptionsMenu(playlist, actions, onOpen = { onSelect(playlist.id) }) { menuPlaylist = null }
    }
}

private val AutoList.icon
    get() = when (this) {
        AutoList.LIKED -> RelayIcons.HeartFilled
        AutoList.ADDED -> RelayIcons.Add
        AutoList.PLAYED -> RelayIcons.History
    }
private val PlaylistName get() = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp)

@Composable
private fun PlaylistListRow(
    title: String,
    meta: String,
    description: String,
    onClick: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    onOptions: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                stateDescription = meta
            }
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClickLabel = "Options for $title", onLongClick = onOptions)
            .padding(start = 16.dp, end = if (onOptions == null) 16.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) Box(modifier = Modifier.width(32.dp)) { leading() }
        Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
            MovingName(title, PlaylistName)
            BasicText(meta, style = RelayType.Kicker, modifier = Modifier.padding(top = 2.dp))
        }
        if (onOptions == null) RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
        else RelayIconButton(RelayIcons.More, "Options for $title", onOptions, tint = RelayColors.Muted, size = 20.dp)
    }
}

/** Names a playlist, a new one or one that has a name. */
@Composable
internal fun PlaylistNameSheet(title: String, action: String, current: String, onName: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(current) }
    RelaySheet(title, onDismiss) { close ->
        val ready = name.isNotBlank() && name.trim() != current
        val done = { onName(name.trim()); close() }
        Column(Modifier.padding(horizontal = 16.dp)) {
            RelayField("PLAYLIST NAME", name, { name = it }, onDone = { if (ready) done() })
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransportAction("CANCEL", "Cancel", true, close, Modifier.weight(1f), kind = ActionKind.QUIET)
                TransportAction(action, action.lowercase().replaceFirstChar(Char::uppercase), ready, done, Modifier.weight(1f), kind = ActionKind.MAIN)
            }
        }
    }
}

/** A playlist that fills itself, shown the way an album is. */
@Composable
internal fun AutoListScreen(list: AutoList, tracks: List<Track>, onPlayIndex: (Int) -> Unit, songList: SongList) {
    CollectionDetail(
        artworkUri = tracks.firstOrNull()?.artworkUri,
        title = list.title,
        subtitle = "PLAYLIST",
        meta = if (tracks.isEmpty()) "EMPTY PLAYLIST" else trackCountLabel(tracks.size).uppercase(),
        playDescription = "Play ${list.title} tracks",
        onPlay = { onPlayIndex(PLAY_ALL) },
    ) {
        songList(
            tracks,
            playAtIndex(tracks, onPlayIndex),
            list.empty,
            Modifier.weight(1f),
        )
    }
}

/** Everything that can be done with a playlist. [onOpen] is null on its own page. */
@Composable
internal fun PlaylistOptionsMenu(playlist: Playlist, actions: PlaylistActions, onOpen: (() -> Unit)?, onDismiss: () -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    LaunchedEffect(playlist.id) { if (actions.songsOf(playlist) == null) actions.onLoad(playlist) }
    val songs = actions.songsOf(playlist).orEmpty()
    when {
        renaming -> PlaylistNameSheet("Rename ${playlist.name}", "SAVE NAME", playlist.name, { actions.onRename(playlist, it) }, onDismiss)
        deleting -> AskSheet(
            "Delete ${playlist.name}?",
            "The playlist goes for good. Its songs stay in your library.",
            "DELETE PLAYLIST",
            { actions.onDelete(playlist) },
            onDismiss,
        )
        else -> RelaySheet(playlist.name, onDismiss, trackCountLabel(playlist.trackCount)) { close ->
            val some = playlist.trackCount > 0
            OptionRow("play", "Play playlist ${playlist.name}", { actions.onPlay(playlist); close() }, value = "", enabled = some)
            OptionRow("play next", "Play ${playlist.name} after the current track", { actions.onPlayNext(songs); close() }, value = "", enabled = songs.isNotEmpty())
            OptionRow("add to queue", "Add ${playlist.name} to the end of the queue", { actions.onEnqueue(songs); close() }, value = "", enabled = songs.isNotEmpty())
            onOpen?.let { open -> OptionRow("open", "Open playlist ${playlist.name}", { open(); close() }) }
            OptionRow("rename", "Rename ${playlist.name}", { renaming = true })
            OptionRow("delete", "Delete playlist ${playlist.name}", { deleting = true })
        }
    }
}

/** The playlists to add to, and a field for a new one. */
@Composable
internal fun PlaylistChoices(
    what: String,
    playlists: List<Playlist>,
    onPick: (Long) -> Unit,
    onCreateAndAdd: (String) -> Unit,
    modifier: Modifier = Modifier,
    listHeight: Modifier = Modifier,
) = Column(modifier) {
    var newName by remember(what) { mutableStateOf("") }
    Column(modifier = listHeight.padding(top = 8.dp)) {
        if (playlists.isEmpty()) BasicText("No playlists yet. Name one below.", style = RelayType.Metadata)
        playlists.forEach { playlist ->
            BasicText(
                playlist.name,
                style = RelayType.Track,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .border(1.dp, RelayColors.Line)
                    .semantics { contentDescription = "Add to ${playlist.name}" }
                    .clickable(role = Role.Button) { onPick(playlist.id) }
                    .padding(horizontal = 12.dp, vertical = 14.dp),
            )
        }
    }
    NewPlaylistField(newName, { newName = it }, "CREATE + ADD", "Create playlist and add $what", { onCreateAndAdd(newName) })
}

@Composable
internal fun NewPlaylistField(
    name: String,
    onName: (String) -> Unit,
    action: String,
    description: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) = Row(modifier = modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    RelayField(
        "NEW PLAYLIST NAME",
        name,
        onName,
        Modifier.weight(1f),
        hint = "new playlist",
        named = false,
        onDone = { if (name.isNotBlank()) onAction() },
    )
    TransportAction(label = action, description = description, enabled = name.isNotBlank(), onClick = onAction, kind = ActionKind.MAIN)
}

/** Playlist search that ignores case and accents and keeps each track's original index for edits. */
internal fun filteredPlaylistEntries(tracks: List<Track>, query: String): List<IndexedValue<Track>> =
    tracks.withIndex().toList().matching(query)

private fun List<IndexedValue<Track>>.matching(query: String): List<IndexedValue<Track>> {
    val search = Search(query)
    return filter { (_, track) -> search.matches(track.title, track.artist, track.album) }
}

/** The songs of a playlist sorted for the eye only: each keeps its place in the playlist. Null is the playlist's own order. */
internal fun sortedPlaylistEntries(tracks: List<Track>, sort: LibrarySort?): List<IndexedValue<Track>> {
    val entries = tracks.withIndex().toList()
    return if (sort == null) entries else entries.sortedWith(compareBy(trackOrder(sort)) { it.value })
}

private val LibrarySort?.playlistLabel get() = this?.name?.lowercase() ?: "playlist order"

/** How the list of playlists is ordered. */
enum class PlaylistSort(val label: String) { OWN("usual order"), NAME("name"), SONGS("most songs") }

internal fun playlistsView(playlists: List<Playlist>, query: String, sort: PlaylistSort): List<Playlist> {
    val search = Search(query)
    val found = playlists.filter { search.matches(it.name) }
    return when (sort) {
        PlaylistSort.OWN -> found
        PlaylistSort.NAME -> found.sortedBy { it.name.trim().lowercase() }
        PlaylistSort.SONGS -> found.sortedByDescending { it.trackCount }
    }
}
