package dev.relay.music

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.relay.music.haptics.HapticAction
import dev.relay.music.model.Track
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.player.PressPoint
import dev.relay.music.player.TurnPoint
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.ui.ReactionGround
import dev.relay.music.ui.ReactionShape
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayReaction
import dev.relay.music.ui.rememberRelayReduceMotion

// Upright and sideways, the player's body has these measures. Everything on it scales with them.
private const val UPRIGHT_WIDTH = 374f
private const val SIDEWAYS_WIDTH = 784f

private val PAGE_TEXT = Color.White
private val ACTIVE_LINE = Color(0xFFFFA63D)
private val SONG = Color(0xFFF2F5FA)
private val FAINT = Color(0xFFA9B4C6)
private val GREEN = Color(0xFF5FE36B)
private val PRINT = Color(0xFF2A4378)
private val PRINT_ON = Color(0xFFC04A00)

/**
 * A media player for a computer, folded up for a phone: a silver and blue frame with page names, a black
 * window for the picture of the music, the queue, and round buttons. The part draws all of it.
 */
@Composable
internal fun LagoonPart(player: PlayerFunctions) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val sideways = maxWidth > maxHeight
    val u = maxWidth / (if (sideways) SIDEWAYS_WIDTH else UPRIGHT_WIDTH)
    val hold = rememberSeekHold(player)
    // The frame never changes, so it is drawn once and kept.
    Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { frame(u.toPx(), sideways) }

    @Composable
    fun place(x: Int, y: Int, width: Int, height: Int, content: @Composable BoxScope.() -> Unit) =
        Box(Modifier.absoluteOffset(u * x, u * y).size(u * width, u * height), content = content)

    if (sideways) {
        place(8, 10, 92, 264) { PageNames(player, u, back = player.has(PressPoint.BACK)) }
        place(104, 10, 396, 196) { MusicWindow(player, u, switch = true) }
        place(506, 10, 270, 196) { Playlist(player, u) }
        place(104, 208, 672, 26) { Strip(player, u, hold) }
        place(116, 232, 648, 46) { LagoonSeek(player, u, hold) }
        place(12, 277, 66, 66) { RoundButton(player, PressPoint.PLAY_PAUSE, 1f) }
        listOf(PressPoint.PREVIOUS, PressPoint.NEXT, PressPoint.SHUFFLE, PressPoint.REPEAT, PressPoint.FAVOURITE).forEachIndexed { index, point ->
            place(92 + index * 58, 284, 52, 52) { RoundButton(player, point, 0.86f) }
        }
        if (player.has(TurnPoint.VOLUME)) place(520, 284, 248, 52) { Volume(player, u) }
    } else {
        place(8, 12, 88, 240) { PageNames(player, u, back = false) }
        place(100, 12, 266, 240) { MusicWindow(player, u, switch = false) }
        place(8, 254, 358, 48) { PictureSwitch(player, u) }
        place(8, 304, 358, 166) { Playlist(player, u) }
        place(8, 472, 358, 28) { Strip(player, u, hold) }
        place(20, 499, 334, 48) { LagoonSeek(player, u, hold) }
        place(12, 552, 88, 88) { RoundButton(player, PressPoint.PLAY_PAUSE, 1f) }
        val row = if (player.has(TurnPoint.VOLUME)) 547 else 570
        listOf(PressPoint.PREVIOUS, PressPoint.NEXT, PressPoint.SHUFFLE, PressPoint.REPEAT).forEachIndexed { index, point ->
            place(112 + index * 64, row, 52, 52) { RoundButton(player, point, 0.86f) }
        }
        if (player.has(TurnPoint.VOLUME)) place(112, 598, 250, 48) { Volume(player, u) }
    }
}

@Composable
private fun bold(u: Dp, size: Float, colour: Color): TextStyle = bodyText(u, size, colour).copy(fontWeight = FontWeight.Bold)

// ---- The pages ----

@Composable
private fun PageNames(player: PlayerFunctions, u: Dp, back: Boolean) = Column(Modifier.fillMaxSize()) {
    if (back) PageName("Back", player.label(PressPoint.BACK), u) { player.press(PressPoint.BACK) }
    else Page("Now playing", u, active = true, Modifier.weight(1f).semantics { selected = true })
    PageName("Lyrics", player.label(PressPoint.LYRICS), u) { player.press(PressPoint.LYRICS) }
    PageName("Queue", player.label(PressPoint.QUEUE), u) { player.press(PressPoint.QUEUE) }
    PageName("Library", "Open the library", u, player.pocket.onOpenLibrary)
    PageName("Options", player.label(PressPoint.OPTIONS), u) { player.press(PressPoint.OPTIONS) }
}

