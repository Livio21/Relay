package dev.relay.music

import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags
import dev.relay.music.playback.PlaybackState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** What can be put back is done at once and offers an undo. */
class UndoTest {
    private val songs = List(3) { Track("$it", "local", "file:///$it", "Song $it", "Someone") }
    private var state = sampleState(songs).copy(playback = PlaybackState(queue = songs, currentIndex = 1, isPlaying = true, positionMs = 5_000))
    private val messages = RelayMessages()
    private val done = mutableListOf<String>()

    private val actions = sampleActions().copy(
        onRemoveQueueIndex = { done += "remove $it" },
        onInsertInQueue = { tracks, at -> done += "insert ${tracks.single().id} at $at" },
        onClearQueue = { done += "clear"; state = state.copy(playback = PlaybackState()) },
        onRestoreQueue = { queue, index, at, playing -> done += "restore ${queue.size} $index $at $playing" },
        onRemovePlaylistEntry = { id, index -> done += "take $index from $id" },
        onInsertPlaylistEntry = { id, index, track -> done += "put ${track.id} at $index in $id" },
        onTrackFlagsChange = { tracks, change -> done += "hidden ${tracks.size} ${change(TrackFlags()).hidden}" },
    )
    private val undoing = actions.withUndo({ state }, messages)

    private fun undo() = assertNotNull(assertNotNull(messages.line).onAction).invoke()

    @Test
    fun aClearedQueueComesBackWhereItWas() {
        undoing.onClearQueue()
        undo()
        assertEquals(listOf("clear", "restore 3 1 5000 true"), done)
    }

    @Test
    fun aSongComesBackToItsPlace() {
        undoing.onRemoveQueueIndex(2)
        undo()
        state = state.copy(playlistTracks = mapOf(7L to songs))
        undoing.onRemovePlaylistEntry(7, 0)
        undo()
        assertEquals(listOf("remove 2", "insert 2 at 2", "take 0 from 7", "put 0 at 0 in 7"), done)
    }

    @Test
    fun hidingSaysSoAndLikingDoesNot() {
        undoing.onTrackFlagsChange(songs) { it.copy(pinned = true) }
        assertNull(messages.line)
        undoing.onTrackFlagsChange(songs) { it.copy(hidden = true) }
        undo()
        assertEquals("hidden 3 false", done.last())
    }

    @Test
    fun anAppThatCannotPutItBackOnlyDoesIt() {
        actions.copy(onRestoreQueue = null).withUndo({ state }, messages).onClearQueue()
        assertNull(messages.line)
    }
}
