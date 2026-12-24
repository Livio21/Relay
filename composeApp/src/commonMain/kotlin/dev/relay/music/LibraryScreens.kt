package dev.relay.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.relay.music.extension.ThemeLibraryLayout
import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.playback.PlaybackState
import dev.relay.music.settings.LibraryDensity
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayTextField
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.asThemedTitle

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
    var openKey by remember { mutableStateOf<String?>(null) }
    var pickerTrack by remember { mutableStateOf<Track?>(null) }
    val playingKey = playbackState.currentTrack?.let(::trackKey)
    val options: @Composable (Track) -> Unit = { track ->
        TrackOptions(
            track = track,
            flags = trackFlags[trackKey(track)] ?: TrackFlags(),
            onClose = { openKey = null },
            onMetadata = { onMetadataReview(track) },
            onAddToPlaylist = { pickerTrack = track },
            onPlayNext = { onPlayNext(track) },
            onEnqueue = { onEnqueue(track) },
            onFlagsChange = { flags -> onTrackFlagsChange(track, flags) },
        )
    }
    val toggleOptions: (Track) -> Unit = { track -> openKey = trackKey(track).takeIf { it != openKey } }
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
                items(count = tracks.size, key = { trackKey(tracks[it]) }) { index ->
                    val track = tracks[index]
                    val key = trackKey(track)
                    Column {
                        TrackRow(
                            track = track,
                            active = playingKey == key,
                            favorite = key in favoriteTrackKeys,
                            progress = if (playingKey == key) playbackProgress(playbackState) else 0f,
                            optionsOpen = openKey == key,
                            onClick = { onTrackSelected(track) },
                            onFavoriteToggle = { onFavoriteToggle(track) },
                            onOptions = { toggleOptions(track) },
                        )
                        AnimatedVisibility(openKey == key, enter = expandVertically(), exit = shrinkVertically()) { options(track) }
                        Rule()
                    }
                }
            }
            ThemeLibraryLayout.GRID -> BoxWithConstraints {
                val columns = (maxWidth / 156.dp).toInt().coerceAtLeast(1)
                // The options take the full width under the line of covers that holds the song.
                val openAt = tracks.indexOfFirst { trackKey(it) == openKey }
                val split = if (openAt < 0) tracks.size else ((openAt / columns + 1) * columns).coerceAtMost(tracks.size)
                val card: @Composable (Track) -> Unit = { track ->
                    val key = trackKey(track)
                    TrackGridCard(
                        track = track,
                        active = playingKey == key,
                        favorite = key in favoriteTrackKeys,
                        progress = if (playingKey == key) playbackProgress(playbackState) else 0f,
                        optionsOpen = openKey == key,
                        onClick = { onTrackSelected(track) },
                        onFavoriteToggle = { onFavoriteToggle(track) },
                        onOptions = { toggleOptions(track) },
                    )
                }
                LazyVerticalGrid(columns = GridCells.Fixed(columns), modifier = Modifier.fillMaxSize()) {
                    items(tracks.subList(0, split), key = ::trackKey) { card(it) }
                    if (openAt >= 0) item(key = "options", span = { GridItemSpan(maxLineSpan) }) { options(tracks[openAt]) }
                    items(tracks.subList(split, tracks.size), key = ::trackKey) { card(it) }
                }
            }
        }
        pickerTrack?.let { track ->
            CloseOnBack { pickerTrack = null }
            PlaylistPickerOverlay(
                what = track.title,
                playlists = playlists,
                onPick = { playlistId -> onAddToPlaylist(playlistId, track); pickerTrack = null },
                onCreateAndAdd = { name -> onCreateAndAddToPlaylist(name, track); pickerTrack = null },
                onDismiss = { pickerTrack = null },
            )
        }
    }
}

private val TRACK_OPTION_TABS = listOf("play", "organize", "metadata")

