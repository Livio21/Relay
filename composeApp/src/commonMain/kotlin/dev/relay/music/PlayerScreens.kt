package dev.relay.music

import dev.relay.music.ui.RelayIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.relay.music.haptics.HapticAction
import dev.relay.music.model.SleepTimer
import dev.relay.music.model.Track
import dev.relay.music.model.adjustLrcOffset
import dev.relay.music.model.currentLrcOffset
import dev.relay.music.model.formatLrcTimestamp
import dev.relay.music.model.parseLrc
import dev.relay.music.model.prepareLrcForSave
import dev.relay.music.model.stampLrcLine
import dev.relay.music.player.PlayerLayout
import dev.relay.music.player.PlayerPart
import dev.relay.music.player.PressPoint
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayBackdrop
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.TintPlace
import dev.relay.music.ui.asThemedTitle
import kotlin.time.Duration.Companion.milliseconds

/** The bar at the bottom of every page that is not about the song playing. */
@Composable
internal fun SmallPlayer(player: PlayerFunctions, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val swipe = with(LocalDensity.current) { 40.dp.toPx() }
    val low = LocalLandscape.current
    val open by rememberUpdatedState(onOpen)
    var pulled by remember { mutableFloatStateOf(0f) }
    Box(modifier = modifier.fillMaxWidth()) {
        RelayBackdrop(
            artworkUri = player.cover,
            strength = { TintPlace.PLAYING.strength(RelayPresentation.tintStrength) },
            modifier = Modifier.matchParentSize(),
        )
        Column(
            modifier = Modifier.fillMaxWidth().draggable(
                state = rememberDraggableState { pulled += it },
                orientation = Orientation.Vertical,
                onDragStarted = { pulled = 0f },
                onDragStopped = { if (pulled < -swipe) onOpen() },
            ),
        ) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(RelayColors.Line))
            // Only shows how far the song is: seeking so close to the library's tabs would happen by accident.
            ProgressLine(player, Modifier.fillMaxWidth().height(13.dp).pointerInput(Unit) { detectTapGestures { open() } })
            Row(modifier = Modifier.fillMaxWidth().height(if (low) 48.dp else 64.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(role = Role.Button, onClickLabel = "Open now playing", onClick = onOpen),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RelayCover(player.cover, Modifier.padding(start = 16.dp).size(if (low) 44.dp else 56.dp), whole = true)
                    Column(modifier = Modifier.weight(1f).padding(start = 12.dp, end = 12.dp)) {
                        val title = player.title.asThemedTitle()
                        MovingName(title, RelayType.Track)
                        if (player.artist.isNotEmpty()) {
                            RelayMarqueeText(player.artist, RelayType.Metadata, Modifier.padding(top = 4.dp))
                        }
                    }
                }
                PressIcon(player, PressPoint.PREVIOUS)
                PressIcon(player, PressPoint.PLAY_PAUSE, tint = RelayColors.Signal, size = 28.dp)
                PressIcon(player, PressPoint.NEXT, Modifier.padding(end = 4.dp))
            }
            PlayerError(player)
        }
    }
}

/** One press point as a plain icon. */
@Composable
internal fun PressIcon(
    player: PlayerFunctions,
    point: PressPoint,
    modifier: Modifier = Modifier,
    tint: Color = RelayColors.Paper,
    size: Dp = 24.dp,
) {
    Box(modifier.size(48.dp).pressPoint(player, point), contentAlignment = Alignment.Center) {
        RelayIcon(point.icon(player), description = null, tint = tint, size = size)
    }
}

internal fun PressPoint.icon(player: PlayerFunctions): ImageVector = when (this) {
    PressPoint.PLAY_PAUSE -> if (player.playback.isPlaying) RelayIcons.Pause else RelayIcons.Play
    PressPoint.PLAY -> RelayIcons.Play
    PressPoint.PAUSE -> RelayIcons.Pause
    PressPoint.PREVIOUS -> RelayIcons.Previous
    PressPoint.NEXT -> RelayIcons.Next
    PressPoint.SHUFFLE -> RelayIcons.Shuffle
    PressPoint.REPEAT -> RelayIcons.Repeat
    PressPoint.FAVOURITE -> if (player.favourite) RelayIcons.HeartFilled else RelayIcons.Heart
    PressPoint.LYRICS -> RelayIcons.Lyrics
    PressPoint.COVERS -> RelayIcons.Grid
    PressPoint.QUEUE -> RelayIcons.Queue
    PressPoint.OPTIONS -> RelayIcons.More
    PressPoint.BACK -> RelayIcons.Back
}

private fun PressPoint.shortName(player: PlayerFunctions): String =
    if (this == PressPoint.FAVOURITE) (if (player.isOn(this)) "unlike" else "like") else name.lowercase()

