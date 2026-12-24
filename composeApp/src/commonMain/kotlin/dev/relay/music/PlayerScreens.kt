package dev.relay.music

import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import dev.relay.music.model.SleepTimer
import dev.relay.music.model.TimedLyrics
import dev.relay.music.model.Track
import dev.relay.music.model.adjustLrcOffset
import dev.relay.music.model.currentLrcOffset
import dev.relay.music.model.formatLrcTimestamp
import dev.relay.music.model.nextSleepTimer
import dev.relay.music.model.parseLrc
import dev.relay.music.model.prepareLrcForSave
import dev.relay.music.model.stampLrcLine
import dev.relay.music.playback.PlaybackState
import dev.relay.music.player.PressPoint
import dev.relay.music.ui.RelayBackdrop
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.TintPlace
import dev.relay.music.ui.asThemedTitle
import dev.relay.music.haptics.HapticAction
import dev.relay.music.ui.relayButtonBorder
import kotlin.time.Duration.Companion.milliseconds

/** The bar at the bottom of every page that is not about the song playing. */
@Composable
internal fun SmallPlayer(player: PlayerFunctions, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val swipe = with(LocalDensity.current) { 40.dp.toPx() }
    val low = LocalLandscape.current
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
            PlayerProgress(player, Modifier.fillMaxWidth().height(13.dp), text = false)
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
    RelayIconButton(
        icon = point.icon(player),
        description = player.label(point),
        onClick = { player.press(point) },
        modifier = modifier,
        tint = tint,
        size = size,
        hapticAction = point.haptic,
    )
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
    if (this == PressPoint.FAVOURITE) (if (player.isOn(this)) "UNLIKE" else "LIKE") else name

internal val PressPoint.haptic: HapticAction
    get() = when (this) {
        PressPoint.LYRICS, PressPoint.COVERS, PressPoint.QUEUE, PressPoint.OPTIONS, PressPoint.BACK -> HapticAction.TAB_CHANGE
        PressPoint.FAVOURITE -> HapticAction.FAVORITE
        else -> HapticAction.TRANSPORT_PRESS
    }

@Composable
internal fun PlayerError(player: PlayerFunctions) {
    player.playback.error?.let { message ->
        BasicText(
            message,
            style = RelayType.Metadata.copy(color = RelayColors.Danger),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** The playing screen: the layout the listener or the theme picked, for the way the screen is held. */
@Composable
internal fun PlayingScreen(player: PlayerFunctions, modifier: Modifier = Modifier) {
    if (player.track == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            BasicText("Nothing is playing. Choose a track from your library.", style = RelayType.Metadata)
        }
        return
    }
    val layout = RelayPresentation.layout
    PlayerLayoutScreen(player, if (LocalLandscape.current) layout.landscape else layout.portrait, modifier)
}

/** Puts the player options over the bottom of a playing screen, which moves up to make room. */
@Composable
internal fun WithPlayerOptions(
    player: PlayerFunctions,
    /** What the layout has a control for. The menu offers the rest. */
    shown: Set<PressPoint>,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var drawerHeight by remember { mutableIntStateOf(0) }
    val offset by animateFloatAsState(if (player.optionsOpen) drawerHeight.toFloat() else 0f, label = "playerOptions")
    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = -offset }) { content() }
        AnimatedVisibility(
            visible = player.optionsOpen,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { drawerHeight = it.height },
            enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().background(RelayColors.Panel)) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText("PLAYER OPTIONS", style = RelayType.Kicker.copy(color = RelayColors.Signal), modifier = Modifier.weight(1f))
                    RelayIconButton(
                        icon = RelayIcons.Close,
                        description = player.label(PressPoint.OPTIONS),
                        onClick = { player.press(PressPoint.OPTIONS) },
                        tint = RelayColors.Paper,
                        hapticAction = HapticAction.TAB_CHANGE,
                    )
                }
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    PlayerOptionsMenu(player, shown)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** Secondary player actions, kept off the main surface so transport is always one tap away. */
@Composable
private fun PlayerOptionsMenu(player: PlayerFunctions, shown: Set<PressPoint>) {
    val playback = player.playback
    val options = player.options
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
    ) {
        val hidden = listOf(PressPoint.LYRICS, PressPoint.QUEUE, PressPoint.COVERS, PressPoint.FAVOURITE)
            .filter { it !in shown && player.has(it) }
        if (hidden.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                hidden.forEach { point ->
                    TransportAction(point.shortName(player), player.label(point), true, { player.press(point) }, Modifier.weight(1f))
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.onRepeatModeChange?.let {
                TransportAction(
                    repeatLabel(playback.repeatMode),
                    "Change repeat mode; current setting ${repeatLabel(playback.repeatMode).lowercase()}",
                    playback.queue.isNotEmpty(),
                    { it(playback.repeatMode.next()) },
                    Modifier.weight(1f),
                )
            }
            options.onShuffleEnabledChange?.let {
                TransportAction(
                    "SHUFFLE ${if (playback.shuffleEnabled) "ON" else "OFF"}",
                    "Turn playback shuffle ${if (playback.shuffleEnabled) "off" else "on"}",
                    playback.queue.size > 1,
                    { it(!playback.shuffleEnabled) },
                    Modifier.weight(1f),
                )
            }
        }
        if (options.onReshuffle != null || options.onOpenShuffleSettings != null) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.onReshuffle?.let {
                    TransportAction("RESHUFFLE", "Apply the selected shuffle profile to this queue", playback.queue.size > 1, it, Modifier.weight(1f))
                }
                options.onOpenShuffleSettings?.let {
                    TransportAction("MODE: ${options.shuffleProfileName}", "Choose how Relay reshuffles the queue", true, it, Modifier.weight(1f))
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.onEditLyrics?.let {
                TransportAction("EDIT LOCAL", "Edit local lyrics", true, it, Modifier.weight(1f))
            }
            FetchLyricsAction(player, Modifier.weight(1f))
        }
        if (options.onImportLyricsFile != null || options.onExportLyricsFile != null) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.onImportLyricsFile?.let {
                    TransportAction("IMPORT .LRC", "Import an .lrc file for this track", true, it, Modifier.weight(1f))
                }
                options.onExportLyricsFile?.let {
                    TransportAction("EXPORT .LRC", "Save this track's lyrics as an .lrc file", true, it, Modifier.weight(1f))
                }
            }
        }
        options.onSelectSleepTimer?.let {
            TransportAction(
                label = "SLEEP: ${options.sleepTimer.label}",
                description = "Choose when playback should pause; currently ${options.sleepTimer.label.lowercase()}. " +
                    if (options.sleepTimer == SleepTimer.END_OF_TRACK) "Pauses after this track finishes" else "Tap to change",
                enabled = true,
                onClick = { it(options.sleepTimer.nextSleepTimer) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

@Composable
internal fun FetchLyricsAction(player: PlayerFunctions, modifier: Modifier = Modifier) {
    val track = player.track ?: return
    val fetch = player.options.onFetchLyrics
    TransportAction(
        "FETCH LYRICS",
        "Fetch lyrics using confirmed metadata",
        fetch != null && track.title.isNotBlank() && track.artist.isNotBlank(),
        { fetch?.invoke(track) },
        modifier,
    )
}

@Composable
internal fun LyricsEditor(
    track: Track,
    lyricsText: String?,
    positionMs: Long,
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
                "STAMP ${formatLrcTimestamp(positionMs)}",
                "Stamp the selected lyric line at the current playback position",
                true,
                {
                    val selectedLineStart = draft.text.lastIndexOf('\n', draft.selection.start - 1) + 1
                    val stamped = stampLrcLine(draft.text, draft.selection.start, positionMs)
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
            TransportAction("CANCEL", "Discard lyric changes", true, onDone, Modifier.weight(1f))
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
            )
        }
    }
}

internal fun playbackProgress(playbackState: PlaybackState): Float {
    if (playbackState.durationMs <= 0) return 0f
    return playbackState.positionMs
        .coerceIn(0, playbackState.durationMs)
        .toFloat() / playbackState.durationMs
}
