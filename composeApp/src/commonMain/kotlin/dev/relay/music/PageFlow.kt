package dev.relay.music

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.util.lerp
import dev.relay.music.ui.MARQUEE_FADE
import dev.relay.music.ui.MarqueeScroll
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayType
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** A full page change. Shorter distances, such as finishing a swipe, take less. */
private const val PAGE_CHANGE_MS = 520f
private const val SHORTEST_CHANGE_MS = 180
private const val FADE_MS = 220
/** Stiffness of the strip once a finger lets go: it rests about a third of a second later. */
private const val LET_GO = 260f
/** A swipe past this part of the width finishes the page change. */
private const val SWIPE_DONE = 0.2f
private val FLING = 700.dp
private val RISE = 78.dp

private val CROPPED_TITLE = 170.dp
private val CROPPED_LEFT = 40.dp
/** Baseline of the cropped title, measured from the top edge of the screen. */
private val CROPPED_BASELINE = 103.dp
private val BAR_FADE = 6.dp
private const val CROPPED_OPACITY = 0.62f
private const val LONGEST_TITLE = 60
private const val WEIGHT_STEPS = 12f
/** Room kept around a turned cover, as a part of its size. */
private const val ROOM_TO_TURN = 0.15f

/** Height of the back area on a pushed page, measured from the top edge of the screen. */
internal val BACK_AREA = 130.dp

private val PageEasing = Easing { 1f - (1f - it) * (1f - it) * (1f - it) }

/** Where a cover or a name was last laid out. Read only while something moves, so scrolling costs nothing. */
internal class Anchor {
    var item: LayoutCoordinates? = null
    var baseline = 0f
}

/**
 * A cover on a page. [opacity] is 0 on the lyrics page, where the cover ends as a ghost. [look] is the
 * cover as the page draws it, with everything that lies on it, when that is more than its picture.
 */
internal data class CoverSpot(
    val uri: String,
    val anchor: Anchor,
    val main: Boolean,
    val whole: Boolean,
    val opacity: Float,
    val painter: Painter?,
    val look: GraphicsLayer? = null,
)

/** A name on a page. */
internal data class TitleSpot(val text: String, val anchor: Anchor, val style: TextStyle, val main: Boolean, val scroll: MarqueeScroll?)

/** The covers and names of one page, or of the small player, in that surface's own coordinates. */
@Stable
internal class FlowSurface(internal val flow: PageFlow) {
    internal var root: LayoutCoordinates? = null
    internal val covers = mutableStateMapOf<Any, CoverSpot>()
    internal val titles = mutableStateMapOf<Any, TitleSpot>()

    /** True while the page is in view and nothing slides, so its long names may scroll by. */
    val resting: Boolean get() = !flow.moving && flow.isInView(this)

    internal fun mainTitle() = titles.entries.firstOrNull { it.value.main }

    internal fun placeOf(anchor: Anchor): Rect? {
        val root = root?.takeIf { it.isAttached } ?: return null
        val item = anchor.item?.takeIf { it.isAttached } ?: return null
        return Rect(root.localPositionOf(item, Offset.Zero), Size(item.size.width.toFloat(), item.size.height.toFloat()))
    }
}

/** A cover or a name on its way from one surface to another. */
internal data class Travel<T>(
    val fromKey: Any,
    val from: T,
    val fromPlace: Rect,
    val toKey: Any,
    val to: T,
    val toPlace: Rect,
)

/**
 * The one strip that every pushed page lies on. [position] is the page in view; while it is
 * between two whole numbers, the pages, the cover, the names and the colour all read it, so they
 * cannot drift apart.
 */
@Stable
internal class PageFlow(start: Int, private val scope: CoroutineScope) {
    var position by mutableFloatStateOf(start.toFloat())
        private set
    var moving by mutableStateOf(false)
        private set
    /** Pages to the right of the current one: on their way out, or being pulled in by a swipe. */
    var beyond by mutableStateOf<List<RelayDestination>>(emptyList())
        private set
    /** How far the page in view has faded in, for when pages change without sliding. */
    private var appeared by mutableFloatStateOf(1f)
    internal var onGone: (Int, RelayDestination) -> Unit = { _, _ -> }

