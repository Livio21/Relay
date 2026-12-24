package dev.relay.music

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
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
import dev.relay.music.player.TurnPoint
import dev.relay.music.player.fit
import dev.relay.music.ui.LocalPlayerParallax
import dev.relay.music.ui.RelayChrome
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayParallax
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.asThemedTitle
import dev.relay.music.ui.relayBorder
import dev.relay.music.ui.relayChrome
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Draws one side of a playing layout: every part in its place, connected to the points it names. */
@Composable
internal fun PlayerLayoutScreen(player: PlayerFunctions, side: LayoutSide, modifier: Modifier = Modifier) {
    val textScale = RelayChrome.typeScale * LocalDensity.current.fontScale
    val turns = side.parts.firstOrNull { it.part == PlayerPart.WHEEL }?.turn.orEmpty().filter(player::has)
    var chosen by rememberSaveable { mutableStateOf(TurnPoint.VOLUME) }
    val turning = chosen.takeIf { it in turns } ?: turns.firstOrNull()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val fit = remember(side, maxWidth, maxHeight, textScale) { side.fit(maxWidth.value, maxHeight.value, textScale) }
        side.parts.forEachIndexed { index, item ->
            val place = fit.places[index]
            Box(Modifier.absoluteOffset(place.x.dp, place.y.dp).size(place.width.dp, place.height.dp)) {
                Part(player, item, place, fit.scale, textScale, turns, turning, onTurning = { chosen = it }, alone = side.parts.none { it.part == PlayerPart.COVER }, edgeToEdge = item.x == 0 && item.width == side.width)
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
    edgeToEdge: Boolean,
) {
    val parallax = LocalPlayerParallax.current
    val moves = Modifier.graphicsLayer { translationX = parallax() * size.width * RelayParallax.IDENTITY }
    // Never taller than its place, so large text can't run into the part below.
    val textSize = with(LocalDensity.current) { minOf(item.textSize * scale * textScale, place.height).dp.toSp() }
    val point = item.turn.firstOrNull()?.takeIf(player::has)
    when (item.part) {
        PlayerPart.PANEL -> Box(Modifier.fillMaxSize().background(RelayColors.Ink.copy(alpha = 0.6f), RoundedCornerShape(8.dp)))
        PlayerPart.COVER -> RelayCover(
            player.cover,
            Modifier
                // A compact theme keeps the standard arrangement with a smaller cover.
                .then(if (item.stretch && RelayPresentation.playerLayout == ThemePlayerLayout.COMPACT) Modifier.padding(start = 16.dp).fillMaxSize(0.62f) else Modifier.fillMaxSize())
                .graphicsLayer { translationX = parallax() * size.width * RelayParallax.ARTWORK }
                .then(item.press.firstOrNull()?.let { press ->
                    Modifier.clickable(role = Role.Button, onClickLabel = player.label(press)) { player.press(press) }
                } ?: Modifier),
            description = "Album cover for ${player.album}",
            main = true,
            // From edge to edge a picture that isn't square is cut, elsewhere it is shown whole.
            whole = !edgeToEdge,
            emptyLabel = "NO ARTWORK",
        )
        PlayerPart.TITLE -> {
            val title = player.title.asThemedTitle()
            PartText(title, RelayType.HeroTitle, textSize, moves, Modifier.movingTitle(title, textSize, main = true))
        }
        PlayerPart.ARTIST -> PartText(player.artist, RelayType.HeroArtist, textSize, moves)
        PlayerPart.ALBUM -> PartText(player.album, RelayType.Kicker, textSize, moves)
        PlayerPart.PICTURE -> player.artistPicture?.let {
            RoundPicture(it, moves.fillMaxSize(), description = "Picture of ${player.artist}")
        }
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
        PlayerPart.TRANSPORT -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Transport(player, place.height.dp) }
        PlayerPart.BUTTON -> item.press.firstOrNull()?.takeIf { player.has(it) }?.let { ButtonPart(player, it) }
        PlayerPart.KEY -> item.press.firstOrNull()?.let { KeyPart(player, it, item.hold.firstOrNull()) }
        PlayerPart.WHEEL -> turning?.let { WheelPart(player, item.press, turns, it, onTurning) }
        PlayerPart.STRIP -> point?.let { StripPart(player, it) }
        PlayerPart.CASSETTE -> CassettePart(player)
    }
}

@Composable
private fun PartText(text: String, style: TextStyle, size: TextUnit, modifier: Modifier = Modifier, textModifier: Modifier = Modifier) {
    RelayMarqueeText(
        text = text,
        style = style.copy(fontSize = size, lineHeight = TextUnit.Unspecified),
        modifier = modifier.fillMaxSize().wrapContentHeight(unbounded = true).then(textModifier),
    )
}

/** Remembers one [PlayerFunctions.Move] that always uses the newest functions. */
@Composable
private fun rememberMove(player: PlayerFunctions): PlayerFunctions.Move {
    val newest by rememberUpdatedState(player)
    return remember { PlayerFunctions.Move { newest } }
}

/** Vibrates for steps that follow each other quickly, but never closer together than [everyMs]. */
@Composable
private fun rememberTicks(action: HapticAction, everyMs: Int): () -> Unit {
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

/** What a screen reader gets for anything that turns or slides. */
private fun Modifier.turnSemantics(player: PlayerFunctions, point: TurnPoint) = semantics {
    contentDescription = player.label(point)
    stateDescription = player.reading(point)
    progressBarRangeInfo = ProgressBarRangeInfo(player.fraction(point), 0f..1f, 0)
    setProgress {
        player.turnTo(point, it)
        true
    }
}

@Composable
private fun ButtonPart(player: PlayerFunctions, point: PressPoint) {
    val haptics = LocalRelayHaptics.current
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = player.label(point) }
            .clickable(role = Role.Button) {
                haptics.perform(point.haptic)
                player.press(point)
            },
        contentAlignment = Alignment.Center,
    ) {
        val tint = when {
            point in TRANSPORT -> RelayColors.Paper
            player.isOn(point) -> RelayColors.Signal
            else -> RelayColors.Muted
        }
        RelayIcon(point.icon(player), description = null, tint = tint, size = minOf(maxWidth, maxHeight) * (if (point == PressPoint.PLAY_PAUSE) 0.64f else 0.5f))
    }
}

