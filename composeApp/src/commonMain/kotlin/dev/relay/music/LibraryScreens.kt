package dev.relay.music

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
import androidx.compose.ui.backhandler.BackHandler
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
import androidx.compose.ui.unit.sp
import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.playback.PlaybackState
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayTextField
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.asThemedTitle
import dev.relay.music.extension.ThemeLibraryLayout
import coil3.compose.AsyncImage

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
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
    metadataReviewKeys: Set<String> = emptySet(),
    modifier: Modifier = Modifier,
) {
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var optionTab by remember(menuTrack?.let(::trackKey)) { mutableStateOf(TrackOptionTab.PLAY) }
    var pickerTrack by remember { mutableStateOf<Track?>(null) }
    // Back closes the local layer first: playlist picker, then the options accordion.
    BackHandler(enabled = menuTrack != null || pickerTrack != null) {
        if (pickerTrack != null) pickerTrack = null else menuTrack = null
    }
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
                    val expanded = menuTrack?.let(::trackKey) == trackKey(track)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        TrackRow(
                            track = track,
                            active = playbackState.currentTrack?.let(::trackKey) == trackKey(track),
                            favorite = trackKey(track) in favoriteTrackKeys,
                            progress = if (playbackState.currentTrack?.let(::trackKey) == trackKey(track)) playbackProgress(playbackState) else 0f,
                            onClick = { onTrackSelected(track) },
                            onOptions = { menuTrack = if (expanded) null else track },
                            onFavoriteToggle = { onFavoriteToggle(track) },
                            expanded = expanded,
                        )
                        if (expanded) {
                            TrackOptionsAccordion(
                                track = track,
                                flags = trackFlags[trackKey(track)] ?: TrackFlags(),
                                showMetadataReview = trackKey(track) in metadataReviewKeys,
                                selectedTab = optionTab,
                                onSelectTab = { optionTab = it },
                                onAddToPlaylist = { pickerTrack = track; menuTrack = null },
                                onMetadata = { onMetadataReview(track); menuTrack = null },
                                onPlayNext = { onPlayNext(track); menuTrack = null },
                                onEnqueue = { onEnqueue(track); menuTrack = null },
                                onFlagsChange = { flags -> onTrackFlagsChange(track, flags); menuTrack = null },
                            )
                        }
                        Rule()
                    }
                }
            }
            ThemeLibraryLayout.GRID -> LazyVerticalGrid(
                columns = GridCells.Adaptive(156.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(tracks, key = ::trackKey) { track ->
                    val expanded = menuTrack?.let(::trackKey) == trackKey(track)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        TrackGridCard(
                            track = track,
                            active = playbackState.currentTrack?.let(::trackKey) == trackKey(track),
                            favorite = trackKey(track) in favoriteTrackKeys,
                            progress = if (playbackState.currentTrack?.let(::trackKey) == trackKey(track)) playbackProgress(playbackState) else 0f,
                            onClick = { onTrackSelected(track) },
                            onOptions = { menuTrack = if (expanded) null else track },
                            onFavoriteToggle = { onFavoriteToggle(track) },
                            expanded = expanded,
                        )
                        if (expanded) {
                            TrackOptionsAccordion(
                                track = track,
                                flags = trackFlags[trackKey(track)] ?: TrackFlags(),
                                showMetadataReview = trackKey(track) in metadataReviewKeys,
                                selectedTab = optionTab,
                                onSelectTab = { optionTab = it },
                                onAddToPlaylist = { pickerTrack = track; menuTrack = null },
                                onMetadata = { onMetadataReview(track); menuTrack = null },
                                onPlayNext = { onPlayNext(track); menuTrack = null },
                                onEnqueue = { onEnqueue(track); menuTrack = null },
                                onFlagsChange = { flags -> onTrackFlagsChange(track, flags); menuTrack = null },
                            )
                        }
                    }
                }
            }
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

internal enum class TrackOptionTab(val label: String) {
    PLAY("play"),
    ORGANIZE("organize"),
    METADATA("metadata"),
}