    private val surfaces = mutableStateMapOf<String, FlowSurface>()
    internal val smallPlayer = FlowSurface(this)
    /** True from a swipe back being let go until the strip rests: Android may report that same swipe again. */
    var swipedBack by mutableStateOf(false)
        private set
    /** Android took over a swipe that had already gone back here: the rest of that gesture does nothing. */
    var spent by mutableStateOf(false)
        private set
    /** How fast the finger let go, in pages a second, so the strip carries on at the finger's speed. */
    private var speed = 0f
    internal var shown: List<RelayDestination> by mutableStateOf(emptyList())
    internal var viewport = Size.Zero
    internal val width: Float get() = viewport.width.coerceAtLeast(1f)
    private val origins = mutableMapOf<Int, Offset>()
    internal var lastPress = Offset.Unspecified
    private var job: Job? = null

    internal fun surface(index: Int, page: RelayDestination): FlowSurface =
        surfaces.getOrPut(page.flowKey(index)) { FlowSurface(this) }

    private fun surfaceAt(index: Int) = shown.getOrNull(index)?.let { surfaces[it.flowKey(index)] }

    internal fun isInView(surface: FlowSurface) = surface === smallPlayer || surfaceAt(floor(position).toInt()) === surface

    /** Moves the strip after the page stack changed from [before] to [after]. */
    fun follow(before: List<RelayDestination>, after: List<RelayDestination>, still: Boolean) {
        val top = after.lastIndex
        when {
            before.size == after.size -> return
            after.size > before.size -> {
                origins[top] = lastPress
                beyond = emptyList()
                if (position < top - 1) position = (top - 1).toFloat()
            }
            else -> {
                // Going back over several pages looks like going back once.
                beyond = listOf(before.last())
                if (position > top + 1) position = (top + 1).toFloat()
            }
        }
        if (still || before.last().wallpaperEditorOpen || after.last().wallpaperEditorOpen) appear(top) else settle(top)
    }

    /** Runs to page [index] from wherever the strip is now. */
    fun settle(index: Int) {
        val pushed = speed
        stop()
        moving = true
        job = scope.launch {
            if (pushed != 0f) {
                val ends = minOf(position, index.toFloat())..maxOf(position, index.toFloat())
                animate(position, index.toFloat(), pushed, spring(stiffness = LET_GO, visibilityThreshold = 0.001f)) { value, _ ->
                    position = value.coerceIn(ends)
                }
                return@launch finish(index)
            }
            val time = (PAGE_CHANGE_MS * abs(index - position)).toInt().coerceIn(SHORTEST_CHANGE_MS, PAGE_CHANGE_MS.toInt())
            animate(position, index.toFloat(), animationSpec = tween(time, easing = PageEasing)) { value, _ -> position = value }
            finish(index)
        }
    }

    private fun stop() {
        job?.cancel()
        appeared = 1f
        speed = 0f
    }

    /** Changes to page [index] where it stands, with a short fade in place of the slide. */
    private fun appear(index: Int) {
        jumpTo(index)
        appeared = 0f
        job = scope.launch { animate(0f, 1f, animationSpec = tween(FADE_MS)) { value, _ -> appeared = value } }
    }

    private fun finish(index: Int) {
        position = index.toFloat()
        moving = false
        swipedBack = false
        beyond.forEachIndexed { offset, page ->
            surfaces.remove(page.flowKey(index + 1 + offset))
            onGone(index + 1 + offset, page)
        }
        beyond = emptyList()
    }

    /** Puts the strip on page [index] at once, for when turning the phone changes what is a page. */
    fun jumpTo(index: Int) {
        stop()
        finish(index)
    }

    fun grab() {
        stop()
        moving = true
        swipedBack = false
    }

    /** Lets go of the strip at [pages] a second; [back] when that swipe goes to the page below. */
    fun letGo(pages: Float, back: Boolean = false) {
        speed = pages
        swipedBack = back
    }

    /** Follows Android's own back gesture, which has pulled the page on [top] by [part] of its width. */
    fun pullBack(part: Float, top: Int) {
        if (swipedBack) spent = true
        if (spent || top <= 0) return
        stop()
        moving = true
        position = top - part.coerceIn(0f, 1f)
    }

    /** True when Android's back belongs to a swipe that already went back, so it must not go back again. */
    fun spendsBack(): Boolean = (swipedBack || spent).also { spent = false }

