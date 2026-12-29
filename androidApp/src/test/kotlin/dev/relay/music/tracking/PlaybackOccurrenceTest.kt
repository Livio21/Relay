package dev.relay.music.tracking

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackOccurrenceTest {
    @Test
    fun explicitTransitionStartsANewOccurrenceEvenForTheSameQueueItem() {
        val occurrence = PlaybackOccurrence("local:42", 0)

        assertFalse(playbackOccurrenceChanged(occurrence, occurrence, explicitTransition = false))
        assertTrue(playbackOccurrenceChanged(occurrence, occurrence, explicitTransition = true))
        assertTrue(playbackOccurrenceChanged(occurrence, PlaybackOccurrence("local:42", 1), explicitTransition = false))
    }
}