/** A song's options, opened inside its own row so the list stays in view. Each choice closes them. */
@Composable
internal fun TrackOptions(
    track: Track,
    flags: TrackFlags,
    onClose: () -> Unit,
    onMetadata: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onPlayNext: () -> Unit,
    onEnqueue: () -> Unit,
    onFlagsChange: (TrackFlags) -> Unit,
) {
    val title = track.resolveEffectiveMetadata().display.title
    var tab by remember { mutableStateOf(0) }
    CloseOnBack(onClose)
    val choose: (() -> Unit) -> () -> Unit = { action -> { action(); onClose() } }
    Column(modifier = Modifier.fillMaxWidth().background(RelayColors.Panel).padding(bottom = 4.dp)) {
        RelayTabs(TRACK_OPTION_TABS, tab, { tab = it }, small = true) { "Show $it options for $title" }
        when (tab) {
            0 -> {
                OptionRow("play next", "Play $title after the current track", choose(onPlayNext), value = "")
                OptionRow("add to queue", "Add $title to the end of the queue", choose(onEnqueue), value = "")
            }
            1 -> {
                OptionRow("add to playlist", "Add $title to a playlist", choose(onAddToPlaylist))
                OptionRow(
                    if (flags.pinned) "unpin" else "pin",
                    if (flags.pinned) "Stop pinning $title to the top" else "Pin $title to the top",
                    choose { onFlagsChange(flags.copy(pinned = !flags.pinned)) },
                )
                OptionRow(
                    if (flags.hidden) "unhide" else "hide",
                    if (flags.hidden) "Stop hiding $title from the library" else "Hide $title from the library",
                    choose { onFlagsChange(flags.copy(hidden = !flags.hidden)) },
                )
                OptionRow(
                    if (flags.archived) "unarchive" else "archive",
                    if (flags.archived) "Bring $title back to the library" else "Archive $title out of the library",
                    choose { onFlagsChange(flags.copy(archived = !flags.archived)) },
                )
            }
            else -> OptionRow("edit metadata", "Edit the title, artist, album or cover of $title", choose(onMetadata))
        }
    }
}

/** The heart and the options button that a song has in a list and in a grid. */
@Composable
private fun TrackButtons(title: String, favorite: Boolean, optionsOpen: Boolean, onFavoriteToggle: () -> Unit, onOptions: () -> Unit) {
    RelayIconButton(
        icon = if (favorite) RelayIcons.HeartFilled else RelayIcons.Heart,
        description = if (favorite) "Remove $title from liked" else "Add $title to liked",
        onClick = onFavoriteToggle,
        tint = if (favorite) RelayColors.Signal else RelayColors.Muted,
        size = 20.dp,
        hapticAction = HapticAction.FAVORITE,
    )
    RelayIconButton(
        icon = if (optionsOpen) RelayIcons.ChevronDown else RelayIcons.More,
        description = if (optionsOpen) "Close options for $title" else "Options for $title",
        onClick = onOptions,
        tint = if (optionsOpen) RelayColors.Signal else RelayColors.Muted,
        size = 20.dp,
        modifier = if (optionsOpen) Modifier.rotate(180f) else Modifier,
    )
}

/** A song's cover, or a plain square of the same size, so rows without a cover still line up. */
@Composable
private fun TrackCover(track: Track, modifier: Modifier) {
    Box(modifier.background(RelayColors.Panel), contentAlignment = Alignment.Center) {
        if (track.artworkUri == null) {
            BasicText("NO ART", style = RelayType.Kicker.copy(fontSize = 8.sp))
        } else {
            AsyncImage(
                model = track.artworkUri,
                contentDescription = "Album cover for ${track.resolveEffectiveMetadata().display.album}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun TrackGridCard(
    track: Track,
    active: Boolean,
    favorite: Boolean,
    progress: Float,
    optionsOpen: Boolean,
    onClick: () -> Unit,
    onFavoriteToggle: () -> Unit,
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
            TrackCover(track, Modifier.fillMaxSize())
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
            TrackButtons(effective.display.title, favorite, optionsOpen, onFavoriteToggle, onOptions)
        }
    }
}

@Composable
internal fun TrackRow(
    track: Track,
    active: Boolean,
    favorite: Boolean,
    progress: Float,
    optionsOpen: Boolean,
    onClick: () -> Unit,
    onFavoriteToggle: () -> Unit,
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

        TrackCover(track, Modifier.padding(start = 12.dp).size(48.dp))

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
        TrackButtons(title, favorite, optionsOpen, onFavoriteToggle, onOptions)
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