    /** Android's back gesture was called off. */
    fun pullCancelled(top: Int) {
        if (!spendsBack()) settle(top)
    }

    /** Follows the finger between the page below [top] and [ahead], if there is one. */
    fun dragBy(pages: Float, top: Int, ahead: RelayDestination?) {
        val next = position - pages
        beyond = if (next > top && ahead != null) listOf(ahead) else emptyList()
        position = next.coerceIn((top - 1f).coerceAtLeast(0f), if (ahead == null) top.toFloat() else top + 1f)
    }

    /** A value that belongs to each page, blended by how far the strip has moved. */
    fun blend(value: (Int) -> Float): Float {
        val left = floor(position).toInt()
        val part = position - left
        return if (part == 0f) value(left) else lerp(value(left), value(left + 1), part)
    }

    internal fun isPlaced(index: Int): Boolean {
        val distance = abs(index - position)
        return distance < 1f || (distance <= 1f && moving)
    }

    /** True while a page grows out of the small player, or shrinks back into it. */
    val rising: Boolean get() = rises(floor(position).toInt() + 1)

    /** The swipe that opens the page ahead starts on the page's own cover. */
    internal fun pressedCover(index: Int): Boolean {
        val surface = surfaceAt(index) ?: return false
        val cover = surface.covers.values.firstOrNull { it.main } ?: return false
        return surface.placeOf(cover.anchor)?.contains(lastPress) == true
    }

    private fun rises(index: Int) = shown.getOrNull(index)?.let { it.showsPlayer && it.playerFrom == PlayerEntry.SMALL_PLAYER } == true

    /** How page [index] leaves its resting place: sideways, or upwards out of the small player. */
    internal fun shift(index: Int, width: Float, density: Density): Triple<Float, Float, Float> {
        val away = index - position
        return if (away > 0f && rises(index)) Triple(0f, with(density) { RISE.toPx() } * away, 1f - away)
        else Triple(away * width, 0f, appeared)
    }

    private fun <T> between(
        spots: (FlowSurface) -> Map<Any, T>,
        anchor: (T) -> Anchor,
        main: (T) -> Boolean,
        matches: (T, T) -> Boolean,
        far: (T, Rect, Offset?) -> Float,
    ): Travel<T>? {
        val left = floor(position).toInt()
        if (position == left.toFloat()) return null
        val target = surfaceAt(left + 1) ?: return null
        val source = (if (rises(left + 1)) smallPlayer else surfaceAt(left)) ?: return null
        val to = spots(target).entries.firstOrNull { main(it.value) } ?: return null
        val toPlace = target.placeOf(anchor(to.value)) ?: return null
        val screen = Rect(Offset.Zero, viewport)
        val from = spots(source).entries
            .filter { matches(it.value, to.value) }
            .mapNotNull { entry -> source.placeOf(anchor(entry.value))?.takeIf(screen::overlaps)?.let { entry to it } }
            .minByOrNull { (entry, place) -> far(entry.value, place, origins[left + 1]) } ?: return null
        return Travel(from.first.key, from.first.value, from.second, to.key, to.value, toPlace)
    }

    /** The cover shared by the two pages in view, or null when they have none in common. */
    internal val cover: Travel<CoverSpot>? by derivedStateOf {
        between(FlowSurface::covers, CoverSpot::anchor, CoverSpot::main, { from, to -> from.uri == to.uri }) { spot, place, press ->
            if (spot.main) -1f else distance(place.center, press)
        }
    }

    /** The name on the left page that the right page's title grows out of. */
    internal val title: Travel<TitleSpot>? by derivedStateOf {
        between(FlowSurface::titles, TitleSpot::anchor, TitleSpot::main, { from, to -> from.text.equals(to.text, ignoreCase = true) }) { _, place, press ->
            distance(place.centerLeft, press)
        }
    }

    private fun distance(place: Offset, press: Offset?) =
        if (press == null || press == Offset.Unspecified) 0f else (place - press).getDistance()

    /** True while the moving copy stands in for the real cover or name. */
    internal fun covers(key: Any) = cover?.let { it.fromKey == key || it.toKey == key } == true

    internal fun coversTitle(surface: FlowSurface, key: Any): Boolean {
        if (title?.let { it.fromKey == key || it.toKey == key } == true) return true
        val left = floor(position).toInt()
        return position != left.toFloat() && surfaceAt(left) === surface && surface.mainTitle()?.key == key
    }

