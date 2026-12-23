package dev.relay.music

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import dev.relay.music.model.ArtistPicture
import dev.relay.music.settings.LibraryDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags
import dev.relay.music.playback.PlaybackState
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.asThemedTitle
import dev.relay.music.ui.relayBorder

internal enum class LibraryBrowseMode(val label: String) {
    TRACKS("TRACKS"),
    ALBUMS("ALBUMS"),
    ARTISTS("ARTISTS"),
    LIKED("LIKED"),
}

/** Borderless library browse tabs with one underline that slides between them. */
@Composable
internal fun LibraryBrowseModes(
    selected: LibraryBrowseMode,
    onSelect: (LibraryBrowseMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalRelayHaptics.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val tabWidth = maxWidth / LibraryBrowseMode.entries.size
        val indicatorOffset by animateDpAsState(
            targetValue = tabWidth * selected.ordinal,
            label = "library tab indicator",
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            LibraryBrowseMode.entries.forEach { mode ->
                val isSelected = mode == selected
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) {
                            this.selected = isSelected
                            contentDescription = "Show ${mode.label.lowercase()}"
                        }
                        .clickable(role = Role.Tab) {
                            if (!isSelected) {
                                haptics.perform(HapticAction.TAB_CHANGE)
                                onSelect(mode)
                            }
                        },
                ) {
                    BasicText(
                        mode.label.lowercase(),
                        style = RelayType.HeroArtist.copy(
                            fontSize = 18.sp,
                            lineHeight = 20.sp,
                            color = if (isSelected) RelayColors.Signal else RelayColors.Muted,
                        ),
                        maxLines = 1,
                        modifier = Modifier.padding(vertical = 14.dp),
                    )
                    Box(Modifier.fillMaxWidth().height(2.dp))
                }
            }
        }
        Box(
            Modifier
                .offset(x = indicatorOffset)
                .width(tabWidth)
                .height(2.dp)
                .align(Alignment.BottomStart)
                .background(RelayColors.Signal),
        )
    }
}

