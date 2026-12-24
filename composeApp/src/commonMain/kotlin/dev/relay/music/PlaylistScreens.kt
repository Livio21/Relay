package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
import dev.relay.music.playback.PLAY_ALL
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayTextField
import dev.relay.music.ui.RelayType

@Composable
internal fun PlaylistDetailScreen(
    playlist: Playlist,
    tracks: List<Track>?,
    playingTrackKey: String?,
    onPlayTrack: (Int) -> Unit,
    onRemoveEntry: (Int) -> Unit,
    onMoveEntry: (Int, Int) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onAddTracks: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var renameValue by remember { mutableStateOf(playlist.name) }
    var confirmDelete by remember { mutableStateOf(false) }
    var query by remember(playlist.id) { mutableStateOf("") }
    val loadedTracks = tracks.orEmpty()
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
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
            onPlay = { onPlayTrack(PLAY_ALL) },
        )
        Rule()
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TransportAction(
                label = "ADD TRACKS",
                description = "Add library tracks to ${playlist.name}",
                enabled = true,
                onClick = onAddTracks,
                modifier = Modifier.weight(1f),
            )
            TransportAction(
                label = if (editing) "DONE" else "EDIT",
                description = if (editing) "Finish editing" else "Reorder or remove tracks",
                enabled = !tracks.isNullOrEmpty() && (editing || query.isBlank()),
                onClick = { editing = !editing },
                modifier = Modifier.weight(1f),
            )
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            MetadataField(
                label = "SEARCH PLAYLIST",
                value = query,
                onValueChange = {
                    query = it
                    if (it.isNotBlank()) editing = false
                },
            )
        }
        if (editing) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TransportAction(
                    label = "RENAME",
                    description = "Rename playlist",
                    enabled = !renaming,
                    onClick = { renameValue = playlist.name; renaming = true },
                    modifier = Modifier.weight(1f),
                )
                TransportAction(
                    label = if (confirmDelete) "CONFIRM DELETE" else "DELETE",
                    description = if (confirmDelete) "Permanently delete ${playlist.name}" else "Delete playlist",
                    enabled = true,
                    onClick = { if (confirmDelete) onDelete() else confirmDelete = true },
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            confirmDelete = false
        }
        if (renaming) {
            RelayTextField(
                value = renameValue,
                onValueChange = { renameValue = it },
                textStyle = RelayType.Track.copy(color = RelayColors.Paper),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .border(width = 1.dp, color = RelayColors.Line)
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .semantics { contentDescription = "Playlist name" },
            )
            TransportAction(
                label = "SAVE NAME",
                description = "Save playlist name",
                enabled = renameValue.isNotBlank(),
                onClick = { onRename(renameValue); renaming = false },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        if (tracks != null && tracks.isEmpty()) {
            BasicText(
                "No tracks in this playlist yet.",
                style = RelayType.Metadata,
                modifier = Modifier.padding(16.dp),
            )
        } else {
            val visibleEntries = filteredPlaylistEntries(loadedTracks, query)
            if (visibleEntries.isEmpty()) {
                BasicText(
                    "No tracks match this search.",
                    style = RelayType.Metadata,
                    modifier = Modifier.padding(16.dp),
                )
            }
            visibleEntries.forEachIndexed { visibleIndex, entry ->
                val index = entry.index
                val track = entry.value
                TrackOrderRow(
                    index = index,
                    track = track,
                    active = playingTrackKey == trackKey(track),
                    editing = editing,
                    isFirst = visibleIndex == 0,
                    isLast = visibleIndex == visibleEntries.lastIndex,
                    onPlay = { onPlayTrack(index) },
                    onRemove = { onRemoveEntry(index) },
                    onMove = { delta -> onMoveEntry(index, delta) },
                )
            }
        }
    }
}

@Composable
internal fun PlaylistScreen(
    playlists: List<Playlist>,
    likedCount: Int,
    onOpenLiked: () -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onPlayPlaylist: (Long) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onSelect: (Long) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    var menuPlaylist by remember { mutableStateOf<Playlist?>(null) }
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            PlaylistListRow(
                title = LIKED_TITLE,
                meta = trackCountLabel(likedCount),
                description = "Open liked tracks",
                leading = { RelayIcon(RelayIcons.HeartFilled, null, tint = RelayColors.Signal, size = 20.dp) },
                onClick = onOpenLiked,
            )
            Rule()
            playlists.forEach { playlist ->
                PlaylistListRow(
                    title = playlist.name,
                    meta = trackCountLabel(playlist.trackCount),
                    description = "Open playlist ${playlist.name}",
                    onClick = { onSelect(playlist.id) },
                    onLongClick = { menuPlaylist = playlist },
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
        }
        if (creating) {
            NewPlaylistSheet(
                onCreate = { onCreatePlaylist(it); creating = false },
                onDismiss = { creating = false },
            )
        }
        menuPlaylist?.let { playlist ->
            PlaylistOptionsMenu(
                playlist = playlist,
                onPlay = { onPlayPlaylist(playlist.id); menuPlaylist = null },
                onOpen = { onSelect(playlist.id); menuPlaylist = null },
                onDelete = { onDeletePlaylist(playlist.id); menuPlaylist = null },
                onDismiss = { menuPlaylist = null },
            )
        }
    }
}

