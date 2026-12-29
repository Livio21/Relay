package dev.relay.music

import dev.relay.music.player.LyricsLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.music.model.TimedLyrics
import dev.relay.music.model.activeLineIndex
import dev.relay.music.model.parseLrc
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.rememberRelayReduceMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private const val OTHER_LINE_SIZE = 0.86f
private const val SUNG_OPACITY = 0.25f
private const val COMING_OPACITY = 0.45f
private const val FOLLOW_AGAIN_MS = 4_000L
/** The cover grows by this much as it fades into the lyrics page. */
private const val GHOST_SIZE = 1.38f

/** How strongly a line shows this far down the list, from 0 at its top edge to 1 at the bottom. */
internal fun edgeFade(place: Float): Float = minOf(place / 0.14f, (1f - place) / 0.2f, 1f).coerceAtLeast(0f)

/** The song's words on a page of their own, over the blurred cover. */
@Composable
internal fun LyricsPage(player: PlayerFunctions, modifier: Modifier = Modifier) {
    val track = player.track
    LaunchedEffect(track?.let(::trackKey)) { if (track != null) player.onLoadLyrics?.invoke(track) }
    PlayerLayoutScreen(player, if (LocalLandscape.current) LyricsLayout.landscape else LyricsLayout.portrait, modifier)
}

/** Where the cover travels to when the lyrics open: large and out of sight behind the words. */
@Composable
internal fun LyricsCoverSpot(player: PlayerFunctions) = BoxWithConstraints(Modifier.fillMaxSize()) {
    Box(
        Modifier
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .offset((-66).dp, (-77).dp)
            .size(maxWidth * GHOST_SIZE)
            .movingCover(player.cover, null, main = true, whole = true, opacity = 0f),
    )
}

/** The words alone, for any place that shows them. */
@Composable
internal fun Lyrics(player: PlayerFunctions, modifier: Modifier = Modifier) {
    val text = player.lyricsText
    val timed = remember(text) { parseLrc(text) }
    val style = RelayType.HeroTitle.copy(
        fontSize = lyricsTextSize().sp,
        lineHeight = (lyricsTextSize() * 1.2f).sp,
        fontWeight = FontWeight.Light,
    )
    when {
        timed != null -> TimedWords(timed, player, modifier)
        !text.isNullOrBlank() -> Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            BasicText(text, style = style.copy(fontSize = style.fontSize * OTHER_LINE_SIZE, lineHeight = style.lineHeight * OTHER_LINE_SIZE))
            // These words have no times. Looking online may find some that do.
            FetchLyricsAction(player, Modifier.fillMaxWidth().padding(top = 24.dp), "FIND SYNCED LYRICS")
        }
        else -> Column(modifier.fillMaxWidth().padding(16.dp)) {
            BasicText(player.lyricsMessage ?: "No saved lyrics for this track.", style = RelayType.Track)
            FetchLyricsAction(player, Modifier.fillMaxWidth().padding(top = 16.dp))
        }
    }
}

@Composable
private fun TimedWords(lyrics: TimedLyrics, player: PlayerFunctions, modifier: Modifier) {
    val newest by rememberUpdatedState(player)
    val current by remember(lyrics) { derivedStateOf { lyrics.activeLineIndex(newest.positionMs) } }
    val still = rememberRelayReduceMotion()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val list = rememberLazyListState(current.coerceAtLeast(0))
        var held by remember { mutableStateOf(false) }
        LaunchedEffect(list) {
            list.interactionSource.interactions.collectLatest { touch ->
                if (touch is DragInteraction.Start) held = true
                if (touch is DragInteraction.Stop || touch is DragInteraction.Cancel) {
                    delay(FOLLOW_AGAIN_MS)
                    held = false
                }
            }
        }
        LaunchedEffect(current, held) { if (!held && current >= 0) list.follow(current, still) }
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(top = if (LocalLandscape.current) maxHeight / 2 - 24.dp else maxHeight * 0.27f, bottom = maxHeight * 0.6f),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(lyrics.lines) { index, line ->
                LyricRow(
                    text = line.text.ifBlank { "♪" },
                    place = {
                        val info = list.layoutInfo
                        val item = info.visibleItemsInfo.firstOrNull { it.index == index }
                        val height = info.viewportSize.height
                        if (item == null || height == 0) 1f
                        else edgeFade((item.offset + item.size / 2f - info.viewportStartOffset) / height)
                    },
                    current = index == current,
                    sung = index < current,
                    still = still,
                    onClick = { player.onSeekTo((line.timeMs - lyrics.offsetMs).coerceAtLeast(0)) },
                )
            }
        }
    }
}

private suspend fun LazyListState.follow(index: Int, still: Boolean) {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    when {
        still -> scrollToItem(index)
        item == null -> animateScrollToItem(index)
        else -> animateScrollBy(item.offset.toFloat(), tween(500))
    }
}

@Composable
private fun LyricRow(text: String, place: () -> Float, current: Boolean, sung: Boolean, still: Boolean, onClick: () -> Unit) {
    val time = tween<Float>(if (still) 0 else 400)
    val size by animateFloatAsState(if (current) 1f else OTHER_LINE_SIZE, time, label = "size")
    val opacity by animateFloatAsState(if (current) 1f else if (sung) SUNG_OPACITY else COMING_OPACITY, time, label = "opacity")
    BasicText(
        text = text,
        style = RelayType.HeroTitle.copy(
            color = RelayColors.Paper,
            fontSize = lyricsTextSize().sp,
            lineHeight = (lyricsTextSize() * 1.2f).sp,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (LocalLyricsScale.current == null) 48.dp else 0.dp)
            .semantics { selected = current }
            .clickable(role = Role.Button, onClickLabel = "Play from this line", onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .graphicsLayer {
                scaleX = size
                scaleY = size
                alpha = opacity * place()
                transformOrigin = TransformOrigin(0f, 0.5f)
            },
    )
}

/** Sideways the lines share the height with the buttons, so they are smaller. */
@Composable
private fun lyricsTextSize(): Float = RelayPresentation.lyricsSize * (LocalLyricsScale.current ?: if (LocalLandscape.current) 0.625f else 1f)

/** How large the words are where a place has its own size for them, as a part of the chosen size. */
internal val LocalLyricsScale = staticCompositionLocalOf<Float?> { null }
