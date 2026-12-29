package dev.relay.music.playback

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayCounterTest {
    private val plays = PlayCounter()

    @Test
    fun pausingAndGoingOnIsOnePlay() {
        plays.songIs("a", startsOver = false)
        assertTrue(plays.heard())
        assertFalse(plays.heard())
    }

    @Test
    fun everySongAndEveryRepeatCounts() {
        plays.songIs("a", startsOver = true)
        assertTrue(plays.heard())
        plays.songIs("a", startsOver = true)
        assertTrue(plays.heard())
        plays.songIs("b", startsOver = true)
        assertTrue(plays.heard())
    }

    @Test
    fun shufflingOrNewDetailsAroundTheSongDoNotCountAgain() {
        plays.songIs("a", startsOver = true)
        assertTrue(plays.heard())
        plays.songIs("a", startsOver = false)
        assertFalse(plays.heard())
        plays.songIs("b", startsOver = false)
        assertTrue(plays.heard())
    }

    @Test
    fun nothingPlayingIsNothingHeard() {
        assertFalse(plays.heard())
        plays.songIs(null, startsOver = true)
        assertFalse(plays.heard())
    }
}
