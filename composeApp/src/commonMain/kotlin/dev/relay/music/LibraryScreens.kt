package dev.relay.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.semantics.selected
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
    songs: SongActions,
    onTrackSelected: (Track) -> Unit,
    onFavoriteToggle: (Track) -> Unit,
    emptyMessage: String = "No tracks match this search.",
    modifier: Modifier = Modifier,
) {
    var openKey by remember { mutableStateOf<String?>(null) }
    var firstStep by remember { mutableStateOf(SongStep.CHOICES) }
    val selection = remember { SongSelection() }
    val playingKey = playbackState.currentTrack?.let(::trackKey)
    val options: @Composable (Track) -> Unit = { track ->
        SongOptions(
            songs = listOf(track),
            name = track.resolveEffectiveMetadata().display.title,
            actions = songs,
            onClose = { openKey = null },
            first = firstStep,
            onSelect = { selection.start(track) },
        )
    }
    val toggleOptions: (Track, SongStep) -> Unit = { track, step ->
        val same = openKey == trackKey(track) && firstStep == step
        firstStep = step
        openKey = trackKey(track).takeIf { !same }
    }
    fun rowFor(track: Track): TrackRowState {
        val key = trackKey(track)
        return TrackRowState(
            active = playingKey == key,
            favorite = key in songs.favourites,
            progress = if (playingKey == key) playbackProgress(playbackState) else 0f,
            optionsOpen = openKey == key,
            selected = if (selection.on) selection.has(track) else null,
            onClick = { if (selection.on) selection.toggle(track) else onTrackSelected(track) },
            onFavoriteToggle = { onFavoriteToggle(track) },
            onFavoriteHold = { toggleOptions(track, SongStep.PLAYLISTS) },
            onOptions = { if (selection.on) selection.toggle(track) else toggleOptions(track, SongStep.CHOICES) },
        )
    }
    Column(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
                        Column {
                            TrackRow(track, rowFor(track))
                            AnimatedVisibility(openKey == trackKey(track), enter = expandVertically(), exit = shrinkVertically()) { options(track) }
                            Rule()
                        }
                    }
                }
                ThemeLibraryLayout.GRID -> BoxWithConstraints {
                    val columns = (maxWidth / 156.dp).toInt().coerceAtLeast(1)
                    // The options take the full width under the line of covers that holds the song.
                    val openAt = tracks.indexOfFirst { trackKey(it) == openKey }
                    val split = if (openAt < 0) tracks.size else ((openAt / columns + 1) * columns).coerceAtMost(tracks.size)
                    LazyVerticalGrid(columns = GridCells.Fixed(columns), modifier = Modifier.fillMaxSize()) {
                        items(tracks.subList(0, split), key = ::trackKey) { TrackGridCard(it, rowFor(it)) }
                        if (openAt >= 0) item(key = "options", span = { GridItemSpan(maxLineSpan) }) { options(tracks[openAt]) }
                        items(tracks.subList(split, tracks.size), key = ::trackKey) { TrackGridCard(it, rowFor(it)) }
                    }
                }
            }
        }
        if (selection.on) SelectionBar(selection, tracks, songs)
    }
}

/** How a song's row or card stands, and what touching it does. */
internal class TrackRowState(
    val active: Boolean = false,
    val favorite: Boolean = false,
    val progress: Float = 0f,
    val optionsOpen: Boolean = false,
    /** Null while nothing is being selected. */
    val selected: Boolean? = null,
    val onClick: () -> Unit,
    val onFavoriteToggle: () -> Unit = {},
    val onFavoriteHold: () -> Unit = {},
    val onOptions: () -> Unit = {},
)

/** The heart and the options button that a song has in a list and in a grid. */
@Composable
private fun TrackButtons(title: String, row: TrackRowState) {
    row.selected?.let { selected ->
        // The box answers for the whole row while songs are being selected.
        Box(
            Modifier
                .padding(horizontal = 12.dp)
                .size(24.dp)
                .border(1.dp, if (selected) RelayColors.Signal else RelayColors.Muted)
                .padding(5.dp)
                .background(if (selected) RelayColors.Signal else RelayColors.Ink),
        )
        return
    }
    RelayIconButton(
        icon = if (row.favorite) RelayIcons.HeartFilled else RelayIcons.Heart,
        description = if (row.favorite) "Remove $title from liked" else "Add $title to liked",
        onClick = row.onFavoriteToggle,
        holdLabel = "Pick a playlist for $title",
        onHold = row.onFavoriteHold,
        tint = if (row.favorite) RelayColors.Signal else RelayColors.Muted,
        size = 20.dp,
        hapticAction = HapticAction.FAVORITE,
    )
    RelayIconButton(
        icon = if (row.optionsOpen) RelayIcons.ChevronDown else RelayIcons.More,
        description = if (row.optionsOpen) "Close options for $title" else "Options for $title",
        onClick = row.onOptions,
        tint = if (row.optionsOpen) RelayColors.Signal else RelayColors.Muted,
        size = 20.dp,
        modifier = if (row.optionsOpen) Modifier.rotate(180f) else Modifier,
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
    row: TrackRowState,
) {
    val effective = track.resolveEffectiveMetadata()
    val haptics = LocalRelayHaptics.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (row.active || row.selected == true) RelayColors.Panel else RelayColors.Ink)
            .semantics { contentDescription = "Play ${effective.display.title} by ${effective.display.artist}" }
            .semantics { row.selected?.let { selected = it } }
            .combinedClickable(role = Role.Button, onClick = { haptics.perform(HapticAction.SELECT_TRACK); row.onClick() }, onLongClick = row.onOptions),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(RelayColors.Panel)) {
            TrackCover(track, Modifier.fillMaxSize())
            if (row.active) Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth(row.progress).height(4.dp).background(RelayColors.Signal),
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
            TrackButtons(effective.display.title, row)
        }
    }
}

@Composable
internal fun TrackRow(
    track: Track,
    row: TrackRowState,
) {
    val effective = track.resolveEffectiveMetadata()
    val metadata = "${effective.display.artist} — ${effective.display.album}"
    val title = effective.display.title
    val haptics = LocalRelayHaptics.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .background(if (row.active || row.selected == true) RelayColors.Panel else RelayColors.Ink)
            .semantics { contentDescription = "Play $title by ${effective.display.artist}" }
            .semantics { row.selected?.let { selected = it } }
            .combinedClickable(role = Role.Button, onClick = { haptics.perform(HapticAction.SELECT_TRACK); row.onClick() }, onLongClick = row.onOptions),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (RelayPresentation.showIndexRail) Box(
            modifier = Modifier
                .width(4.dp)
                .fillMaxHeight()
                .background(RelayColors.Line),
        ) {
            if (row.active) Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(row.progress)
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
        TrackButtons(title, row)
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
