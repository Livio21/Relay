package dev.relay.music

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.roundToInt
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import dev.relay.music.haptics.HapticAction
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayType

internal data class MetroSection(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
)

/**
 * Page shell for the pivot. The hub lives inside the page, so its title, sliver and content
 * travel in the same horizontal swipe. The page content runs the full height beneath the hub;
 * the hub overlays it and blurs a snapshot of the live pixels passing under it (no duplicated
 * artwork). Below Android 12 the blur is a no-op and the ink scrim still keeps the title legible.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun RelayPageScaffold(
    showHeader: Boolean,
    showRule: Boolean,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    if (!showHeader) {
        Box(modifier.fillMaxSize()) { content() }
        return
    }
    val snapshot = rememberGraphicsLayer()
    Box(modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    snapshot.record { this@drawWithContent.drawContent() }
                    drawLayer(snapshot)
                }
                .padding(top = 65.dp),
        ) { content() }
        Column(modifier = Modifier.align(Alignment.TopStart).fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth().height(64.dp).clipToBounds()) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .blur(22.dp)
                        .drawBehind { drawLayer(snapshot) },
                )
                Box(
                    modifier = Modifier.matchParentSize().background(
                        Brush.verticalGradient(
                            0f to RelayColors.Ink.copy(alpha = 0.78f),
                            0.7f to RelayColors.Ink.copy(alpha = 0.64f),
                            1f to RelayColors.Ink.copy(alpha = 0.56f),
                        ),
                    ),
                )
                header()
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(if (showRule) RelayColors.Line else Color.Transparent),
            )
        }
    }
}

private const val TITLE_BLOCK_FRACTION = 0.82f
private const val TITLE_EDGE_MARGIN_DP = 20

/**
 * The titles are one continuous band, wider than the screen: all six section titles sit in
 * one Row (three cycles, so it can wrap) and the band is translated from the pager's
 * fractional offset. At rest the current title starts 20 dp from the left and the next
 * section's **own** title peeks in at the right edge — there is no copied next-title sliver.
 * The band scrolls at 0.82x the pager, so it lags the content by 18% (a subtle parallax).
 *
 * Tapping the current title opens the sections menu; tapping a peeking title goes straight
 * to that section. Dragging down opens the menu (same gesture as before). Horizontal drags
 * are not consumed, so the pager underneath still swipes.
 */