internal val PressPoint.haptic: HapticAction
    get() = when (this) {
        PressPoint.LYRICS, PressPoint.COVERS, PressPoint.QUEUE, PressPoint.OPTIONS, PressPoint.BACK -> HapticAction.TAB_CHANGE
        PressPoint.FAVOURITE -> HapticAction.FAVORITE
        else -> HapticAction.TRANSPORT_PRESS
    }

@Composable
internal fun PlayerError(player: PlayerFunctions) {
    player.playback.error?.let { message ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            BasicText(message, style = RelayType.Metadata.copy(color = RelayColors.Danger))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransportAction("TRY AGAIN", "Try to play ${player.title} again", true, { player.press(PressPoint.PLAY) })
                if (player.playback.currentIndex < player.playback.queue.lastIndex) TransportAction("SKIP", "Skip to the next song", true, { player.press(PressPoint.NEXT) }, kind = ActionKind.QUIET)
            }
        }
    }
}

/**
 * The playing screen: the layout the listener or the theme picked, for the way the screen is held.
 * The queue and the options open under it and push it up, behind the title in the top [titleHeight].
 */
@Composable
internal fun PlayingScreen(
    player: PlayerFunctions,
    modifier: Modifier = Modifier,
    titleHeight: Dp = 0.dp,
    /** The menu of the main sections, which a pull down anywhere on the player opens. */
    sectionMenu: Pull? = null,
    onOpenLibrary: (() -> Unit)? = null,
    layout: PlayerLayout = RelayPresentation.layout,
) {
    if (player.track == null) {
        Box(modifier.fillMaxSize().then(if (sectionMenu != null) Modifier.pullsDown(sectionMenu) else Modifier).padding(top = titleHeight), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText("Nothing is playing. Choose a track from your library.", style = RelayType.Metadata)
                onOpenLibrary?.let { TransportAction("OPEN LIBRARY", "Open the library", true, it, Modifier.padding(top = 16.dp)) }
            }
        }
        return
    }
    val landscape = LocalLandscape.current
    val side = if (landscape) layout.landscape else layout.portrait
    WithSubmenu(
        menu = player.sheet,
        titleHeight = titleHeight,
        closeLabel = "Close " + (player.sheet ?: PlayerSheet.OPTIONS).title.lowercase(),
        onClose = { player.onSheet(null) },
        heading = { sheet -> SheetHeading(player, sheet) },
        items = { sheet ->
            when (sheet) {
                PlayerSheet.QUEUE -> QueueList(player, onRemove = player.held.onRemoveFromQueue)
                PlayerSheet.OPTIONS -> PlayerOptionsMenu(player, side.pressPoints)
                else -> HeldSheet(player, sheet)
            }
        },
        modifier = modifier,
        pulledUp = PlayerSheet.OPTIONS,
        onOpen = player.onSheet,
        above = sectionMenu,
        // A wheel beside the cover has its buttons in the middle of the screen, and they stay in view.
        pushLimit = { if (landscape && side.parts.any { part -> part.part == PlayerPart.WHEEL || part.part == PlayerPart.POCKET }) it / 2 - titleHeight / 2 - 52.dp else it },
    ) {
        Box(Modifier.padding(top = titleHeight)) {
            PlayerLayoutScreen(player, side)
            SleepTag(player, Modifier.align(Alignment.TopEnd))
        }
    }
}