@Composable
private fun ColumnScope.PageName(name: String, label: String, u: Dp, onTap: () -> Unit) =
    Page(name, u, active = false, Modifier.weight(1f).tapAndHold(label, onTap, haptic = HapticAction.TAB_CHANGE))

@Composable
private fun Page(name: String, u: Dp, active: Boolean, modifier: Modifier) = Box(
    modifier.fillMaxWidth().drawBehind {
        val line = 1.dp.toPx()
        drawRect(Color.Black.copy(alpha = 0.28f), Offset(0f, size.height - 2 * line), Size(size.width, line))
        drawRect(Color.White.copy(alpha = 0.3f), Offset(0f, size.height - line), Size(size.width, line))
        if (active) drawRect(ACTIVE_LINE, Offset(0f, size.height - 3 * line), Size(size.width, 2 * line))
    }.padding(horizontal = u * 7),
    contentAlignment = Alignment.CenterStart,
) { BasicText(name, style = bold(u, 13f, PAGE_TEXT), maxLines = 2, overflow = TextOverflow.Ellipsis) }

// ---- The window ----

/**
 * Artist and title over the picture of the music. With no picture chosen the cover fills the window, and with
 * one it moves up beside the title, so it is always in sight.
 */
@Composable
private fun MusicWindow(player: PlayerFunctions, u: Dp, switch: Boolean) = BoxWithConstraints(
    Modifier.fillMaxSize().clip(RoundedCornerShape(u * 4)).background(Color.Black),
) {
    val choice = player.held.visualizer
    val pictured = choice != VisualizerChoice.OFF
    val still = rememberRelayReduceMotion()
    val beside by animateFloatAsState(if (pictured) 1f else 0f, if (still) snap() else tween(240), label = "cover beside the title")
    val head = u * 56
    val room = maxHeight - head
    Box(Modifier.absoluteOffset(y = head).fillMaxWidth().height(room)) {
        SoundPicture(choice, Modifier.fillMaxSize(), strength = rememberPictureFade(pictured))
        if (switch && pictured) BasicText(choice.windowName, style = bold(u, 12f, PAGE_TEXT), modifier = Modifier.align(Alignment.BottomStart).padding(u * 8))
    }
    val large = room - u * 8
    val small = head - u * 12
    val side = large + (small - large) * beside
    val left = (maxWidth - large) / 2
    Row(
        Modifier.fillMaxWidth().height(head).padding(start = u * 10 + (small + u * 4) * beside, end = u * 4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            RelayMarqueeText(player.artist, bodyText(u, 13f, FAINT))
            RelayMarqueeText(player.title, bold(u, 18f, SONG))
        }
        if (switch && player.held.onVisualizer != null) {
            SwitchButton(player, -1, u)
            SwitchButton(player, 1, u)
        }
    }
    CoverAndPicture(
        player,
        Modifier.absoluteOffset(left + (u * 6 - left) * beside, head + (u * 6 - head) * beside).size(side).coverPress(player, PressPoint.LYRICS),
        whole = true,
        picture = false,
    )
}

private val VisualizerChoice.windowName get() = if (this == VisualizerChoice.OFF) "Album art" else label.replaceFirstChar(Char::uppercase)

/** The picture [by] places further on, round and round. */
internal fun VisualizerChoice.next(by: Int): VisualizerChoice =
    (listOf(VisualizerChoice.OFF) + shownVisualizers).let { it[(it.indexOf(this) + by).mod(it.size)] }

/** Steps through the pictures of the music, with the name of the one that shows. */
@Composable
private fun PictureSwitch(player: PlayerFunctions, u: Dp) = Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
    if (player.held.onVisualizer != null) {
        SwitchButton(player, -1, u)
        SwitchButton(player, 1, u)
        BasicText(player.held.visualizer.windowName, style = bold(u, 14f, PAGE_TEXT), maxLines = 1, modifier = Modifier.weight(1f).padding(start = u * 8))
    } else Spacer(Modifier.weight(1f))
    Box(Modifier.size(u * 48)) { RoundButton(player, PressPoint.FAVOURITE, 0.75f) }
}

