package dev.relay.music

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.model.Track
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** A row on its way to another place in its list. The rows it passes make room for it. */
@Stable
internal class RowOrder(private val size: Int, private val focus: MutableState<Int?>) {
    var from by mutableStateOf<Int?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    /** Let go of, and waiting for the list to say its new order. */
    var dropped by mutableStateOf(false)
        private set
    var rowHeight by mutableFloatStateOf(1f)
    /** Where the finger is, in the window. */
    private var finger = 0f
    private var window = Rect.Zero

    val to: Int? get() = from?.let { (it + (offset / rowHeight).roundToInt()).coerceIn(0, size - 1) }

    fun start(index: Int, at: Float) {
        from = index
        offset = 0f
        finger = at
        dropped = false
    }

    fun drag(by: Float) {
        if (from == null || dropped) return
        finger += by
        offset += by
    }

    /** Ends the drag and gives the move, or null when the row is back where it was. */
    fun drop(): Pair<Int, Int>? {
        val start = from
        val end = to
        if (start == null || end == null || dropped) return null
        if (start == end) { cancel(); return null }
        offset = (end - start) * rowHeight
        dropped = true
        return start to end
    }

    fun cancel() {
        from = null
        offset = 0f
        dropped = false
    }

    /** How far the row at [index] stands from its own place. */
    fun shift(index: Int): Float {
        val start = from ?: return 0f
        val end = to ?: return 0f
        return when (index) {
            start -> offset
            in (start + 1)..end -> -rowHeight
            in end..<start -> rowHeight
            else -> 0f
        }
    }

    fun follow(index: Int) { focus.value = index }
    fun takesFocus(index: Int): Boolean = (focus.value == index).also { if (it) focus.value = null }

    fun seen(list: LayoutCoordinates) { window = list.boundsInRoot() }

    /** Scrolls the list on while the row is held near its top or bottom. */
    suspend fun scrollAtEdges(list: ScrollableState, edge: Float, step: Float) {
        while (true) {
            withFrameNanos { }
            if (from == null || dropped || window.isEmpty) continue
            val by = when {
                finger < window.top + edge -> -step * ((window.top + edge - finger) / edge).coerceAtMost(1f)
                finger > window.bottom - edge -> step * ((finger - window.bottom + edge) / edge).coerceAtMost(1f)
                else -> continue
            }
            // The rows moved under the finger, so the held one has come that much further.
            offset += list.dispatchRawDelta(by)
        }
    }
}

/** The order of [items], which starts afresh once they have a new one. */
@Composable
internal fun rememberRowOrder(items: List<Track>): RowOrder {
    val focus = remember { mutableStateOf<Int?>(null) }
    val order = remember(items) { RowOrder(items.size, focus) }
    LaunchedEffect(order, order.dropped) {
        // Nothing changed, for example because the same song stood there.
        if (order.dropped) { delay(800); order.cancel() }
    }
    return order
}

/** Goes on the list itself, so that it scrolls on while a row is dragged to its edge. */
internal fun Modifier.scrollsFor(order: RowOrder, list: ScrollableState): Modifier = composed {
    val density = LocalDensity.current
    if (order.from != null) LaunchedEffect(order, list) {
        with(density) { order.scrollAtEdges(list, 72.dp.toPx(), 12.dp.toPx()) }
    }
    onGloballyPositioned(order::seen)
}

/**
 * One numbered row of an ordered list, the queue or a playlist. While editing it can be dragged by the
 * handle on its right, moved with the arrow keys, and removed; otherwise it shows [end] or the length.
 */
