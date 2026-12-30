package dev.relay.music

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import dev.relay.music.extension.ThemePlayerLayout
import dev.relay.music.extension.ThemeTransportLayout
import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.player.HoldPoint
import dev.relay.music.player.LayoutSide
import dev.relay.music.player.PartPlace
import dev.relay.music.player.PlacedPart
import dev.relay.music.player.PlayerPart
import dev.relay.music.player.PressPoint
import dev.relay.music.player.TurnCounter
import dev.relay.music.player.TurnPoint
import dev.relay.music.player.fit
import dev.relay.music.player.roomWithoutPicture
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.ui.LocalPlayerParallax
import dev.relay.music.ui.ReactionGround
import dev.relay.music.ui.ReactionShape
import dev.relay.music.ui.RelayChrome
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayParallax
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayReaction
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.asThemedTitle
import dev.relay.music.ui.relayBorder
import dev.relay.music.ui.relayChrome
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** Draws one side of a playing layout: every part in its place, connected to the points it names. */
@Composable
internal fun PlayerLayoutScreen(player: PlayerFunctions, side: LayoutSide, modifier: Modifier = Modifier) {
    val textScale = RelayChrome.typeScale * LocalDensity.current.fontScale
    val turns = side.parts.firstOrNull { it.part == PlayerPart.WHEEL }?.turn.orEmpty().filter(player::has)
    var chosen by rememberSaveable { mutableStateOf(TurnPoint.VOLUME) }
    val turning = chosen.takeIf { it in turns } ?: turns.firstOrNull()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val still = rememberRelayReduceMotion()
        // The names move over when there is no picture beside them.
        val away by animateFloatAsState(if (player.artistPicture == null) 1f else 0f, if (still) snap() else tween(250))
        val fit = remember(side, maxWidth, maxHeight, textScale) { side.fit(maxWidth.value, maxHeight.value, textScale) }
        side.parts.forEachIndexed { index, item ->
            val room = side.roomWithoutPicture(item) * fit.scale * away
            val place = fit.places[index].let { if (room == 0f) it else it.copy(x = it.x - room, width = it.width + room) }
            Box(Modifier.absoluteOffset(place.x.dp, place.y.dp).size(place.width.dp, place.height.dp)) {
                Part(player, item, place, fit.scale, textScale, turns, turning, onTurning = { chosen = it }, alone = side.parts.none { it.part == PlayerPart.COVER }, threeKeys = side.pressPoints.containsAll(listOf(PressPoint.SHUFFLE, PressPoint.REPEAT)), edgeToEdge = item.x == 0 && item.width == side.width)
            }
        }
        PlayerError(player)
    }
}