@Composable
internal fun AlbumBrowser(
    albums: List<AlbumGroup>,
    emptyMessage: String,
    onOpen: (AlbumGroup) -> Unit,
    density: LibraryDensity = LibraryDensity.THREE,
    currentAlbumKey: String? = null,
    modifier: Modifier = Modifier,
) {
    if (albums.isEmpty()) {
        BrowseEmpty(emptyMessage, modifier)
        return
    }
    if (density == LibraryDensity.LIST) {
        LazyColumn(modifier = modifier.fillMaxSize()) {
            items(albums, key = { it.key }) { album ->
                AlbumListRow(
                    album = album,
                    current = album.key == currentAlbumKey,
                    onOpen = onOpen,
                )
                Rule()
            }
        }
        return
    }
    LazyVerticalGrid(
        columns = (if (density == LibraryDensity.THREE) 3 else 2).let { across ->
            if (LocalLandscape.current) GridCells.Adaptive(UPRIGHT_WIDTH / across) else GridCells.Fixed(across)
        },
        contentPadding = PaddingValues(0.dp),
        horizontalArrangement = Arrangement.spacedBy(0.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        items(albums, key = { it.key }) { album ->
            AlbumTile(
                album = album,
                density = density,
                current = album.key == currentAlbumKey,
                onOpen = onOpen,
            )
        }
    }
}

/** Small, low-priority recent strip for the bottom of Library. */
@Composable
internal fun RecentlyPlayedStrip(
    tracks: List<Track>,
    currentTrackKey: String?,
    onPlay: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tracks.isEmpty()) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BasicText("RECENT", style = RelayType.Kicker.copy(fontSize = 8.sp))
        tracks.take(3).forEachIndexed { index, track ->
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .clickable(role = Role.Button) { onPlay(index) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(32.dp).then(if (trackKey(track) == currentTrackKey) Modifier.border(1.dp, RelayColors.Signal) else Modifier)) {
                    RelayCover(track.artworkUri, Modifier.fillMaxSize())
                }
                MovingName(
                    text = track.title.asThemedTitle(),
                    style = RelayType.TileTitle.copy(fontSize = 9.sp),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Artist sections: a vertical list, each with a horizontal 2.5-card rail of tracks. */
@Composable
internal fun ArtistSections(
    artists: List<ArtistGroup>,
    currentTrackKey: String?,
    onOpenArtist: (ArtistGroup) -> Unit,
    onPlayTrack: (ArtistGroup, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (artists.isEmpty()) {
        BrowseEmpty("No artists found.", modifier)
        return
    }
    LazyColumn(modifier = modifier.fillMaxSize()) {
        items(artists, key = { it.key }) { artist ->
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onOpenArtist(artist) }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    MovingName(
                        text = artist.name.asThemedTitle(),
                        style = RelayType.HeroArtist.copy(fontSize = 24.sp, lineHeight = 26.sp),
                        modifier = Modifier.weight(1f),
                    )
                    BasicText(
                        "${albumCountLabel(artist.albumCount)} · ${trackCountLabel(artist.trackCount)}",
                        style = RelayType.Kicker.copy(fontSize = 8.sp),
                        modifier = Modifier.padding(start = 8.dp, bottom = 2.dp),
                    )
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    itemsIndexed(
                        artist.tracks.take(8),
                        key = { _, track -> "${artist.key}-${track.sourceId}-${track.id}" },
                    ) { index, track ->
                        Column(
                            modifier = Modifier
                                .width(150.dp)
                                .clickable(role = Role.Button) { onPlayTrack(artist, index) },
                        ) {
                            Box(Modifier.size(150.dp)) {
                                RelayCover(track.artworkUri, Modifier.fillMaxSize())
                                if (trackKey(track) == currentTrackKey) {
                                    Box(Modifier.matchParentSize().border(2.dp, RelayColors.Signal))
                                }
                            }
                            MovingName(
                                text = track.title.asThemedTitle(),
                                style = RelayType.TileTitle.copy(fontSize = 11.sp),
                                modifier = Modifier.padding(top = 5.dp, end = 4.dp),
                            )
                            RelayMarqueeText(
                                text = track.album.orEmpty(),
                                style = RelayType.Kicker.copy(fontSize = 8.sp),
                                modifier = Modifier.padding(top = 1.dp, bottom = 4.dp, end = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumTile(
    album: AlbumGroup,
    density: LibraryDensity,
    current: Boolean,
    onOpen: (AlbumGroup) -> Unit,
) {
    val lineWidth = with(androidx.compose.ui.platform.LocalDensity.current) { 1.dp.toPx() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { onOpen(album) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .drawBehind {
                    drawLine(RelayColors.Line, Offset(size.width - lineWidth, 0f), Offset(size.width - lineWidth, size.height), lineWidth)
                    drawLine(RelayColors.Line, Offset(0f, size.height - lineWidth), Offset(size.width, size.height - lineWidth), lineWidth)
                }
                .then(if (current) Modifier.border(2.dp, RelayColors.Signal) else Modifier),
        ) {
            RelayCover(album.artworkUri, Modifier.fillMaxSize())
        }
        val title = album.title.asThemedTitle()
        val style = if (density == LibraryDensity.THREE) RelayType.TileTitle else RelayType.TileTitleLarge
        Column(modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp)) {
            MovingName(title, style)
            if (density == LibraryDensity.TWO) {
                RelayMarqueeText(
                    text = listOfNotNull(album.artist, album.year).joinToString(" · "),
                    style = RelayType.Kicker.copy(fontSize = 10.sp),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun AlbumListRow(
    album: AlbumGroup,
    current: Boolean,
    onOpen: (AlbumGroup) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .clickable(role = Role.Button) { onOpen(album) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .padding(start = 12.dp)
                .size(52.dp)
                .then(if (current) Modifier.border(2.dp, RelayColors.Signal) else Modifier),
        ) {
            RelayCover(album.artworkUri, Modifier.fillMaxSize())
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            MovingName(
                text = album.title.asThemedTitle(),
                style = RelayType.TileTitleLarge,
            )
            RelayMarqueeText(
                text = listOfNotNull(album.artist, album.year).joinToString(" · "),
                style = RelayType.Kicker.copy(fontSize = 10.sp),
            )
        }
    }
}

@Composable
internal fun ArtistBrowser(
    artists: List<ArtistGroup>,
    emptyMessage: String,
    onOpen: (ArtistGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (artists.isEmpty()) {
        BrowseEmpty(emptyMessage, modifier)
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        items(artists, key = { it.key }) { artist ->
            ArtistRow(artist, onOpen)
            Rule()
        }
    }
}

@Composable
internal fun AlbumDetail(
    album: AlbumGroup,
    playbackState: PlaybackState,
    favoriteTrackKeys: Set<String>,
    trackFlags: Map<String, TrackFlags>,
    playlists: List<Playlist>,
    onPlay: () -> Unit,
    onOpenTrack: (Int) -> Unit,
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
        artworkUri = album.artworkUri,
        title = album.title,
        subtitle = listOfNotNull(album.artist, album.year).joinToString(" · "),
        meta = "${trackCountLabel(album.trackCount)} · ${formatDuration(album.durationMs)}",
        playDescription = "Play album ${album.title}",
        onPlay = onPlay,
        modifier = modifier,
    ) {
        TrackList(
            tracks = album.tracks,
            playbackState = playbackState,
            favoriteTrackKeys = favoriteTrackKeys,
            trackFlags = trackFlags,
            onTrackSelected = { track ->
                val index = album.tracks.indexOfFirst { trackKey(it) == trackKey(track) }
                if (index >= 0) onOpenTrack(index)
            },
            onFavoriteToggle = onFavoriteToggle,
            onTrackFlagsChange = onTrackFlagsChange,
            onMetadataReview = onMetadataReview,
            playlists = playlists,
            onAddToPlaylist = onAddToPlaylist,
            onCreateAndAddToPlaylist = onCreateAndAddToPlaylist,
            onPlayNext = onPlayNext,
            onEnqueue = onEnqueue,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun ArtistDetail(
    artist: ArtistGroup,
    playbackState: PlaybackState,
    favoriteTrackKeys: Set<String>,
    trackFlags: Map<String, TrackFlags>,
    playlists: List<Playlist>,
    picture: ArtistPicture?,
    /** Null while artist pictures are switched off. */
    onFindPicture: ((String) -> Unit)?,
    onOpenPicturePage: (String) -> Unit,
    onPlayIndex: (Int) -> Unit,
    onOpenAlbum: (AlbumGroup) -> Unit,
    onFavoriteToggle: (Track) -> Unit,
    onTrackFlagsChange: (Track, TrackFlags) -> Unit,
    onMetadataReview: (Track) -> Unit,
    onAddToPlaylist: (Long, Track) -> Unit,
    onCreateAndAddToPlaylist: (String, Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onEnqueue: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pictureKey = remember(artist) { artist.pictureKey() }
    LaunchedEffect(pictureKey, onFindPicture != null) { pictureKey?.let { onFindPicture?.invoke(it) } }
    CollectionDetail(
        artworkUri = picture?.uri ?: artist.artworkUri,
        title = artist.name,
        subtitle = "ARTIST",
        meta = "${albumCountLabel(artist.albumCount)} · ${trackCountLabel(artist.trackCount)} · ${formatDuration(artist.durationMs)}",
        playDescription = "Play all tracks by ${artist.name}",
        onPlay = { onPlayIndex(0) },
        modifier = modifier,
    ) {
        if (picture != null) {
            BasicText(
                "Picture: ${picture.credit}",
                style = RelayType.Metadata,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = "Open the picture's page") { onOpenPicturePage(picture.pageUrl) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            )
            Rule()
        }
        if (artist.albums.isNotEmpty()) {
            BasicText(
                "ALBUMS",
                style = RelayType.Track,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(artist.albums, key = { it.key }) { album ->
                    AlbumCard(album, width = 156.dp, showArtist = false, onOpen = onOpenAlbum)
                }
            }
            Spacer(Modifier.height(16.dp))
            Rule()
        }
        BasicText(
            "TRACKS",
            style = RelayType.Track,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
        )
        TrackList(
            tracks = artist.tracks,
            playbackState = playbackState,
            favoriteTrackKeys = favoriteTrackKeys,
            trackFlags = trackFlags,
            onTrackSelected = { track ->
                val index = artist.tracks.indexOfFirst { trackKey(it) == trackKey(track) }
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
            modifier = Modifier.weight(1f),
        )
    }
}

/** Shared header for an album, artist or playlist. */
@Composable
internal fun CollectionHeader(
    artworkUri: String?,
    title: String,
    subtitle: String,
    meta: String,
    playDescription: String,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    // Sideways the header stands beside the songs, where the height is short.
    val coverSize = if (LocalLandscape.current) 148.dp else 172.dp
    Column(modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            RelayCover(artworkUri, Modifier.size(coverSize), main = true)
            Column(modifier = Modifier.weight(1f).height(coverSize).padding(start = 16.dp)) {
                RelayMarqueeText(subtitle, RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp))
                RelayMarqueeText(meta, RelayType.Kicker, Modifier.padding(top = 6.dp))
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(RelayColors.Signal, CircleShape)
                            .semantics { contentDescription = playDescription }
                            .clickable(role = Role.Button, onClick = onPlay),
                        contentAlignment = Alignment.Center,
                    ) {
                        RelayIcon(RelayIcons.Play, description = null, tint = RelayColors.Ink, size = 28.dp)
                    }
                    Row(
                        modifier = Modifier.padding(start = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions,
                    )
                }
            }
        }
        PageTitle(title, Modifier.padding(top = 12.dp))
    }
}

/** Universal detail layout: shared header + the track/section content below. */
@Composable
internal fun CollectionDetail(
    artworkUri: String?,
    title: String,
    subtitle: String,
    meta: String,
    playDescription: String,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    trackContent: @Composable ColumnScope.() -> Unit,
) {
    HeaderAndList(
        modifier = modifier,
        header = {
            CollectionHeader(
                artworkUri = artworkUri,
                title = title,
                subtitle = subtitle,
                meta = meta,
                playDescription = playDescription,
                onPlay = onPlay,
                actions = actions,
            )
            if (!LocalLandscape.current) Rule()
        },
        list = trackContent,
    )
}

/** The header above the list, or beside it when the phone is held sideways. A turn keeps the list where it was. */
@Composable
internal fun HeaderAndList(
    modifier: Modifier = Modifier,
    header: @Composable ColumnScope.() -> Unit,
    list: @Composable ColumnScope.() -> Unit,
) {
    val landscape = LocalLandscape.current
    Layout(
        modifier = modifier.fillMaxSize(),
        content = {
            Column(Modifier.verticalScroll(rememberScrollState(), enabled = landscape), content = header)
            Column(content = list)
        },
    ) { (top, below), constraints ->
        val across = if (landscape) minOf(SIDE_HEADER.roundToPx(), constraints.maxWidth / 2) else constraints.maxWidth
        val head = top.measure(Constraints(minWidth = across, maxWidth = across, maxHeight = constraints.maxHeight))
        val x = if (landscape) across else 0
        val y = if (landscape) 0 else head.height
        val rest = below.measure(Constraints.fixed(constraints.maxWidth - x, constraints.maxHeight - y))
        layout(constraints.maxWidth, constraints.maxHeight) {
            head.place(0, 0)
            rest.place(x, y)
        }
    }
}

/** Sideways the tiles keep the size they have on an upright phone. */
private val UPRIGHT_WIDTH = 380.dp
private val SIDE_HEADER = 350.dp

@Composable
private fun AlbumCard(
    album: AlbumGroup,
    width: Dp? = null,
    showArtist: Boolean = true,
    onOpen: (AlbumGroup) -> Unit,
) {
    Column(
        modifier = Modifier
            .then(if (width == null) Modifier.fillMaxWidth() else Modifier.width(width))
            .semantics(mergeDescendants = true) {
                contentDescription = "Open album ${album.title} by ${album.artist}"
            }
            .clickable(role = Role.Button) { onOpen(album) },
    ) {
        Artwork(album.artworkUri, album.title, Modifier.fillMaxWidth().aspectRatio(1f))
        MovingName(
            text = album.title.asThemedTitle(),
            style = RelayType.Track,
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp),
        )
        val meta = if (showArtist) {
            listOfNotNull(album.artist, album.year).joinToString(" · ")
        } else {
            album.year.orEmpty()
        }
        if (meta.isNotEmpty()) {
            RelayMarqueeText(
                text = meta,
                style = RelayType.Metadata,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 2.dp),
            )
        }
        BasicText(
            "${trackCountLabel(album.trackCount)} · ${formatDuration(album.durationMs)}",
            style = RelayType.Utility,
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 10.dp),
        )
    }
}

@Composable
private fun ArtistRow(artist: ArtistGroup, onOpen: (ArtistGroup) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Open artist ${artist.name}"
            }
            .clickable(role = Role.Button) { onOpen(artist) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(48.dp).background(RelayColors.Panel).relayBorder(),
            contentAlignment = Alignment.Center,
        ) {
            if (artist.artworkUri != null) {
                AsyncImage(
                    model = artist.artworkUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                BasicText(
                    artistInitials(artist.name),
                    style = RelayType.Track.copy(color = RelayColors.Muted),
                )
            }
        }
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            MovingName(
                text = artist.name.asThemedTitle(),
                style = RelayType.Track,
            )
            BasicText(
                "${albumCountLabel(artist.albumCount)} · ${trackCountLabel(artist.trackCount)}",
                style = RelayType.Metadata,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun Artwork(artworkUri: String?, title: String, modifier: Modifier) {
    Box(
        modifier = modifier.background(RelayColors.Panel).relayBorder(),
        contentAlignment = Alignment.Center,
    ) {
        RelayCover(artworkUri, Modifier.fillMaxSize(), description = "Artwork for $title", emptyLabel = "NO ARTWORK")
    }
}

@Composable
private fun BrowseEmpty(message: String, modifier: Modifier) {
    Box(modifier = modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopStart) {
        BasicText(message, style = RelayType.Metadata)
    }
}

private fun trackCountLabel(count: Int): String = if (count == 1) "1 track" else "$count tracks"

private fun albumCountLabel(count: Int): String = if (count == 1) "1 album" else "$count albums"

private fun artistInitials(name: String): String =
    name.split(' ')
        .asSequence()
        .filter { it.isNotBlank() }
        .take(2)
        .map { it.first().uppercaseChar() }
        .joinToString("")
        .ifBlank { "?" }
