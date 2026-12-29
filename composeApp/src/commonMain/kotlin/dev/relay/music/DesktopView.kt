package dev.relay.music

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import dev.relay.music.player.PressPoint
import dev.relay.music.player.StandardLayout
import dev.relay.music.player.TurnPoint
import dev.relay.music.settings.LyricsSize
import dev.relay.music.ui.LocalPlayerParallax
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayTextField
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.rememberRelayReduceMotion

internal val BAR_HEIGHT = 86.dp
private val BAR_COVER = 52.dp
private val BAR_COVER_TOP = 17.dp
private val PANEL_WIDTH = 330.dp
private val WIDE = 1200.dp
private val GROWS = tween<Float>(550, easing = CubicBezierEasing(0.3f, 0.7f, 0.2f, 1f))

/**
 * Relay in a wide window on a computer: the music, the player along the bottom, and the full player
 * that the cover in the bar grows into. [content] is what the current page shows under the titles.
 */
@Composable
internal fun DesktopView(
    window: DesktopWindow,
    player: PlayerFunctions,
    panels: DesktopPanels,
    places: ColumnPlaces,
    songs: SongActions,
    /** The full player is open. */
    open: Boolean,
    /** The page under the player. */
    page: RelayDestination,
    query: String,
    onQuery: (String) -> Unit,
    onSection: (Int) -> Unit,
    onPlayer: () -> Unit,
    onBack: () -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveInQueue: (Int, Int) -> Unit,
    hasSources: Boolean,
    /** Asks before files go. */
    ask: (RelayQuestion) -> Unit,
    /** What is drawn behind the full player, as far as it is open. */
    behindPlayer: @Composable (() -> Float) -> Unit,
    content: @Composable (toRoot: (LayoutCoordinates, Offset) -> Offset) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val width = maxWidth
    val height = maxHeight
    val still = rememberRelayReduceMotion() || RelayPresentation.reducedMotion
    val grown = animateFloatAsState(if (open) 1f else 0f, if (still) snap() else GROWS)
    val underneath by remember { derivedStateOf { grown.value < 1f } }
    val overIt by remember { derivedStateOf { grown.value > 0f } }
    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val toRoot = remember {
        { part: LayoutCoordinates, at: Offset -> root?.takeIf { it.isAttached && part.isAttached }?.localPositionOf(part, at) ?: at }
    }
    val queueList = remember { LazyListState((player.playback.currentIndex - 1).coerceAtLeast(0)) }
    // Another layout has its own cover, or none, so nothing can fly there.
    val flies = RelayPresentation.layout == StandardLayout && player.track != null
    val barCover = Offset(24f, (height - BAR_HEIGHT + BAR_COVER_TOP).value)

    val focus = LocalFocusManager.current
    // Where a menu opens: the last place the mouse was pressed.
    var pressed by remember { mutableStateOf(Offset.Zero) }
    val openMenu: (HeldSongs) -> Unit = remember(places) { { held -> places.menu = SongMenu(held.songs, held.name, pressed, remove = held.remove) } }
    CompositionLocalProvider(LocalSongMenu provides openMenu) { Box(
        Modifier.fillMaxSize().onGloballyPositioned { root = it }.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).let { event -> if (event.type == PointerEventType.Press) pressed = event.changes.first().position }
            }
        },
    ) {
        if (underneath) Column(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - grown.value }) {
            val panelWidth = if (!panels.lyrics && !panels.queue) 0.dp else if (width >= WIDE) PANEL_WIDTH else 290.dp
            Row(Modifier.fillMaxWidth().weight(1f)) {
                Column(Modifier.weight(1f).fillMaxHeight().background(RelayColors.Ink).padding(top = window.buttonsHeight)) {
                    TitleRow(page, query, onQuery, panels, onSection, onPlayer, hasSources, width - panelWidth)
                    Rule()
                    Box(Modifier.fillMaxSize()) { content(toRoot) }
                }
                if (panelWidth > 0.dp) {
                    UprightRule()
                    Column(Modifier.width(panelWidth).fillMaxHeight().padding(top = window.buttonsHeight)) {
                        if (panels.lyrics) Column(if (panels.queue) Modifier.height(304.dp) else Modifier.weight(1f)) {
                            PanelHead("LYRICS", "Close the lyrics") { panels.toggleLyrics(false) }
                            LyricsWords(player, 20f, Modifier.weight(1f).padding(horizontal = 4.dp))
                        }
                        if (panels.lyrics && panels.queue) Rule()
                        if (panels.queue) QueuePanel(player, panels, places, queueList, toRoot, { panels.toggleQueue(false) }, onRemoveFromQueue, onMoveInQueue, Modifier.weight(1f))
                    }
                }
            }
            Rule()
            PlayerBar(player, width, barCover.x.dp, coverShown = { !flies || grown.value == 0f }, onPlayer)
        }
        if (overIt || open) {
            behindPlayer { grown.value }
            FullPlayer(
                player, panels, places, queueList, open, flies, { grown.value }, width, height, barCover, window.buttonsWidth,
                sectionName(page.view), toRoot, onBack, onRemoveFromQueue, onMoveInQueue,
            )
        }
        panels.sheet?.let { sheet -> SheetCard(player, sheet, underButtons = open) { panels.sheet = null } }
        places.menu?.let { menu -> SongMenuCard(menu, songs, ask) { places.menu = null; focus.clearFocus() } }
        DraggedSongs(places.drag)
    } }
}