/** The track's own options, inside the row rather than in a sheet over the list. */
@Composable
private fun TrackOptionsAccordion(
    track: Track,
    flags: TrackFlags,
    showMetadataReview: Boolean,
    selectedTab: TrackOptionTab,
    onSelectTab: (TrackOptionTab) -> Unit,
    onAddToPlaylist: () -> Unit,
    onMetadata: () -> Unit,
    onPlayNext: () -> Unit,
    onEnqueue: () -> Unit,
    onFlagsChange: (TrackFlags) -> Unit,
) {
    val title = track.resolveEffectiveMetadata().display.title
    val tabs = if (showMetadataReview) TrackOptionTab.entries else TrackOptionTab.entries.filterNot { it == TrackOptionTab.METADATA }
    val activeTab = if (tabs.contains(selectedTab)) selectedTab else TrackOptionTab.PLAY
    Column(modifier = Modifier.fillMaxWidth().background(RelayColors.Panel)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            tabs.forEach { tab ->
                val selected = tab == activeTab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .semantics { contentDescription = "Show ${tab.label} options for $title" }
                        .clickable(role = Role.Tab) { onSelectTab(tab) },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Column {
                        BasicText(
                            tab.label,
                            style = RelayType.Track.copy(
                                fontSize = 14.sp,
                                color = if (selected) RelayColors.Signal else RelayColors.Muted,
                            ),
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(if (selected) RelayColors.Signal else androidx.compose.ui.graphics.Color.Transparent),
                        )
                    }
                }
            }
        }
        when (activeTab) {
            TrackOptionTab.PLAY -> {
                TrackOptionRow("play next", "Play $title after the current track", onPlayNext)
                TrackOptionRow("queue", "Add $title to the end of the queue", onEnqueue)
            }
            TrackOptionTab.ORGANIZE -> {
                TrackOptionRow("add to playlist", "Add $title to a playlist", onAddToPlaylist)
                TrackOptionRow(
                    if (flags.hidden) "unhide" else "hide",
                    if (flags.hidden) "Stop hiding $title from the library" else "Hide $title from the library",
                    { onFlagsChange(flags.copy(hidden = !flags.hidden)) },
                )
                TrackOptionRow(
                    if (flags.pinned) "unpin" else "pin",
                    if (flags.pinned) "Stop pinning $title to the top" else "Pin $title to the top",
                    { onFlagsChange(flags.copy(pinned = !flags.pinned)) },
                )
                TrackOptionRow(
                    if (flags.archived) "unarchive" else "archive",
                    if (flags.archived) "Restore $title to the library" else "Archive $title out of the library",
                    { onFlagsChange(flags.copy(archived = !flags.archived)) },
                )
            }
            TrackOptionTab.METADATA -> {
                TrackOptionRow("review metadata", "Fix title, artist, album or artwork for $title", onMetadata)
            }
        }
    }
}

@Composable
private fun TrackOptionRow(label: String, description: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = description }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = RelayType.Track)
        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
    }
}

@Composable
private fun TrackGridCard(
    track: Track,
    active: Boolean,
    favorite: Boolean,
    progress: Float,
    onClick: () -> Unit,
    onOptions: () -> Unit,
    onFavoriteToggle: () -> Unit = {},
    expanded: Boolean = false,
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
            if (track.artworkUri == null) {
                BasicText(
                    "NO ART",
                    style = RelayType.Kicker.copy(fontSize = 8.sp),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            if (active) Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(4.dp).background(RelayColors.Signal),
            )
        }
        RelayMarqueeText(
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
            RelayIconButton(
                icon = RelayIcons.Heart,
                description = if (favorite) "Remove ${effective.display.title} from liked" else "Add ${effective.display.title} to liked",
                onClick = onFavoriteToggle,
                tint = if (favorite) RelayColors.Signal else RelayColors.Muted,
                size = 20.dp,
            )
            BasicText(
                if (expanded) "⌃" else "⋮",
                style = RelayType.Track.copy(color = if (expanded) RelayColors.Signal else RelayColors.Muted),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = if (expanded) "Close options for ${effective.display.title}" else "Options for ${effective.display.title}" }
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
    onFavoriteToggle: () -> Unit = {},
    expanded: Boolean = false,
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
        } ?: Box(
            modifier = Modifier
                .padding(start = 12.dp)
                .width(48.dp)
                .height(48.dp)
                .background(RelayColors.Panel)
                .semantics { contentDescription = "No album artwork" },
            contentAlignment = Alignment.Center,
        ) {
            BasicText("NO ART", style = RelayType.Kicker.copy(fontSize = 8.sp))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            RelayMarqueeText(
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
        RelayIconButton(
            icon = RelayIcons.Heart,
            description = if (favorite) "Remove $title from liked" else "Add $title to liked",
            onClick = onFavoriteToggle,
            tint = if (favorite) RelayColors.Signal else RelayColors.Muted,
            size = 22.dp,
        )
        BasicText(
            text = if (expanded) "⌃" else "⋮",
            style = RelayType.Title.copy(color = if (expanded) RelayColors.Signal else RelayColors.Muted),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .semantics { contentDescription = if (expanded) "Close options for $title" else "Options for $title" }
                .clickable(role = Role.Button, onClick = onOptions)
                .padding(horizontal = 16.dp),
        )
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
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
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
