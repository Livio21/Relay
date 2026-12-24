package dev.relay.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.music.ui.RelayBackdrop
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.TintPlace
import dev.relay.music.ui.asThemedTitle
import kotlin.math.abs

internal data class MetroSection(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
)

/** How much of the next section's name shows at the right edge. */
private val NEXT_TITLE_PEEK = 56.dp
/** Pulling the title this far down opens the section menu whole. */
private val PULL_RANGE = 220.dp
/** Pushing the open menu up over this part of the screen closes it whole. */
private const val MENU_PUSH_RANGE = 0.6f

@Composable
internal fun titleBandHeight(): Dp = if (LocalLandscape.current) 48.dp else 64.dp

/**
 * The names of all sections on one band above the pager. The band is only ever drawn where the
 * pager is, so names and pages move together under the finger. Dragging it sideways turns the
 * page, pulling it down or tapping the name in view opens the section menu.
 *
 * [hiddenAt] is a section whose page has no heading; the band leaves upwards on the way there.
 */
@Composable
internal fun SectionTitleBand(
    pager: PagerState,
    titles: List<String>,
    menu: Pull,
    dragEnabled: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    hiddenAt: Int? = null,
    /** Says whether a section's name travels to the next page's edge. */
    titleMoves: (Int) -> Boolean = { true },
) {
    val height = titleBandHeight()
    val large = RelayType.SectionTitle
    val base = if (LocalLandscape.current) large.copy(fontSize = large.fontSize * 0.75f, lineHeight = large.lineHeight * 0.75f) else large
    val pullRange = with(LocalDensity.current) { PULL_RANGE.toPx() }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .graphicsLayer {
                if (hiddenAt == null) return@graphicsLayer
                val away = abs(pagerPageDelta(pager.currentPage % titles.size, hiddenAt) - pager.currentPageOffsetFraction)
                translationY = -size.height * (1f - away).coerceIn(0f, 1f)
                alpha = away.coerceIn(0f, 1f)
            }
            .height(height)
            .clipToBounds()
            .draggable(
                rememberDraggableState { menu.dragBy(it / pullRange) },
                Orientation.Vertical,
                onDragStopped = { speed -> menu.release(speed / pullRange) },
            )
            .scrollable(
                state = pager,
                orientation = Orientation.Horizontal,
                enabled = dragEnabled,
                reverseDirection = true,
                flingBehavior = PagerDefaults.flingBehavior(pager),
            ),
    ) {
        val block = maxWidth - NEXT_TITLE_PEEK
        // With large text the longest name still ends before the arrow.
        val style = fitWidth(titles.maxBy { it.length }, base, block - 48.dp)
        val current = pager.currentPage
        for (page in current - 1..current + 2) key(page) {
            val section = page % titles.size
            val title = titles[section].lowercase()
            val away = { (page - pager.currentPage) - pager.currentPageOffsetFraction }
            Row(
                Modifier
                    .width(block)
                    .fillMaxHeight()
                    .graphicsLayer { translationX = away() * size.width }
                    .clickable(role = Role.Button) { if (page == current) menu.settle(true) else onSelect(section) }
                    .semantics { contentDescription = if (page == current) "Open sections" else "Go to $title" }
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                BasicText(
                    text = title,
                    style = style,
                    color = { lerp(RelayColors.Paper, RelayColors.Muted, abs(away()).coerceAtMost(1f)) },
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier
                        .weight(1f)
                        .then(if (page == current && titleMoves(section)) Modifier.movingTitle(title, style.fontSize, main = true) else Modifier),
                )
                RelayIcon(
                    icon = RelayIcons.ChevronDown,
                    description = null,
                    tint = RelayColors.Signal,
                    size = 20.dp,
                    modifier = Modifier
                        .padding(start = 4.dp, end = 8.dp, bottom = 7.dp)
                        .graphicsLayer { alpha = (1f - abs(away()) * 2f).coerceAtLeast(0f) },
                )
            }
        }
    }
}

/** [style], made smaller when [text] would be wider than [width]. */
@Composable
private fun fitWidth(text: String, style: TextStyle, width: Dp): TextStyle {
    val measurer = rememberTextMeasurer()
    val room = with(LocalDensity.current) { width.toPx() }
    val taken = remember(text, style) { measurer.measure(text.lowercase(), style, softWrap = false, maxLines = 1).size.width }
    return if (taken <= room) style else style.copy(fontSize = style.fontSize * (room / taken))
}

/** A name in a list that grows into the title of the page it opens. */
@Composable
internal fun MovingName(text: String, style: TextStyle, modifier: Modifier = Modifier) =
    RelayMarqueeText(text, style, modifier.movingTitle(text, style.fontSize))

/** The title of a pushed page. It grows out of the name that was tapped to open the page. */
@Composable
internal fun PageTitle(text: String, modifier: Modifier = Modifier) {
    val title = text.asThemedTitle()
    RelayMarqueeText(
        text = title,
        style = RelayType.HeroTitle,
        modifier = modifier.fillMaxWidth().padding(bottom = 12.dp).movingTitle(title, RelayType.HeroTitle.fontSize, main = true),
    )
}

/** Full-screen, dark section chooser that comes down with [pull] and can be pushed back up. */
@Composable
internal fun MetroSectionMenu(
    pull: Pull,
    sections: List<MetroSection>,
    currentIndex: Int,
    artworkUri: String?,
    signature: String,
    onSelect: (Int) -> Unit,
) {
    val dismissInteraction = remember { MutableInteractionSource() }
    val onClose = { pull.settle(false) }
    var height by remember { mutableIntStateOf(1) }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = pull.progress
                translationY = -(1f - pull.progress) * size.height / 3f
            }
            .onSizeChanged { height = it.height.coerceAtLeast(1) }
            .draggable(
                rememberDraggableState { pull.dragBy(it / (height * MENU_PUSH_RANGE)) },
                Orientation.Vertical,
                onDragStopped = { speed -> pull.release(speed / (height * MENU_PUSH_RANGE)) },
            ),
    ) {
        RelayBackdrop(artworkUri, { TintPlace.LYRICS.strength(RelayPresentation.tintStrength) }, Modifier.matchParentSize())
        BoxWithConstraints(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            // Sideways the sections need nearly all of the height.
            val landscape = LocalLandscape.current
            val topHeight = maxHeight * (if (landscape) 0.07f else 0.30f)
            val listHeight = maxHeight * (if (landscape) 0.86f else 0.60f)
            val bottomHeight = maxHeight * (if (landscape) 0.07f else 0.10f)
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
                        if (signature.isNotBlank() && !landscape) {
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
                        .height(listHeight),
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
