package dev.relay.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import dev.relay.music.haptics.HapticAction
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.blurIsDrawn
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The tabs of a page. [description] is what a screen reader says for one. With [scrolls] each is as wide as
 * its name and the row can be pushed along, for tabs whose number isn't known.
 */
internal class StripTabs(
    val labels: List<String>,
    val selected: Int,
    val description: (String) -> String = { "Show $it" },
    val scrolls: Boolean = false,
    val onSelect: (Int) -> Unit,
)

/**
 * What a page can be searched for. [always] keeps the field open where searching is what the page is for.
 * With [onSearch] the field has a search button, and typing alone looks for nothing.
 */
internal class StripSearch(
    val hint: String,
    val query: String,
    val always: Boolean = false,
    val onSearch: (() -> Unit)? = null,
    val onQuery: (String) -> Unit,
)

/** Where the tabs of a row that scrolls lie, as left edge and width, for the tab that is drawn behind them. */
private class TabPlaces(val scroll: ScrollState) {
    val of = mutableStateMapOf<Int, Pair<Float, Float>>()

    /** The left and right edge at [place], which is between two tabs while the drawn one moves. */
    fun edges(place: Float): Pair<Float, Float>? {
        val one = of[floor(place).toInt()] ?: return null
        val next = of[ceil(place).toInt()] ?: one
        val part = place - floor(place)
        val left = lerp(one.first, next.first, part) - scroll.value
        return left to left + lerp(one.second, next.second, part)
    }
}

@Composable
private fun rememberTabPlaces(tabs: StripTabs?): TabPlaces? {
    if (tabs?.scrolls != true) return null
    val scroll = rememberScrollState()
    val places = remember { TabPlaces(scroll) }
    // A tab that was cut off at the edge comes to the middle when it is chosen.
    LaunchedEffect(tabs.selected) {
        places.of[tabs.selected]?.let { (left, width) -> scroll.animateScrollTo((left + (width - scroll.viewportSize) / 2).roundToInt()) }
    }
    return places
}

/** How much of a page's lower end lies behind its strip. A page keeps its last row clear of it. */
internal val LocalStripRoom = staticCompositionLocalOf { 0.dp }

/**
 * A page with its tabs, its search and its other [buttons] in one strip above the small player, within the
 * thumb's reach. The page goes on behind the chosen tab, blurred, so that the two are seen as one. Every
 * page with tabs or a search uses this one.
 *
 * Sideways and on a computer there is no strip: the same controls stand in the page, where [content] calls
 * the function it is given. Upright that function draws nothing.
 */
@Composable
internal fun StripPage(
    modifier: Modifier = Modifier,
    tabs: StripTabs? = null,
    search: StripSearch? = null,
    /** Zero on a page that already keeps its own distance from the edge. */
    inset: Dp = 0.dp,
    buttons: (@Composable () -> Unit)? = null,
    content: @Composable (controls: @Composable () -> Unit) -> Unit,
) {
    if (LocalLandscape.current) {
        Box(modifier.fillMaxSize()) { content { ControlsInPage(tabs, search, inset, buttons) } }
        return
    }
    if (tabs == null && search == null) {
        Box(modifier.fillMaxSize()) { content { } }
        return
    }
    var opened by rememberSaveable { mutableStateOf(false) }
    val searching = search != null && (search.always || opened || search.query.isNotEmpty())
    val focus = remember { FocusRequester() }
    // Only a press on the search button brings the keyboard up, not coming back to the page.
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(asked) {
        if (asked && searching) focus.requestFocus()
        asked = false
    }
    val open = { opened = true; asked = true }
    val close = { opened = false; search?.onQuery("") ?: Unit }
    if (searching && !search.always) CloseOnBack { close() }

    // With only a search there are no tabs to keep once the field is there.
    val tabRow = tabs != null || !searching || buttons != null
    val height = (if (tabRow) TAB_ROW else 0.dp) + (if (searching) FIELD_ROW else 0.dp)
    val places = rememberTabPlaces(tabs)
    val icons = (if (search != null && !search.always) 1 else 0) + (if (buttons != null) 1 else 0)
    Box(modifier.fillMaxSize()) {
        // As tall as what is drawn, so the page's upper end behind the title is kept as well.
        Box(Modifier.fillMaxSize().underTitle().meltsInto(tabs, places, height, END + ICON * icons).padding(top = LocalTitleRoom.current)) {
            CompositionLocalProvider(LocalStripRoom provides height) { content { } }
        }
        Column(
            // What lies behind the strip can't be pressed through it.
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height).pointerInput(Unit) { detectTapGestures { } },
        ) {
            if (tabs != null && places != null) ScrollingTabs(tabs, places)
            else if (tabRow) Row(Modifier.height(TAB_ROW).padding(start = START, end = END), verticalAlignment = Alignment.CenterVertically) {
                when {
                    tabs != null -> tabs.labels.forEachIndexed { index, _ -> StripTab(tabs, index, Modifier.weight(1f)) }
                    !searching && search != null -> Box(
                        Modifier.weight(1f).height(TAB_ROW).clickable(onClickLabel = null, role = Role.Button, onClick = open).padding(start = 4.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) { BasicText(search.hint, style = RelayType.Track.copy(color = RelayColors.Muted), maxLines = 1) }
                    else -> Spacer(Modifier.weight(1f))
                }
                if (search != null && !search.always) {
                    if (searching) RelayIconButton(RelayIcons.Close, "Close the search", close, tint = RelayColors.Signal)
                    else RelayIconButton(RelayIcons.Search, search.hint.replaceFirstChar(Char::uppercase), open, tint = RelayColors.Muted)
                }
                // As wide as one button even when this tab has none, so the tabs stay where they are.
                if (buttons != null) Box(Modifier.width(ICON)) { buttons() }
            }
            if (searching) Box(Modifier.height(FIELD_ROW).padding(horizontal = 16.dp)) { StripField(search, Modifier.focusRequester(focus)) }
        }
    }
}

