package dev.relay.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val SHEET_MS = 240
private val WIDE_SHEET = 460.dp
private val PULL_TO_CLOSE = 96.dp
private val FLING_TO_CLOSE = 700.dp

/** Where a sheet is: [shown] is 1 when it is fully open, and [pulled] is how far a finger has drawn it down. */
internal class SheetMotion(private val scope: CoroutineScope, private val still: Boolean) {
    val shown = Animatable(if (still) 1f else 0f)
    var pulled by mutableFloatStateOf(0f)
        private set
    private var closing = false

    fun open() = scope.launch { shown.animateTo(1f, tween(SHEET_MS)) }

    fun close(then: () -> Unit) {
        if (closing) return
        closing = true
        if (still) return then()
        scope.launch {
            shown.animateTo(0f, tween(SHEET_MS))
            then()
        }
    }

    /** Takes as much of a downward drag as it can use, and gives a pulled sheet back before the list scrolls. */
    fun pull(by: Float): Float {
        val before = pulled
        pulled = (before + by).coerceAtLeast(0f)
        return pulled - before
    }

    fun letGo(velocity: Float, distance: Float, fast: Float, then: () -> Unit) {
        if (pulled <= 0f) return
        if (pulled > distance || velocity > fast) close(then)
        else scope.launch { animate(pulled, 0f, animationSpec = tween(SHEET_MS)) { at, _ -> pulled = at } }
    }
}

/**
 * The one sheet: the page goes dark and a panel comes up from the bottom, or to the middle of a wide window.
 * It closes with back, a tap outside, the close button or a pull down. [content] gets a function that closes it.
 * It needs a Box that covers the page; [RelaySheet] is the same thing for places that have none.
 */
@Composable
internal fun BoxScope.SheetPanel(
    title: String,
    onClose: () -> Unit,
    detail: String? = null,
    closeLabel: String = "Close ${title.lowercase()} sheet",
    closeWith: ((() -> Unit) -> Unit)? = null,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val still = rememberRelayReduceMotion() || RelayPresentation.reducedMotion
    val scope = rememberCoroutineScope()
    val motion = remember { SheetMotion(scope, still) }
    val closed by rememberUpdatedState(onClose)
    val close = remember { { motion.close { closed() } } }
    if (closeWith == null) CloseOnBack(close) else SideEffect { closeWith(close) }
    LaunchedEffect(Unit) { motion.open() }
    val distance = with(LocalDensity.current) { PULL_TO_CLOSE.toPx() }
    val fast = with(LocalDensity.current) { FLING_TO_CLOSE.toPx() }
    val scrolling = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource) =
                if (available.y < 0 && motion.pulled > 0f) Offset(0f, motion.pull(available.y)) else Offset.Zero

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
                if (available.y > 0 && source == NestedScrollSource.UserInput) Offset(0f, motion.pull(available.y)) else Offset.Zero

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (motion.pulled <= 0f) return Velocity.Zero
                motion.letGo(available.y, distance, fast) { closed() }
                return available
            }
        }
    }
    BoxWithConstraints(Modifier.matchParentSize()) {
        val wide = maxWidth >= 720.dp
        Box(
            Modifier
                .matchParentSize()
                .drawBehind { drawRect(RelayColors.Ink, alpha = 0.62f * motion.shown.value) }
                .pointerInput(Unit) { detectTapGestures { close() } },
        )
        Column(
            Modifier
                .align(if (wide) Alignment.Center else Alignment.BottomCenter)
                .then(if (wide) Modifier.width(WIDE_SHEET) else Modifier.fillMaxWidth())
                .heightIn(max = maxHeight * 0.88f)
                .graphicsLayer {
                    val away = 1f - motion.shown.value
                    translationY = motion.pulled + (if (wide) 24.dp.toPx() else size.height) * away
                    if (wide) alpha = motion.shown.value
                }
                .background(RelayColors.Panel)
                // Only what is outside the panel closes it.
                .pointerInput(Unit) { detectTapGestures { } }
                .imePadding()
                .navigationBarsPadding(),
        ) {
            Column(
                Modifier.fillMaxWidth().draggable(
                    rememberDraggableState { motion.pull(it) },
                    Orientation.Vertical,
                    onDragStopped = { motion.letGo(it, distance, fast) { closed() } },
                ),
            ) {
                if (!wide) Box(
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).width(36.dp).height(3.dp)
                        .background(RelayColors.Muted.copy(alpha = 0.6f)).clearAndSetSemantics { },
                )
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        BasicText(title, style = RelayType.HeroArtist, maxLines = 2, modifier = Modifier.semantics { heading() })
                        detail?.let { BasicText(it, style = RelayType.Metadata, maxLines = 1) }
                    }
                    RelayIconButton(RelayIcons.Close, closeLabel, close)
                }
            }
            Column(
                Modifier.fillMaxWidth().nestedScroll(scrolling).verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
            ) { content(close) }
        }
    }
}

/** [SheetPanel] over the whole app, for a page that has no Box of its own to put it in. */
@Composable
internal fun RelaySheet(title: String, onDismiss: () -> Unit, detail: String? = null, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    var close by remember { mutableStateOf(onDismiss) }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize()) {
            SheetPanel(title, onDismiss, detail, closeWith = { close = it }, content = content)
        }
    }
}

/** Asks before something that can't be put back. The safe answer comes first. */
@Composable
internal fun AskSheet(
    question: String,
    what: String,
    yes: String,
    onYes: () -> Unit,
    onDismiss: () -> Unit,
    no: String = "KEEP",
    kind: ActionKind = ActionKind.DELETE,
) = RelaySheet(question, onDismiss) { close ->
    BasicText(what, style = RelayType.Metadata, modifier = Modifier.padding(horizontal = 16.dp))
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TransportAction(no, no.lowercase(), true, close, Modifier.weight(1f), kind = ActionKind.QUIET)
        TransportAction(yes, yes.lowercase(), true, { onYes(); close() }, Modifier.weight(1f), kind = kind)
    }
}

/** A button that asks before it does its work. */
@Composable
internal fun AskButton(
    label: String,
    description: String,
    question: String,
    what: String,
    yes: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onYes: () -> Unit,
) {
    var asking by remember { mutableStateOf(false) }
    TransportAction(label, description, enabled, { asking = true }, modifier, kind = ActionKind.DELETE)
    if (asking) AskSheet(question, what, yes, onYes, { asking = false })
}
