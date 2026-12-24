package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags
import dev.relay.music.playback.PlaybackState
import dev.relay.music.model.Playlist
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayTextField
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.RelayMarqueeText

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
                else -> "${loadedTracks.size} TRACKS"
            },
            playDescription = "Play playlist ${playlist.name}",
            onPlay = { onPlayTrack(0) },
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

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun PlaylistScreen(
    playlists: List<Playlist>,
    trackCounts: Map<Long, Int> = emptyMap(),
    likedCount: Int = 0,
    onOpenLiked: () -> Unit = {},
    onCreatePlaylist: (String) -> Unit,
    onPlayPlaylist: (Long) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    onSelect: (Long) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var menuPlaylist by remember { mutableStateOf<Playlist?>(null) }
    BackHandler(enabled = creating || menuPlaylist != null) {
        if (creating) {
            creating = false
            name = ""
        } else {
            menuPlaylist = null
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            PlaylistListRow(
                title = "liked",
                meta = playlistTracksLabel(likedCount),
                description = "Open liked tracks",
                leading = { RelayIcon(RelayIcons.Heart, null, tint = RelayColors.Signal, size = 20.dp) },
                onClick = onOpenLiked,
            )
            Rule()
            playlists.forEach { playlist ->
                PlaylistListRow(
                    title = playlist.name,
                    meta = playlistTracksLabel(trackCounts[playlist.id] ?: 0),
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
                    .semantics { contentDescription = "Create a new playlist" }
                    .clickable(role = Role.Button) {
                        name = ""
                        creating = true
                    }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RelayIcon(RelayIcons.Add, null, tint = RelayColors.Signal, size = 22.dp)
                BasicText(
                    "new playlist",
                    style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp, color = RelayColors.Signal),
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
        if (creating) {
            NewPlaylistSheet(
                name = name,
                onNameChange = { name = it },
                onCreate = {
                    if (name.isNotBlank()) {
                        onCreatePlaylist(name)
                        name = ""
                        creating = false
                    }
                },
                onDismiss = {
                    creating = false
                    name = ""
                },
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

private fun playlistTracksLabel(count: Int): String = if (count == 1) "1 track" else "$count tracks"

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
            .semantics { contentDescription = description }
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Box(modifier = Modifier.width(28.dp)) { leading() }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = if (leading == null) 0.dp else 8.dp),
        ) {
            RelayMarqueeText(
                text = title,
                style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp),
            )
            BasicText(meta, style = RelayType.Kicker, modifier = Modifier.padding(top = 2.dp))
        }
        RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
    }
}

@Composable
private fun BoxScope.NewPlaylistSheet(
    name: String,
    onNameChange: (String) -> Unit,
    onCreate: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(RelayColors.Ink.copy(alpha = 0.62f))
            .clickable(onClick = onDismiss),
    )
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(RelayColors.Panel)
            .navigationBarsPadding()
            .clickable(onClick = {}),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("NEW PLAYLIST", style = RelayType.Kicker.copy(color = RelayColors.Signal))
            Box(Modifier.weight(1f))
            RelayIconButton(
                icon = RelayIcons.ChevronDown,
                description = "Close new playlist",
                onClick = onDismiss,
                tint = RelayColors.Paper,
            )
        }
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            MetadataField("PLAYLIST NAME", name, onNameChange)
            TransportAction(
                "CREATE PLAYLIST",
                "Create the playlist named ${name.trim()}",
                name.isNotBlank(),
                onCreate,
                Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
        Box(Modifier.heightIn(min = 12.dp))
    }
}

/** The liked songs page, opened as the default playlist from the Playlists list. */
@Composable
internal fun LikedPlaylistScreen(
    tracks: List<Track>,
    playbackState: PlaybackState,
    favoriteTrackKeys: Set<String>,
    trackFlags: Map<String, TrackFlags>,
    playlists: List<Playlist>,
    metadataReviewKeys: Set<String>,
    onPlayIndex: (Int) -> Unit,
    onFavoriteToggle: (Track) -> Unit,
    onTrackFlagsChange: (Track, TrackFlags) -> Unit,
    onMetadataReview: (Track) -> Unit,
    onAddToPlaylist: (Long, Track) -> Unit,
    onCreateAndAddToPlaylist: (String, Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onEnqueue: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    CollectionDetail(
        artworkUri = tracks.firstOrNull()?.artworkUri,
        title = "liked",
        subtitle = "PLAYLIST",
        meta = if (tracks.isEmpty()) "EMPTY" else if (tracks.size == 1) "1 TRACK" else "${tracks.size} TRACKS",
        playDescription = "Play liked tracks",
        onPlay = { if (tracks.isNotEmpty()) onPlayIndex(0) },
        modifier = modifier,
    ) {
        TrackList(
            tracks = tracks,
            playbackState = playbackState,
            favoriteTrackKeys = favoriteTrackKeys,
            trackFlags = trackFlags,
            onTrackSelected = { track ->
                val index = tracks.indexOfFirst { trackKey(it) == trackKey(track) }
                if (index >= 0) onPlayIndex(index)
            },
            onFavoriteToggle = onFavoriteToggle,
            onTrackFlagsChange = onTrackFlagsChange,
            onMetadataReview = onMetadataReview,
            playlists = playlists,
            onAddToPlaylist = onAddToPlaylist,
            onCreateAndAddToPlaylist = onCreateAndAddToPlaylist,
            onPlayNext = onPlayNext,
            onEnqueue = onEnqueue,
            metadataReviewKeys = metadataReviewKeys,
            emptyMessage = "No liked tracks yet. Tap the heart on a track to add one.",
            modifier = Modifier.weight(1f),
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
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(RelayColors.Panel)
            .border(1.dp, RelayColors.Line)
            .padding(12.dp),
    ) {
        RelayMarqueeText(playlist.name, style = RelayType.Track)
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
    track: Track,
    playlists: List<Playlist>,
    onPick: (Long) -> Unit,
    onCreateAndAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember(track) { mutableStateOf("") }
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
            track.title,
            style = RelayType.Track,
            modifier = Modifier.padding(top = 4.dp),
        )
        Column(modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
            if (playlists.isEmpty()) {
                BasicText("No playlists yet — create one below.", style = RelayType.Metadata)
            }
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
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RelayTextField(
                value = newName,
                onValueChange = { newName = it },
                textStyle = RelayType.Track.copy(color = RelayColors.Paper),
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, RelayColors.Line)
                    .padding(horizontal = 12.dp, vertical = 14.dp)
                    .semantics { contentDescription = "New playlist name" },
            )
            TransportAction(
                label = "CREATE + ADD",
                description = "Create playlist and add ${track.title}",
                enabled = newName.isNotBlank(),
                onClick = { onCreateAndAdd(newName) },
            )
        }
        TransportAction("CLOSE", "Close playlist picker", true, onDismiss, Modifier.fillMaxWidth().padding(top = 8.dp))
    }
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