/** Shows that the sleep timer runs, on every layout. A tap opens it, to change it or turn it off. */
@Composable
private fun SleepTag(player: PlayerFunctions, modifier: Modifier) {
    if (player.options.sleepTimer == SleepTimer.OFF) return
    BasicText(
        "SLEEP · ${player.options.sleepValue.uppercase()}",
        style = RelayType.Kicker.copy(color = RelayColors.Signal),
        modifier = modifier
            .tapAndHold("Sleep timer, ${player.options.sleepValue}", { player.onSheet(PlayerSheet.SLEEP) })
            .heightIn(min = 48.dp)
            .wrapContentHeight()
            .background(RelayColors.Ink.copy(alpha = 0.72f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
internal fun RowScope.SheetHeading(player: PlayerFunctions, sheet: PlayerSheet) {
    val queued = player.playback.queue.size
    BasicText(
        buildAnnotatedString {
            withStyle(SpanStyle(color = RelayColors.Signal)) { append(sheet.title) }
            if (sheet == PlayerSheet.QUEUE && queued > 0) append(" · ${trackCountLabel(queued).uppercase()}")
        },
        style = RelayType.Kicker.copy(color = RelayColors.Muted),
        modifier = Modifier.weight(1f),
    )
    if (sheet == PlayerSheet.QUEUE && queued > 0) {
        BasicText(
            "EDIT",
            style = RelayType.Kicker.copy(color = RelayColors.Signal),
            modifier = Modifier
                .clickable(role = Role.Button, onClick = player.onEditQueue)
                .semantics { contentDescription = "Reorder or remove queued tracks" }
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp)
                .wrapContentHeight(),
        )
    }
}

/** What plays next, in order. It opens at the song playing and stays with it. */
@Composable
internal fun QueueList(
    player: PlayerFunctions,
    list: LazyListState = rememberLazyListState((player.playback.currentIndex - 1).coerceAtLeast(0)),
    editing: Boolean = false,
    onRemove: (Int) -> Unit = {},
    onMove: (Int, Int) -> Unit = { _, _ -> },
    /** Where songs that are dragged here would go, and what shows it. */
    slot: Int? = null,
    slotContent: @Composable () -> Unit = {},
) {
    val queue = player.playback.queue
    val playing = player.playback.currentIndex
    if (queue.isEmpty()) {
        BasicText("The queue is empty.", style = RelayType.Metadata, modifier = Modifier.padding(16.dp))
        return
    }
    LaunchedEffect(playing) {
        val seen = list.layoutInfo.visibleItemsInfo
        if (playing in queue.indices && seen.isNotEmpty() && playing !in seen.first().index..seen.last().index) {
            list.animateScrollToItem((playing - 1).coerceAtLeast(0))
        }
    }
    val order = rememberRowOrder(queue)
    WithSongOptions(player.held.songs) { hold -> LazyColumn(state = list, modifier = Modifier.fillMaxWidth().scrollsFor(order, list)) {
        itemsIndexed(queue, key = { index, track -> "$index-${track.sourceId}-${track.id}" }) { index, track ->
            if (slot == index) slotContent()
            TrackOrderRow(
                index = index,
                track = track,
                active = index == playing,
                editing = editing,
                order = order,
                listName = "the queue",
                isLast = index == queue.lastIndex,
                onPlay = { player.onPlayQueueIndex(index) },
                onRemove = { onRemove(index) },
                onMove = onMove,
                onHold = hold?.let { { it(heldSong(track, RemoveFrom("remove from the queue") { onRemove(index) })) } },
            )
            if (slot == queue.size && index == queue.lastIndex) slotContent()
        }
    } }
}

/** Secondary player actions, kept off the main surface so transport is always one tap away. */
@Composable
internal fun PlayerOptionsMenu(player: PlayerFunctions, shown: Set<PressPoint>) {
    val playback = player.playback
    val options = player.options
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
        // What the layout has no control for.
        listOf(PressPoint.QUEUE, PressPoint.LYRICS, PressPoint.COVERS, PressPoint.FAVOURITE)
            .filter { it !in shown && player.has(it) }
            .forEach { point ->
                val here = point == PressPoint.FAVOURITE
                OptionRow(point.shortName(player), player.label(point), { player.press(point) }, value = if (here) "" else null)
            }
        options.onRepeatModeChange?.let {
            OptionRow(
                "repeat",
                "Change repeat mode",
                { it(playback.repeatMode.next()) },
                value = repeatValue(playback.repeatMode),
                enabled = playback.queue.isNotEmpty(),
            )
        }
        options.onShuffleEnabledChange?.let {
            OptionRow(
                "shuffle",
                "Turn playback shuffle ${if (playback.shuffleEnabled) "off" else "on"}",
                { it(!playback.shuffleEnabled) },
                value = if (playback.shuffleEnabled) "on" else "off",
                enabled = playback.queue.size > 1,
            )
        }
        options.onOpenShuffleSettings?.let {
            OptionRow("shuffle mode", "Choose how Relay reshuffles the queue", it, value = options.shuffleProfileName.lowercase())
        }
        options.onReshuffle?.let {
            OptionRow("reshuffle", "Apply the selected shuffle profile to this queue", it, value = "", enabled = playback.queue.size > 1)
        }
        options.onSelectSleepTimer?.let {
            OptionRow("sleep timer", "Choose when playback should pause", { player.onSheet(PlayerSheet.SLEEP) }, value = options.sleepValue)
        }
        options.onEditLyrics?.let { OptionRow("edit lyrics", "Edit local lyrics", it) }
        if (options.onFetchLyrics != null) OptionRow("fetch lyrics", FETCH_LYRICS_LABEL, { player.fetchLyrics?.invoke() }, value = "", enabled = player.fetchLyrics != null)
        options.onImportLyricsFile?.let { OptionRow("import lyrics file", "Import an .lrc file for this track", it) }
        options.onExportLyricsFile?.let { OptionRow("export lyrics file", "Save this track's lyrics as an .lrc file", it) }
    }
}

private const val FETCH_LYRICS_LABEL = "Look up lyrics online by the song's title and artist"

/** Null while there is nothing to look the song up by. */
private val PlayerFunctions.fetchLyrics: (() -> Unit)?
    get() {
        val fetch = options.onFetchLyrics ?: return null
        return track?.takeIf { it.title.isNotBlank() && it.artist.isNotBlank() }?.let { { fetch(it) } }
    }

@Composable
internal fun FetchLyricsAction(player: PlayerFunctions, modifier: Modifier = Modifier, label: String = "FETCH LYRICS") {
    if (player.options.onFetchLyrics == null) return
    val fetch = player.fetchLyrics
    TransportAction(label, FETCH_LYRICS_LABEL, fetch != null, { fetch?.invoke() }, modifier)
}

@Composable
internal fun LyricsEditor(
    track: Track,
    lyricsText: String?,
    positionMs: () -> Long,
    onSaveLyrics: (Track, String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember(trackKey(track), lyricsText) { mutableStateOf(TextFieldValue(lyricsText.orEmpty())) }
    var saveError by remember(trackKey(track), lyricsText) { mutableStateOf<String?>(null) }
    Column(modifier = modifier.fillMaxSize()) {
        BasicText(track.title, style = RelayType.Track)
        BasicText(
            "Place the cursor on a lyric line, then stamp it when the line starts. Plain lyrics can still be saved.",
            style = RelayType.Metadata,
            modifier = Modifier.padding(top = 4.dp),
        )
        BasicTextField(
            value = draft,
            onValueChange = { draft = it; saveError = null },
            textStyle = RelayType.Metadata.copy(color = RelayColors.Paper),
            cursorBrush = SolidColor(RelayColors.Signal),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(top = 16.dp)
                .border(1.dp, RelayColors.Line)
                .semantics { contentDescription = "Local lyrics editor" }
                .padding(12.dp),
        )
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction(
                "STAMP ${formatLrcTimestamp(positionMs())}",
                "Stamp the selected lyric line at the current playback position",
                true,
                {
                    val selectedLineStart = draft.text.lastIndexOf('\n', draft.selection.start - 1) + 1
                    val stamped = stampLrcLine(draft.text, draft.selection.start, positionMs())
                    val nextLine = stamped.indexOf('\n', selectedLineStart)
                    val nextCursor = if (nextLine >= 0) nextLine + 1 else stamped.length
                    draft = TextFieldValue(stamped, TextRange(nextCursor))
                    saveError = null
                },
                Modifier.fillMaxWidth(),
            )
        }
        // Offset nudge: shifts every timestamp via the [offset:] tag without retiming each line.
        val draftOffset = remember(draft.text) { currentLrcOffset(draft.text) }
        if (parseLrc(draft.text) != null) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransportAction(
                    "-100 MS",
                    "Make lyric lines appear one hundred milliseconds later",
                    true,
                    {
                        val text = adjustLrcOffset(draft.text, -100)
                        draft = TextFieldValue(text, TextRange(draft.selection.start.coerceAtMost(text.length)))
                    },
                    Modifier.weight(1f),
                )
                TransportAction(
                    "OFFSET ${if (draftOffset >= 0) "+" else ""}$draftOffset MS",
                    "Current lyric timing offset; positive values show words earlier",
                    false,
                    {},
                    Modifier.weight(1f),
                )
                TransportAction(
                    "+100 MS",
                    "Make lyric lines appear one hundred milliseconds earlier",
                    true,
                    {
                        val text = adjustLrcOffset(draft.text, 100)
                        draft = TextFieldValue(text, TextRange(draft.selection.start.coerceAtMost(text.length)))
                    },
                    Modifier.weight(1f),
                )
            }
        }
        saveError?.let {
            BasicText(
                it,
                style = RelayType.Metadata.copy(color = RelayColors.Danger),
                modifier = Modifier.padding(top = 8.dp).semantics { contentDescription = "Lyrics error: $it" },
            )
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction("CANCEL", "Discard lyric changes", true, onDone, Modifier.weight(1f), kind = ActionKind.QUIET)
            TransportAction(
                "SAVE LYRICS",
                "Validate, order, and save local lyrics",
                true,
                {
                    prepareLrcForSave(draft.text).fold(
                        onSuccess = { onSaveLyrics(track, it); onDone() },
                        onFailure = { saveError = it.message ?: "Invalid LRC lyrics." },
                    )
                },
                Modifier.weight(1f),
                kind = ActionKind.MAIN,
            )
        }
    }
}

internal fun playbackProgress(positionMs: Long, durationMs: Long): Float =
    if (durationMs <= 0) 0f else positionMs.coerceIn(0, durationMs).toFloat() / durationMs