private val TRANSPORT = setOf(PressPoint.PREVIOUS, PressPoint.PLAY_PAUSE, PressPoint.PLAY, PressPoint.PAUSE, PressPoint.NEXT)

/** The theme picks the arrangement of the button row, the functions never change. */
@Composable
private fun Transport(player: PlayerFunctions, height: Dp) = when (RelayPresentation.transportLayout) {
    ThemeTransportLayout.TEXT_ROW -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            PressPoint.PREVIOUS to "PREV",
            PressPoint.PLAY_PAUSE to if (player.playback.isPlaying) "PAUSE" else "PLAY",
            PressPoint.NEXT to "NEXT",
        ).forEach { (point, name) ->
            TransportAction(name, player.label(point), true, { player.press(point) }, Modifier.weight(1f))
        }
    }
    ThemeTransportLayout.CENTERED_ICONS -> Row(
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
private fun TransportControl(player: PlayerFunctions, point: PressPoint, iconSize: Dp, size: Dp = 48.dp, filled: Boolean = false) {
    val haptics = LocalRelayHaptics.current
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
            .semantics { contentDescription = player.label(point) }
            .clickable(role = Role.Button) {
                haptics.perform(point.haptic)
                player.press(point)
            },
        contentAlignment = Alignment.Center,
    ) {
        RelayIcon(icon = point.icon(player), description = null, tint = tint, size = iconSize)
    }
}

/** Zune-style justified bar: one bordered container, transport spread edge to edge. */
@Composable
private fun SpacedBarTransport(player: PlayerFunctions) {
    val haptics = LocalRelayHaptics.current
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
                    .semantics { contentDescription = player.label(point) }
                    .clickable(role = Role.Button) {
                        haptics.perform(point.haptic)
                        player.press(point)
                    }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(sign, style = RelayType.Track.copy(color = if (point == PressPoint.PLAY_PAUSE) RelayColors.Signal else RelayColors.Paper))
            }
        }
    }
}

/** The progress bar with the times under it. The whole height takes the finger, not only the thin bar. */
@Composable
internal fun PlayerProgress(player: PlayerFunctions, modifier: Modifier = Modifier, text: Boolean = true) {
    var width by remember { mutableIntStateOf(0) }
    val newest by rememberUpdatedState(player)
    val tick = rememberTicks(HapticAction.SEEK_TICK, everyMs = 150)
    Column(
        modifier
            .onSizeChanged { width = it.width }
            .pointerInput(Unit) { detectTapGestures { if (width > 0) newest.turnTo(TurnPoint.POSITION, it.x / width) } }
            .dragAlong { x ->
                if (width > 0) {
                    tick()
                    newest.turnTo(TurnPoint.POSITION, x / width)
                }
            }
            .turnSemantics(player, TurnPoint.POSITION),
        verticalArrangement = Arrangement.Center,
    ) {
        Bar(player.fraction(TurnPoint.POSITION), 3.dp)
        if (text) Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText(formatDuration(player.playback.positionMs), style = RelayType.Utility)
            BasicText(formatDuration(player.playback.durationMs), style = RelayType.Utility)
        }
    }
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
internal fun Bar(fraction: Float, height: Dp) {
    Box(Modifier.fillMaxWidth().height(height).background(RelayColors.Paper.copy(alpha = 0.25f))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height).background(RelayColors.Signal))
    }
}