    /** The large name for page [index], and its own title when that is on the page. */
    internal fun croppedTitle(index: Int): Pair<String, TitleSpot?>? {
        val page = shown.getOrNull(index) ?: return null
        val spot = surfaceAt(index)?.mainTitle()?.value
        return (spot?.text ?: page.name).take(LONGEST_TITLE) to spot
    }

    internal fun placeOf(index: Int, spot: TitleSpot): Rect? = surfaceAt(index)?.placeOf(spot.anchor)

    internal fun standIn(uri: String): Painter? =
        (surfaces.values + smallPlayer).firstNotNullOfOrNull { surface ->
            surface.covers.values.firstOrNull { it.uri == uri && it.painter != null }?.painter
        }
}

/** Names one page on the strip. The first page is always the section root, whatever it shows. */
internal fun RelayDestination.flowKey(index: Int): String =
    if (index == 0) "root" else "$index ${pageIdentity().hashCode()}"

internal val LocalFlowSurface = compositionLocalOf<FlowSurface?> { null }

/**
 * The one sideways swipe under every opened page: right goes back a page with the page under the
 * finger, left goes on to [ahead] when the swipe starts on the cover.
 */
@Composable
internal fun Modifier.pageSwipe(
    flow: PageFlow,
    top: Int,
    ahead: RelayDestination?,
    enabled: Boolean,
    onBack: () -> Unit,
    onAhead: () -> Unit,
): Modifier {
    val fling = with(LocalDensity.current) { FLING.toPx() }
    var onCover by remember { mutableStateOf(false) }
    return draggable(
        state = rememberDraggableState { flow.dragBy(it / flow.width, top, ahead.takeIf { onCover }) },
        orientation = Orientation.Horizontal,
        enabled = enabled && top > 0,
        onDragStarted = {
            onCover = flow.pressedCover(top)
            flow.grab()
        },
        onDragStopped = { speed ->
            val moved = flow.position - top
            val back = moved < 0f && (speed > fling || (moved < -SWIPE_DONE && speed > -fling))
            val on = moved > 0f && (speed < -fling || (moved > SWIPE_DONE && speed < fling))
            flow.letGo(-speed / flow.width, back)
            if (back) onBack() else if (on) onAhead() else flow.settle(top)
        },
    )
}

/** Shows [pages] side by side, where [flow] has moved them to. */
@Composable
internal fun PageStrip(
    flow: PageFlow,
    pages: List<RelayDestination>,
    states: SaveableStateHolder,
    modifier: Modifier = Modifier,
    content: @Composable (Int, RelayDestination) -> Unit,
) {
    val top = pages.lastIndex
    val all = pages + flow.beyond
    flow.shown = all
    flow.onGone = { index, page -> states.removeState(page.flowKey(index)) }
    // The page below stays ready, so a swipe back has something to show from its first frame.
    val first by remember(top) { derivedStateOf { min(floor(flow.position).toInt(), top - 1).coerceAtLeast(0) } }
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onGloballyPositioned {
                flow.viewport = Size(it.size.width.toFloat(), it.size.height.toFloat())
            }
            .pointerInput(flow) {
                awaitEachGesture { flow.lastPress = awaitFirstDown(false, PointerEventPass.Initial).position }
            },
    ) {
        for (index in first..all.lastIndex) {
            val page = all[index]
            key(page.flowKey(index)) {
                val surface = remember { flow.surface(index, page) }
                val placed by remember { derivedStateOf { flow.isPlaced(index) } }
                states.SaveableStateProvider(page.flowKey(index)) {
                    CompositionLocalProvider(LocalFlowSurface provides surface) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .layout { measurable, constraints ->
                                    val item = measurable.measure(constraints)
                                    layout(item.width, item.height) {
                                        if (placed) item.placeWithLayer(0, 0) {
                                            val (x, y, opacity) = flow.shift(index, item.width.toFloat(), this)
                                            translationX = x
                                            translationY = y
                                            alpha = opacity
                                        }
                                    }
                                }
                                .onGloballyPositioned { surface.root = it },
                        ) { content(index, page) }
                    }
                }
            }
        }
    }
}

