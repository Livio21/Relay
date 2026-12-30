package dev.relay.music.playback

import dev.relay.music.model.Track
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SameInSessionTest {
    private val left = Track(id = "1", sourceId = "local", playbackUri = "content://1", title = "Song", artist = "Artist")

    /** Otherwise the whole queue is handed to the player again each time the app opens. */
    @Test
    fun whatOnlyTheLibraryKnowsIsNoChange() {
        assertTrue(left.copy(addedAtEpochMs = 5, trackNumber = 2, discNumber = 1, sourceRevision = "9:9").sameInSession(left))
    }

    @Test
    fun whatThePlayerShowsIsAChange() {
        assertFalse(left.copy(title = "Other").sameInSession(left))
        assertFalse(left.copy(artworkUri = "file:///cover").sameInSession(left))
        assertFalse(left.copy(artworkHue = 20).sameInSession(left))
    }
}