@Composable
private fun StripField(search: StripSearch, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        RelayField(
            search.hint.uppercase(),
            search.query,
            search.onQuery,
            Modifier.weight(1f),
            hint = search.hint,
            kind = FieldKind.SEARCH,
            named = false,
            description = search.hint.replaceFirstChar(Char::uppercase),
            onDone = search.onSearch,
        )
        search.onSearch?.let { start ->
            TransportAction("SEARCH", "Search", true, { focus.clearFocus(); start() }, Modifier.padding(start = 12.dp).widthIn(min = 88.dp), kind = ActionKind.MAIN)
        }
    }
}

/** Tabs that are as wide as their names, in a row that can be pushed along. */
@Composable
private fun ScrollingTabs(tabs: StripTabs, places: TabPlaces, chosen: Color = Color.White) = Row(
    Modifier.fillMaxWidth().height(TAB_ROW).horizontalScroll(places.scroll).padding(horizontal = START),
) {
    tabs.labels.forEachIndexed { index, _ ->
        StripTab(tabs, index, Modifier.widthIn(min = 48.dp).onPlaced { places.of[index] = it.positionInParent().x to it.size.width.toFloat() }, chosen)
    }
}

/** The same controls as an ordinary row of the page: half for the tabs and half for the search. */
@Composable
private fun ControlsInPage(tabs: StripTabs?, search: StripSearch?, inset: Dp, buttons: (@Composable () -> Unit)?) {
    val places = rememberTabPlaces(tabs)
    if (tabs == null || places == null) return ControlsInRow(tabs, search, inset, buttons)
    Column {
        ControlsInRow(null, search, inset, buttons)
        ScrollingTabs(tabs, places, chosen = RelayColors.Signal)
    }
}

@Composable
private fun ControlsInRow(tabs: StripTabs?, search: StripSearch?, inset: Dp, buttons: (@Composable () -> Unit)?) = Row(
    verticalAlignment = Alignment.CenterVertically,
) {
    if (tabs != null) RelayTabs(tabs.labels, tabs.selected, tabs.onSelect, Modifier.weight(1f), small = tabs.labels.size > 3, inset = inset, description = tabs.description)
    if (search != null) StripField(search, Modifier.weight(1f).padding(start = if (tabs == null) inset else 16.dp, end = if (buttons == null) inset else 0.dp))
    buttons?.invoke()
}

