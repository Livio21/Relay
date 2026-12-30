package dev.relay.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import dev.relay.music.haptics.HapticAction
import dev.relay.music.player.PressPoint
import dev.relay.music.player.TurnPoint
import dev.relay.music.ui.ReactionShape
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayReaction
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlin.math.abs
import kotlinx.coroutines.delay

// Upright and sideways, the player's body has these measures. Everything on it scales with them.
private const val UPRIGHT_WIDTH = 358f
private const val SIDEWAYS_WIDTH = 784f

private val METAL_DARK = Color(0xFF26282B)
private val WHEEL = Color(0xFF2B2D30)
private val WHEEL_PRINT = Color(0xFFE9EAEC)

/**
 * A whole small player: a screen with a menu on it and a wheel that moves through the menu. On the
 * page of the song playing the wheel changes the volume, or the place in the song after a press on
 * the middle.
 */
@Composable
internal fun PocketPart(player: PlayerFunctions) {
    val menu = rememberSaveable(saver = PocketMenu.Saver) { PocketMenu() }
    val turns = listOf(TurnPoint.VOLUME, TurnPoint.POSITION).filter(player::has)
    var chosen by rememberSaveable { mutableStateOf(TurnPoint.VOLUME) }
    val turning = chosen.takeIf { it in turns } ?: turns.first()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val sideways = maxWidth > maxHeight
        val u = maxWidth / (if (sideways) SIDEWAYS_WIDTH else UPRIGHT_WIDTH)
        val shown = if (sideways) 8 else 6
        // The metal never changes, so it is drawn once and kept.
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { metalBody(u.toPx()) }
        Box(
            if (sideways) Modifier.absoluteOffset(u * 16, u * 16).size(u * 400, u * 316)
            else Modifier.absoluteOffset(u * 16, u * 16).size(u * 326, u * 246),
        ) {
            Box(Modifier.fillMaxSize().background(Color(0xFF0C0D0E), RoundedCornerShape(u * 12)).padding(u * 6).clip(RoundedCornerShape(u * 7)).background(RelayColors.Ink)) {
                PocketScreen(player, menu, u, shown, turning)
            }
        }
        val select = {
            if (menu.spot.page == PocketPage.NOW) {
                turns.firstOrNull { it != turning }?.let { chosen = it }
            } else {
                pocketRows(menu.spot, player).getOrNull(menu.spot.index)?.let { choose(menu, it) }
            }
            Unit
        }
        Box(
            if (sideways) Modifier.absoluteOffset(u * 428).size(u * 348, u * 348)
            else Modifier.absoluteOffset(u * 8, u * 268).size(u * 342, u * 380),
        ) {
            Box(Modifier.align(if (sideways) Alignment.Center else Alignment.TopCenter).absoluteOffset(y = if (sideways) 0.dp else u * 12).size(u * (if (sideways) 312 else 306))) {
                PocketWheel(player, menu, shown, turning, select)
            }
            val corner = maxOf(48.dp, u * 48)
            Box(Modifier.align(Alignment.BottomStart).size(corner)) { LeaveButton(player, u) }
            Box(Modifier.align(Alignment.BottomEnd).size(corner)) { ButtonPart(player, PressPoint.OPTIONS, METAL_DARK) }
            if (sideways && player.has(PressPoint.BACK)) Box(Modifier.align(Alignment.TopStart).size(corner)) { ButtonPart(player, PressPoint.BACK, METAL_DARK) }
        }
    }
}

private fun choose(menu: PocketMenu, row: PocketRow) {
    row.does()
    row.opens?.let(menu::open)
}

/** The way out, always in sight: it puts the standard player back. */
@Composable
private fun LeaveButton(player: PlayerFunctions, u: Dp) = Column(
    Modifier.fillMaxSize().tapAndHold("Leave the pocket player", player.pocket.onLeave, haptic = HapticAction.TAB_CHANGE),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    RelayIcon(RelayIcons.Close, description = null, tint = METAL_DARK, size = u * 18)
    BasicText("exit", style = bodyText(u, 11f, METAL_DARK), maxLines = 1)
}

/** Text on a player that draws its own body grows with the listener's text size, as far as its place allows. */
@Composable
internal fun bodyText(u: Dp, size: Float, colour: Color, align: TextAlign = TextAlign.Start): TextStyle {
    val density = LocalDensity.current
    return RelayType.Track.copy(
        color = colour,
        fontSize = with(density) { (u * size * fontScale.coerceIn(1f, 1.2f)).toSp() },
        lineHeight = TextUnit.Unspecified,
        textAlign = align,
    )
}

