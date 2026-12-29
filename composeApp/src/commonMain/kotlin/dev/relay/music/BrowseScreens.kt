package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.relay.music.haptics.HapticAction
import dev.relay.music.model.ArtistPicture
import dev.relay.music.model.Track
import dev.relay.music.playback.PLAY_ALL
import dev.relay.music.settings.LibraryDensity
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.asThemedTitle
import dev.relay.music.ui.relayBorder

internal enum class LibraryBrowseMode(val label: String) {
    TRACKS("TRACKS"),
    ALBUMS("ALBUMS"),
    ARTISTS("ARTISTS"),
}

@Composable
internal fun AlbumBrowser(
    albums: List<AlbumGroup>,
    emptyMessage: String,
    onOpen: (AlbumGroup) -> Unit,
    density: LibraryDensity = LibraryDensity.THREE,
    currentAlbumKey: String? = null,
    songs: SongActions? = null,
    modifier: Modifier = Modifier,
) {
    if (albums.isEmpty()) {
        BrowseEmpty(emptyMessage, modifier)
        return
    }
    val room = pageRoom()
    AlbumOptions(songs, modifier.fillMaxSize()) { onHold ->
        if (density == LibraryDensity.LIST) {
            LazyColumn(modifier = Modifier.fillMaxSize().underTitle(), contentPadding = room) {
                items(albums, key = { it.key }) { album ->
                    AlbumListRow(album, current = album.key == currentAlbumKey, onOpen = onOpen, onHold = onHold)
                    Rule()
                }
            }
            return@AlbumOptions
        }
        LazyVerticalGrid(
            columns = (if (density == LibraryDensity.THREE) 3 else 2).let { across ->
                if (LocalLandscape.current) GridCells.Adaptive(UPRIGHT_WIDTH / across) else GridCells.Fixed(across)
            },
            modifier = Modifier.fillMaxSize().underTitle(),
            contentPadding = room,
        ) {
            items(albums, key = { it.key }) { album ->
                AlbumTile(album, density, current = album.key == currentAlbumKey, onOpen = onOpen, onHold = onHold)
            }
        }
    }
}

/** Album covers whose options open on a hold. */
@Composable
private fun AlbumOptions(songs: SongActions?, modifier: Modifier = Modifier, content: @Composable ((AlbumGroup) -> Unit) -> Unit) =
    WithSongOptions(songs, modifier) { hold ->
        content { album -> hold?.invoke(HeldSongs(album.tracks, album.title, "${album.artist} · ${trackCountLabel(album.trackCount)}")) }
    }

/** An album opens on a tap and shows its choices on a hold, wherever its cover is drawn. */
@Composable
private fun Modifier.albumTouch(album: AlbumGroup, onOpen: (AlbumGroup) -> Unit, onHold: (AlbumGroup) -> Unit): Modifier =
    tapAndHold(
        label = "Open album ${album.title} by ${album.artist}",
        onTap = { onOpen(album) },
        holdLabel = "Options for ${album.title}",
        onHold = { onHold(album) },
        haptic = null,
    )