/** The moving cover and the names, drawn above the pages. */
@Composable
internal fun PageFlowOverlay(flow: PageFlow, croppedTitles: Boolean, topInset: Dp = 0.dp) {
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val density = LocalDensity.current
    val cropped = RelayType.HeroTitle.copy(
        fontSize = with(density) { CROPPED_TITLE.toSp() },
        lineHeight = TextUnit.Unspecified,
        letterSpacing = (-0.015).em,
        fontWeight = FontWeight.Light,
        color = RelayColors.Paper,
    )
    Canvas(Modifier.fillMaxSize()) {
        val left = floor(flow.position).toInt()
        val part = flow.position - left
        val edge = topInset.toPx()
        flow.cover?.let { drawTravelling(it, part) }
        fun croppedLook(text: String, shift: Float, opacity: Float) =
            NameLook(text, cropped, CROPPED_LEFT.toPx() + shift, CROPPED_BASELINE.toPx(), size.width, 0f, opacity)
        flow.title?.let { drawName(measurer, it.from.look(it.fromPlace), it.to.look(it.toPlace), part, edge) }
        if (!croppedTitles) {
            if (part > 0f) flow.croppedTitle(left)?.second?.let { spot ->
                val rest = flow.placeOf(left, spot) ?: return@let
                drawName(measurer, spot.look(rest), spot.look(rest.translate(-size.width, 0f)).copy(opacity = 0f), part, edge)
            }
            return@Canvas
        }
        // The page you came from: whole at the top edge, or leaving as another page opens over it.
        flow.croppedTitle(left - 1)?.let { (text, _) ->
            val look = croppedLook(text, -part * size.width * 2, CROPPED_OPACITY * max(0f, 1f - part * 1.8f))
            drawName(measurer, look, look, 0f, edge)
        }
        // The page being left: its own title grows into the cropped one.
        if (part > 0f) flow.croppedTitle(left)?.let { (text, spot) ->
            val end = croppedLook(text, 0f, CROPPED_OPACITY)
            val start = spot?.let { flow.placeOf(left, it) }?.let(spot::look) ?: croppedLook(text, size.width * 0.4f, 0f)
            drawName(measurer, start, end, part, edge)
        }
    }
}

/** One end of a name's way: exactly how it looks where it rests. [fade] is 1 where its end fades out. */
private data class NameLook(
    val text: String,
    val style: TextStyle,
    val x: Float,
    val baseline: Float,
    val right: Float,
    val fade: Float,
    val opacity: Float,
    val scrolled: Float = 0f,
)

private fun TitleSpot.look(place: Rect) = NameLook(
    text = text,
    style = style,
    x = place.left,
    baseline = place.top + anchor.baseline,
    right = place.right,
    fade = if (scroll?.overflows == true) 1f else 0f,
    opacity = 1f,
    scrolled = scroll?.offset ?: 0f,
)

/**
 * Draws a name [part] of the way between two resting places. At either end it is the resting text
 * itself, to the pixel, and in between its size, width, colour and weight all change with the way,
 * so there is nothing left to switch when the real text takes over. Above [edge] lies the phone's own
 * bar with its clock, where the name fades out.
 */