// ---- The screen ----

@Composable
private fun PocketScreen(player: PlayerFunctions, menu: PocketMenu, u: Dp, shown: Int, turning: TurnPoint) = Column(Modifier.fillMaxSize()) {
    val still = rememberRelayReduceMotion()
    Row(
        Modifier.fillMaxWidth().height(u * 26).background(RelayColors.Panel).padding(horizontal = u * 10),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            pocketTitle(menu.spot, player.pocket).lowercase(),
            style = bodyText(u, 13f, RelayColors.Paper),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        RelayIcon(if (player.playback.isPlaying) RelayIcons.Play else RelayIcons.Pause, description = null, tint = RelayColors.Signal, size = u * 13)
    }
    AnimatedContent(
        targetState = menu.spots,
        contentKey = { spots -> spots.map { it.page to it.key } },
        transitionSpec = {
            val deeper = if (targetState.size >= initialState.size) 1 else -1
            val time = tween<IntOffset>(if (still) 0 else 220)
            slideInHorizontally(time) { it * deeper } togetherWith slideOutHorizontally(time) { -it * deeper }
        },
        modifier = Modifier.fillMaxWidth().weight(1f),
        label = "pocket page",
    ) { spots ->
        val spot = spots.last()
        Box(Modifier.fillMaxSize().background(RelayColors.Ink)) {
            if (spot.page == PocketPage.NOW) PocketNow(player, u, turning) else PocketList(player, menu, spot, u, shown)
        }
    }
}

/** The lines round the highlight on the left, and on the short pages the cover on the right. */
@Composable
private fun PocketList(player: PlayerFunctions, menu: PocketMenu, spot: PocketSpot, u: Dp, shown: Int) = Row(Modifier.fillMaxSize()) {
    val rows = pocketRows(spot, player)
    // A playlist's songs are read when it is opened, and again when the app comes back to it.
    val unread = spot.page == PocketPage.PLAYLIST && spot.key.toLongOrNull().let { it != null && it !in player.pocket.playlistTracks }
    LaunchedEffect(spot.key, unread) { if (unread) player.pocket.onOpenPlaylist(spot.key.toLong()) }
    // Lists of songs and names need the whole width. The menus themselves share it with the cover.
    val withCover = spot.page in setOf(PocketPage.HOME, PocketPage.MUSIC, PocketPage.SETTINGS)
    var tall by remember { mutableIntStateOf(1) }
    var pulled by remember { mutableFloatStateOf(0f) }
    val pull = rememberDraggableState { by ->
        pulled -= by * shown / tall
        val lines = pulled.toInt()
        pulled -= lines
        if (lines != 0 && menu.spot.page == spot.page) menu.scroll(lines, rows.size, shown)
    }
    Box(
        Modifier.weight(1f).fillMaxHeight().onSizeChanged { tall = it.height }
            // A list that goes on scrolls under a finger too. On a short one the slide is the page's own.
            .draggable(pull, Orientation.Vertical, enabled = rows.size > shown, onDragStarted = { pulled = 0f }),
    ) {
        if (rows.isEmpty()) {
            BasicText(pocketEmpty(spot, player.pocket), style = bodyText(u, 14f, RelayColors.Muted), modifier = Modifier.padding(u * 12))
            return@Box
        }
        // A list can get shorter while it is open, for example after a song is deleted.
        val index = spot.index.coerceIn(rows.indices)
        val top = spot.top.coerceIn(0, maxOf(rows.size - shown, 0))
        Column(Modifier.fillMaxSize()) {
            for (line in top until top + shown) {
                val row = rows.getOrNull(line)
                if (row == null) Spacer(Modifier.weight(1f)) else {
                    PocketLine(row, line == index, u, Modifier.weight(1f)) {
                        if (menu.spot.page == spot.page) {
                            menu.pointAt(line, rows.size, shown)
                            choose(menu, row)
                        }
                    }
                }
            }
        }
        if (rows.size > shown) Canvas(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(u * 3)) {
            val part = shown.toFloat() / rows.size
            val tall = maxOf(size.height * part, 14.dp.toPx())
            val from = (size.height - tall) * top / (rows.size - shown)
            drawRect(RelayColors.Muted.copy(alpha = 0.7f), Offset(0f, from), Size(size.width, tall))
        }
        if (rows.size > 60) FastLetter(rows[index].text, index, u)
    }
    if (withCover) {
        RelayCover(player.cover, Modifier.fillMaxHeight().weight(0.86f).padding(u * 10), description = null, main = true, whole = true)
    }
}

