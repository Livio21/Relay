package dev.relay.music

import dev.relay.music.ui.roomToAsk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoverBrightnessTest {
    /** The screen is asked for a few amounts on the way, never for less than the light needs. */
    @Test
    fun theScreenIsAskedInSmallSteps() {
        val way = (0..100).map { 1f + 0.6f * it / 100f }
        val asked = way.map(::roomToAsk)
        assertTrue(way.zip(asked).all { (needs, gets) -> gets >= needs - 0.002f })
        assertEquals(1f, asked.first())
        assertEquals(1.6f, asked.last(), 0.001f)
        assertEquals(7, asked.distinct().size)
        assertTrue(asked.zipWithNext().all { (one, next) -> next - one < 0.11f })
    }
}