private fun DrawScope.drawName(measurer: TextMeasurer, from: NameLook, to: NameLook, part: Float, edge: Float) {
    val opacity = lerp(from.opacity, to.opacity, part).coerceIn(0f, 1f)
    if (opacity <= 0f || (from.text.isEmpty() && to.text.isEmpty())) return
    fun measure(look: NameLook) = measurer.measure(look.text, look.style, softWrap = false, maxLines = 1, constraints = Constraints())
    val start = measure(from)
    val end = measure(to)
    val whole = if (from.text == to.text) measure(to.copy(style = between(from.style, to.style, part))) else null
    val height = lerp(from.style.fontSize.toPx(), to.style.fontSize.toPx(), part)
    val width = lerp(start.getLineRight(0), end.getLineRight(0), part)
    val scrolled = lerp(from.scrolled, to.scrolled, part)
    val x = lerp(from.x, to.x, part)
    val baseline = lerp(from.baseline, to.baseline, part)
    val right = lerp(from.right, to.right, part)
    val fade = lerp(from.fade, to.fade, part)
    val color = androidx.compose.ui.graphics.lerp(from.style.color.takeOrElse { RelayColors.Paper }, to.style.color.takeOrElse { RelayColors.Paper }, part)
    fun one(laidOut: TextLayoutResult, size: Float, share: Float, blend: BlendMode) = withTransform({
        translate(x - scrolled, baseline)
        scale(width / laidOut.getLineRight(0).coerceAtLeast(1f), height / size, Offset.Zero)
        translate(0f, -laidOut.firstBaseline)
    }) { drawText(laidOut, color = color.copy(alpha = color.alpha * share), blendMode = blend) }
    // A text that has scrolled is cut at its box; one at its start keeps the room its first letter leans into.
    clipRect(left = if (scrolled > 0f) x else x - height, top = 0f, right = right.coerceAtLeast(x), bottom = size.height) {
        val underBar = edge > 0f && baseline - height < edge
        if (whole != null && fade == 0f && !underBar) {
            one(whole, to.style.fontSize.toPx(), opacity, BlendMode.SrcOver)
            return@clipRect
        }
        val box = Rect(x - height, baseline - height * 1.4f, right.coerceAtLeast(x), baseline + height * 0.6f)
        drawContext.canvas.withSaveLayer(box, Paint().apply { alpha = opacity }) {
            if (whole != null) one(whole, to.style.fontSize.toPx(), 1f, BlendMode.SrcOver) else {
                // Added up, two names together are always one whole text and never dip in between.
                one(start, from.style.fontSize.toPx(), 1f - part, BlendMode.Plus)
                one(end, to.style.fontSize.toPx(), part, BlendMode.Plus)
            }
            if (fade > 0f) drawRect(
                Brush.horizontalGradient(MARQUEE_FADE to Color.Black, 1f to Color.Black.copy(alpha = 1f - fade), startX = x, endX = right),
                topLeft = box.topLeft,
                size = box.size,
                blendMode = BlendMode.DstIn,
            )
            if (underBar) drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = edge - BAR_FADE.toPx(), endY = edge + BAR_FADE.toPx()),
                topLeft = box.topLeft,
                size = box.size,
                blendMode = BlendMode.DstIn,
            )
        }
    }
}

/**
 * The style [part] of the way, at the size of [to]: its weight really thickens or thins, in steps too
 * small to see, instead of one weight showing through the other.
 */
private fun DrawScope.between(from: TextStyle, to: TextStyle, part: Float): TextStyle {
    fun TextStyle.spacing() = when {
        letterSpacing.isEm -> letterSpacing.value
        letterSpacing.isSp -> letterSpacing.toPx() / fontSize.toPx()
        else -> 0f
    }
    fun TextStyle.weight() = (fontWeight ?: FontWeight.Normal).weight
    val step = (part * WEIGHT_STEPS).roundToInt() / WEIGHT_STEPS
    val weight = lerp(from.weight().toFloat(), to.weight().toFloat(), step) / FONT_WEIGHT_STEP
    return to.copy(
        fontWeight = FontWeight(weight.roundToInt() * FONT_WEIGHT_STEP),
        letterSpacing = lerp(from.spacing(), to.spacing(), step).em,
    )
}

/**
 * Draws a cover [part] of the way between two places. What lies on it at one end, such as a material or
 * the picture of the music, comes and goes along the way, so nothing is left to appear on arrival.
 */