/** The first letter in large while a long list runs by, so the eye finds its place. */
@Composable
private fun BoxScope.FastLetter(name: String, index: Int, u: Dp) {
    var before by remember { mutableStateOf(index) }
    var fast by remember { mutableStateOf(false) }
    LaunchedEffect(index) {
        if (abs(index - before) > 1) fast = true
        before = index
        delay(450)
        fast = false
    }
    val letter = name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: return
    if (!fast) return
    Box(Modifier.align(Alignment.Center).size(u * 76).background(RelayColors.Panel, RoundedCornerShape(u * 8)), contentAlignment = Alignment.Center) {
        BasicText(letter, style = bodyText(u, 42f, RelayColors.Signal))
    }
}

@Composable
private fun PocketLine(row: PocketRow, chosen: Boolean, u: Dp, modifier: Modifier, onTap: () -> Unit) {
    val ink = if (chosen) RelayColors.Ink else RelayColors.Paper
    Row(
        modifier
            .fillMaxWidth()
            .background(if (chosen) RelayColors.Signal else Color.Transparent)
            .tapAndHold(listOf(row.text, row.value).filter(String::isNotEmpty).joinToString(", "), onTap, haptic = HapticAction.TAB_CHANGE)
            .semantics { selected = chosen }
            .padding(start = u * 10, end = u * 9),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = bodyText(u, 15f, if (row.playing && !chosen) RelayColors.Signal else ink)
        if (chosen) {
            RelayMarqueeText(row.text, style, Modifier.weight(1f))
        } else {
            BasicText(row.text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        if (row.value.isNotEmpty()) BasicText(row.value, style = bodyText(u, 12f, ink.copy(alpha = 0.72f)), maxLines = 1, modifier = Modifier.padding(start = u * 6))
        if (row.opens != null) RelayIcon(RelayIcons.ChevronRight, description = null, tint = ink.copy(alpha = 0.72f), size = u * 13)
    }
}

/** The song playing: the cover, its names, and one bar for whatever the wheel changes. */
@Composable
private fun PocketNow(player: PlayerFunctions, u: Dp, turning: TurnPoint) = Column(Modifier.fillMaxSize().padding(u * 12)) {
    Row(Modifier.fillMaxWidth().weight(1f)) {
        CoverAndPicture(player, Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true).coverPress(player, PressPoint.LYRICS), whole = true)
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = u * 12), verticalArrangement = Arrangement.Center) {
            RelayMarqueeText(player.title, bodyText(u, 18f, RelayColors.Paper))
            RelayMarqueeText(player.artist, bodyText(u, 14f, RelayColors.Muted), Modifier.padding(top = u * 3))
            RelayMarqueeText(player.album, bodyText(u, 12f, RelayColors.Muted), Modifier.padding(top = u * 3))
            if (player.playback.queue.size > 1) {
                BasicText("${player.playback.currentIndex + 1} of ${player.playback.queue.size}", style = bodyText(u, 12f, RelayColors.Muted), modifier = Modifier.padding(top = u * 8))
            }
        }
    }
    val seeking = turning == TurnPoint.POSITION
    Row(Modifier.fillMaxWidth().padding(top = u * 10, bottom = u * 5), horizontalArrangement = Arrangement.SpaceBetween) {
        val style = bodyText(u, 12f, RelayColors.Muted)
        if (seeking) TimeNow(player, style) else BasicText(player.name(turning), style = style)
        BasicText(if (seeking) formatDuration(player.playback.durationMs) else player.reading(turning), style = style)
    }
    if (seeking) SeekLine(thickness = u * 5, height = u * 5) { player.fraction(turning) } else Bar(u * 5) { player.fraction(turning) }
}

// ---- The wheel ----

