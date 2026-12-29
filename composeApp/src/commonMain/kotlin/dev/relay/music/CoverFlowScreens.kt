package dev.relay.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.relay.music.model.Track
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayMarqueeText
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.asThemedTitle
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch

/**
 * Sideways browsing: covers stand in a row, angled away from the one facing you, with a reflection
 * underneath. A tap on a cover at the side brings it to the middle, the middle one plays.
 */
@Composable
internal fun CoverFlow(
    tracks: List<Track>,
    selectedIndex: Int,
    onPlay: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (tracks.isEmpty()) {
            BasicText("Nothing to browse yet.", style = RelayType.Metadata, modifier = Modifier.align(Alignment.Center))
        } else {
            val availableWidth = maxWidth
            val coverSize = minOf((maxHeight - NAMES_HEIGHT) / (1f + REFLECTION_FRACTION / 2), availableWidth * 0.42f)
            val state = rememberPagerState(initialPage = selectedIndex.coerceIn(0, tracks.lastIndex)) { tracks.size }
            val scope = rememberCoroutineScope()
            // Follow the player when the track changes underneath us, but never fight a drag.
            // Keyed on the list too: it swaps from library to queue once the session connects.
            LaunchedEffect(selectedIndex, tracks) {
                if (selectedIndex in tracks.indices && !state.isScrollInProgress) state.animateScrollToPage(selectedIndex)
            }
            HorizontalPager(
                state = state,
                pageSize = PageSize.Fixed(coverSize),
                contentPadding = PaddingValues(horizontal = (availableWidth - coverSize) / 2),
                // Negative spacing is what makes neighbours tuck behind the centre cover.
                pageSpacing = -(coverSize * 0.3f),
                beyondViewportPageCount = 3,
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                CoverFlowItem(
                    track = tracks[page],
                    offset = (page - state.currentPage) - state.currentPageOffsetFraction,
                    size = coverSize,
                    onClick = {
                        if (page == state.currentPage) onPlay(page) else scope.launch { state.animateScrollToPage(page) }
                    },
                )
            }
            val shown = tracks[state.currentPage.coerceIn(0, tracks.lastIndex)].resolveEffectiveMetadata().display
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 64.dp).padding(bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                RelayMarqueeText(shown.title.asThemedTitle(), RelayType.HeroTitle.copy(fontSize = 28.sp, lineHeight = 34.sp, textAlign = TextAlign.Center))
                RelayMarqueeText(shown.artist, RelayType.HeroArtist.copy(fontSize = 18.sp, lineHeight = 24.sp, textAlign = TextAlign.Center))
            }
        }
        RelayIconButton(RelayIcons.Back, "Back to the player", onClick = onBack, tint = RelayColors.Signal, modifier = Modifier.padding(8.dp))
    }
}

@Composable
private fun CoverFlowItem(track: Track, offset: Float, size: Dp, onClick: () -> Unit) {
    val distance = offset.absoluteValue.coerceAtMost(MAX_TURN_DISTANCE)
    val settled = 1f - distance / MAX_TURN_DISTANCE
    Column(
        modifier = Modifier
            .padding(top = 12.dp)
            .size(width = size, height = size * (1f + REFLECTION_FRACTION))
            // The centre cover must draw over the ones tucked behind it.
            .zIndex(settled)
            .graphicsLayer {
                // Without a near camera the rotation reads as a flat squash, not a turn.
                cameraDistance = 14f * this.density
                rotationY = -offset.coerceIn(-MAX_TURN_DISTANCE, MAX_TURN_DISTANCE) * TURN_DEGREES
                val scale = MIN_SCALE + (1f - MIN_SCALE) * settled
                scaleX = scale
                scaleY = scale
            }
            .semantics { contentDescription = "${if (distance < 0.5f) "Play" else "Show"} ${track.title}" }
            .clickable(interactionSource = null, indication = COVER_REACTION.copy(still = rememberRelayReduceMotion()), role = Role.Button, onClick = onClick),
    ) {
        RelayCover(track.artworkUri, Modifier.size(size), whole = true, emptyLabel = "NO ARTWORK")
        // The cover upside down against its own lower edge, fading out downwards.
        Box(
            Modifier
                .size(width = size, height = size * REFLECTION_FRACTION)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.4f), Color.Transparent)), blendMode = BlendMode.DstIn)
                }
                .clipToBounds(),
        ) {
            RelayCover(
                track.artworkUri,
                Modifier.wrapContentHeight(Alignment.Top, unbounded = true).fillMaxWidth().height(size).graphicsLayer { scaleY = -1f },
                whole = true,
            )
        }
    }
}

private val NAMES_HEIGHT = 84.dp
private const val REFLECTION_FRACTION = 0.34f
private const val TURN_DEGREES = 52f
private const val MAX_TURN_DISTANCE = 2.2f
private const val MIN_SCALE = 0.68f
