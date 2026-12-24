package dev.relay.music

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

class PullTest {
    private fun pull(open: Boolean = false) = Pull(open, still = true, CoroutineScope(Dispatchers.Unconfined))

    @Test
    fun aShortPullFallsBackAndALongOneGoesOn() {
        assertFalse(pullTarget(open = false, progress = 0.3f, speed = 0f))
        assertTrue(pullTarget(open = false, progress = 0.4f, speed = 0f))
        assertTrue(pullTarget(open = true, progress = 0.7f, speed = 0f))
        assertFalse(pullTarget(open = true, progress = 0.6f, speed = 0f))
    }

    @Test
    fun aFlickDecidesOnItsOwn() {
        assertTrue(pullTarget(open = false, progress = 0.1f, speed = 3f))
        assertFalse(pullTarget(open = true, progress = 0.9f, speed = -3f))
    }

    @Test
    fun itFollowsTheFingerAndStaysInItsRange() {
        val menu = pull()
        assertFalse(menu.shown)
        menu.dragBy(0.2f)
        assertEquals(0.2f, menu.progress)
        assertTrue(menu.shown)
        // Pulled, but not open until the finger lets go: back still belongs to the page.
        assertFalse(menu.open)
        menu.dragBy(5f)
        assertEquals(1f, menu.progress)
        assertTrue(menu.release(0f))
        assertTrue(menu.open)
        menu.dragBy(-5f)
        assertEquals(0f, menu.progress)
        assertFalse(menu.release(0f))
        assertFalse(menu.shown)
    }

    @Test
    fun aPullThatWasInterruptedCanStillBeSettled() {
        val menu = pull()
        menu.dragBy(0.5f)
        menu.settle(false)
        assertEquals(0f, menu.progress)
        menu.settle(true)
        assertEquals(1f, menu.progress)
    }
}
