package dev.relay.music

import dev.relay.music.settings.LibraryDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.playback.PlaybackState
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayTextField
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.asThemedTitle
import dev.relay.music.extension.ThemeLibraryLayout
import coil3.compose.AsyncImage

@Composable
internal fun TrackList(
    tracks: List<Track>,
    playbackState: PlaybackState,
    favoriteTrackKeys: Set<String>,
    trackFlags: Map<String, TrackFlags>,
    onTrackSelected: (Track) -> Unit,
    onFavoriteToggle: (Track) -> Unit,
    onTrackFlagsChange: (Track, TrackFlags) -> Unit,
    onMetadataReview: (Track) -> Unit,
    playlists: List<Playlist>,
    onAddToPlaylist: (Long, Track) -> Unit,
    onCreateAndAddToPlaylist: (String, Track) -> Unit,
    onPlayNext: (Track) -> Unit = {},
    onEnqueue: (Track) -> Unit = {},
    emptyMessage: String = "No tracks match this search.",
    modifier: Modifier = Modifier,
) {
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var pickerTrack by remember { mutableStateOf<Track?>(null) }
    Box(modifier = modifier.fillMaxSize()) {
        if (tracks.isEmpty()) {
            BasicText(
                text = emptyMessage,
                style = RelayType.Metadata,
                modifier = Modifier.padding(16.dp).semantics { contentDescription = emptyMessage },
            )
        }
        when (RelayPresentation.libraryLayout) {
            ThemeLibraryLayout.LIST -> androidx.compose.foundation.lazy.LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(count = tracks.size, key = { tracks[it].sourceId + ":" + tracks[it].id }) { index ->
                    val track = tracks[index]
                    TrackRow(
                        track = track,
                        active = playbackState.currentTrack?.let(::trackKey) == trackKey(track),
                        favorite = trackKey(track) in favoriteTrackKeys,
                        progress = if (playbackState.currentTrack?.let(::trackKey) == trackKey(track)) playbackProgress(playbackState) else 0f,
                        onClick = { onTrackSelected(track) },
                        onOptions = { menuTrack = track },
                    )
                    Rule()
                }
            }
            ThemeLibraryLayout.GRID -> LazyVerticalGrid(
                columns = GridCells.Adaptive(156.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(tracks, key = ::trackKey) { track ->
                    TrackGridCard(
                        track = track,
                        active = playbackState.currentTrack?.let(::trackKey) == trackKey(track),
                        progress = if (playbackState.currentTrack?.let(::trackKey) == trackKey(track)) playbackProgress(playbackState) else 0f,
                        onClick = { onTrackSelected(track) },
                        onOptions = { menuTrack = track },
                    )
                }
            }
        }
        menuTrack?.let { track ->
            TrackOptionsMenu(
                track = track,
                favorite = trackKey(track) in favoriteTrackKeys,
                flags = trackFlags[trackKey(track)] ?: TrackFlags(),
                onDismiss = { menuTrack = null },
                onFavoriteToggle = { onFavoriteToggle(track); menuTrack = null },
                onMetadata = { onMetadataReview(track); menuTrack = null },
                onAddToPlaylist = { pickerTrack = track; menuTrack = null },
                onPlayNext = { onPlayNext(track); menuTrack = null },
                onEnqueue = { onEnqueue(track); menuTrack = null },
                onFlagsChange = { flags -> onTrackFlagsChange(track, flags); menuTrack = null },
            )
        }
        pickerTrack?.let { track ->
            PlaylistPickerOverlay(
                track = track,
                playlists = playlists,
                onPick = { playlistId -> onAddToPlaylist(playlistId, track); pickerTrack = null },
                onCreateAndAdd = { name -> onCreateAndAddToPlaylist(name, track); pickerTrack = null },
                onDismiss = { pickerTrack = null },
            )
        }
    }
}

