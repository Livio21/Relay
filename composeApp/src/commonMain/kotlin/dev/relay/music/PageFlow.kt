package dev.relay.music

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.util.lerp
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** A full page change. Shorter distances, such as finishing a swipe, take less. */
private const val PAGE_CHANGE_MS = 520f
private const val SHORTEST_CHANGE_MS = 180
private const val FADE_MS = 220
/** A swipe past this part of the width finishes the page change. */
private const val SWIPE_DONE = 0.2f
private val FLING = 700.dp
private val RISE = 78.dp

private val CROPPED_TITLE = 170.dp
private val CROPPED_LEFT = 40.dp
/** Baseline of the cropped title, measured from the top edge of the screen. */
private val CROPPED_BASELINE = 103.dp
private const val CROPPED_OPACITY = 0.62f
private const val LONGEST_TITLE = 28

/** Height of the back area on a pushed page, measured from the top edge of the screen. */
internal val BACK_AREA = 130.dp

private val PageEasing = Easing { 1f - (1f - it) * (1f - it) * (1f - it) }

/** Where a cover or a name was last laid out. Read only while something moves, so scrolling costs nothing. */
internal class Anchor {
    var item: LayoutCoordinates? = null
    var baseline = 0f
}

/** A cover on a page. [opacity] is 0 on the lyrics page, where the cover ends as a ghost. */
internal data class CoverSpot(
    val uri: String,
    val anchor: Anchor,
    val main: Boolean,
    val whole: Boolean,
    val opacity: Float,
    val painter: Painter?,
)

/** A name on a page. */
internal data class TitleSpot(val text: String, val anchor: Anchor, val sizePx: Float, val main: Boolean)

/** The covers and names of one page, or of the small player, in that surface's own coordinates. */
@Stable
internal class FlowSurface(internal val flow: PageFlow) {
    internal var root: LayoutCoordinates? = null
    internal val covers = mutableStateMapOf<Any, CoverSpot>()
    internal val titles = mutableStateMapOf<Any, TitleSpot>()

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
    internal var shown: List<RelayDestination> by mutableStateOf(emptyList())
    internal var viewport = Size.Zero
    private val origins = mutableMapOf<Int, Offset>()
    internal var lastPress = Offset.Unspecified
    private var job: Job? = null

    internal fun surface(index: Int, page: RelayDestination): FlowSurface =
        surfaces.getOrPut(page.flowKey(index)) { FlowSurface(this) }

