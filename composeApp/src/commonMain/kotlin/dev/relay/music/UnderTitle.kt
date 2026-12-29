package dev.relay.music

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

/** How much of the screen above a page belongs to its title. What scrolls may go on there, blurred. */
internal val LocalTitleRoom = staticCompositionLocalOf { 0.dp }

/**
 * A page below its title in the top [height]. The page starts under the title as ever; a list in it that
 * uses [underTitle] reaches up behind the title, where it is blurred the way the cover is on now playing.
 */
@Composable
internal fun BehindTitle(height: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Box(modifier.fillMaxSize().frostedTop(height)) {
        Box(Modifier.fillMaxSize().padding(top = height)) {
            CompositionLocalProvider(LocalTitleRoom provides height, content = content)
        }
    }

/** While [something] stays in place above a list, the list never reaches the title. */
@Composable
internal fun Below(something: Boolean, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalTitleRoom provides if (something) 0.dp else LocalTitleRoom.current, content = content)

/** What stands above the rows of a list and scrolls away with them, such as an album's cover and name. */
internal val LocalListHeader = staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/** Lets a list at the top of its page reach up behind the title. Its first row still starts below it: see [pageRoom]. */
@Composable
internal fun Modifier.underTitle(): Modifier {
    val room = LocalTitleRoom.current
    if (room <= 0.dp) return this
    return layout { measurable, constraints ->
        val extra = room.roundToPx()
        val item = measurable.measure(constraints.offset(vertical = extra))
        layout(item.width, constraints.constrainHeight(item.height - extra)) { item.place(0, -extra) }
    }
}

/** What a lazy list keeps clear at its ends: the title above it and the strip of tabs below it. */
@Composable
internal fun pageRoom(bottom: Dp = LocalStripRoom.current): PaddingValues = PaddingValues(top = LocalTitleRoom.current, bottom = bottom)

/** The scrolling of a whole page, from behind its title to behind its strip. */
@Composable
internal fun Modifier.pageScroll(state: ScrollState = rememberScrollState()): Modifier =
    fillMaxSize().underTitle().verticalScroll(state).padding(pageRoom())