@Composable
private fun TrackGridCard(
    track: Track,
    active: Boolean,
    progress: Float,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    val effective = track.resolveEffectiveMetadata()
    val haptics = LocalRelayHaptics.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (active) RelayColors.Panel else RelayColors.Ink)
            .semantics { contentDescription = "Play ${effective.display.title} by ${effective.display.artist}" }
            .combinedClickable(role = Role.Button, onClick = { haptics.perform(HapticAction.SELECT_TRACK); onClick() }, onLongClick = onOptions),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(RelayColors.Panel)) {
            track.artworkUri?.let { artworkUri ->
                AsyncImage(
                    model = artworkUri,
                    contentDescription = "Album cover for ${effective.display.album}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (active) Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(4.dp).background(RelayColors.Signal),
            )
        }
        MovingName(
            text = effective.display.title,
            style = RelayType.Track,
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
        )
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RelayMarqueeText(
                text = effective.display.artist,
                style = RelayType.Metadata,
                modifier = Modifier.weight(1f).padding(start = 12.dp, bottom = 10.dp),
            )
            BasicText(
                "⋮",
                style = RelayType.Track.copy(color = RelayColors.Muted),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = "Options for ${effective.display.title}" }
                    .clickable(role = Role.Button, onClick = onOptions)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            )
        }
    }
}