@Composable
private fun Part(
    player: PlayerFunctions,
    item: PlacedPart,
    place: PartPlace,
    scale: Float,
    textScale: Float,
    turns: List<TurnPoint>,
    turning: TurnPoint?,
    onTurning: (TurnPoint) -> Unit,
    alone: Boolean,
    threeKeys: Boolean,
    edgeToEdge: Boolean,
) {
    val parallax = LocalPlayerParallax.current
    val moves = Modifier.graphicsLayer { translationX = parallax() * size.width * RelayParallax.IDENTITY }
    // Never taller than its place, so large text can't run into the part below.
    val textSize = with(LocalDensity.current) { minOf(item.textSize * scale * textScale, place.height).dp.toSp() }
    val point = item.turn.firstOrNull()?.takeIf(player::has)
    when (item.part) {
        PlayerPart.PANEL -> Box(Modifier.fillMaxSize().background(RelayColors.Ink.copy(alpha = 0.6f), RoundedCornerShape(8.dp)))
        PlayerPart.COVER -> CoverAndPicture(
            player,
            Modifier
                // A compact theme keeps the standard arrangement with a smaller cover.
                .then(if (item.stretch && RelayPresentation.playerLayout == ThemePlayerLayout.COMPACT) Modifier.padding(start = 16.dp).fillMaxSize(0.62f) else Modifier.fillMaxSize())
                .graphicsLayer { translationX = parallax() * size.width * RelayParallax.ARTWORK }
                .coverPress(player, item.press.firstOrNull()),
            // From edge to edge a picture that isn't square is cut, elsewhere it is shown whole.
            whole = !edgeToEdge,
        )
        PlayerPart.TITLE -> {
            PartText(player.title.asThemedTitle(), RelayType.HeroTitle, textSize, moves, main = true)
        }
        PlayerPart.ARTIST -> PartText(player.artist, RelayType.HeroArtist, textSize, moves)
        PlayerPart.ALBUM -> PartText(player.album, RelayType.Kicker, textSize, moves)
        PlayerPart.PICTURE -> ArtistPictureButton(player, moves.fillMaxSize(), melts = item.width > 64)
        PlayerPart.LYRICS -> Box(Modifier.fillMaxSize()) {
            if (alone) LyricsCoverSpot(player)
            Lyrics(player)
        }
        PlayerPart.PROGRESS -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
            PlayerProgress(player, Modifier.fillMaxSize())
        }
        PlayerPart.READOUT -> turning?.let { Readout(player, it) }
        PlayerPart.LABEL -> point?.let {
            PartText("${player.name(it)} ${player.reading(it)}", RelayType.Track.copy(color = RelayColors.Muted), textSize)
        }
        PlayerPart.HINT -> PartText(
            "hold the outer keys to wind",
            RelayType.Track.copy(color = RelayColors.Muted, textAlign = TextAlign.Center),
            textSize,
        )
        PlayerPart.TRANSPORT -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Transport(player, place.height.dp, threeKeys) }
        PlayerPart.BUTTON -> item.press.firstOrNull()?.takeIf { player.has(it) }?.let { ButtonPart(player, it) }
        PlayerPart.KEY -> item.press.firstOrNull()?.let { KeyPart(player, it, item.hold.firstOrNull()) }
        PlayerPart.WHEEL -> turning?.let { WheelPart(player, item.press, turns, it, onTurning) }
        PlayerPart.STRIP -> point?.let { StripPart(player, it) }
        PlayerPart.CASSETTE -> CassettePart(player)
        PlayerPart.POCKET -> PocketPart(player)
        PlayerPart.LAGOON -> LagoonPart(player)
    }
}

@Composable
private fun PartText(text: String, style: TextStyle, size: TextUnit, modifier: Modifier = Modifier, main: Boolean = false) {
    val shown = style.copy(fontSize = size, lineHeight = TextUnit.Unspecified)
    val place = modifier.fillMaxSize().wrapContentHeight(unbounded = true)
    if (main) MovingText(text, shown, place, main = true) else RelayMarqueeText(text, shown, place)
}

/** Remembers one [PlayerFunctions.Move] that always uses the newest functions. */
@Composable
internal fun rememberMove(player: PlayerFunctions): PlayerFunctions.Move {
    val newest by rememberUpdatedState(player)
    return remember { PlayerFunctions.Move { newest } }
}

/** Vibrates for steps that follow each other quickly, but never closer together than [everyMs]. */
@Composable
internal fun rememberTicks(action: HapticAction, everyMs: Int): () -> Unit {
    val haptics by rememberUpdatedState(LocalRelayHaptics.current)
    return remember(action, everyMs) {
        var last: TimeSource.Monotonic.ValueTimeMark? = null
        val tick = {
            if (last?.let { it.elapsedNow() < everyMs.milliseconds } != true) {
                last = TimeSource.Monotonic.markNow()
                haptics.perform(action)
            }
        }
        tick
    }
}

/** The cover, always in sight, with the picture of the music on it when the listener has chosen one. */
@Composable
internal fun CoverAndPicture(player: PlayerFunctions, modifier: Modifier, whole: Boolean, picture: Boolean = true) = TiltingCover(
    player.cover,
    modifier,
    whole,
    player.held.albumMaterial ?: RelayPresentation.coverMaterial,
    depth = player.held.albumDepth,
) { onShown ->
    val choice = player.held.visualizer
    val fade = rememberPictureFade(choice != VisualizerChoice.OFF)
    RelayCover(
        player.cover,
        Modifier.fillMaxSize(),
        description = "Album cover for ${player.album}",
        whole = whole,
        travels = false,
        emptyLabel = "NO ARTWORK",
        onShown = onShown,
    )
    if (picture && !player.held.visualizerFills) SoundPicture(choice, Modifier.fillMaxSize(), overCover = true, strength = fade)
}

