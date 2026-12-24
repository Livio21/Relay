package dev.relay.music

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReelMotionTest {
    private var at = 60_000L

    /** Runs for [ms]; the song's place moves [perMs] a millisecond and is told every [every] ms. */
    private fun ReelMotion.run(ms: Int, perMs: Float, every: Int, playing: Boolean): Boolean {
        var moving = true
        var place = at.toFloat()
        for (time in 16..ms step 16) {
            place += perMs * 16
            if (time % every < 16) at = place.toLong()
            moving = step(16f, at, 0.3f, playing)
        }
        return moving
    }

    @Test
    fun theReelsFollowTheSong() {
        val reels = ReelMotion()
        reels.run(1_500, 1f, 500, playing = true)
        assertEquals(1f, reels.speed, 0.05f)
        // They gather speed with the wind and settle after it, without a jump.
        var fastest = 0f
        repeat(40) {
            val before = reels.speed
            reels.run(33, 6f, 32, playing = true)
            fastest = maxOf(fastest, abs(reels.speed - before))
        }
        assertTrue(reels.speed > 4f, "wound at ${reels.speed}")
        assertTrue(fastest < 2.5f, "jumped by $fastest")
        reels.run(1_000, 0f, 5_000, playing = true)
        assertEquals(1f, reels.speed, 0.05f)
        repeat(40) { reels.run(33, -6f, 32, playing = true) }
        assertTrue(reels.speed < -4f, "wound back at ${reels.speed}")
        assertFalse(reels.run(1_500, 0f, 5_000, playing = false), "The reels didn't come to rest")
        assertEquals(0f, reels.speed)
    }

    @Test
    fun aFullReelTurnsSlowerThanAnEmptyOne() {
        val reels = ReelMotion()
        val left = reels.left
        val right = reels.right
        repeat(10) { reels.step(16f, 1_000, 0f, playing = true) }
        fun gone(from: Float, to: Float) = (from - to).mod(360f)
        assertTrue(gone(right, reels.right) > 2 * gone(left, reels.left))
    }
}
