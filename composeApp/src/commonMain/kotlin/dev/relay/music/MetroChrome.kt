package dev.relay.music

import androidx.compose.ui.text.TextStyle
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.asThemedTitle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.relay.music.haptics.HapticAction
import dev.relay.music.ui.RelayBackdrop
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.TintPlace

internal data class MetroSection(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
)

/**
 * Metro hub: the current section title is the menu trigger; only a 64dp slice of the next
 * section's title peeks in at the right edge. The page itself stays full width.
 */
private data class HubState(
    val title: String,
    val nextTitle: String,
    val sectionIndex: Int,
)

private const val HUB_SECTION_COUNT = 6

/**
 * One persistent hub above the pager.
 *
 * It holds the giant lowercase title with a menu chevron and a sliver of the next section's
 * title. The content swaps in place, in the direction of the section. Pushed pages have no hub:
 * the page flow draws the name of the page below at their top edge.
 */
@Composable
internal fun MetroPageHeading(
    title: String,
    nextTitle: String,
    onOpenSections: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    sectionIndex: Int = 0,
    titleMoves: Boolean = true,
) {
    val height = if (LocalLandscape.current) 48.dp else 64.dp
    val style = RelayType.SectionTitle.let {
        if (LocalLandscape.current) it.copy(fontSize = it.fontSize * 0.75f, lineHeight = it.lineHeight * 0.75f) else it
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .zIndex(1f),
    ) {
        AnimatedContent(
            targetState = HubState(
                title = title.lowercase(),
                nextTitle = nextTitle.lowercase(),
                sectionIndex = sectionIndex,
            ),
            transitionSpec = {
                if (initialState.sectionIndex == targetState.sectionIndex) {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                } else {
                    val delta = (targetState.sectionIndex - initialState.sectionIndex + HUB_SECTION_COUNT) % HUB_SECTION_COUNT
                    val direction = if (delta in 1..HUB_SECTION_COUNT / 2) 1 else -1
                    (slideInHorizontally(tween(220)) { width -> direction * width / 16 } + fadeIn(tween(140)))
                        .togetherWith(slideOutHorizontally(tween(180)) { width -> -direction * width / 16 } + fadeOut(tween(110)))
                }
            },
            label = "hub",
            modifier = Modifier.matchParentSize(),
        ) { state ->
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(end = 64.dp)
                        .padding(start = 12.dp)
                        .clickable(role = Role.Button) { onOpenSections() }
                        .semantics { contentDescription = "Open sections" },
                    verticalAlignment = Alignment.Bottom,
                ) {
                    BasicText(
                        text = state.title,
                        style = style.copy(color = RelayColors.Paper),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier
                            .weight(1f)
                            .then(if (titleMoves) Modifier.movingTitle(state.title, style.fontSize, main = true) else Modifier),
                    )
                    RelayIcon(
                        icon = RelayIcons.ChevronDown,
                        description = null,
                        tint = RelayColors.Signal,
                        size = 20.dp,
                        modifier = Modifier.padding(start = 4.dp, bottom = 7.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .width(64.dp)
                        .height(height)
                        .clipToBounds()
                        .clickable(role = Role.Button) { onNext() }
                        .semantics { contentDescription = "Go to ${state.nextTitle}" }
                        .padding(start = 8.dp),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    BasicText(
                        text = state.nextTitle,
                        style = style.copy(color = RelayColors.Muted),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
        }
    }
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
    Box(modifier = Modifier.fillMaxSize()) {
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