@Composable
private fun Readout(player: PlayerFunctions, point: TurnPoint) {
    val seeking = point == TurnPoint.POSITION
    val style = RelayType.Track.copy(color = RelayColors.Muted)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText(if (seeking) formatDuration(player.playback.positionMs) else player.name(point), style = style)
            BasicText(if (seeking) formatDuration(player.playback.durationMs) else player.reading(point), style = style)
        }
        Bar(player.fraction(point), 5.dp)
    }
}

/**
 * A key that goes down under the finger and comes up again. Play and pause stay down while they are
 * the state the player is in. A key with a hold point winds for as long as it is held.
 */
@Composable
private fun KeyPart(player: PlayerFunctions, point: PressPoint, hold: HoldPoint?) {
    val newest by rememberUpdatedState(player)
    val haptics by rememberUpdatedState(LocalRelayHaptics.current)
    val scope = rememberCoroutineScope()
    val move = rememberMove(player)
    var pressed by remember { mutableStateOf(false) }
    val stays = (point == PressPoint.PLAY || point == PressPoint.PAUSE) && player.isOn(point)
    val still = rememberRelayReduceMotion()
    val down by animateFloatAsState(if (pressed || stays) 1f else 0f, tween(if (still) 0 else 70), label = "key")
    val light = lightInk()
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .semantics {
                contentDescription = player.label(point)
                role = Role.Button
                selected = stays
                onClick {
                    newest.press(point)
                    true
                }
                if (hold != null) customActions = listOf(
                    CustomAccessibilityAction(player.label(hold)) {
                        move.begin()
                        repeat(WINDS_FOR_SCREEN_READER) { move.wind(hold) }
                        true
                    },
                )
            }
            .pointerInput(point, hold) {
                detectTapGestures(onPress = {
                    pressed = true
                    haptics.perform(HapticAction.KEY_DOWN)
                    var wound = false
                    val winding = hold?.let {
                        scope.launch {
                            delay(HOLD_MS)
                            wound = true
                            move.begin()
                            while (true) {
                                move.wind(it)
                                delay(WIND_EVERY_MS)
                            }
                        }
                    }
                    val released = try {
                        tryAwaitRelease()
                    } finally {
                        winding?.cancel()
                        pressed = false
                    }
                    haptics.perform(HapticAction.KEY_UP)
                    if (released && !wound) newest.press(point)
                })
            },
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
private const val HOLD_MS = 350L
private const val WIND_EVERY_MS = 110L
private const val WINDS_FOR_SCREEN_READER = 5

private fun Color.shade(by: Float) = Color(red * by, green * by, blue * by, alpha)

/** The lighter of the theme's two main colours: printed labels and keys are light in every theme. */
private fun lightInk(): Color = if (RelayColors.Paper.luminance() > RelayColors.Ink.luminance()) RelayColors.Paper else RelayColors.Ink
private fun darkInk(): Color = if (RelayColors.Paper.luminance() > RelayColors.Ink.luminance()) RelayColors.Ink else RelayColors.Paper

/** Turns like a real wheel: a tick every 15 degrees, buttons in the middle, at the sides and on top. */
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
    val tick = rememberTicks(HapticAction.WHEEL_TICK, everyMs = 40)
    var angle by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clip(CircleShape)
            .background(RelayColors.Panel)
            .turnSemantics(player, turning)
            .pointerInput(Unit) {
                awaitEachGesture {
                    // Watched before the buttons see it, so a turn takes the touch away from them.
                    val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val centre = Offset(size.width / 2f, size.height / 2f)
                    if ((first.position - centre).getDistance() < size.width * WHEEL_CENTRE / 2) return@awaitEachGesture
                    move.begin()
                    var before = first.position
                    var started = false
                    var collected = 0f
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id } ?: break
                        if (!started && (change.position - first.position).getDistance() > TURN_STARTS.toPx()) started = true
                        if (started) {
                            change.consume()
                            val by = turnedDegrees(before - centre, change.position - centre)
                            before = change.position
                            angle += by
                            collected += by
                            val steps = (collected / TICK_DEGREES).toInt()
                            if (steps != 0) {
                                collected -= steps * TICK_DEGREES
                                tick()
                                move.turn(point, steps)
                            }
                        }
                        if (!change.pressed) break
                    }
                }
            },
    ) {
        val whole = maxWidth
        val line = RelayColors.Muted.copy(alpha = 0.55f)
        val marker = RelayColors.Signal
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.width * 0.476f
            repeat(24) { index ->
                rotate(index * TICK_DEGREES) {
                    drawLine(line, center - Offset(0f, radius + 2.5.dp.toPx()), center - Offset(0f, radius - 2.5.dp.toPx()), 2.dp.toPx())
                }
            }
            rotate(angle) { drawCircle(marker, 5.dp.toPx(), center - Offset(0f, size.width * 0.443f)) }
        }
        Box(
            Modifier.align(Alignment.Center).size(whole * WHEEL_CENTRE).clip(CircleShape).background(RelayColors.Ink),
        ) { press.getOrNull(0)?.let { ButtonPart(player, it) } }
        val side = maxOf(48.dp, whole * 0.21f)
        press.getOrNull(1)?.let { Box(Modifier.align(Alignment.CenterStart).absoluteOffset(whole * 0.07f).size(side)) { ButtonPart(player, it) } }
        press.getOrNull(2)?.let { Box(Modifier.align(Alignment.CenterEnd).absoluteOffset(-whole * 0.07f).size(side)) { ButtonPart(player, it) } }
        val next = turns.firstOrNull { it != turning }
        val haptics = LocalRelayHaptics.current
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .absoluteOffset(y = whole * 0.085f)
                .size(whole * 0.32f, maxOf(48.dp, whole * 0.185f))
                .then(
                    if (next == null) Modifier else Modifier
                        .semantics { contentDescription = "The wheel changes the ${player.name(turning)}. Switch to ${player.name(next)}" }
                        .clickable(role = Role.Button) {
                            haptics.perform(HapticAction.TAB_CHANGE)
                            onTurning(next)
                        },
                ),
            contentAlignment = Alignment.Center,
        ) { BasicText(player.name(turning), style = RelayType.Track.copy(color = RelayColors.Paper)) }
    }
}