    private fun surfaceAt(index: Int) = shown.getOrNull(index)?.let { surfaces[it.flowKey(index)] }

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
        stop()
        moving = true
        job = scope.launch {
            val time = (PAGE_CHANGE_MS * abs(index - position)).toInt().coerceIn(SHORTEST_CHANGE_MS, PAGE_CHANGE_MS.toInt())
            animate(position, index.toFloat(), animationSpec = tween(time, easing = PageEasing)) { value, _ -> position = value }
            finish(index)
        }
    }

    private fun stop() {
        job?.cancel()
        appeared = 1f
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

/** Shows [pages] side by side and lets a sideways swipe go back, or on to [ahead]. */
@Composable
internal fun PageStrip(
    flow: PageFlow,
    pages: List<RelayDestination>,
    ahead: RelayDestination?,
    swipeEnabled: Boolean,
    states: SaveableStateHolder,
    onBack: () -> Unit,
    onAhead: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Int, RelayDestination) -> Unit,
) {
    val top = pages.lastIndex
    val all = pages + flow.beyond
    flow.shown = all
    flow.onGone = { index, page -> states.removeState(page.flowKey(index)) }
    val fling = with(LocalDensity.current) { FLING.toPx() }
    // The page below stays ready, so a swipe back has something to show from its first frame.
    val first by remember(top) { derivedStateOf { min(floor(flow.position).toInt(), top - 1).coerceAtLeast(0) } }
    var width by remember { mutableFloatStateOf(1f) }
    var onCover by remember { mutableStateOf(false) }
    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onGloballyPositioned {
                width = it.size.width.toFloat().coerceAtLeast(1f)
                flow.viewport = Size(it.size.width.toFloat(), it.size.height.toFloat())
            }
            .pointerInput(flow) {
                awaitEachGesture { flow.lastPress = awaitFirstDown(false, PointerEventPass.Initial).position }
            }
            .draggable(
                state = rememberDraggableState { flow.dragBy(it / width, top, ahead.takeIf { onCover }) },
                orientation = Orientation.Horizontal,
                enabled = swipeEnabled && top > 0,
                onDragStarted = {
                    onCover = flow.pressedCover(top)
                    flow.grab()
                },
                onDragStopped = { speed ->
                    val moved = flow.position - top
                    when {
                        moved < 0f && (moved < -SWIPE_DONE || speed > fling) -> onBack()
                        moved > 0f && (moved > SWIPE_DONE || speed < -fling) -> onAhead()
                        else -> flow.settle(top)
                    }
                },
            ),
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

/** The moving cover and the names, drawn above the pages. [topInset] is the status bar's height. */
@Composable
internal fun PageFlowOverlay(flow: PageFlow, croppedTitles: Boolean, topInset: Float) {
    val measurer = rememberTextMeasurer(cacheSize = 6)
    val density = LocalDensity.current
    val style = RelayType.HeroTitle.copy(
        fontSize = with(density) { CROPPED_TITLE.toSp() },
        lineHeight = TextUnit.Unspecified,
        letterSpacing = (-0.015).em,
        fontWeight = FontWeight.Light,
    )
    Canvas(Modifier.fillMaxSize()) {
        val left = floor(flow.position).toInt()
        val part = flow.position - left
        flow.cover?.let { drawTravelling(it, part) }
        val croppedAt = Offset(CROPPED_LEFT.toPx(), CROPPED_BASELINE.toPx() - topInset)
        val fullSize = CROPPED_TITLE.toPx()
        fun name(text: String, at: Offset, size: Float, opacity: Float) =
            drawName(measurer, style, text, at, size / fullSize, opacity)
        flow.title?.let {
            name(
                it.to.text.take(LONGEST_TITLE),
                Offset(
                    lerp(it.fromPlace.left, it.toPlace.left, part),
                    lerp(it.fromPlace.top + it.from.anchor.baseline, it.toPlace.top + it.to.anchor.baseline, part),
                ),
                lerp(it.from.sizePx, it.to.sizePx, part),
                1f,
            )
        }
        if (!croppedTitles) {
            if (part > 0f) flow.croppedTitle(left)?.second?.let { spot ->
                val rest = flow.placeOf(left, spot) ?: return@let
                name(spot.text.take(LONGEST_TITLE), Offset(rest.left - part * size.width, rest.top + spot.anchor.baseline), spot.sizePx, 1f - part)
            }
            return@Canvas
        }
        // The page you came from: whole at the top edge, or leaving as another page opens over it.
        flow.croppedTitle(left - 1)?.let { (text, _) ->
            name(text, croppedAt.copy(x = croppedAt.x - part * size.width * 2), fullSize, CROPPED_OPACITY * max(0f, 1f - part * 1.8f))
        }
        // The page being left: its own title grows into the cropped one.
        if (part > 0f) flow.croppedTitle(left)?.let { (text, spot) ->
            val rest = spot?.let { flow.placeOf(left, it) }
            if (spot != null && rest != null) {
                name(
                    text,
                    Offset(lerp(rest.left, croppedAt.x, part), lerp(rest.top + spot.anchor.baseline, croppedAt.y, part)),
                    lerp(spot.sizePx, fullSize, part),
                    lerp(1f, CROPPED_OPACITY, part),
                )
            } else {
                name(text, croppedAt.copy(x = croppedAt.x + (1f - part) * size.width * 0.4f), fullSize, CROPPED_OPACITY * part)
            }
        }
    }
}

private fun DrawScope.drawName(measurer: TextMeasurer, style: TextStyle, text: String, at: Offset, scale: Float, opacity: Float) {
    if (text.isEmpty() || opacity <= 0f) return
    val laidOut = measurer.measure(text, style, softWrap = false, maxLines = 1, constraints = Constraints())
    withTransform({
        translate(at.x, at.y)
        scale(scale, scale, Offset.Zero)
        translate(0f, -laidOut.firstBaseline)
    }) {
        // Opacity goes through the colour: a layer this large would be cut at the text's own box.
        drawText(laidOut, color = RelayColors.Paper.copy(alpha = opacity.coerceIn(0f, 1f)))
    }
}

private fun DrawScope.drawTravelling(travel: Travel<CoverSpot>, part: Float) {
    val (_, from, start, _, to, end) = travel
    val picture = to.painter ?: from.painter ?: return
    val place = androidx.compose.ui.geometry.lerp(start, end, part)
    val picSize = picture.intrinsicSize
    val across = place.width / picSize.width
    val down = place.height / picSize.height
    fun scale(whole: Boolean) = if (whole) min(across, down) else max(across, down)
    val scale = lerp(scale(from.whole), scale(to.whole), part)
    val drawn = if (scale.isFinite()) Size(picSize.width * scale, picSize.height * scale) else place.size
    clipRect(place.left, place.top, place.right, place.bottom) {
        translate(place.center.x - drawn.width / 2, place.center.y - drawn.height / 2) {
            with(picture) { draw(drawn, lerp(from.opacity, to.opacity, part).coerceIn(0f, 1f)) }
        }
    }
}

/** Marks a cover that can travel between pages. [main] is the page's own cover, the rest are tiles. */
@Composable
internal fun Modifier.movingCover(
    uri: String?,
    painter: Painter?,
    main: Boolean = false,
    whole: Boolean = false,
    opacity: Float = 1f,
): Modifier {
    val surface = LocalFlowSurface.current
    if (surface == null || uri == null) return this
    val key = remember(uri) { Any() }
    val anchor = remember { Anchor() }
    Register(surface.covers, key, CoverSpot(uri, anchor, main, whole, opacity, painter))
    return this
        .graphicsLayer { alpha = if (surface.flow.covers(key)) 0f else opacity }
        .onGloballyPositioned { anchor.item = it }
}

/** Marks a name that can travel between pages. [main] is the page's own title. */
@Composable
internal fun Modifier.movingTitle(text: String, size: TextUnit, main: Boolean = false): Modifier {
    val surface = LocalFlowSurface.current ?: return this
    val key = remember(text) { Any() }
    val anchor = remember { Anchor() }
    Register(surface.titles, key, TitleSpot(text, anchor, with(LocalDensity.current) { size.toPx() }, main))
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