@Composable
private fun SwitchButton(player: PlayerFunctions, by: Int, u: Dp) {
    val next = player.held.visualizer.next(by)
    Box(
        Modifier.size(u * 48).tapAndHold(
            "${if (by < 0) "Previous" else "Next"} picture, ${next.windowName.lowercase()}",
            { player.held.onVisualizer?.invoke(next) },
            haptic = HapticAction.TAB_CHANGE,
            reaction = BALL_REACTION,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(u * 32)) {
            ball()
            val way = if (by < 0) -1 else 1
            triangle(PRINT, center + Offset(size.width * 0.03f * way, 0f), size.width * 0.23f, way)
        }
    }
}

// ---- The queue ----

@Composable
private fun Playlist(player: PlayerFunctions, u: Dp) = Column(Modifier.fillMaxSize().clip(RoundedCornerShape(u * 4)).background(Color.Black)) {
    val queue = player.playback.queue
    val playing = player.playback.currentIndex
    Row(
        Modifier.fillMaxWidth().height(u * 40).drawBehind { drawRect(Brush.verticalGradient(listOf(Color(0xFF39435A), Color(0xFF151A26)))) }
            .pressPoint(player, PressPoint.QUEUE).padding(horizontal = u * 10),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText("Queue", style = bold(u, 14f, SONG), maxLines = 1)
        BasicText(
            queueTotal(queue),
            style = bodyText(u, 12f, FAINT, TextAlign.End),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = u * 8),
        )
        Canvas(Modifier.size(u * 10)) {
            drawPath(Path().apply { moveTo(0f, size.height * 0.25f); lineTo(size.width, size.height * 0.25f); lineTo(size.width / 2, size.height * 0.85f); close() }, SONG)
        }
    }
    val list = rememberLazyListState(playing.coerceAtLeast(0))
    LaunchedEffect(playing) { if (playing in queue.indices) list.animateScrollToItem(playing) }
    WithSongOptions(player.held.songs, Modifier.weight(1f)) { onHold ->
        // A list that fits leaves the slide to the page, and so does any list while a sheet waits to be slid shut.
        // The queue's sheet stands beside the player in a window, where this list still scrolls.
        val still = player.sheet != null && player.sheet != PlayerSheet.QUEUE
        LazyColumn(Modifier.fillMaxSize(), list, userScrollEnabled = !still && (list.canScrollForward || list.canScrollBackward)) {
            itemsIndexed(queue, key = { index, track -> "$index-${track.sourceId}-${track.id}" }) { index, track ->
                QueueRow(track, index == playing, u, { player.onPlayQueueIndex(index) }) {
                    onHold?.invoke(heldSong(track, RemoveFrom("remove from the queue") { player.held.onRemoveFromQueue(index) }))
                }
            }
        }
    }
}