/** What a screen reader gets for anything that turns or slides. */
internal fun Modifier.turnSemantics(player: PlayerFunctions, point: TurnPoint) = semantics {
    contentDescription = player.label(point)
    stateDescription = player.reading(point)
    progressBarRangeInfo = ProgressBarRangeInfo(player.fraction(point), 0f..1f, 0)
    setProgress {
        player.turnTo(point, it)
        true
    }
}

/** The left and right keys turn [point] while the control has the keyboard: 5 seconds, or 5 percent of the volume. */
@Composable
internal fun Modifier.turnsWithKeys(player: PlayerFunctions, point: TurnPoint): Modifier {
    val newest by rememberUpdatedState(player)
    val interactions = remember { MutableInteractionSource() }
    return onKeyEvent { event ->
        val way = when (event.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
        if (way == 0) return@onKeyEvent false
        if (event.type == KeyEventType.KeyDown) {
            val step = if (point == TurnPoint.VOLUME) 0.05f else 5_000f / newest.playback.durationMs.coerceAtLeast(1)
            newest.turnTo(point, (newest.fraction(point) + way * step).coerceIn(0f, 1f))
        }
        true
    }.indication(interactions, LocalIndication.current).focusable(interactionSource = interactions)
}

/** A cover gets a little smaller under the finger. No colour is laid over the picture. */
internal val COVER_REACTION = RelayReaction(ReactionGround.PICTURE, sinks = true)
private val ROUND_REACTION = RelayReaction(shape = ReactionShape.ROUND, sinks = true)
private val PLAY_REACTION = RelayReaction(ReactionGround.ACCENT, ReactionShape.ROUND, sinks = true)
private val KEY_REACTION = RelayReaction(ReactionGround.PICTURE)

/** The cover: a tap does what the layout says, a hold opens what can be done with the song and its cover. */
@Composable
internal fun Modifier.coverPress(player: PlayerFunctions, press: PressPoint?): Modifier = tapAndHold(
    label = "Album cover for ${player.album}",
    onTap = { press?.let(player::press) },
    holdLabel = "Open cover options",
    onHold = { player.showSheet(PlayerSheet.COVER) },
    haptic = null,
    reaction = COVER_REACTION,
)

@Composable
internal fun ButtonPart(player: PlayerFunctions, point: PressPoint, colour: Color? = null, onWinding: (Boolean) -> Unit = {}) {
    BoxWithConstraints(
        Modifier.fillMaxSize().pressPoint(player, point, reaction = ROUND_REACTION, onWinding = onWinding),
        contentAlignment = Alignment.Center,
    ) {
        val tint = when {
            colour != null -> colour
            point in TRANSPORT -> RelayColors.Paper
            player.isOn(point) -> RelayColors.Signal
            else -> RelayColors.Muted
        }
        RelayIcon(point.icon(player), description = null, tint = tint, size = minOf(maxWidth, maxHeight) * (if (point == PressPoint.PLAY_PAUSE) 0.64f else 0.5f))
    }
}

private val TRANSPORT = setOf(PressPoint.PREVIOUS, PressPoint.PLAY_PAUSE, PressPoint.PLAY, PressPoint.PAUSE, PressPoint.NEXT)

/**
 * The theme picks the arrangement of the button row, the functions never change. With [threeKeys]
 * shuffle and repeat have places of their own, and previous, play and next are bigger and closer.
 */
@Composable
private fun Transport(player: PlayerFunctions, height: Dp, threeKeys: Boolean) = when (RelayPresentation.transportLayout) {
    ThemeTransportLayout.TEXT_ROW -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            PressPoint.PREVIOUS to "PREV",
            PressPoint.PLAY_PAUSE to if (player.playback.isPlaying) "PAUSE" else "PLAY",
            PressPoint.NEXT to "NEXT",
        ).forEach { (point, name) ->
            TransportAction(
                name,
                player.label(point),
                true,
                { player.press(point) },
                Modifier.weight(1f).windsWhileHeld(player, point.winds),
                onHold = player.heldSheet(point)?.let { { player.showSheet(it) } },
            )
        }
    }
    ThemeTransportLayout.CENTERED_ICONS -> if (threeKeys) Row(verticalAlignment = Alignment.CenterVertically) {
        val side = SIDE_SIZE.coerceAtMost(height)
        TransportControl(player, PressPoint.PREVIOUS, size = side, iconSize = 46.dp)
        TransportControl(player, PressPoint.PLAY_PAUSE, size = BIG_PLAY_SIZE.coerceAtMost(height), iconSize = 48.dp, filled = true)
        TransportControl(player, PressPoint.NEXT, size = side, iconSize = 46.dp)
    } else Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TransportControl(player, PressPoint.SHUFFLE, iconSize = 22.dp)
        TransportControl(player, PressPoint.PREVIOUS, iconSize = 32.dp)
        // A layout of someone's own may give the row less height.
        TransportControl(player, PressPoint.PLAY_PAUSE, size = PLAY_SIZE.coerceAtMost(height), iconSize = 40.dp, filled = true)
        TransportControl(player, PressPoint.NEXT, iconSize = 32.dp)
        TransportControl(player, PressPoint.REPEAT, iconSize = 22.dp)
    }
    ThemeTransportLayout.SPACED_BAR -> SpacedBarTransport(player)
}

