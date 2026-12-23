package dev.relay.music

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PageFlowTest {
    private val library = RelayDestination(LIBRARY_VIEW)
    private val album = RelayDestination(LIBRARY_VIEW, albumKey = "album")
    private val playing = album.copy(playerFrom = PlayerEntry.SONG)

    private fun flow(vararg pages: RelayDestination) = PageFlow(pages.lastIndex, CoroutineScope(Job())).apply { shown = pages.toList() }

    @Test
    fun aValueFollowsTheFingerBetweenTwoPages() {
        val flow = flow(library, album)
        flow.grab()
        flow.dragBy(0.25f, top = 1, ahead = null)
        assertEquals(0.75f, flow.position)
        assertEquals(17.5f, flow.blend { if (it == 0) 10f else 20f })
        // The first page is the end of the strip.
        flow.dragBy(3f, top = 1, ahead = null)
        assertEquals(0f, flow.position)
    }

    @Test
    fun aSwipeGoesOnOnlyWhereAPageIsWaiting() {
        val flow = flow(library, playing)
        flow.dragBy(-0.5f, top = 1, ahead = null)
        assertEquals(1f, flow.position)
        val lyrics = playing.copy(lyricsOpen = true)
        flow.dragBy(-0.5f, top = 1, ahead = lyrics)
        assertEquals(1.5f, flow.position)
        assertEquals(listOf(lyrics), flow.beyond)
    }

    @Test
    fun withReducedMotionAPageOpensAtOnce() {
        val flow = flow(library)
        flow.follow(listOf(library), listOf(library, album), still = true)
        assertEquals(1f, flow.position)
        assertFalse(flow.moving)
    }

    @Test
    fun onlyThePlayerGrowsOutOfTheSmallPlayer() {
        val rising = library.copy(playerFrom = PlayerEntry.SMALL_PLAYER)
        assertTrue(flow(library, rising).apply { dragBy(0.5f, 1, null) }.rising)
        assertFalse(flow(library, album).apply { dragBy(0.5f, 1, null) }.rising)
        // Lyrics opened from that player slide in from the side.
        assertFalse(flow(library, rising, rising.copy(lyricsOpen = true)).apply { dragBy(0.5f, 2, null) }.rising)
    }
}