@Composable
private fun StripTab(tabs: StripTabs, index: Int, modifier: Modifier, colour: Color = Color.White) {
    val haptics = LocalRelayHaptics.current
    val chosen = index == tabs.selected
    val label = tabs.labels[index]
    Box(
        modifier
            .height(TAB_ROW)
            .semantics(mergeDescendants = true) {
                selected = chosen
                contentDescription = tabs.description(label)
            }
            .clickable(role = Role.Tab) {
                if (!chosen) {
                    haptics.perform(HapticAction.TAB_CHANGE)
                    tabs.onSelect(index)
                }
            }
            .padding(start = if (tabs.scrolls) 14.dp else 0.dp, end = if (tabs.scrolls) 14.dp else 0.dp, bottom = TAB_ROW - TAB),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            label,
            style = RelayType.HeroArtist.copy(
                fontSize = if (tabs.labels.size > 3) 15.sp else 18.sp,
                lineHeight = 20.sp,
                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                color = if (chosen) colour else RelayColors.Muted.copy(alpha = OTHERS),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Draws the page down to the strip, and carries it on behind the chosen tab: blurred and darkened, so that its
 * name can be read on any cover. The rest of the strip is a darker band. The tab slides from one name to the next.
 */
@Composable
private fun Modifier.meltsInto(tabs: StripTabs?, places: TabPlaces?, height: Dp, end: Dp): Modifier {
    val still = rememberRelayReduceMotion() || RelayPresentation.reducedMotion
    val sharp = rememberGraphicsLayer()
    val frost = rememberGraphicsLayer()
    val shape = remember { Path() }
    val at = remember { Animatable((tabs?.selected ?: 0).toFloat()) }
    LaunchedEffect(tabs?.selected, still) {
        val to = (tabs?.selected ?: 0).toFloat()
        if (still) at.snapTo(to) else at.animateTo(to, tween(SLIDE_MS, easing = EaseOutCubic))
    }
    val blurs = blurIsDrawn && !still
    val count = tabs?.labels?.size ?: 0
    return drawWithContent {
        val top = size.height - height.toPx()
        sharp.record { this@drawWithContent.drawContent() }
        clipRect(bottom = top) { drawLayer(sharp) }
        val each = (size.width - START.toPx() - end.toPx()) / maxOf(count, 1)
        val even = START.toPx() + each * at.value
        val (left, right) = if (places == null) even to even + each else places.edges(at.value)?.let { (from, to) -> START.toPx() + from to START.toPx() + to } ?: (0f to 0f)
        if (count == 0 || right <= left) shape.reset() else shape.tab(left, right, top, top + TAB.toPx(), CORNER.toPx())
        // Around the tab, not under it: there the page's own background goes on.
        clipPath(shape, ClipOp.Difference) {
            drawRect(lerp(RelayColors.Ink, Color.Black, BAND_SHADE), Offset(0f, top), Size(size.width, size.height - top), alpha = BAND)
        }
        if (count == 0) return@drawWithContent
        clipPath(shape) {
            if (blurs) {
                val radius = MELT.toPx()
                val from = top - radius * 2
                frost.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                // From a little above the strip, so its upper edge blurs into what is really there.
                frost.record(size = IntSize(size.width.toInt(), (TAB.toPx() + radius * 4).toInt())) { translate(top = -from) { drawLayer(sharp) } }
                translate(top = from) { drawLayer(frost) }
            } else {
                drawLayer(sharp)
            }
            val shade = RelayColors.Ink.copy(alpha = if (blurs) SHADE else PLAIN_SHADE)
            drawRect(
                Brush.verticalGradient(listOf(shade.copy(alpha = 0f), shade), startY = top, endY = top + FADE.toPx()),
                Offset(0f, top),
                Size(size.width, TAB.toPx()),
            )
            // Over dark covers the tab would be as black as the band around it.
            drawRect(Color.White, Offset(0f, top), Size(size.width, TAB.toPx()), alpha = LIFT)
        }
    }
}

/** A tab that hangs from the page above it: it widens into the page at the top and is round at the bottom. */
private fun Path.tab(left: Float, right: Float, top: Float, bottom: Float, corner: Float) {
    reset()
    moveTo(left - corner, top)
    quadraticTo(left, top, left, top + corner)
    lineTo(left, bottom - corner)
    quadraticTo(left, bottom, left + corner, bottom)
    lineTo(right - corner, bottom)
    quadraticTo(right, bottom, right, bottom - corner)
    lineTo(right, top + corner)
    quadraticTo(right, top, right + corner, top)
    close()
}

private val TAB_ROW = 52.dp
private val TAB = 46.dp
private val FIELD_ROW = 52.dp
private val ICON = 48.dp
private val START = 12.dp
private val END = 4.dp
private val CORNER = 12.dp
private val MELT = 10.dp
private val FADE = 14.dp
private const val OTHERS = 0.8f
private const val SLIDE_MS = 280
private const val BAND = 0.96f
private const val BAND_SHADE = 0.7f
private const val SHADE = 0.6f
private const val LIFT = 0.08f
private const val PLAIN_SHADE = 0.86f