@Composable
internal fun TransportControl(player: PlayerFunctions, point: PressPoint, iconSize: Dp, size: Dp = 48.dp, filled: Boolean = false) {
    val tint = when {
        filled -> RelayColors.Ink
        point == PressPoint.PREVIOUS || point == PressPoint.NEXT -> RelayColors.Paper
        player.isOn(point) -> RelayColors.Signal
        else -> RelayColors.Muted
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .then(if (filled) Modifier.background(RelayColors.Signal) else Modifier)
            .pressPoint(player, point, reaction = if (filled) PLAY_REACTION else ROUND_REACTION),
        contentAlignment = Alignment.Center,
    ) {
        RelayIcon(icon = point.icon(player), description = null, tint = tint, size = iconSize)
    }
}

/** Zune-style justified bar: one bordered container, transport spread edge to edge. */
@Composable
private fun SpacedBarTransport(player: PlayerFunctions) {
    Row(
        modifier = Modifier.fillMaxWidth().relayChrome().relayBorder().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        listOf(
            PressPoint.PREVIOUS to "◀◀",
            PressPoint.PLAY_PAUSE to if (player.playback.isPlaying) "Ⅱ" else "▶",
            PressPoint.NEXT to "▶▶",
        ).forEach { (point, sign) ->
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .pressPoint(player, point)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(sign, style = RelayType.Track.copy(color = if (point == PressPoint.PLAY_PAUSE) RelayColors.Signal else RelayColors.Paper))
            }
        }
    }
}

/** A tap, a slide or the keys set the volume to the place along the control. */
@Composable
internal fun Modifier.slidesVolume(player: PlayerFunctions): Modifier {
    var width by remember { mutableStateOf(0) }
    val newest by rememberUpdatedState(player)
    fun turn(x: Float) { if (width > 0) newest.turnTo(TurnPoint.VOLUME, (x / width).coerceIn(0f, 1f)) }
    return onSizeChanged { width = it.width }
        .pointerInput(Unit) { detectTapGestures { turn(it.x) } }
        .dragAlong { turn(it) }
        .turnSemantics(player, TurnPoint.VOLUME)
        .turnsWithKeys(player, TurnPoint.VOLUME)
}

/** Reports where the finger is while it slides sideways. */
@Composable
internal fun Modifier.dragAlong(onMove: (Float) -> Unit): Modifier {
    val move by rememberUpdatedState(onMove)
    var at by remember { mutableFloatStateOf(0f) }
    return draggable(
        state = rememberDraggableState {
            at += it
            move(at)
        },
        orientation = Orientation.Horizontal,
        onDragStarted = {
            at = it.x
            move(at)
        },
    )
}

@Composable
internal fun Bar(height: Dp, colour: Color = RelayColors.Signal, fraction: () -> Float) {
    Box(
        Modifier.fillMaxWidth().height(height).drawBehind {
            drawRect(RelayColors.Paper.copy(alpha = 0.25f))
            drawRect(colour, size = size.copy(width = size.width * fraction().coerceIn(0f, 1f)))
        },
    )
}

/** The time now, on its own so that only these figures change while a song plays. */
@Composable
internal fun TimeNow(player: PlayerFunctions, style: TextStyle, modifier: Modifier = Modifier, hold: SeekHold? = null) {
    val newest by rememberUpdatedState(player)
    val text by remember(hold) {
        derivedStateOf { formatDuration(hold?.place?.let { (it * newest.playback.durationMs).toLong() } ?: newest.positionMs) }
    }
    BasicText(text, style = style, modifier = modifier)
}