@Composable
internal fun TrackRow(
    track: Track,
    active: Boolean,
    favorite: Boolean,
    progress: Float,
    onClick: () -> Unit,
    onOptions: () -> Unit,
) {
    val effective = track.resolveEffectiveMetadata()
    val metadata = "${effective.display.artist} — ${effective.display.album}"
    val title = effective.display.title
    val haptics = LocalRelayHaptics.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .background(if (active) RelayColors.Panel else RelayColors.Ink)
            .semantics { contentDescription = "Play $title by ${effective.display.artist}" }
            .combinedClickable(role = Role.Button, onClick = { haptics.perform(HapticAction.SELECT_TRACK); onClick() }, onLongClick = onOptions),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (RelayPresentation.showIndexRail) Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .background(RelayColors.Line),
        ) {
            if (active) Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(progress)
                    .background(RelayColors.Signal),
            )
        }

        track.artworkUri?.let { artworkUri ->
            AsyncImage(
                model = artworkUri,
                contentDescription = "Album cover for ${effective.display.album}",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .width(48.dp)
                    .height(48.dp),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            MovingName(
                text = title.asThemedTitle(),
                style = RelayType.Track,
            )
            RelayMarqueeText(
                text = metadata,
                style = RelayType.Metadata,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        BasicText(
            text = track.durationMs?.let(::formatDuration) ?: "--:--",
            style = RelayType.Utility,
            modifier = Modifier.padding(start = 8.dp),
        )
        BasicText(
            text = "⋮",
            style = RelayType.Title.copy(color = RelayColors.Muted),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .semantics { contentDescription = "Options for $title" }
                .clickable(role = Role.Button, onClick = onOptions)
                .padding(horizontal = 16.dp),
        )
    }
}

@Composable
internal fun BoxScope.TrackOptionsMenu(
    track: Track,
    favorite: Boolean,
    flags: TrackFlags,
    onDismiss: () -> Unit,
    onFavoriteToggle: () -> Unit,
    onMetadata: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onPlayNext: () -> Unit,
    onEnqueue: () -> Unit,
    onFlagsChange: (TrackFlags) -> Unit,
) {
    val title = track.resolveEffectiveMetadata().display.title
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(RelayColors.Panel)
            .border(1.dp, RelayColors.Line)
            .padding(12.dp),
    ) {
        BasicText(title, style = RelayType.Track, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction(if (favorite) "UNSAVE" else "SAVE", "Toggle favorite", true, onFavoriteToggle, Modifier.weight(1f), HapticAction.FAVORITE)
            TransportAction("METADATA", "Edit metadata", true, onMetadata, Modifier.weight(1f))
            TransportAction("PLAYLIST", "Add to a playlist", true, onAddToPlaylist, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction("PLAY NEXT", "Play $title after the current track", true, onPlayNext, Modifier.weight(1f))
            TransportAction("QUEUE", "Add $title to the end of the queue", true, onEnqueue, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction(if (flags.hidden) "UNHIDE" else "HIDE", "Toggle hidden", true, { onFlagsChange(flags.copy(hidden = !flags.hidden)) }, Modifier.weight(1f))
            TransportAction(if (flags.pinned) "UNPIN" else "PIN", "Toggle pinned", true, { onFlagsChange(flags.copy(pinned = !flags.pinned)) }, Modifier.weight(1f))
            TransportAction(if (flags.archived) "UNARCHIVE" else "ARCHIVE", "Toggle archived", true, { onFlagsChange(flags.copy(archived = !flags.archived)) }, Modifier.weight(1f))
        }
        TransportAction("CLOSE", "Close track options", true, onDismiss, Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}

internal fun trackKey(track: Track): String = "${track.sourceId}\u0000${track.id}"

@Composable
internal fun EmptyLibrary() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = "No music found in the Relay music folder.",
            style = RelayType.Metadata,
            modifier = Modifier.semantics { contentDescription = "No music found in the Relay music folder" },
        )
    }
}

@Composable
internal fun LibraryMessage(
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            text = message,
            style = RelayType.Metadata.copy(textAlign = TextAlign.Center),
            modifier = Modifier.semantics { contentDescription = message },
        )
        TransportAction(
            label = actionLabel,
            description = actionLabel.lowercase(),
            enabled = true,
            onClick = onAction,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

/** One toolbar row for the library: search, sort and the album view chooser. */
@Composable
internal fun LibraryToolbar(
    query: String,
    sort: LibrarySort,
    density: LibraryDensity,
    onQueryChange: (String) -> Unit,
    onSortChange: (LibrarySort) -> Unit,
    onDensityChange: (LibraryDensity) -> Unit,
    showSort: Boolean,
    showDensity: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                BasicText(
                    text = "search library",
                    style = RelayType.Track.copy(color = RelayColors.Muted),
                )
            }
            RelayTextField(
                value = query,
                onValueChange = onQueryChange,
                textStyle = RelayType.Track.copy(color = RelayColors.Paper),
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawLine(
                            color = RelayColors.Line,
                            start = Offset(0f, size.height - 1f),
                            end = Offset(size.width, size.height - 1f),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    .padding(bottom = 7.dp)
                    .semantics { contentDescription = "Search library" },
            )
        }
        if (query.isNotEmpty()) {
            RelayIconButton(
                icon = RelayIcons.Close,
                description = "Clear the library search",
                onClick = { onQueryChange("") },
                tint = RelayColors.Muted,
            )
        }
        if (showSort) {
            RelayIconButton(
                icon = RelayIcons.Sort,
                description = "Sort by ${sort.name.lowercase()}; change library sort order",
                onClick = { onSortChange(LibrarySort.entries[(sort.ordinal + 1) % LibrarySort.entries.size]) },
                tint = RelayColors.Muted,
                hapticAction = HapticAction.TAB_CHANGE,
            )
        }
        if (showDensity) {
            val next = LibraryDensity.entries[(density.ordinal + 1) % LibraryDensity.entries.size]
            RelayIconButton(
                icon = when (density) {
                    LibraryDensity.THREE -> RelayIcons.Grid
                    LibraryDensity.TWO -> RelayIcons.Agenda
                    LibraryDensity.LIST -> RelayIcons.List
                },
                description = "Album layout: ${density.label.lowercase()}. Change layout",
                onClick = { onDensityChange(next) },
                tint = RelayColors.Signal,
                hapticAction = HapticAction.TAB_CHANGE,
            )
        }
    }
}
