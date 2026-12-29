package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.music.model.Track
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayType
import kotlinx.coroutines.launch

/** What the columns list, after the search and what is picked in the column before. */
internal class ColumnMusic(
    val artists: List<ArtistGroup>,
    val albums: List<AlbumGroup>,
    val tracks: List<Track>,
    val artist: ArtistGroup?,
    val album: AlbumGroup?,
    val searching: Boolean,
    val plays: Map<Pair<String, String>, Int>,
    val sort: LibrarySort,
)

/** Where the columns are scrolled to and what is selected. Kept while the full player covers them. */
@Stable
internal class ColumnPlaces {
    val artists = LazyListState()
    val albums = LazyListState()
    val songs = LazyListState()
    val selection = SongSelection()
    var menu by mutableStateOf<SongMenu?>(null)
    val drag = SongDrag()

    /** The row a selection with Shift reaches from. */
    var anchor: Track? = null

    /** The song the arrow keys go on from. */
    var reach: Track? = null
}

/** The menu under the mouse, for the songs it was opened on. */
internal class SongMenu(val songs: List<Track>, val name: String, val at: Offset, val remove: RemoveFrom? = null, val play: (() -> Unit)? = null)

/** Songs on their way to the queue under the mouse. */
@Stable
internal class SongDrag {
    var songs by mutableStateOf<List<Track>?>(null)
    var at by mutableStateOf(Offset.Zero)
    /** The place in the queue they would take now. */
    var slot by mutableStateOf<Int?>(null)
        private set
    var queueBounds = Rect.Zero
    var queue: LazyListState? = null

    fun move(to: Offset, slotHeight: Float) {
        at = to
        slot = if (queueBounds.contains(to)) place(to.y - queueBounds.top, slotHeight) else null
    }

    fun drop(insert: (List<Track>, Int) -> Unit) {
        val songs = songs
        val slot = slot
        if (songs != null && slot != null) insert(songs, slot)
        this.songs = null
        this.slot = null
    }

    private fun place(y: Float, slotHeight: Float): Int {
        val rows = queue?.layoutInfo?.visibleItemsInfo.orEmpty()
        rows.forEach { row ->
            val shift = if (row.index == slot) slotHeight else 0f
            if (y < row.offset + shift + (row.size - shift) / 2f) return row.index
        }
        return rows.lastOrNull()?.let { it.index + 1 } ?: 0
    }
}

private val ROW_TITLE get() = RelayType.Track.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium)
private val SMALL_TEXT get() = RelayType.Metadata.copy(fontSize = 13.sp)
private val FIGURES get() = RelayType.Utility.copy(fontSize = 12.sp, color = RelayColors.Muted)
internal val COLUMN_HEAD get() = RelayType.Utility.copy(fontSize = 11.sp, color = RelayColors.Muted)

/** Artists, albums and songs beside each other: a click in one says what the next one lists. */
@Composable
internal fun LibraryColumns(
    music: ColumnMusic,
    places: ColumnPlaces,
    player: PlayerFunctions,
    liked: Set<String>,
    onArtist: (ArtistGroup?) -> Unit,
    onAlbum: (AlbumGroup?) -> Unit,
    onSort: (LibrarySort) -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onLike: (Track) -> Unit,
    onInsert: (List<Track>, Int) -> Unit,
    onDragStart: () -> Unit,
    /** A place on the screen from a place within a part of it. */
    toRoot: (LayoutCoordinates, Offset) -> Offset,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val width = maxWidth
    Row(Modifier.fillMaxSize()) {
        if (width >= 1060.dp) {
            ArtistColumn(music, places, onArtist, toRoot, Modifier.width(230.dp))
            UprightRule()
        }
        if (width >= 600.dp) {
            AlbumColumn(music, places, artistAbove = width < 1060.dp, onArtist, onAlbum, onPlay, toRoot, Modifier.width(if (width >= 1060.dp) 290.dp else 270.dp))
            UprightRule()
        }
        SongColumn(music, places, player, liked, onSort, onPlay, onLike, onInsert, onDragStart, toRoot, Modifier.weight(1f))
    }
}

@Composable
internal fun UprightRule() = Spacer(Modifier.fillMaxHeight().width(1.dp).background(RelayColors.Line))