/** Artist sections: a vertical list, each with a horizontal 2.5-card rail of tracks. */
@Composable
internal fun ArtistSections(
    artists: List<ArtistGroup>,
    currentTrackKey: String?,
    onOpenArtist: (ArtistGroup) -> Unit,
    onPlayTrack: (ArtistGroup, Int) -> Unit,
    songs: SongActions? = null,
    modifier: Modifier = Modifier,
) {
    if (artists.isEmpty()) {
        BrowseEmpty("No artists found.", modifier)
        return
    }
    WithSongOptions(songs, modifier.fillMaxSize()) { hold -> LazyColumn(modifier = Modifier.fillMaxSize().underTitle(), contentPadding = pageRoom()) {
        items(artists, key = { it.key }) { artist ->
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .tapAndHold(
                            "Open artist ${artist.name}",
                            { onOpenArtist(artist) },
                            "Options for ${artist.name}",
                            hold?.let { { it(HeldSongs(artist.tracks, artist.name, trackCountLabel(artist.trackCount))) } },
                            haptic = null,
                        )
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
                                .tapAndHold("Play ${track.title}", { onPlayTrack(artist, index) }, "Options for ${track.title}", hold?.let { { it(heldSong(track)) } }, HapticAction.SELECT_TRACK),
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
}

@Composable
private fun AlbumTile(
    album: AlbumGroup,
    density: LibraryDensity,
    current: Boolean,
    onOpen: (AlbumGroup) -> Unit,
    onHold: (AlbumGroup) -> Unit,
) {
    val lineWidth = with(androidx.compose.ui.platform.LocalDensity.current) { 1.dp.toPx() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .albumTouch(album, onOpen, onHold),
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
    onHold: (AlbumGroup) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .albumTouch(album, onOpen, onHold),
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

/**
 * The rows of a list of songs, with everything a song can do already filled in by the app: the songs,
 * what a tap on one does, what an empty list says and where the list goes.
 */
internal typealias SongList = @Composable (List<Track>, (Track) -> Unit, String, Modifier) -> Unit

/** Plays the tapped song at its place in [tracks], so the songs after it follow. */
internal fun playAtIndex(tracks: List<Track>, play: (Int) -> Unit): (Track) -> Unit = { track ->
    val index = tracks.indexOfFirst { trackKey(it) == trackKey(track) }
    if (index >= 0) play(index)
}

@Composable
internal fun AlbumDetail(
    album: AlbumGroup,
    onPlay: () -> Unit,
    onOpenTrack: (Int) -> Unit,
    songList: SongList,
    songs: SongActions,
    modifier: Modifier = Modifier,
) = AlbumOptions(songs, modifier) { onOptions ->
    CollectionDetail(
        artworkUri = album.artworkUri,
        title = album.title,
        subtitle = listOfNotNull(album.artist, album.year).joinToString(" · "),
        meta = "${trackCountLabel(album.trackCount)} · ${formatDuration(album.durationMs)}",
        playDescription = "Play album ${album.title}",
        onPlay = onPlay,
        actions = { RelayIconButton(RelayIcons.More, "Options for ${album.title}", { onOptions(album) }) },
    ) {
        songList(album.tracks, playAtIndex(album.tracks, onOpenTrack), "", Modifier.weight(1f))
    }
}

@Composable
internal fun ArtistDetail(
    artist: ArtistGroup,
    picture: ArtistPicture?,
    /** Null while artist pictures are switched off. */
    onFindPicture: ((String) -> Unit)?,
    onOpenPicturePage: (String) -> Unit,
    onPlayIndex: (Int) -> Unit,
    onOpenAlbum: (AlbumGroup) -> Unit,
    songList: SongList,
    songs: SongActions,
    modifier: Modifier = Modifier,
) = AlbumOptions(songs, modifier) { onHold ->
    val pictureKey = remember(artist) { artist.pictureKey() }
    LaunchedEffect(pictureKey, onFindPicture != null) { pictureKey?.let { onFindPicture?.invoke(it) } }
    CollectionDetail(
        artworkUri = picture?.uri ?: artist.artworkUri,
        title = artist.name,
        subtitle = "ARTIST",
        meta = "${albumCountLabel(artist.albumCount)} · ${trackCountLabel(artist.trackCount)} · ${formatDuration(artist.durationMs)}",
        playDescription = "Play all tracks by ${artist.name}",
        onPlay = { onPlayIndex(PLAY_ALL) },
        above = {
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
                        AlbumCard(album, width = 156.dp, showArtist = false, onOpen = onOpenAlbum, onHold = onHold)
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
        },
    ) {
        songList(artist.tracks, playAtIndex(artist.tracks, onPlayIndex), "", Modifier.weight(1f))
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
    canPlay: Boolean = true,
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
                            .alpha(if (canPlay) 1f else OFF_ALPHA)
                            .background(RelayColors.Signal, CircleShape)
                            .semantics { contentDescription = playDescription }
                            .clickable(enabled = canPlay, role = Role.Button, onClick = onPlay),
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
    /** What else stands above the songs. */
    above: @Composable ColumnScope.() -> Unit = {},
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
        above = above,
        list = trackContent,
    )
}

/**
 * The header above the list, or beside it when the phone is held sideways. Upright the header scrolls away
 * with the rows, so the [list] draws it: every list used here starts with [LocalListHeader]. A turn keeps the
 * list where it was.
 */
@Composable
internal fun HeaderAndList(
    modifier: Modifier = Modifier,
    header: @Composable ColumnScope.() -> Unit,
    above: @Composable ColumnScope.() -> Unit = {},
    list: @Composable ColumnScope.() -> Unit,
) {
    val landscape = LocalLandscape.current
    Row(modifier.fillMaxSize()) {
        if (landscape) Column(Modifier.widthIn(max = SIDE_HEADER).pageScroll(), content = header)
        key("list") {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                CompositionLocalProvider(LocalListHeader provides {
                    Column {
                        if (!landscape) header()
                        above()
                    }
                }) { list() }
            }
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
    onHold: (AlbumGroup) -> Unit,
) {
    Column(
        modifier = Modifier
            .then(if (width == null) Modifier.fillMaxWidth() else Modifier.width(width))
            .albumTouch(album, onOpen, onHold),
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

internal fun trackCountLabel(count: Int): String = if (count == 1) "1 track" else "$count tracks"

private fun albumCountLabel(count: Int): String = if (count == 1) "1 album" else "$count albums"

private fun artistInitials(name: String): String =
    name.split(' ')
        .asSequence()
        .filter { it.isNotBlank() }
        .take(2)
        .map { it.first().uppercaseChar() }
        .joinToString("")
        .ifBlank { "?" }