private const val WHEEL_CENTRE = 0.375f
private const val TICK_DEGREES = 15f
private val TURN_STARTS = 8.dp

/** How far a finger went round a centre, clockwise, between two points given from that centre. */
internal fun turnedDegrees(from: Offset, to: Offset): Float {
    val turned = (atan2(to.y, to.x) - atan2(from.y, from.x)) * 180f / PI.toFloat()
    return when {
        turned > 180f -> turned - 360f
        turned < -180f -> turned + 360f
        else -> turned
    }
}

/** A ridged strip under the finger, one step for every 13 dp. Upright, up means more. */
@Composable
private fun StripPart(player: PlayerFunctions, point: TurnPoint) {
    val move = rememberMove(player)
    val tick = rememberTicks(HapticAction.WHEEL_TICK, everyMs = 40)
    var shift by remember { mutableFloatStateOf(0f) }
    var collected by remember { mutableFloatStateOf(0f) }
    val step = with(LocalDensity.current) { STRIP_STEP.toPx() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val upright = maxHeight > maxWidth * 0.7f
        Canvas(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(8.dp))
                .turnSemantics(player, point)
                .draggable(
                    state = rememberDraggableState { by ->
                        shift += by
                        collected += if (upright) -by else by
                        val steps = (collected / step).toInt()
                        if (steps != 0) {
                            collected -= steps * step
                            tick()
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
            val ridge = step / 2
            drawRect(RelayColors.Ink)
            val along = if (upright) size.height else size.width
            var at = shift.mod(step) - step
            while (at < along) {
                drawRect(
                    RelayColors.Muted.copy(alpha = 0.35f),
                    if (upright) Offset(0f, at) else Offset(at, 0f),
                    if (upright) Size(size.width, ridge) else Size(ridge, size.height),
                )
                at += step
            }
        }
    }
}

private val STRIP_STEP = 13.dp

/** The tape: a paper label with the song on it, and two reels that turn and trade tape as it plays. */
@Composable
private fun CassettePart(player: PlayerFunctions) {
    var angle by remember { mutableFloatStateOf(0f) }
    val still = rememberRelayReduceMotion()
    val turns = player.playback.isPlaying && !still
    LaunchedEffect(turns) {
        var before = 0L
        while (turns) withFrameNanos { now ->
            if (before != 0L) angle = (angle - REEL_SPEED * (now - before) / 1_000_000f).mod(360f)
            before = now
        }
    }
    val paper = lightInk()
    val ink = darkInk()
    BoxWithConstraints(Modifier.fillMaxSize().turnSemantics(player, TurnPoint.POSITION)) {
        val wide = maxWidth > maxHeight * 2
        // The drawing's own measures: 172 units high upright, 114 sideways.
        val unit = maxHeight / (if (wide) 114 else 172)
        val across = maxWidth / unit
        val labelHeight = if (wide) 36 else 52
        val edge = if (wide) 10 else 12
        val windowTop = if (wide) 50 else 70
        val windowHeight = if (wide) 58 else 74
        val body = RelayColors.Panel
        val window = RelayColors.Ink.let { if (it.luminance() > 0.3f) RelayColors.Paper else it }
        Canvas(Modifier.fillMaxSize()) {
            val u = unit.toPx()
            drawRoundRect(body, cornerRadius = CornerRadius(8 * u))
            drawRoundRect(RelayColors.Line, cornerRadius = CornerRadius(8 * u), style = Stroke(1.dp.toPx()))
            drawRoundRect(paper, Offset(edge * u, edge * u), Size((across - 2 * edge) * u, labelHeight * u), CornerRadius(2 * u))
            val windowAt = Offset(edge * u, windowTop * u)
            val windowSize = Size((across - 2 * edge) * u, windowHeight * u)
            drawRoundRect(window, windowAt, windowSize, CornerRadius(4 * u))
            val played = player.fraction(TurnPoint.POSITION)
            val middle = windowAt.y + windowSize.height / 2
            val spread = if (wide) 0.227f else 0.246f
            reel(Offset(windowAt.x + windowSize.width * (0.5f - spread), middle), 1f - played, u, windowHeight, angle, paper, window)
            reel(Offset(windowAt.x + windowSize.width * (0.5f + spread), middle), played, u, windowHeight, angle, paper, window)
        }
        val coverSize = labelHeight - 8
        RelayCover(
            player.cover,
            Modifier
                .absoluteOffset(unit * (edge + 4), unit * (edge + 4))
                .size(unit * coverSize)
                .clickable(role = Role.Button, onClickLabel = player.label(PressPoint.LYRICS)) { player.press(PressPoint.LYRICS) },
            description = "Album cover for ${player.album}",
            main = true,
            whole = true,
        )
        val textLeft = edge + coverSize + 14
        val textRoom = across - textLeft - edge - 6
        val time = "${formatDuration(player.playback.positionMs)} / ${formatDuration(player.playback.durationMs)}"
        val density = LocalDensity.current
        @Composable
        fun line(text: String, x: Float, y: Float, width: Float, size: Int, color: Color, align: TextAlign = TextAlign.Start) = Box(
            Modifier.absoluteOffset(unit * x, unit * y).width(unit * width),
        ) {
            RelayMarqueeText(
                text,
                RelayType.Track.copy(color = color, fontSize = with(density) { (unit * size).toSp() }, lineHeight = TextUnit.Unspecified, textAlign = align),
            )
        }
        val soft = ink.copy(alpha = 0.7f)
        if (wide) {
            line(player.title, textLeft.toFloat(), 18f, textRoom * 0.4f, 15, ink)
            line(player.artist, textLeft + textRoom * 0.42f, 20f, textRoom * 0.21f, 12, soft)
            line(time, textLeft + textRoom * 0.64f, 20f, textRoom * 0.36f, 12, soft, TextAlign.End)
        } else {
            line(player.title, textLeft.toFloat(), 18f, textRoom, 17, ink)
            line(player.artist, textLeft.toFloat(), 41f, textRoom, 13, soft)
            line(time, edge.toFloat(), 150f, across - 2 * edge, 12, RelayColors.Paper, TextAlign.Center)
        }
    }
}

private const val REEL_SPEED = 0.09f
private val TAPE = Color(0xFF4A2F22)

private fun DrawScope.reel(at: Offset, tape: Float, unit: Float, room: Int, angle: Float, hub: Color, hole: Color) {
    // The tape's area shrinks evenly as it plays, so its radius follows a square root.
    val largest = room / 2f - 1f
    drawCircle(TAPE, sqrt(225f + tape * (largest * largest - 225f)) * unit, at)
    drawCircle(hub, 13 * unit, at)
    drawCircle(hole, 6 * unit, at)
    repeat(6) { tooth ->
        rotate(angle + tooth * 60f, at) { drawRect(hole, at + Offset(-1.5f * unit, -11 * unit), Size(3 * unit, 5 * unit)) }
    }
}