@Composable
private fun ColumnHead(title: String, count: Int?) = Row(
    Modifier.fillMaxWidth().height(38.dp).padding(start = 20.dp, end = 18.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    BasicText(title, style = COLUMN_HEAD.copy(color = RelayColors.Signal), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    count?.let { BasicText("$it", style = COLUMN_HEAD) }
}

@Composable
private fun ArtistColumn(music: ColumnMusic, places: ColumnPlaces, onArtist: (ArtistGroup?) -> Unit, toRoot: (LayoutCoordinates, Offset) -> Offset, modifier: Modifier) =
    Column(modifier.fillMaxHeight()) {
        ColumnHead("ARTISTS", music.artists.size)
        LazyColumn(state = places.artists, modifier = Modifier.fillMaxSize()) {
            item(key = "all") {
                val all = if (music.searching) "All ${music.artists.size} artists" else "All artists"
                PickRow(all, music.artist == null, { onArtist(null) })
            }
            items(music.artists, key = { it.key }) { artist ->
                PickRow(
                    artist.name,
                    music.artist?.key == artist.key,
                    { onArtist(artist) },
                    Modifier.menuPress(toRoot) { places.menu = SongMenu(artist.tracks, artist.name, it) },
                )
            }
        }
    }

@Composable
private fun PickRow(name: String, picked: Boolean, onPick: () -> Unit, modifier: Modifier = Modifier) = Box(
    modifier
        .fillMaxWidth()
        .height(34.dp)
        .background(RelayColors.Paper.copy(alpha = if (picked) 0.09f else 0f))
        .drawBehind { if (picked) drawRect(RelayColors.Signal, size = Size(3.dp.toPx(), size.height)) }
        .semantics { selected = picked }
        .clickable(role = Role.Button, onClick = onPick)
        .padding(start = 24.dp, end = 12.dp),
    contentAlignment = Alignment.CenterStart,
) {
    val style = if (picked) ROW_TITLE.copy(fontWeight = FontWeight.SemiBold) else ROW_TITLE.copy(fontWeight = FontWeight.Normal, color = RelayColors.Muted)
    BasicText(name, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun AlbumColumn(
    music: ColumnMusic,
    places: ColumnPlaces,
    /** The artists have no column of their own, so the one picked is named here and can be left. */
    artistAbove: Boolean,
    onArtist: (ArtistGroup?) -> Unit,
    onAlbum: (AlbumGroup?) -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    toRoot: (LayoutCoordinates, Offset) -> Offset,
    modifier: Modifier,
) = Column(modifier.fillMaxHeight()) {
    ColumnHead("ALBUMS", music.albums.size)
    if (artistAbove && music.artist != null) {
        PickRow("All artists", false, { onArtist(null) })
        PickRow(music.artist.name, music.album == null, { onAlbum(null) })
    }
    LazyColumn(state = places.albums, modifier = Modifier.fillMaxSize()) {
        items(music.albums, key = { it.key }) { album ->
            val picked = music.album?.key == album.key
            val mouse = remember { MutableInteractionSource() }
            val hovered by mouse.collectIsHoveredAsState()
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .hoverable(mouse)
                    .background(RelayColors.Paper.copy(alpha = if (picked || hovered) 0.09f else 0f))
                    .drawBehind { if (picked) drawRect(RelayColors.Signal, size = Size(3.dp.toPx(), size.height)) }
                    .menuPress(toRoot) { places.menu = SongMenu(album.tracks, album.title, it) { onPlay(album.tracks, 0) } }
                    .semantics { selected = picked; contentDescription = "Album ${album.title} by ${album.artist}" }
                    .clickable(role = Role.Button) { onAlbum(album.takeIf { !picked }) }
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    RelayCover(album.artworkUri, Modifier.fillMaxSize())
                    if (hovered) Box(
                        Modifier
                            .fillMaxSize()
                            .background(RelayColors.Ink.copy(alpha = 0.5f))
                            .semantics { contentDescription = "Play ${album.title}" }
                            .clickable(role = Role.Button) { onPlay(album.tracks, 0) },
                        contentAlignment = Alignment.Center,
                    ) { RelayIcon(RelayIcons.Play, description = null, size = 26.dp) }
                }
                Column(Modifier.padding(start = 14.dp)) {
                    BasicText(album.title, style = ROW_TITLE.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(
                        listOfNotNull(album.artist, album.year).joinToString(" · "),
                        style = SMALL_TEXT.copy(fontSize = 12.5.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SongColumn(
    music: ColumnMusic,
    places: ColumnPlaces,
    player: PlayerFunctions,
    liked: Set<String>,
    onSort: (LibrarySort) -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onLike: (Track) -> Unit,
    onInsert: (List<Track>, Int) -> Unit,
    onDragStart: () -> Unit,
    toRoot: (LayoutCoordinates, Offset) -> Offset,
    modifier: Modifier,
) = BoxWithConstraints(modifier.fillMaxHeight()) {
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val showsArtist = maxWidth >= 400.dp
    val showsPlays = maxWidth >= 540.dp
    val tracks = music.tracks
    val selection = places.selection
    val playing = player.track?.let(::trackKey)
    // An album and an artist keep their own order; only the whole library is sorted.
    val sorts = music.album == null && music.artist == null
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(38.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            SortHead(if (sorts) "SONGS" else "SONGS · ${tracks.size}", LibrarySort.TITLE, music.sort.takeIf { sorts }, onSort, Modifier.weight(TITLE_PART), first = true)
            if (showsArtist) SortHead("ARTIST", LibrarySort.ARTIST, music.sort.takeIf { sorts }, onSort, Modifier.weight(ARTIST_PART))
            if (showsPlays) BasicText("PLAYS", style = COLUMN_HEAD, modifier = Modifier.weight(PLAYS_PART))
            BasicText("TIME", style = COLUMN_HEAD, modifier = Modifier.width(92.dp))
        }
        if (tracks.isEmpty()) BasicText("No songs match this search.", style = RelayType.Metadata, modifier = Modifier.padding(20.dp))
        // The up and down keys choose the next song, with Shift they add it.
        fun step(by: Int, adds: Boolean) {
            val from = tracks.indexOfFirst { trackKey(it) == places.reach?.let(::trackKey) }
            val to = if (from < 0) 0 else (from + by).coerceIn(tracks.indices)
            val start = places.anchor?.let { a -> tracks.indexOfFirst { trackKey(it) == trackKey(a) } }?.takeIf { it >= 0 && adds } ?: to
            selection.set(tracks.subList(minOf(start, to), maxOf(start, to) + 1))
            if (!adds) places.anchor = tracks[to]
            places.reach = tracks[to]
            val seen = places.songs.layoutInfo.visibleItemsInfo
            if (seen.size > 2 && to !in seen[1].index..seen[seen.lastIndex - 1].index) scope.launch {
                places.songs.scrollToItem(if (to <= seen[1].index) to else (to - seen.size + 3).coerceAtLeast(0))
            }
        }
        LazyColumn(
            state = places.songs,
            modifier = Modifier.weight(1f).fillMaxWidth().focusRequester(focus).onKeyEvent { event ->
                val by = when (event.key) { Key.DirectionUp -> -1; Key.DirectionDown -> 1; else -> 0 }
                if (by == 0 || tracks.isEmpty()) return@onKeyEvent false
                if (event.type == KeyEventType.KeyDown) step(by, event.isShiftPressed)
                true
            }.focusable(),
        ) {
            itemsIndexed(tracks, key = { _, track -> trackKey(track) }) { index, track ->
                val key = trackKey(track)
                val chosen = selection.has(track)
                val shown = track.resolveEffectiveMetadata().display
                val line = RelayColors.Line
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                        .then(if (chosen) Modifier.background(RelayColors.Signal.copy(alpha = 0.22f)) else Modifier.hoverLight())
                        .drawBehind {
                            drawRect(line.copy(alpha = 0.55f), Offset(20.dp.toPx(), size.height - 1.dp.toPx()), Size(size.width - 40.dp.toPx(), 1.dp.toPx()))
                        }
                        .semantics(mergeDescendants = true) {
                            selected = chosen
                            contentDescription = "Song ${shown.title}"
                            onClick("Play") { onPlay(tracks, index); true }
                        }
                        .songPress(
                            toRoot = toRoot,
                            onPress = { keys ->
                                focus.requestFocus()
                                places.press(track, tracks, keys)
                            },
                            onRelease = { keys -> if (!keys.adds && !keys.isShiftPressed) selection.start(track) },
                            onPlay = { onPlay(tracks, index) },
                            onMenu = { at ->
                                if (!selection.has(track)) selection.start(track)
                                val songs = tracks.filter(selection::has)
                                places.menu = SongMenu(songs, songsNamed(songs), at)
                            },
                            onDragStart = {
                                places.drag.songs = tracks.filter(selection::has)
                                onDragStart()
                            },
                            onDrag = places.drag::move,
                            onDrop = { places.drag.drop(onInsert) },
                        )
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(
                        shown.title,
                        style = ROW_TITLE.copy(color = if (key == playing) RelayColors.Signal else RelayColors.Paper),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(TITLE_PART).padding(end = 12.dp),
                    )
                    if (showsArtist) BasicText(shown.artist.orEmpty(), style = SMALL_TEXT, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(ARTIST_PART).padding(end = 12.dp))
                    if (showsPlays) BasicText("${music.plays[track.sourceId to track.id] ?: 0}", style = FIGURES, modifier = Modifier.weight(PLAYS_PART))
                    BasicText(track.durationMs?.let(::formatDuration).orEmpty(), style = FIGURES, maxLines = 1, modifier = Modifier.width(60.dp))
                    val likes = key in liked
                    Box(Modifier.size(32.dp).clickable(role = Role.Button) { onLike(track) }, contentAlignment = Alignment.Center) {
                        RelayIcon(
                            if (likes) RelayIcons.HeartFilled else RelayIcons.Heart,
                            description = if (likes) "Remove ${shown.title} from liked" else "Like ${shown.title}",
                            tint = if (likes) RelayColors.Signal else RelayColors.Muted,
                            size = 15.dp,
                        )
                    }
                }
            }
        }
        val chosen = tracks.filter(selection::has)
        if (chosen.isNotEmpty()) {
            Rule()
            val minutes = (chosen.sumOf { it.durationMs ?: 0L } + 30_000) / 60_000
            BasicText(
                "${if (chosen.size == 1) "1 song" else "${chosen.size} songs"} selected · $minutes min",
                style = SMALL_TEXT.copy(fontSize = 12.5.sp),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }
}

private const val TITLE_PART = 0.44f
private const val ARTIST_PART = 0.25f
private const val PLAYS_PART = 0.17f

@Composable
private fun RowScope.SortHead(name: String, sort: LibrarySort, current: LibrarySort?, onSort: (LibrarySort) -> Unit, modifier: Modifier, first: Boolean = false) {
    val on = current == sort || (first && current == null)
    val colour = if (on) RelayColors.Signal else RelayColors.Muted
    Row(
        modifier.semantics { if (current != null) selected = on }.then(if (current != null) Modifier.clickable(role = Role.Button, onClickLabel = "Sort by ${name.lowercase()}") { onSort(sort) } else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(name, style = COLUMN_HEAD.copy(color = colour))
        if (current == sort) RelayIcon(RelayIcons.ChevronDown, description = null, tint = colour, size = 14.dp)
    }
}

private val PointerKeyboardModifiers.adds: Boolean get() = isMetaPressed || isCtrlPressed

/** A press selects like in any file list. One on a song already selected waits, because it can start a drag. */
private fun ColumnPlaces.press(track: Track, tracks: List<Track>, keys: PointerKeyboardModifiers) {
    val from = anchor?.let { a -> tracks.indexOfFirst { trackKey(it) == trackKey(a) } } ?: -1
    val to = tracks.indexOfFirst { trackKey(it) == trackKey(track) }
    reach = track
    when {
        keys.isShiftPressed && from >= 0 -> selection.set(tracks.subList(minOf(from, to), maxOf(from, to) + 1))
        keys.adds -> { if (selection.on) selection.toggle(track) else selection.start(track); anchor = track }
        !selection.has(track) -> { selection.start(track); anchor = track }
        else -> anchor = track
    }
}

/** Lighter under the mouse. */
@Composable
internal fun Modifier.hoverLight(): Modifier {
    val mouse = remember { MutableInteractionSource() }
    val hovered by mouse.collectIsHoveredAsState()
    return hoverable(mouse).background(RelayColors.Paper.copy(alpha = if (hovered) 0.09f else 0f))
}

/** The other mouse button, or a click with Control, opens a menu there. */
@Composable
internal fun Modifier.menuPress(toRoot: (LayoutCoordinates, Offset) -> Offset, onMenu: (Offset) -> Unit): Modifier {
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val open by rememberUpdatedState { at: Offset -> place?.let { onMenu(toRoot(it, at)) } }
    return onGloballyPositioned { place = it }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                    event.changes.forEach { it.consume() }
                    open(event.changes.first().position)
                }
            }
        }
    }
}

/** What the mouse does on a song: select, play with two clicks, open the menu, or drag. */
@Composable
private fun Modifier.songPress(
    toRoot: (LayoutCoordinates, Offset) -> Offset,
    onPress: (PointerKeyboardModifiers) -> Unit,
    onRelease: (PointerKeyboardModifiers) -> Unit,
    onPlay: () -> Unit,
    onMenu: (Offset) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Offset, Float) -> Unit,
    onDrop: () -> Unit,
): Modifier {
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val press by rememberUpdatedState(onPress)
    val release by rememberUpdatedState(onRelease)
    val play by rememberUpdatedState(onPlay)
    val menu by rememberUpdatedState(onMenu)
    val start by rememberUpdatedState(onDragStart)
    val drag by rememberUpdatedState(onDrag)
    val drop by rememberUpdatedState(onDrop)
    val root by rememberUpdatedState(toRoot)
    return onGloballyPositioned { place = it }.pointerInput(Unit) {
        val slot = QUEUE_SLOT.toPx()
        awaitPointerEventScope {
            var lastPress = -DOUBLE_CLICK_MS
            while (true) {
                val event = awaitPointerEvent()
                val down = event.changes.first()
                if (event.type != PointerEventType.Press || down.isConsumed) continue
                val at = place
                if (event.buttons.isSecondaryPressed) {
                    if (at != null) menu(root(at, down.position))
                    down.consume()
                    continue
                }
                if (down.uptimeMillis - lastPress < DOUBLE_CLICK_MS) {
                    lastPress = -DOUBLE_CLICK_MS
                    play()
                    continue
                }
                lastPress = down.uptimeMillis
                val keys = event.keyboardModifiers
                press(keys)
                var dragging = false
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.first()
                        if (!change.pressed) break
                        if (!dragging && (change.position - down.position).getDistance() > DRAG_FROM.toPx()) {
                            dragging = true
                            start()
                        }
                        if (dragging) {
                            place?.takeIf { it.isAttached }?.let { drag(root(it, change.position), slot) }
                            change.consume()
                        }
                    }
                } finally {
                    if (dragging) drop()
                }
                if (!dragging) release(keys)
            }
        }
    }
}

private const val DOUBLE_CLICK_MS = 400L
private val DRAG_FROM = 6.dp
internal val QUEUE_SLOT = 52.dp

/** The songs under the mouse while they are dragged. */
@Composable
internal fun DraggedSongs(drag: SongDrag) {
    val songs = drag.songs?.takeIf { it.isNotEmpty() } ?: return
    val first = songs.first().resolveEffectiveMetadata()
    Row(
        Modifier
            .placedAt { Offset(drag.at.x - 12.dp.toPx(), drag.at.y + 8.dp.toPx()) }
            .width(190.dp)
            .background(RelayColors.Panel)
            .border(1.dp, RelayColors.Signal)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RelayCover(first.track.artworkUri, Modifier.size(36.dp))
        Column(Modifier.padding(start = 12.dp)) {
            BasicText(if (songs.size == 1) "1 song" else "${songs.size} songs", style = ROW_TITLE.copy(fontWeight = FontWeight.SemiBold))
            BasicText(
                first.display.title + if (songs.size > 1) " and ${songs.size - 1} more" else "",
                style = SMALL_TEXT.copy(fontSize = 12.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Puts something at a place in the window, and back inside when it would stick out. */
internal fun Modifier.placedAt(at: androidx.compose.ui.unit.Density.() -> Offset): Modifier = layout { measurable, constraints ->
    val item = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        val place = at()
        item.place(
            place.x.toInt().coerceIn(0, (constraints.maxWidth - item.width).coerceAtLeast(0)),
            place.y.toInt().coerceIn(0, (constraints.maxHeight - item.height).coerceAtLeast(0)),
        )
    }
}

/** What can be done with songs, under the mouse. The same actions as the phone's options. */
@Composable
internal fun SongMenuCard(menu: SongMenu, actions: SongActions, ask: (RelayQuestion) -> Unit, onClose: () -> Unit) {
    var lists by remember(menu) { mutableStateOf(false) }
    CloseOnBack { if (lists) lists = false else onClose() }
    val focus = LocalFocusManager.current
    val card = remember { FocusRequester() }
    // The arrow keys walk through the choices as soon as the menu is open.
    LaunchedEffect(menu, lists) { if (!lists) card.requestFocus() }
    Box(Modifier.fillMaxSize().pointerInput(onClose) { detectTapGestures { onClose() } }.menuPress({ _, at -> at }) { onClose() })
    Column(
        Modifier
            .placedAt { menu.at }
            .width(if (lists) 280.dp else 214.dp)
            .background(RelayColors.Panel)
            .border(1.dp, RelayColors.Line)
            .pointerInput(Unit) { detectTapGestures { } }
            .onPreviewKeyEvent { event ->
                val way = when (event.key) { Key.DirectionDown -> FocusDirection.Next; Key.DirectionUp -> FocusDirection.Previous; else -> null }
                if (way != null && event.type == KeyEventType.KeyDown && !focus.moveFocus(way) && way == FocusDirection.Previous) {
                    // Up from the top goes round to the last choice.
                    repeat(MENU_ROWS) { focus.moveFocus(FocusDirection.Next) }
                }
                way != null
            }
            .focusRequester(card)
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup()
            .focusable()
            .padding(vertical = 6.dp),
    ) {
        val songs = menu.songs
        fun choose(action: () -> Unit) = { action(); onClose() }
        if (lists) {
            MenuRow("Back to the options", onClick = { lists = false })
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                BasicText("Add ${menu.name} to a playlist", style = SMALL_TEXT)
                PlaylistChoices(
                    what = menu.name,
                    playlists = actions.playlists,
                    onPick = { id -> actions.onAddToPlaylist(id, songs); onClose() },
                    onCreateAndAdd = { name -> actions.onCreateAndAddToPlaylist(name, songs); onClose() },
                    listHeight = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                )
            }
            return@Column
        }
        menu.play?.let { MenuRow("Play", onClick = choose(it)) }
        MenuRow("Play next", onClick = choose { actions.onPlayNext(songs) })
        MenuRow("Add to queue", "Q", onClick = choose { actions.onEnqueue(songs) })
        MenuRow("Add to playlist", onClick = { lists = true })
        menu.remove?.let { MenuRow(it.label.replaceFirstChar(Char::uppercase), onClick = choose(it.onRemove)) }
        MenuLine()
        actions.onLike?.let { like ->
            val all = songs.all { trackKey(it) in actions.favourites }
            MenuRow(if (all) "Remove from liked" else "Like", "L", onClick = choose { like(songs, !all) })
        }
        actions.onEditDetails?.takeIf { actions.editsDetailsOf(songs) }?.let { edit -> MenuRow("Edit details", "E", onClick = choose { edit(songs, songs.size == 1) }) }
        songs.singleOrNull()?.let { song ->
            actions.albumOf(song)?.let { MenuRow("Show album", onClick = choose(it)) }
            actions.artistOf(song)?.let { MenuRow("Show artist", onClick = choose(it)) }
        }
        actions.onFlagsChange?.let { change ->
            val hidden = songs.all { actions.flags[trackKey(it)]?.hidden == true }
            MenuRow(if (hidden) "Show in library" else "Hide from library", onClick = choose { change(songs) { it.copy(hidden = !hidden) } })
        }
        actions.onDelete?.let { delete ->
            MenuLine()
            MenuRow(actions.deleteLabel.replaceFirstChar(Char::uppercase), danger = true, onClick = choose { ask(deleteQuestion(songs, menu.name, actions.toTrash) { delete(songs) }) })
        }
    }
}

/** More than any song menu has. */
private const val MENU_ROWS = 14

@Composable
private fun MenuLine() = Box(Modifier.padding(vertical = 6.dp)) { Rule() }

@Composable
internal fun MenuRow(name: String, key: String? = null, danger: Boolean = false, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().height(32.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    BasicText(name, style = ROW_TITLE.copy(fontSize = 13.5.sp, color = if (danger) RelayColors.Danger else RelayColors.Paper), modifier = Modifier.weight(1f))
    key?.let { BasicText(it, style = FIGURES) }
}

/** A close button as small as the headings it stands beside. */
@Composable
internal fun SmallClose(description: String, onClick: () -> Unit) =
    RelayIconButton(RelayIcons.Close, description, onClick, tint = RelayColors.Paper, size = 16.dp)

/** Where an opened page goes back to. The titles above stay for the sections. */
@Composable
internal fun DesktopBackRow(name: String, onBack: () -> Unit) = Row(
    Modifier.height(46.dp).clickable(role = Role.Button, onClickLabel = "Back", onClick = onBack).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    RelayIcon(RelayIcons.Back, description = null, tint = RelayColors.Muted, size = 18.dp)
    BasicText(name, style = ROW_TITLE.copy(fontSize = 17.sp), modifier = Modifier.padding(start = 10.dp))
}