@Composable
private fun Readout(player: PlayerFunctions, point: TurnPoint) {
    val seeking = point == TurnPoint.POSITION
    val style = RelayType.Track.copy(color = RelayColors.Muted)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (seeking) TimeNow(player, style) else BasicText(player.name(point), style = style)
            BasicText(if (seeking) formatDuration(player.playback.durationMs) else player.reading(point), style = style)
        }
        if (seeking) SeekLine { player.fraction(point) } else Bar(5.dp) { player.fraction(point) }
    }
}

/**
 * A key that goes down under the finger and comes up again. Play and pause stay down while they are
 * the state the player is in. A key with a hold point winds for as long as it is held.
 */
@Composable
private fun KeyPart(player: PlayerFunctions, point: PressPoint, hold: HoldPoint?) {
    val haptics by rememberUpdatedState(LocalRelayHaptics.current)
    val interactions = remember { MutableInteractionSource() }
    val touched by interactions.collectIsPressedAsState()
    var winding by remember { mutableStateOf(false) }
    LaunchedEffect(interactions) {
        interactions.interactions.collect { touch ->
            when (touch) {
                is PressInteraction.Press -> haptics.perform(HapticAction.KEY_DOWN)
                is PressInteraction.Release -> haptics.perform(HapticAction.KEY_UP)
            }
        }
    }
    val stays = (point == PressPoint.PLAY || point == PressPoint.PAUSE) && player.isOn(point)
    val still = rememberRelayReduceMotion()
    val down by animateFloatAsState(if (touched || winding || stays) 1f else 0f, tween(if (still) 0 else 70), label = "key")
    val light = lightInk()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .semantics { selected = stays }
            // The key itself shows that it is pressed, and its haptics follow it down and up.
            .pressPoint(player, point, hold ?: point.winds, haptic = null, interactions = interactions, reaction = KEY_REACTION) { winding = it },
        contentAlignment = Alignment.Center,
    ) {
        val depth = minOf(12.dp, maxHeight * 0.1f)
        Canvas(Modifier.fillMaxSize()) {
            val corner = CornerRadius(5.dp.toPx())
            val sink = down * (depth * 0.78f).toPx()
            val face = Size(size.width, size.height - depth.toPx())
            drawRoundRect(light.copy(red = light.red * 0.55f, green = light.green * 0.55f, blue = light.blue * 0.52f), Offset(0f, sink), Size(face.width, size.height - sink), corner)
            drawRoundRect(light.shade(1f - 0.1f * down), Offset(0f, sink), face, corner)
        }
        RelayIcon(
            point.icon(player),
            description = null,
            tint = if (stays) RelayColors.Signal else darkInk(),
            size = minOf(maxWidth, maxHeight) * 0.42f,
            modifier = Modifier.graphicsLayer { translationY = (down * 0.78f - 0.5f) * depth.toPx() },
        )
    }
}

private val PLAY_SIZE = 76.dp
private val BIG_PLAY_SIZE = 86.dp
private val SIDE_SIZE = 80.dp

private fun Color.shade(by: Float) = Color(red * by, green * by, blue * by, alpha)

/** The lighter of the theme's two main colours: printed labels and keys are light in every theme. */
private fun lightInk(): Color = if (RelayColors.Paper.luminance() > RelayColors.Ink.luminance()) RelayColors.Paper else RelayColors.Ink
private fun darkInk(): Color = if (RelayColors.Paper.luminance() > RelayColors.Ink.luminance()) RelayColors.Ink else RelayColors.Paper

/**
 * Lets a finger turn a round control: [onSteps] gets the even steps it went and how fast it goes, and
 * says whether anything moved, which is what the finger feels.
 * Presses in the middle [centre] of the width stay with the button there. [onTurned] follows the finger.
 */