private fun DrawScope.drawTravelling(travel: Travel<CoverSpot>, part: Float) {
    val (_, from, start, _, to, end) = travel
    val picture = to.painter ?: from.painter ?: return
    val opacity = lerp(from.opacity, to.opacity, part).coerceIn(0f, 1f)
    if (opacity <= 0f) return
    val place = androidx.compose.ui.geometry.lerp(start, end, part)
    val picSize = picture.intrinsicSize
    fun scale(room: Size, whole: Boolean): Float {
        val across = room.width / picSize.width
        val down = room.height / picSize.height
        return if (whole) min(across, down) else max(across, down)
    }
    val scale = lerp(scale(place.size, from.whole), scale(place.size, to.whole), part)
    val drawn = if (scale.isFinite()) Size(picSize.width * scale, picSize.height * scale) else place.size
    fun plain(share: Float) = clipRect(place.left, place.top, place.right, place.bottom) {
        translate(place.center.x - drawn.width / 2, place.center.y - drawn.height / 2) {
            with(picture) { draw(drawn, share) }
        }
    }
    /** The cover as [spot] shows it at rest in [room], at the size it has now. */
    fun full(spot: CoverSpot, room: Rect, share: Float) {
        val look = spot.look ?: return
        val size = if (scale.isFinite()) scale / scale(room.size, spot.whole) else place.width / room.width
        look.alpha = share
        look.blendMode = if (share < 1f) BlendMode.Plus else BlendMode.SrcOver
        withTransform({
            translate(place.center.x, place.center.y)
            scale(size, size, Offset.Zero)
            translate(-look.size.width / 2f, -look.size.height / 2f)
        }) { drawLayer(look) }
        look.alpha = 1f
        look.blendMode = BlendMode.SrcOver
    }
    // A ghost has no look of its own, so the cover fades as it is.
    val left = if (from.look == null) 0f else if (to.opacity == 0f) 1f else 1f - part
    val right = if (to.look == null) 0f else if (from.opacity == 0f) 1f else part
    if (left + right <= 0f) return plain(opacity)
    drawContext.canvas.withSaveLayer(place.inflate(place.minDimension * ROOM_TO_TURN), Paint().apply { alpha = opacity }) {
        // Added up, the shares are always one whole cover.
        plain((1f - left - right).coerceAtLeast(0f))
        if (left > 0f) full(from, start, left)
        if (right > 0f) full(to, end, right)
    }
}

/** Keeps what is drawn here in [look] as well, with room around it for a cover that is turned. */
internal fun Modifier.keepLook(look: GraphicsLayer): Modifier = drawWithContent {
    val room = size.minDimension * ROOM_TO_TURN
    look.record(size = IntSize((size.width + room * 2).roundToInt(), (size.height + room * 2).roundToInt())) {
        translate(room, room) { this@drawWithContent.drawContent() }
    }
    translate(-room, -room) { drawLayer(look) }
}

/** Marks a cover that can travel between pages. [main] is the page's own cover, the rest are tiles. */
@Composable
internal fun Modifier.movingCover(
    uri: String?,
    painter: Painter?,
    main: Boolean = false,
    whole: Boolean = false,
    opacity: Float = 1f,
    look: GraphicsLayer? = null,
): Modifier {
    val surface = LocalFlowSurface.current
    if (surface == null || uri == null) return this
    val key = remember(uri) { Any() }
    val anchor = remember { Anchor() }
    Register(surface.covers, key, CoverSpot(uri, anchor, main, whole, opacity, painter, look))
    return this
        .graphicsLayer { alpha = if (surface.flow.covers(key)) 0f else opacity }
        .onGloballyPositioned { anchor.item = it }
}

/** One line that can travel between pages, long ones scrolling by. [main] is the page's own title. */
@Composable
internal fun MovingText(text: String, style: TextStyle, modifier: Modifier = Modifier, main: Boolean = false) {
    val scroll = remember(text) { MarqueeScroll() }
    RelayMarqueeText(
        text = text,
        style = style,
        modifier = modifier.movingTitle(text, style, main, scroll),
        scroll = scroll,
        held = LocalFlowSurface.current?.resting == false,
    )
}

/** Marks a name drawn in [style] that can travel between pages. [main] is the page's own title. */
@Composable
internal fun Modifier.movingTitle(text: String, style: TextStyle, main: Boolean = false, scroll: MarqueeScroll? = null): Modifier {
    val surface = LocalFlowSurface.current ?: return this
    val key = remember(text) { Any() }
    val anchor = remember { Anchor() }
    Register(surface.titles, key, TitleSpot(text, anchor, style, main, scroll))
    return this
        .graphicsLayer { alpha = if (surface.flow.coversTitle(surface, key)) 0f else 1f }
        .onGloballyPositioned { anchor.item = it }
        .layout { measurable, constraints ->
            val item = measurable.measure(constraints)
            item[FirstBaseline].takeIf { it != AlignmentLine.Unspecified }?.let { anchor.baseline = it.toFloat() }
            layout(item.width, item.height) { item.place(0, 0) }
        }
}

@Composable
private fun <T : Any> Register(spots: MutableMap<Any, T>, key: Any, spot: T) {
    SideEffect { if (spots[key] != spot) spots[key] = spot }
    DisposableEffect(spots, key) { onDispose { spots.remove(key) } }
}