@Composable
private fun QueueRow(track: Track, playing: Boolean, u: Dp, onPlay: () -> Unit, onHold: () -> Unit) {
    val shown = remember(track) { track.resolveEffectiveMetadata().display }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .tapAndHold("Play ${shown.title} by ${shown.artist}", onPlay, "Open song options", onHold, HapticAction.SELECT_TRACK)
            .semantics { selected = playing }
            .padding(horizontal = u * 10),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = if (playing) GREEN else SONG
        Column(Modifier.weight(1f)) {
            BasicText(shown.title, style = bodyText(u, 14f, ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(shown.artist, style = bodyText(u, 11.5f, if (playing) GREEN else FAINT), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        track.durationMs?.let { BasicText(formatDuration(it), style = bodyText(u, 13f, ink), maxLines = 1, modifier = Modifier.padding(start = u * 8)) }
    }
}

/** How many songs, and how long they are together where every length is known. */
internal fun queueTotal(queue: List<Track>): String {
    val songs = if (queue.size == 1) "1 song" else "${queue.size} songs"
    val lengths = queue.mapNotNull { it.durationMs }
    return if (queue.isEmpty() || lengths.size < queue.size) songs else "$songs, ${formatDuration(lengths.sum())}"
}

// ---- The strip and the bar ----

@Composable
private fun Strip(player: PlayerFunctions, u: Dp, hold: SeekHold) = Row(
    Modifier.fillMaxSize().background(Color.Black, RoundedCornerShape(u * 4, u * 4, u * 13, u * 13)).padding(horizontal = u * 12),
    verticalAlignment = Alignment.CenterVertically,
) {
    val runs = player.playback.isPlaying
    Canvas(Modifier.size(u * 11)) {
        if (runs) triangle(STRIP_SIGN, center, size.width * 0.5f, 1) else {
            drawRect(STRIP_SIGN, Offset(size.width * 0.12f, 0f), Size(size.width * 0.26f, size.height))
            drawRect(STRIP_SIGN, Offset(size.width * 0.62f, 0f), Size(size.width * 0.26f, size.height))
        }
    }
    Box(Modifier.weight(1f).padding(horizontal = u * 9)) {
        if (player.album.isNotBlank()) RelayMarqueeText("Album: ${player.album}", bold(u, 13f, GREEN))
    }
    TimeNow(player, bold(u, 13f, GREEN), hold = hold)
    BasicText(" / ${formatDuration(player.playback.durationMs)}", style = bold(u, 13f, GREEN), maxLines = 1)
}

private val STRIP_SIGN = Color(0xFFA58BFF)

@Composable
private fun LagoonSeek(player: PlayerFunctions, u: Dp, hold: SeekHold) =
    PlayerProgress(player, Modifier.fillMaxSize(), text = false, hold = hold) { known, large, fraction ->
        Groove(u, if (large) 1.25f else 1f, handle = known, wedge = false, fraction)
    }

/** The speaker switches the sound off and on again, and the slider beside it sets how loud it is. */
@Composable
private fun Volume(player: PlayerFunctions, u: Dp) = Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
    val loud = player.fraction(TurnPoint.VOLUME)
    var before by rememberSaveable { mutableFloatStateOf(AFTER_MUTE) }
    Box(
        Modifier.size(u * 48).tapAndHold(
            if (loud > 0f) "Mute" else "Sound on",
            {
                if (loud > 0f) before = loud
                player.turnTo(TurnPoint.VOLUME, if (loud > 0f) 0f else before)
            },
            reaction = BALL_REACTION,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(u * 36)) { ball() }
        RelayIcon(RelayIcons.Volume, description = null, tint = if (loud > 0f) PRINT else PRINT.copy(alpha = 0.45f), size = u * 20)
    }
    Column(Modifier.weight(1f).fillMaxHeight().padding(start = u * 8, end = u * 10).slidesVolume(player), verticalArrangement = Arrangement.Center) {
        Groove(u, 1f, handle = true, wedge = true) { player.fraction(TurnPoint.VOLUME) }
    }
}

/** What the speaker goes back to when the sound was already off. */
private const val AFTER_MUTE = 0.3f

/** A line cut into the frame, green up to where it stands, with a small round handle. A [wedge] gets taller to the right. */
@Composable
private fun Groove(u: Dp, grown: Float, handle: Boolean, wedge: Boolean, fraction: () -> Float) = Canvas(Modifier.fillMaxWidth().height(u * 22)) {
    val unit = u.toPx()
    val middle = size.height / 2
    val at = size.width * fraction().coerceIn(0f, 1f)
    fun shape(to: Float) = Path().apply {
        val high = if (wedge) unit * 1.5f + unit * 6 * (to / size.width) else unit * 2.6f
        moveTo(0f, middle - (if (wedge) unit * 1.5f else high))
        lineTo(to, middle - high)
        lineTo(to, middle + high)
        lineTo(0f, middle + (if (wedge) unit * 1.5f else high))
        close()
    }
    drawPath(shape(size.width), Color(0xFF50658F))
    drawPath(shape(size.width), Color.White.copy(alpha = 0.6f), style = Stroke(unit * 0.8f))
    if (at > 0f) drawPath(shape(at), Brush.verticalGradient(listOf(Color(0xFF9CF59A), Color(0xFF27B23B))))
    if (handle) {
        val radius = unit * 8 * grown
        val centre = Offset(at.coerceIn(radius, maxOf(radius, size.width - radius)), middle)
        drawCircle(Color.Black.copy(alpha = 0.3f), radius, centre + Offset(0f, unit))
        drawCircle(Brush.verticalGradient(listOf(Color.White, Color(0xFF9FB2D6)), centre.y - radius, centre.y + radius), radius, centre)
        drawCircle(PRINT, radius, centre, style = Stroke(unit))
    }
}

private val BALL_REACTION = RelayReaction(ReactionGround.PICTURE, ReactionShape.ROUND, sinks = true)

/** A round button that fills [part] of its place. What is switched on has an orange sign. */
@Composable
private fun RoundButton(player: PlayerFunctions, point: PressPoint, part: Float) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize(part)) { ball() }
    val on = point != PressPoint.PLAY_PAUSE && player.isOn(point)
    ButtonPart(player, point, if (on) PRINT_ON else PRINT)
}