@Composable
internal fun Modifier.wheelTurns(
    centre: Float,
    enabled: () -> Boolean,
    onBegin: () -> Unit,
    onTurned: (Float) -> Unit,
    onSteps: (steps: Int, pace: Int) -> Boolean,
    stepDegrees: Float = RelayPresentation.wheelStep.degrees,
): Modifier {
    val tick = rememberTicks(HapticAction.WHEEL_TICK, everyMs = 45)
    val counter = remember(stepDegrees) { TurnCounter(stepDegrees) }
    val on by rememberUpdatedState(enabled)
    val begin by rememberUpdatedState(onBegin)
    val turned by rememberUpdatedState(onTurned)
    val step by rememberUpdatedState(onSteps)
    return pointerInput(centre, counter) {
        awaitEachGesture {
            // Watched before the buttons see it, so a turn takes the touch away from them.
            val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val middle = Offset(size.width / 2f, size.height / 2f)
            val button = size.width * centre / 2
            if ((first.position - middle).getDistance() !in button..size.width / 2f) return@awaitEachGesture
            var started = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id } ?: break
                if (!on()) break
                if (!started && (change.position - first.position).getDistance() > TURN_STARTS.toPx()) {
                    started = true
                    // Counted from here, so the wheel starts to turn without a jump.
                    counter.begin(change.position - middle, change.uptimeMillis, button * 0.6f)
                    begin()
                }
                if (started) {
                    change.consume()
                    val steps = counter.moveTo(change.position - middle, change.uptimeMillis)
                    turned(counter.turned)
                    if (steps != 0 && step(steps, counter.pace)) tick()
                }
                if (!change.pressed) break
            }
        }
    }
}

/**
 * A wheel with a ring round it for everything it can change. The ring it drives is the bright one.
 * The rings leave a gap at the top, where their names stand: a tap there picks the other ring.
 */
@Composable
private fun WheelPart(
    player: PlayerFunctions,
    press: List<PressPoint>,
    turns: List<TurnPoint>,
    turning: TurnPoint,
    onTurning: (TurnPoint) -> Unit,
) {
    val move = rememberMove(player)
    val point by rememberUpdatedState(turning)
    var angle by remember { mutableFloatStateOf(0f) }
    // While an arrow winds, a finger that slips doesn't turn the wheel as well.
    var winding by remember { mutableStateOf(false) }
    // The outer ring is the song, the inner one the volume.
    val rings = turns.sortedByDescending { it == TurnPoint.POSITION }
    val driven = rings.map { animateFloatAsState(if (it == turning) 1f else 0f, tween(180), label = "ring") }
    val volume = animateFloatAsState(if (TurnPoint.VOLUME in turns) player.fraction(TurnPoint.VOLUME) else 0f, tween(90), label = "volume")
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .turnSemantics(player, turning)
            .wheelTurns(
                centre = WHEEL_CENTRE,
                enabled = { !winding },
                onBegin = move::begin,
                onTurned = { angle = it },
                onSteps = { steps, pace ->
                    move.turn(point, steps * RelayPresentation.wheelStep.size, pace)
                    true
                },
            ),
    ) {
        val whole = maxWidth
        val panel = RelayColors.Panel
        val disc = RelayColors.Ink.copy(alpha = 0.45f).compositeOver(panel)
        val line = RelayColors.Muted.copy(alpha = 0.55f)
        val quiet = RelayColors.Paper.copy(alpha = 0.42f)
        val bright = RelayColors.Signal
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(panel)
            drawCircle(disc, size.width * WHEEL_DISC)
            rotate(angle) {
                val ridge = size.width * WHEEL_DISC - 5.dp.toPx()
                repeat((360 / RIDGE_DEGREES).toInt()) { index ->
                    rotate(index * RIDGE_DEGREES) {
                        drawLine(line, center - Offset(0f, ridge), center - Offset(0f, ridge - 5.dp.toPx()), 1.5.dp.toPx())
                    }
                }
            }
            rings.forEachIndexed { index, ring ->
                val lit = driven[index].value
                val radius = size.width * RING_RADII[index]
                val width = size.width * (0.011f + 0.013f * lit)
                val sweep = 360f - 2 * RING_GAP
                val part = if (ring == TurnPoint.VOLUME) volume.value else player.fraction(ring)
                val corner = Offset(center.x - radius, center.y - radius)
                val box = Size(radius * 2, radius * 2)
                val colour = lerp(quiet, bright, lit)
                drawArc(line.copy(alpha = 0.3f), RING_GAP - 90f, sweep, false, corner, box, style = Stroke(width, cap = StrokeCap.Round))
                if (part > 0f) drawArc(colour, RING_GAP - 90f, sweep * part, false, corner, box, style = Stroke(width, cap = StrokeCap.Round))
                rotate(RING_GAP + sweep * part) { drawCircle(colour, width * (0.7f + 0.35f * lit), center - Offset(0f, radius)) }
            }
        }
        Box(
            Modifier.align(Alignment.Center).size(whole * WHEEL_CENTRE).clip(CircleShape).background(RelayColors.Ink),
        ) { press.getOrNull(0)?.let { ButtonPart(player, it) } }
        val side = maxOf(48.dp, whole * 0.17f)
        val inset = whole * 0.165f
        press.getOrNull(1)?.let { Box(Modifier.align(Alignment.CenterStart).absoluteOffset(inset).size(side)) { ButtonPart(player, it) { held -> winding = held } } }
        press.getOrNull(2)?.let { Box(Modifier.align(Alignment.CenterEnd).absoluteOffset(-inset).size(side)) { ButtonPart(player, it) { held -> winding = held } } }
        val next = turns.firstOrNull { it != turning }
        val haptics = LocalRelayHaptics.current
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .size(whole * 0.38f, maxOf(48.dp, whole * 0.15f))
                .then(
                    if (next == null) Modifier else Modifier
                        .semantics { contentDescription = "The wheel changes the ${player.name(turning)}. Switch to ${player.name(next)}" }
                        .clickable(role = Role.Button) {
                            haptics.perform(HapticAction.TAB_CHANGE)
                            onTurning(next)
                        },
                ),
        ) {
            // Each name stands in the gap of its own ring, and never grows out of it.
            val size = with(LocalDensity.current) { minOf(13.dp * fontScale, whole * 0.044f).toSp() }
            rings.forEachIndexed { index, ring ->
                val lit = ring == turning
                BasicText(
                    player.name(ring),
                    style = RelayType.Track.copy(
                        color = if (lit) bright else RelayColors.Muted,
                        fontSize = size,
                        lineHeight = TextUnit.Unspecified,
                        textAlign = TextAlign.Center,
                    ),
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .absoluteOffset(y = whole * (0.5f - RING_RADII[index]) - 24.dp)
                        .height(48.dp)
                        .wrapContentHeight(unbounded = true),
                )
            }
        }
    }
}