@Composable
internal fun PanoramaTitles(
    pagerState: PagerState,
    titles: List<String>,
    activeIndex: Int,
    onOpenSections: () -> Unit,
    onSelectSection: (Int) -> Unit,
    onPullDown: (Float) -> Unit,
    onPullEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = titles.size
    if (count == 0) return
    val dragRangePx = with(LocalDensity.current) { 220.dp.toPx() }
    val pullDown by rememberUpdatedState(onPullDown)
    val pullEnd by rememberUpdatedState(onPullEnd)
    val scope = rememberCoroutineScope()
    // The band overlays the pager, so horizontal drags start on the band must be forwarded
    // to the pager explicitly (otherwise a drag would read as a click on the title block).
    val bandDrag = rememberDraggableState { delta ->
        pagerState.dispatchRawDelta(-delta)
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clipToBounds()
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        pullDown(dragAmount / dragRangePx)
                    },
                    onDragEnd = { pullEnd() },
                    onDragCancel = { pullEnd() },
                )
            }
            .draggable(
                state = bandDrag,
                orientation = Orientation.Horizontal,
                onDragStopped = { velocity ->
                    val page = pagerState.currentPage
                    val fraction = pagerState.currentPageOffsetFraction
                    val target = when {
                        velocity < -300f -> page + 1
                        velocity > 300f -> if (fraction < 0f) page - 1 else page
                        fraction >= 0.5f -> page + 1
                        fraction <= -0.5f -> page - 1
                        else -> page
                    }
                    pagerState.animateScrollToPage(target)
                },
            ),
        contentAlignment = Alignment.TopStart,
    ) {
        val blockWidth = maxWidth * TITLE_BLOCK_FRACTION
        // Do the modulo in Int first: the pager index is huge, and Int + Float would lose the
        // low bits (1073741820f rounds to 1073741824, shifting the band by four sections).
        var pos = (pagerState.currentPage % count) + pagerState.currentPageOffsetFraction
        if (pos < 0f) pos += count
        if (pos >= count) pos -= count
        val shiftPx = with(LocalDensity.current) { blockWidth.toPx() } * (count + pos)
        // requiredWidth would center the oversized Row inside the coerced bounds; measure the
        // band with unbounded width and place it at x = 0 instead.
        Layout(
            content = {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .graphicsLayer { translationX = -shiftPx },
                ) {
                    repeat(count * 3) { index ->
                val section = index % count
                val isActive = section == activeIndex
                Box(
                    modifier = Modifier
                        .width(blockWidth)
                        .fillMaxHeight()
                        .semantics {
                            contentDescription = if (isActive) {
                                "Open sections"
                            } else {
                                "Go to ${titles[section].lowercase()}"
                            }
                        }
                        .clickable(role = Role.Button) {
                            if (isActive) onOpenSections() else onSelectSection(section)
                        },
                ) {
                    BasicText(
                        text = titles[section].lowercase(),
                        style = RelayType.SectionTitle.copy(
                            color = if (isActive) RelayColors.Paper else RelayColors.Muted,
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = TITLE_EDGE_MARGIN_DP.dp),
                    )
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { measurables, constraints ->
            val band = measurables.first().measure(
                Constraints(maxWidth = Int.MAX_VALUE, maxHeight = constraints.maxHeight),
            )
            layout(constraints.maxWidth, constraints.maxHeight) {
                band.placeRelative(0, 0)
            }
        }
    }
}

/** Page-type hub: back arrow plus the parent section title. */
@Composable
internal fun PageHubOverlay(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().height(64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RelayIconButton(
            icon = RelayIcons.Back,
            description = "Back",
            onClick = onBack,
            modifier = Modifier.padding(start = 4.dp),
        )
        BasicText(
            text = title.lowercase(),
            style = RelayType.SectionTitle.copy(color = RelayColors.Paper),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
    }
}

/** Full-screen, dark section chooser. The host owns the overlay; no pack-provided UI. */
@Composable
internal fun MetroSectionMenu(
    sections: List<MetroSection>,
    currentIndex: Int,
    artworkUri: String?,
    signature: String,
    onSelect: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val dismissInteraction = remember { MutableInteractionSource() }
    Box(modifier = Modifier.fillMaxSize().background(RelayColors.Ink)) {
        if (artworkUri != null) {
            AsyncImage(
                model = artworkUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().blur(18.dp).alpha(0.78f),
            )
        }
        Box(
            modifier = Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0f to RelayColors.Ink.copy(alpha = 0.04f),
                    0.55f to RelayColors.Ink.copy(alpha = 0.22f),
                    1f to RelayColors.Ink.copy(alpha = 0.58f),
                ),
            ),
        )
        BoxWithConstraints(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            val topHeight = maxHeight * 0.30f
            val listHeight = maxHeight * 0.60f
            val bottomHeight = maxHeight * 0.10f
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topHeight)
                        .clickable(
                            interactionSource = dismissInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = onClose,
                        )
                        .semantics { contentDescription = "Close sections menu" },
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        if (signature.isNotBlank()) {
                            BasicText(
                                text = signature,
                                style = RelayType.SectionTitle.copy(
                                    fontSize = 32.sp,
                                    lineHeight = 34.sp,
                                    fontWeight = FontWeight.Light,
                                    fontStyle = FontStyle.Italic,
                                    color = RelayColors.Paper.copy(alpha = 0.62f),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Clip,
                                modifier = Modifier.padding(bottom = 16.dp),
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(listHeight)
                        .drawBehind {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.08f to RelayColors.Ink.copy(alpha = 0.80f),
                                    0.92f to RelayColors.Ink.copy(alpha = 0.80f),
                                    1f to Color.Transparent,
                                ),
                            )
                        },
                ) {
                    sections.forEachIndexed { index, section ->
                        val isCurrent = index == currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clickable(role = Role.Button) { onSelect(index) }
                                .padding(horizontal = 24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RelayIcon(
                                icon = section.icon,
                                description = null,
                                tint = if (isCurrent) RelayColors.Signal else RelayColors.Paper,
                                size = 24.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                BasicText(
                                    text = section.title.lowercase(),
                                    style = RelayType.SectionTitle.copy(
                                        fontSize = 28.sp,
                                        lineHeight = 30.sp,
                                        color = if (isCurrent) RelayColors.Signal else RelayColors.Paper,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
                                )
                                BasicText(
                                    text = section.subtitle,
                                    style = RelayType.Kicker.copy(fontSize = 8.sp),
                                )
                            }
                            RelayIcon(
                                icon = RelayIcons.ChevronRight,
                                description = null,
                                tint = if (isCurrent) RelayColors.Signal else RelayColors.Muted,
                                size = 20.dp,
                            )
                        }
                        if (index != sections.lastIndex) Rule()
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(bottomHeight)
                        .clickable(
                            interactionSource = dismissInteraction,
                            indication = null,
                            role = Role.Button,
                            onClick = onClose,
                        )
                        .semantics { contentDescription = "Close sections menu" },
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    RoseTattoo(
                        Modifier
                            .padding(end = 24.dp, top = 8.dp, bottom = 4.dp)
                            .fillMaxHeight()
                            .aspectRatio(1f)
                            .alpha(0.55f),
                    )
                }
            }
        }
    }
}



@Composable
internal expect fun RoseTattoo(modifier: Modifier)