/** A silver ball with light from above. */
private fun DrawScope.ball() {
    val radius = size.minDimension / 2
    drawCircle(Color.Black.copy(alpha = 0.28f), radius * 0.98f, center + Offset(0f, radius * 0.05f))
    drawCircle(Brush.verticalGradient(listOf(Color(0xFFF3F7FF), Color(0xFF6E86B8))), radius * 0.98f)
    drawCircle(Brush.verticalGradient(0f to Color(0xFFFFFFFF), 0.5f to Color(0xFFD6E0F2), 0.52f to Color(0xFFBECDE8), 1f to Color(0xFFEAF1FD)), radius * 0.87f)
    drawCircle(Color(0xFF5870A4), radius * 0.97f, style = Stroke(radius * 0.045f))
}

private fun DrawScope.triangle(colour: Color, middle: Offset, reach: Float, way: Int) = drawPath(
    Path().apply {
        moveTo(middle.x - reach * way * 0.8f, middle.y - reach)
        lineTo(middle.x + reach * way * 0.8f, middle.y)
        lineTo(middle.x - reach * way * 0.8f, middle.y + reach)
        close()
    },
    colour,
)

/** Silver outside, blue inside and a paler bar for the buttons, all with soft light from above. */
private fun DrawScope.frame(u: Float, sideways: Boolean) {
    val corner = CornerRadius(24 * u)
    drawRoundRect(
        Brush.verticalGradient(0f to Color(0xFFF7FAFF), 0.06f to Color(0xFFB9C8E4), 0.5f to Color(0xFF8FA6D2), 1f to Color(0xFF6F89BD)),
        cornerRadius = corner,
    )
    val edge = 4 * u
    val bar = (if (sideways) 236 else 502) * u
    val inside = CornerRadius(20 * u)
    drawRoundRect(
        Brush.verticalGradient(listOf(Color(0xFF3F6CC8), Color(0xFF1F48A0)), 0f, bar),
        Offset(edge, edge),
        Size(size.width - 2 * edge, size.height - 2 * edge),
        inside,
    )
    // Light that falls in from the left, over the page names.
    drawRoundRect(
        Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent), edge, 90 * u),
        Offset(edge, edge),
        Size(size.width - 2 * edge, size.height - 2 * edge),
        inside,
    )
    val barLeft = if (sideways) 102 * u else edge
    // Sideways the page names reach down to the buttons, so the bar has a step.
    val low = if (sideways) 276 * u else bar
    val path = Path().apply {
        moveTo(edge, low)
        if (sideways) lineTo(barLeft, low)
        lineTo(barLeft, bar)
        lineTo(size.width - edge, bar)
        lineTo(size.width - edge, size.height - 24 * u)
        quadraticTo(size.width - edge, size.height - edge, size.width - 24 * u, size.height - edge)
        lineTo(24 * u, size.height - edge)
        quadraticTo(edge, size.height - edge, edge, size.height - 24 * u)
        close()
    }
    drawPath(path, Brush.verticalGradient(0f to Color(0xFFE9F0FC), 0.45f to Color(0xFFB3C5E6), 0.5f to Color(0xFFA3B8DF), 1f to Color(0xFFCBD9F1), startY = bar, endY = size.height - edge))
    drawPath(path, Color.White.copy(alpha = 0.7f), style = Stroke(u))
    drawRoundRect(
        Brush.verticalGradient(listOf(Color.White, Color.White.copy(alpha = 0.2f), Color.Black.copy(alpha = 0.35f))),
        Offset(u, u),
        Size(size.width - 2 * u, size.height - 2 * u),
        CornerRadius(23 * u),
        style = Stroke(1.6f * u),
    )
}