private const val WHEEL_CENTRE = 0.31f
/** Radii as shares of the wheel's width: the part that turns, and the rings round it. */
private const val WHEEL_DISC = 0.35f
private val RING_RADII = listOf(0.457f, 0.4f)
private const val RIDGE_DEGREES = 12f
/** How many degrees the rings stay away from the top on each side. */
private const val RING_GAP = 24f
private val TURN_STARTS = 8.dp

/** A ridged strip under the finger, 1% or one second for every fifth of a ridge. Upright, up means more. */
@Composable
private fun StripPart(player: PlayerFunctions, point: TurnPoint) {
    val move = rememberMove(player)
    val tick = rememberTicks(HapticAction.WHEEL_TICK, everyMs = 45)
    var shift by remember { mutableFloatStateOf(0f) }
    var collected by remember { mutableFloatStateOf(0f) }
    val ridges = with(LocalDensity.current) { STRIP_RIDGES.toPx() }
    val step = ridges / 5
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val upright = maxHeight > maxWidth * 0.7f
        Canvas(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .turnSemantics(player, point)
                .draggable(
                    state = rememberDraggableState { by ->
                        val ridge = (shift / ridges).toInt()
                        shift += by
                        if ((shift / ridges).toInt() != ridge) tick()
                        collected += if (upright) -by else by
                        val steps = (collected / step).toInt()
                        if (steps != 0) {
                            collected -= steps * step
                            move.turn(point, steps)
                        }
                    },
                    orientation = if (upright) Orientation.Vertical else Orientation.Horizontal,
                    onDragStarted = {
                        collected = 0f
                        move.begin()
                    },
                ),
        ) {
            val ridge = ridges / 2
            drawRect(RelayColors.Ink)
            val along = if (upright) size.height else size.width
            var at = shift.mod(ridges) - ridges
            while (at < along) {
                drawRect(
                    RelayColors.Muted.copy(alpha = 0.35f),
                    if (upright) Offset(0f, at) else Offset(at, 0f),
                    if (upright) Size(size.width, ridge) else Size(ridge, size.height),
                )
                at += ridges
            }
        }
    }
}

private val STRIP_RIDGES = 13.dp
