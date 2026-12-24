package dev.relay.music

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.relay.music.haptics.HapticAction
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.blurIsDrawn
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Moved this far from where it rested, a surface goes on by itself when the finger lets go. */
private const val PULLED_ENOUGH = 0.35f
/** A flick this fast, in whole surfaces per second, decides on its own. */
private const val FLICK = 1.5f
private val FROST = 22.dp
/** The shade over what is behind the title, with the blur and where the platform can't blur. */
private const val FROST_SHADE = 0.62f
private const val PLAIN_SHADE = 0.86f

/**
 * How far something that is pulled open is open, from 0 to 1. It follows the finger, runs on when
 * the finger lets go, and can be caught again on the way.
 */
@Stable
internal class Pull(open: Boolean, private val still: Boolean, private val scope: CoroutineScope) {
    var progress by mutableFloatStateOf(if (open) 1f else 0f)
        private set
    /** Where it rests, or is on its way to. */
    var open by mutableStateOf(open)
        private set
    /** True from the first pixel to the last, without a change for every step in between. */
    val shown by derivedStateOf { progress > 0f }
    private var job: Job? = null

    fun dragBy(part: Float) {
        job?.cancel()
        progress = (progress + part).coerceIn(0f, 1f)
    }

    /** The finger let go at [speed] surfaces per second, positive when opening. Returns whether it opens. */
    fun release(speed: Float): Boolean {
        val target = pullTarget(open, progress, speed)
        run(target, speed)
        return target
    }

    fun settle(open: Boolean) {
        if (open != this.open || progress != (if (open) 1f else 0f) && job?.isActive != true) run(open, 0f)
    }

    private fun run(open: Boolean, speed: Float) {
        job?.cancel()
        this.open = open
        val target = if (open) 1f else 0f
        if (still) progress = target else job = scope.launch {
            animate(progress, target, speed, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, 0.001f)) { value, _ ->
                progress = value.coerceIn(0f, 1f)
            }
        }
    }
}

/** Whether a surface that rested [open] ends open after being let go at [progress] and [speed]. */
internal fun pullTarget(open: Boolean, progress: Float, speed: Float): Boolean = when {
    speed > FLICK -> true
    speed < -FLICK -> false
    open -> progress > 1f - PULLED_ENOUGH
    else -> progress > PULLED_ENOUGH
}

@Composable
internal fun rememberPull(open: Boolean = false): Pull {
    val scope = rememberCoroutineScope()
    val still = rememberRelayReduceMotion() || RelayPresentation.reducedMotion
    return remember(still) { Pull(open, still, scope) }
}

/**
 * Blurs and darkens what has moved up behind the title in the top [height], as far as [amount]
 * says. At rest there is nothing behind the title and nothing extra is drawn.
 */
@Composable
internal fun Modifier.frostedTop(height: Dp, amount: () -> Float): Modifier {
    val sharp = rememberGraphicsLayer()
    val frost = rememberGraphicsLayer()
    return drawWithContent {
        val shown = amount()
        if (shown <= 0f || height <= 0.dp) return@drawWithContent drawContent()
        val top = height.toPx()
        sharp.record { this@drawWithContent.drawContent() }
        clipRect(top = top) { drawLayer(sharp) }
        clipRect(bottom = top) {
            if (blurIsDrawn) {
                val radius = FROST.toPx()
                frost.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                // A little taller than the title, so its lower edge blurs into what is really below it.
                frost.record(size = IntSize(size.width.toInt(), (top + radius * 2).toInt())) { drawLayer(sharp) }
                drawLayer(frost)
            } else {
                drawLayer(sharp)
            }
            drawRect(RelayColors.Ink, alpha = (if (blurIsDrawn) FROST_SHADE else PLAIN_SHADE) * (shown * 4f).coerceAtMost(1f))
        }
    }
}

/**
 * Puts a submenu under [content] and pushes the content up by its height, behind the title in the
 * top [titleHeight]. The submenu's top row can be dragged down to close it. [menu] says which one is
 * open, or null.
 */
@Composable
internal fun <T : Any> WithSubmenu(
    menu: T?,
    titleHeight: Dp,
    closeLabel: String,
    onClose: () -> Unit,
    heading: @Composable RowScope.(T) -> Unit,
    items: @Composable (T) -> Unit,
    modifier: Modifier = Modifier,
    /** How far the content may move on a screen this high; the submenu covers the rest. */
    pushLimit: (Dp) -> Dp = { it },
    content: @Composable () -> Unit,
) {
    val pull = rememberPull(menu != null)
    // The last one stays while it slides out.
    var latest by remember { mutableStateOf(menu) }
    if (menu != null) latest = menu
    LaunchedEffect(menu != null) { pull.settle(menu != null) }
    var height by remember { mutableIntStateOf(0) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        // Enough of the player stays above it to reach the buttons.
        val tallest = maxHeight * (if (LocalLandscape.current) 0.56f else 0.46f)
        val furthest = with(LocalDensity.current) { pushLimit(maxHeight).toPx() }
        Box(Modifier.fillMaxSize().frostedTop(titleHeight) { pull.progress }) {
            Box(Modifier.fillMaxSize().graphicsLayer { translationY = -pull.progress * minOf(height.toFloat(), furthest) }) { content() }
        }
        val showing = latest
        if (showing != null && (menu != null || pull.shown)) Column(
            Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer { translationY = (1f - pull.progress) * size.height }
                .fillMaxWidth()
                .onSizeChanged { height = it.height }
                .background(RelayColors.Panel)
                .then(if (RelayPresentation.reducedMotion) Modifier else Modifier.animateContentSize())
                .heightIn(max = tallest),
        ) {
            Rule()
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .draggable(
                        rememberDraggableState { if (height > 0) pull.dragBy(-it / height) },
                        Orientation.Vertical,
                        onDragStopped = { speed -> if (height > 0 && !pull.release(-speed / height)) onClose() },
                    )
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                heading(showing)
                RelayIconButton(
                    icon = RelayIcons.ChevronDown,
                    description = closeLabel,
                    onClick = onClose,
                    tint = RelayColors.Paper,
                    hapticAction = HapticAction.TAB_CHANGE,
                )
            }
            Rule()
            Box(Modifier.weight(1f, fill = false).fillMaxWidth()) { items(showing) }
        }
    }
}