private const val LIKED_TITLE = "liked"
private val PlaylistName get() = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp)

@Composable
private fun PlaylistListRow(
    title: String,
    meta: String,
    description: String,
    onClick: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                stateDescription = meta
            }
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClickLabel = "Playlist options", onLongClick = onLongClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) Box(modifier = Modifier.width(32.dp)) { leading() }
        Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
            MovingName(title, PlaylistName)
            BasicText(meta, style = RelayType.Kicker, modifier = Modifier.padding(top = 2.dp))
        }
        RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
    }
}

/** Names a new playlist at the bottom of the screen, above the keyboard. */
@Composable
private fun BoxScope.NewPlaylistSheet(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    CloseOnBack(onDismiss)
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(RelayColors.Ink.copy(alpha = 0.62f))
            .clickable(interactionSource = null, indication = null, onClickLabel = "Close new playlist", onClick = onDismiss),
    )
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .imePadding()
            .background(RelayColors.Panel)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(bottom = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("NEW PLAYLIST", style = RelayType.Kicker.copy(color = RelayColors.Signal), modifier = Modifier.weight(1f))
            RelayIconButton(icon = RelayIcons.ChevronDown, description = "Close new playlist", onClick = onDismiss)
        }
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            MetadataField("PLAYLIST NAME", name) { name = it }
            TransportAction(
                "CREATE PLAYLIST",
                "Create playlist",
                name.isNotBlank(),
                { onCreate(name) },
                Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
    }
}

/** The liked songs, shown the way an album is. */
@Composable
internal fun LikedPlaylistScreen(tracks: List<Track>, onPlayIndex: (Int) -> Unit, songList: SongList) {
    CollectionDetail(
        artworkUri = tracks.firstOrNull()?.artworkUri,
        title = LIKED_TITLE,
        subtitle = "PLAYLIST",
        meta = if (tracks.isEmpty()) "EMPTY PLAYLIST" else trackCountLabel(tracks.size).uppercase(),
        playDescription = "Play liked tracks",
        onPlay = { onPlayIndex(PLAY_ALL) },
    ) {
        songList(
            tracks,
            playAtIndex(tracks, onPlayIndex),
            "No liked tracks yet. Tap the heart on a track to add one.",
            Modifier.weight(1f),
        )
    }
}

@Composable
private fun BoxScope.PlaylistOptionsMenu(
    playlist: Playlist,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmDelete by remember(playlist.id) { mutableStateOf(false) }
    CloseOnBack(onDismiss)
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(RelayColors.Panel)
            .border(1.dp, RelayColors.Line)
            .padding(12.dp),
    ) {
        MovingName(playlist.name, style = RelayType.Track)
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction("PLAY", "Play playlist ${playlist.name}", true, onPlay, Modifier.weight(1f))
            TransportAction("OPEN", "Open playlist ${playlist.name}", true, onOpen, Modifier.weight(1f))
            TransportAction(
                if (confirmDelete) "CONFIRM" else "DELETE",
                if (confirmDelete) "Permanently delete ${playlist.name}" else "Delete playlist ${playlist.name}",
                true,
                { if (confirmDelete) onDelete() else confirmDelete = true },
                Modifier.weight(1f),
            )
        }
        TransportAction("CLOSE", "Close playlist options", true, onDismiss, Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

/** Bottom overlay used anywhere a track can be added to a playlist. */
@Composable
internal fun BoxScope.PlaylistPickerOverlay(
    /** What gets added: a track's title, or how many tracks. */
    what: String,
    playlists: List<Playlist>,
    onPick: (Long) -> Unit,
    onCreateAndAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    CloseOnBack(onDismiss)
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(RelayColors.Panel)
            .border(1.dp, RelayColors.Line)
            .padding(12.dp),
    ) {
        BasicText("ADD TO PLAYLIST", style = RelayType.Utility.copy(color = RelayColors.Muted))
        BasicText(
            what,
            style = RelayType.Track,
            modifier = Modifier.padding(top = 4.dp),
        )
        PlaylistChoices(what, playlists, onPick, onCreateAndAdd, listHeight = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()))
        TransportAction("CLOSE", "Close playlist picker", true, onDismiss, Modifier.fillMaxWidth().padding(top = 8.dp))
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
    RelayTextField(
        value = name,
        onValueChange = onName,
        textStyle = RelayType.Track.copy(color = RelayColors.Paper),
        modifier = Modifier
            .weight(1f)
            .border(1.dp, RelayColors.Line)
            .padding(horizontal = 12.dp, vertical = 14.dp)
            .semantics { contentDescription = "New playlist name" },
    )
    TransportAction(label = action, description = description, enabled = name.isNotBlank(), onClick = onAction)
}

/** Case-insensitive playlist search that keeps each track's original index for edits. */
internal fun filteredPlaylistEntries(tracks: List<Track>, query: String): List<IndexedValue<Track>> {
    val needle = query.trim()
    return tracks.withIndex().filter { (_, track) ->
        needle.isEmpty() ||
            track.title.contains(needle, ignoreCase = true) ||
            track.artist.contains(needle, ignoreCase = true) ||
            track.album?.contains(needle, ignoreCase = true) == true
    }
}