@Composable
internal fun TrackOrderRow(
    index: Int,
    track: Track,
    active: Boolean,
    editing: Boolean,
    order: RowOrder,
    isLast: Boolean,
    /** What the row is in, for a screen reader: "the queue" or a playlist. */
    listName: String,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    modifier: Modifier = Modifier,
    onHold: (() -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
) {
    val held = order.from == index
    val still = rememberRelayReduceMotion() || RelayPresentation.reducedMotion
    val room by animateFloatAsState(if (held) 0f else order.shift(index), if (still || order.from == null) snap() else tween(140), label = "row makes room")
    if (held) {
        val pin = LocalPinnableContainer.current
        DisposableEffect(pin) {
            val pinned = pin?.pin()
            onDispose { pinned?.release() }
        }
    }
    Column(
        modifier
            .fillMaxWidth()
            .zIndex(if (held) 1f else 0f)
            .graphicsLayer { translationY = if (held) order.offset else if (order.from == null) 0f else room }
            .onSizeChanged { if (order.from == null) order.rowHeight = it.height.toFloat().coerceAtLeast(1f) }
            .then(if (held) Modifier.background(RelayColors.Panel) else Modifier),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .tapAndHold("Play ${track.title}", onPlay, "Options for ${track.title}", onHold, HapticAction.SELECT_TRACK),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = (index + 1).toString().padStart(2, '0'),
                    style = RelayType.Utility.copy(color = if (active) RelayColors.Signal else RelayColors.Muted),
                    modifier = Modifier.width(40.dp).padding(start = 12.dp),
                )
                Column(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
                    RelayMarqueeText(
                        text = track.title,
                        style = RelayType.Track.copy(color = if (active) RelayColors.Signal else RelayColors.Paper),
                    )
                    RelayMarqueeText(
                        text = listOfNotNull(track.artist, track.album).joinToString(" · "),
                        style = RelayType.Metadata,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (!editing) track.durationMs?.let { duration ->
                    BasicText(
                        formatDuration(duration),
                        style = RelayType.Utility.copy(color = RelayColors.Muted),
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
            if (editing) {
                RelayIconButton(RelayIcons.Close, "Remove ${track.title} from $listName", onRemove, tint = RelayColors.Muted, size = 18.dp)
                MoveHandle(index, track.title, order, isLast, onMove)
            } else {
                end?.invoke()
            }
        }
        Rule()
    }
}

/** Dragged with a finger or the mouse, moved with the up and down keys, or moved from a screen reader's own menu. */
@Composable
private fun MoveHandle(index: Int, title: String, order: RowOrder, isLast: Boolean, onMove: (Int, Int) -> Unit) {
    val haptics = LocalRelayHaptics.current
    val focus = remember { FocusRequester() }
    val interactions = remember { MutableInteractionSource() }
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val move by rememberUpdatedState(onMove)
    val at by rememberUpdatedState(index)
    val rows by rememberUpdatedState(order)
    fun step(by: Int): Boolean {
        if (if (by < 0) index == 0 else isLast) return false
        haptics.perform(HapticAction.QUEUE_REORDER)
        order.follow(index + by)
        onMove(index, index + by)
        return true
    }
    LaunchedEffect(order) { if (order.takesFocus(index)) focus.requestFocus() }
    if (order.from == index) {
        val target = order.to
        LaunchedEffect(target) { haptics.perform(HapticAction.QUEUE_REORDER) }
    }
    Box(
        Modifier
            .size(48.dp)
            .onGloballyPositioned { place = it }
            .semantics {
                contentDescription = "Move $title"
                customActions = buildList {
                    if (index > 0) add(CustomAccessibilityAction("Move up") { step(-1) })
                    if (!isLast) add(CustomAccessibilityAction("Move down") { step(1) })
                }
            }
            .focusRequester(focus)
            .onKeyEvent { event ->
                val by = when (event.key) { Key.DirectionUp -> -1; Key.DirectionDown -> 1; else -> 0 }
                if (by == 0) false else { if (event.type == KeyEventType.KeyDown) step(by); true }
            }
            .indication(interactions, LocalIndication.current)
            .hoverable(interactions)
            .focusable(interactionSource = interactions)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { start -> rows.start(at, (place?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero).y + start.y) },
                    onDragEnd = { rows.drop()?.let { (from, to) -> move(from, to) } },
                    onDragCancel = { rows.cancel() },
                ) { change, by ->
                    change.consume()
                    rows.drag(by)
                }
            },
        contentAlignment = Alignment.Center,
    ) { RelayIcon(RelayIcons.Handle, null, tint = RelayColors.Paper, size = 20.dp) }
}