private fun sectionName(view: Int) = if (view == NOW_PLAYING_VIEW) "playing" else PAGE_TITLES[view].lowercase()

/** The song and its controls, over every page. */
@Composable
private fun PlayerBar(player: PlayerFunctions, width: Dp, coverX: Dp, coverShown: () -> Boolean, onPlayer: () -> Unit) = Box(Modifier.fillMaxWidth().height(BAR_HEIGHT)) {
    val progress = if (width >= WIDE) 380.dp else 250.dp
    // Between the names and the buttons where the window is too narrow for the middle.
    val centre = if (width >= WIDE) width / 2 else width * 0.46f
    if (player.track != null) {
        Box(
            Modifier
                .absoluteOffset(coverX, BAR_COVER_TOP)
                .size(BAR_COVER)
                .graphicsLayer { alpha = if (coverShown()) 1f else 0f }
                .semantics { contentDescription = "Open the player" }
                .clickable(null, indication = COVER_REACTION.copy(still = rememberRelayReduceMotion()), role = Role.Button, onClick = onPlayer),
        ) { RelayCover(player.cover, Modifier.fillMaxSize()) }
        Column(
            Modifier
                .absoluteOffset(coverX + BAR_COVER + 14.dp, 0.dp)
                .width(centre - progress / 2 - 62.dp - coverX - BAR_COVER - 14.dp)
                .fillMaxHeight()
                .clickable(role = Role.Button, onClickLabel = "Open the player", onClick = onPlayer),
            verticalArrangement = Arrangement.Center,
        ) {
            BasicText(player.title, style = RelayType.Track.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(player.byLine, style = RelayType.Metadata.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
    } else {
        BasicText("Nothing is playing", style = RelayType.Metadata, modifier = Modifier.absoluteOffset(coverX, 34.dp))
    }
    Row(Modifier.absoluteOffset(centre - 135.dp, 8.dp).width(270.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        Controls(player) { PressIcon(player, PressPoint.PLAY_PAUSE, tint = RelayColors.Signal, size = 30.dp) }
    }
    Row(Modifier.absoluteOffset(centre - progress / 2 - 54.dp, 53.dp).width(progress + 108.dp).height(20.dp), verticalAlignment = Alignment.CenterVertically) {
        val times = RelayType.Utility.copy(fontSize = 11.sp, color = RelayColors.Muted)
        val hold = rememberSeekHold(player)
        TimeNow(player, times, Modifier.width(54.dp), hold)
        PlayerProgress(player, Modifier.width(progress).fillMaxHeight(), text = false, hold = hold)
        BasicText(formatDuration(player.playback.durationMs), style = times, modifier = Modifier.padding(start = 14.dp))
    }
    Row(Modifier.align(Alignment.CenterEnd).padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (player.has(TurnPoint.VOLUME)) VolumeSlider(player, if (width >= WIDE) 90.dp else 60.dp, Modifier.padding(end = 12.dp))
        PanelButtons(player)
    }
}

private val PlayerFunctions.byLine: String get() = listOf(artist, album).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
private fun Controls(player: PlayerFunctions, play: @Composable () -> Unit) {
    listOf(PressPoint.SHUFFLE, PressPoint.PREVIOUS, null, PressPoint.NEXT, PressPoint.REPEAT).forEach { point ->
        if (point == null) play() else {
            val small = point == PressPoint.SHUFFLE || point == PressPoint.REPEAT
            PressIcon(
                player,
                point,
                tint = when {
                    !small -> RelayColors.Paper
                    player.isOn(point) -> RelayColors.Signal
                    else -> RelayColors.Muted
                },
                size = if (small) 20.dp else 25.dp,
            )
        }
    }
}

/** Lyrics and queue: the same two buttons in the bar and in the full player. */
@Composable
private fun PanelButtons(player: PlayerFunctions, underlined: Boolean = false) = listOf(PressPoint.LYRICS, PressPoint.QUEUE).forEach { point ->
    val on = player.isOn(point)
    val accent = RelayColors.Signal
    PressIcon(
        player,
        point,
        Modifier.drawBehind { if (on && underlined) drawRect(accent, Offset(12.dp.toPx(), size.height - 6.dp.toPx()), Size(size.width - 24.dp.toPx(), 2.dp.toPx())) },
        tint = if (on && !underlined) RelayColors.Signal else RelayColors.Paper,
        size = 21.dp,
    )
}

@Composable
private fun VolumeSlider(player: PlayerFunctions, length: Dp, modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    var width by remember { mutableStateOf(0) }
    val newest by rememberUpdatedState(player)
    fun turn(x: Float) { if (width > 0) newest.turnTo(TurnPoint.VOLUME, (x / width).coerceIn(0f, 1f)) }
    RelayIcon(RelayIcons.Volume, description = null, tint = RelayColors.Muted, size = 18.dp)
    Column(
        Modifier
            .padding(start = 10.dp)
            .width(length)
            .height(24.dp)
            .onSizeChanged { width = it.width }
            .pointerInput(Unit) { detectTapGestures { turn(it.x) } }
            .dragAlong { turn(it) }
            .turnSemantics(player, TurnPoint.VOLUME)
            .turnsWithKeys(player, TurnPoint.VOLUME),
        verticalArrangement = Arrangement.Center,
    ) { Bar(3.dp, RelayColors.Paper) { player.fraction(TurnPoint.VOLUME) } }
}

@Composable
private fun TitleRow(
    page: RelayDestination,
    query: String,
    onQuery: (String) -> Unit,
    panels: DesktopPanels,
    onSection: (Int) -> Unit,
    onPlayer: () -> Unit,
    hasSources: Boolean,
    width: Dp,
) = Row(Modifier.fillMaxWidth().height(91.dp).padding(start = 24.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    // The pages that aren't always in sight are named here while they are open.
    val views = listOfNotNull(LIBRARY_VIEW, PLAYLISTS_VIEW, NOW_PLAYING_VIEW, page.view.takeIf { it > PLAYLISTS_VIEW })
    val searchWidth = if (width < 1000.dp) 180.dp else if (views.size > 3) 220.dp else 264.dp
    // At full size three names take 560 and four 790; they shrink together where that doesn't fit beside the search.
    val fit = ((width - searchWidth - 100.dp) / (if (views.size > 3) 790.dp else 560.dp)).coerceIn(0.5f, 1f)
    Row(Modifier.weight(1f).clipToBounds(), horizontalArrangement = Arrangement.spacedBy(28.dp * fit)) {
        views.forEach { view ->
            val here = view == page.view
            BasicText(
                sectionName(view),
                style = RelayType.SectionTitle.copy(fontSize = (54 * fit).sp, color = RelayColors.Paper.copy(alpha = if (here) 1f else 0.32f)),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .semantics { selected = here }
                    .clickable(role = Role.Tab) {
                        if (view == NOW_PLAYING_VIEW) onPlayer() else onSection(view)
                    },
            )
        }
    }
    SearchField(query, onQuery, panels, Modifier.width(searchWidth))
    var more by remember { mutableStateOf(false) }
    Box {
        RelayIconButton(RelayIcons.More, "More pages", { more = !more }, tint = RelayColors.Muted, size = 20.dp)
        if (more) Popup(Alignment.TopEnd, onDismissRequest = { more = false }) {
            Column(Modifier.padding(top = 48.dp).width(180.dp).background(RelayColors.Panel).border(1.dp, RelayColors.Line).padding(vertical = 6.dp)) {
                listOfNotNull(INSIGHTS_VIEW, EXTENSIONS_VIEW.takeIf { hasSources }, SETTINGS_VIEW).forEach { view ->
                    MenuRow(sectionName(view).replaceFirstChar(Char::uppercase)) { more = false; onSection(view) }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, panels: DesktopPanels, modifier: Modifier) {
    val focus = remember { FocusRequester() }
    var typing by remember { mutableStateOf(false) }
    LaunchedEffect(panels.findAsked) {
        if (panels.findAsked) {
            focus.requestFocus()
            panels.findAsked = false
        }
    }
    val line = if (typing) RelayColors.Signal else RelayColors.Line
    Row(
        modifier
            .height(40.dp)
            .drawBehind { drawRect(line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .pointerInput(Unit) { detectTapGestures { focus.requestFocus() } },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RelayIcon(RelayIcons.Search, description = null, tint = RelayColors.Muted, size = 17.dp)
        Box(Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) BasicText("Search", style = RelayType.Metadata.copy(fontSize = 14.sp))
            RelayTextField(
                query,
                onQuery,
                Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { typing = it.isFocused }.semantics { contentDescription = "Search the library" },
                textStyle = RelayType.Track.copy(fontSize = 14.sp),
            )
        }
        if (query.isNotEmpty()) SmallClose("Clear the search") { onQuery("") }
        else if (!typing) BasicText("⌘F", style = COLUMN_HEAD)
    }
}

@Composable
private fun PanelHead(title: String, close: String, onClose: (() -> Unit)?) = Row(
    Modifier.fillMaxWidth().height(40.dp).padding(start = 20.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    BasicText(title, style = COLUMN_HEAD, modifier = Modifier.weight(1f))
    onClose?.let { SmallClose(close, it) }
}

@Composable
private fun QueuePanel(
    player: PlayerFunctions,
    panels: DesktopPanels,
    places: ColumnPlaces,
    list: LazyListState,
    toRoot: (LayoutCoordinates, Offset) -> Offset,
    onClose: (() -> Unit)?,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    modifier: Modifier,
) = Column(modifier) {
    val drag = places.drag
    val count = player.playback.queue.size
    Row(Modifier.fillMaxWidth().height(40.dp).padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText("QUEUE · ${if (count == 1) "1 SONG" else "$count SONGS"}", style = COLUMN_HEAD, modifier = Modifier.weight(1f))
        if (count > 0) BasicText(
            "CLEAR",
            style = COLUMN_HEAD,
            modifier = Modifier.semantics { contentDescription = "Clear the queue" }
                .clickable(role = Role.Button) { player.held.onClearQueue() }.padding(horizontal = 10.dp, vertical = 12.dp),
        )
        if (count > 0) BasicText(
            if (panels.editing) "DONE" else "EDIT",
            style = COLUMN_HEAD.copy(color = if (panels.editing) RelayColors.Signal else RelayColors.Muted),
            modifier = Modifier.clickable(role = Role.Button) { panels.editing = !panels.editing }.padding(horizontal = 14.dp, vertical = 12.dp),
        )
        onClose?.let { SmallClose("Close the queue", it) }
    }
    Box(
        Modifier.weight(1f).fillMaxWidth().onGloballyPositioned {
            val at = toRoot(it, Offset.Zero)
            drag.queueBounds = Rect(at, Size(it.size.width.toFloat(), it.size.height.toFloat()))
            drag.queue = list
        },
    ) {
        val songs = drag.songs.orEmpty()
        val slot: @Composable () -> Unit = {
            Box(
                Modifier.fillMaxWidth().height(QUEUE_SLOT).padding(horizontal = 16.dp, vertical = 4.dp).border(1.dp, RelayColors.Signal).background(RelayColors.Signal.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) { BasicText(if (songs.size == 1) "1 song goes here" else "${songs.size} songs go here", style = RelayType.Metadata.copy(color = RelayColors.Paper)) }
        }
        when {
            count > 0 -> QueueList(player, list, panels.editing, onRemove, onMove, drag.slot, slot)
            drag.slot != null -> slot()
            else -> BasicText("Drag songs here, or play some.", style = RelayType.Metadata, modifier = Modifier.padding(20.dp))
        }
    }
}

/** The words at a size of their own, in the size chosen in the settings. */
@Composable
private fun LyricsWords(player: PlayerFunctions, size: Float, modifier: Modifier) {
    val track = player.track
    LaunchedEffect(track?.let(::trackKey)) { track?.let { player.onLoadLyrics?.invoke(it) } }
    CompositionLocalProvider(LocalLyricsScale provides size / LyricsSize.MEDIUM.sp) { Box(modifier.clipToBounds()) { Lyrics(player, Modifier.fillMaxSize()) } }
}

@Composable
private fun FullPlayer(
    player: PlayerFunctions,
    panels: DesktopPanels,
    places: ColumnPlaces,
    queueList: LazyListState,
    open: Boolean,
    flies: Boolean,
    grown: () -> Float,
    width: Dp,
    height: Dp,
    barCover: Offset,
    buttonsWidth: Dp,
    backTo: String,
    toRoot: (LayoutCoordinates, Offset) -> Offset,
    onBack: () -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    val one = width < WIDE
    val lyrics = panels.lyricsShown(one)
    val queue = panels.queueShown(one)
    val alone = !lyrics && !queue
    val size by animateDpAsState(if (alone) minOf(height * 0.867f - 260.dp, 720.dp, width * 0.6f) else minOf(width * 0.345f, height * 0.778f - 230.dp))
    val x by animateDpAsState(if (alone) (width - minOf(height * 0.867f - 260.dp, 720.dp, width * 0.6f)) / 2 else if (one) 48.dp else 88.dp)
    val y by animateDpAsState(if (alone) 84.dp else if (one) 116.dp else 128.dp)
    // Seen through a function, so the size of the window never waits for a frame to be drawn.
    Box(Modifier.fillMaxSize().then(if (open) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier)) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = grown() }) {
            val titleSize = if (one) 84 else 104
            BasicText(
                backTo,
                style = RelayType.SectionTitle.copy(fontSize = titleSize.sp, lineHeight = titleSize.sp, color = RelayColors.Paper.copy(alpha = 0.42f)),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .absoluteOffset(maxOf(buttonsWidth, 40.dp) + 4.dp, if (one) (-26).dp else (-34).dp)
                    .semantics { contentDescription = "Back to $backTo" }
                    .clickable(role = Role.Button, onClick = onBack),
            )
            Row(Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 26.dp)) {
                PanelButtons(player, underlined = true)
                PressIcon(player, PressPoint.OPTIONS, size = 21.dp)
            }
            if (flies) {
                UnderCover(player, height >= 800.dp, Modifier.absoluteOffset(x, y + size).width(size))
            } else if (player.track != null) {
                val side = RelayPresentation.layout.portrait
                Box(Modifier.absoluteOffset(x, 100.dp).width(size).height(height - 124.dp)) { PlayerLayoutScreen(player, side) }
            }
            val left = x + size + if (one) 60.dp else if (queue) 92.dp else 142.dp
            val top = if (one) 112.dp else 124.dp
            val panelHeight = height - top - 32.dp
            if (lyrics) {
                val room = width - left - if (queue) 370.dp else 40.dp
                LyricsWords(player, if (one) 24f else if (queue) 25f else 36f, Modifier.absoluteOffset(left - 16.dp, top).width(minOf(room, 640.dp) + 16.dp).height(panelHeight))
            }
            if (queue) Row(
                Modifier
                    .absoluteOffset(if (lyrics) width - 350.dp else left, top)
                    .width(if (lyrics) 310.dp else minOf(width - left - 40.dp, 560.dp))
                    .height(panelHeight),
            ) {
                UprightRule()
                QueuePanel(player, panels, places, queueList, toRoot, null, onRemove, onMove, Modifier.weight(1f))
            }
        }
        if (flies) {
            val density = LocalDensity.current
            // Lies flat while it travels, so nothing tilts or shines on the way.
            val flat = remember(grown) { { if (grown() < 1f) 1f else 0f } }
            CompositionLocalProvider(LocalPlayerParallax provides flat) {
                Box(
                    Modifier
                        .absoluteOffset(x, y)
                        .size(size)
                        .graphicsLayer {
                            val part = grown()
                            transformOrigin = TransformOrigin(0f, 0f)
                            val scale = with(density) { BAR_COVER.toPx() } / this.size.width
                            scaleX = scale + (1f - scale) * part
                            scaleY = scaleX
                            translationX = (barCover.x.dp.toPx() - x.toPx()) * (1f - part)
                            translationY = (barCover.y.dp.toPx() - y.toPx()) * (1f - part)
                        }
                        .then(if (open) Modifier.coverPress(player, null) else Modifier),
                ) { CoverAndPicture(player, Modifier.fillMaxSize(), whole = false) }
            }
        }
        PlayerError(player)
    }
}

/** The song's names, how far it is and the controls, as wide as the cover above them. */
@Composable
private fun UnderCover(player: PlayerFunctions, withVolume: Boolean, modifier: Modifier) = Column(modifier) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp).height(96.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            RelayMarqueeText(player.title, RelayType.HeroTitle.copy(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Light))
            RelayMarqueeText(player.byLine, RelayType.Metadata.copy(fontSize = 17.sp), Modifier.padding(top = 4.dp))
        }
        player.artistPicture?.let { RoundPicture(it, Modifier.padding(start = 12.dp).size(88.dp), description = "Picture of ${player.artist}") }
    }
    PlayerProgress(player, Modifier.fillMaxWidth().height(38.dp))
    Row(Modifier.fillMaxWidth().height(68.dp), horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        Controls(player) { TransportControl(player, PressPoint.PLAY_PAUSE, iconSize = 28.dp, size = 60.dp, filled = true) }
    }
    if (withVolume && player.has(TurnPoint.VOLUME)) VolumeSlider(player, 160.dp, Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp))
}

/** The options of a control, in a card beside the buttons: under them in the full player, over them in the bar. */
@Composable
private fun SheetCard(player: PlayerFunctions, sheet: PlayerSheet, underButtons: Boolean, onClose: () -> Unit) {
    CloseOnBack(onClose)
    Box(Modifier.fillMaxSize().pointerInput(onClose) { detectTapGestures { onClose() } }) {
        Column(
            Modifier
                .align(if (underButtons) Alignment.TopEnd else Alignment.BottomEnd)
                .padding(top = if (underButtons) 84.dp else 0.dp, end = 24.dp, bottom = if (underButtons) 0.dp else BAR_HEIGHT)
                .width(340.dp)
                .heightIn(max = 460.dp)
                .background(RelayColors.Panel)
                .border(1.dp, RelayColors.Line)
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            PanelHead(sheet.title, "Close ${sheet.title.lowercase()}", onClose)
            if (sheet == PlayerSheet.OPTIONS) PlayerOptionsMenu(player, setOf(PressPoint.QUEUE, PressPoint.LYRICS, PressPoint.SHUFFLE, PressPoint.REPEAT))
            else HeldSheet(player, sheet)
        }
    }
}

/** A window that is only the cover. Its controls come up under the mouse. */
@Composable
internal fun DesktopSmallPlayer(window: DesktopWindow, player: PlayerFunctions) {
    val mouse = remember { MutableInteractionSource() }
    val hovered by mouse.collectIsHoveredAsState()
    val shown by animateFloatAsState(if (hovered || player.track == null) 1f else 0f, tween(160))
    Box(Modifier.fillMaxSize().background(RelayColors.Ink).hoverable(mouse)) {
        RelayCover(player.cover, Modifier.fillMaxSize(), description = "Album cover for ${player.album}")
        Column(Modifier.fillMaxSize().graphicsLayer { alpha = shown }.background(RelayColors.Ink.copy(alpha = 0.68f)).padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth().absoluteOffset(12.dp, 0.dp), horizontalArrangement = Arrangement.End) {
                RelayIconButton(
                    RelayIcons.Pin,
                    if (window.smallOnTop) "Let other windows cover the small player" else "Keep the small player in front",
                    { window.smallOnTop = !window.smallOnTop },
                    tint = if (window.smallOnTop) RelayColors.Signal else RelayColors.Paper,
                    size = 19.dp,
                )
                RelayIconButton(RelayIcons.Close, "Back to the full window", { window.small = false }, size = 19.dp)
            }
            RelayMarqueeText(player.title, RelayType.HeroTitle.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Light))
            RelayMarqueeText(player.artist, RelayType.Metadata)
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                PressIcon(player, PressPoint.PREVIOUS, size = 26.dp)
                TransportControl(player, PressPoint.PLAY_PAUSE, iconSize = 24.dp, size = 50.dp, filled = true)
                PressIcon(player, PressPoint.NEXT, size = 26.dp)
            }
            Spacer(Modifier.weight(1f))
            PlayerProgress(player, Modifier.fillMaxWidth().height(34.dp))
            Row(Modifier.fillMaxWidth().absoluteOffset((-14).dp, 0.dp)) {
                PressIcon(player, PressPoint.FAVOURITE, tint = if (player.favourite) RelayColors.Signal else RelayColors.Paper, size = 20.dp)
                Spacer(Modifier.weight(1f))
                Row(Modifier.absoluteOffset(28.dp, 0.dp)) { PanelButtons(player) }
            }
        }
    }
}