@Composable
private fun PocketWheel(player: PlayerFunctions, menu: PocketMenu, shown: Int, turning: TurnPoint, onSelect: () -> Unit) {
    val move = rememberMove(player)
    val newest by rememberUpdatedState(player)
    val point by rememberUpdatedState(turning)
    var angle by remember { mutableFloatStateOf(0f) }
    var winding by remember { mutableStateOf(false) }
    val step = RelayPresentation.wheelStep
    val onSong by remember(menu) { derivedStateOf { menu.spot.page == PocketPage.NOW } }
    val sought = animateFloatAsState(if (onSong && turning == TurnPoint.POSITION) 1f else 0f, tween(180), label = "seeks")
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .then(if (onSong) Modifier.turnSemantics(player, turning) else Modifier)
            .wheelTurns(
                centre = CENTRE,
                enabled = { !winding },
                onBegin = move::begin,
                onTurned = { angle = it },
                // A menu wants wider steps than the volume, or the finger runs past the line it wants.
                stepDegrees = if (onSong) step.degrees else MENU_STEP_DEGREES,
                onSteps = { steps, pace ->
                    if (menu.spot.page == PocketPage.NOW) {
                        move.turn(point, steps * step.size, pace)
                        true
                    } else {
                        val count = pocketRows(menu.spot, newest).size
                        menu.turn(steps * pocketStride(count, pace), count, shown)
                    }
                },
            ),
    ) {
        val whole = maxWidth
        val signal = RelayColors.Signal
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Color.White.copy(alpha = 0.55f), size.width / 2, center + Offset(0f, size.width * 0.004f))
            drawCircle(Brush.verticalGradient(listOf(Color(0xFF1D1E20), WHEEL, Color(0xFF37393D))), size.width * 0.494f)
            // Small ridges at the edge turn with the finger, so the wheel is seen to move.
            rotate(angle) {
                repeat(60) { index ->
                    rotate(index * 6f) {
                        drawLine(
                            WHEEL_PRINT.copy(alpha = if (index % 5 == 0) 0.4f else 0.16f),
                            center - Offset(0f, size.width * 0.483f),
                            center - Offset(0f, size.width * 0.462f),
                            size.width * 0.005f,
                        )
                    }
                }
            }
        }
        val key = maxOf(48.dp, whole * 0.2f)
        val inset = whole * 0.07f
        Box(
            Modifier.align(Alignment.TopCenter).absoluteOffset(y = inset).size(whole * 0.3f, key)
                .tapAndHold("Back in the menu", { menu.back() }, "Go to the first page of the menu", menu::home),
            contentAlignment = Alignment.Center,
        ) { BasicText("menu", style = bodyText(whole / 306f, 16f, WHEEL_PRINT), maxLines = 1) }
        Box(Modifier.align(Alignment.CenterStart).absoluteOffset(inset).size(key)) { ButtonPart(player, PressPoint.PREVIOUS, WHEEL_PRINT) { winding = it } }
        Box(Modifier.align(Alignment.CenterEnd).absoluteOffset(-inset).size(key)) { ButtonPart(player, PressPoint.NEXT, WHEEL_PRINT) { winding = it } }
        Box(Modifier.align(Alignment.BottomCenter).absoluteOffset(y = -inset).size(key)) { ButtonPart(player, PressPoint.PLAY_PAUSE, WHEEL_PRINT) }
        val label = when {
            !onSong -> "Open the highlighted line"
            turning == TurnPoint.VOLUME -> "The wheel changes the volume. Switch to seek"
            else -> "The wheel seeks. Switch to volume"
        }
        Box(Modifier.align(Alignment.Center).size(whole * CENTRE).clip(CircleShape).tapAndHold(label, onSelect, reaction = RelayReaction(shape = ReactionShape.ROUND, sinks = true))) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Brush.linearGradient(listOf(Color(0xFFBFC2C6), Color(0xFFF1F2F3), Color(0xFFABAFB4))))
                drawCircle(Color.Black.copy(alpha = 0.45f), size.width / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                // Lit while the wheel moves through the song.
                drawCircle(signal.copy(alpha = sought.value), size.width * 0.43f, style = Stroke(size.width * 0.03f))
            }
        }
    }
}

private const val CENTRE = 0.32f
private const val MENU_STEP_DEGREES = 20f

/** Brushed metal with rounded corners, light from the upper left and a cut edge. */
private fun DrawScope.metalBody(u: Float) {
    val corner = CornerRadius(20 * u)
    drawRoundRect(
        Brush.linearGradient(
            0f to Color(0xFFE4E6E8), 0.35f to Color(0xFFC6C9CD), 0.62f to Color(0xFFD4D7DA), 1f to Color(0xFF9A9EA4),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        ),
        cornerRadius = corner,
    )
    var line = 3 * u
    var shade = 0
    while (line < size.height - 3 * u) {
        val inset = 6 * u
        drawLine((if (shade % 3 == 0) Color.White else Color.Black).copy(alpha = 0.03f), Offset(inset, line), Offset(size.width - inset, line), u * 0.6f)
        line += u * 1.7f
        shade++
    }
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.15f), Color.Black.copy(alpha = 0.4f))),
        Offset(u, u),
        Size(size.width - 2 * u, size.height - 2 * u),
        CornerRadius(19 * u),
        style = Stroke(1.6f * u),
    )
}
