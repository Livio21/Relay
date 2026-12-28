package dev.relay.music

import dev.relay.music.model.Track
import dev.relay.music.playback.QueueEdit
import dev.relay.music.playback.SavedPlace
import dev.relay.music.playback.appendToQueue
import dev.relay.music.playback.insertInQueue
import dev.relay.music.playback.moveInQueue
import dev.relay.music.playback.playNextInQueue
import dev.relay.music.playback.removeAllFromQueue
import dev.relay.music.playback.removeFromQueue
import dev.relay.music.playback.savedPlace
import dev.relay.music.playback.withDetailsFrom
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QueueEditsTest {
    private fun track(id: String) = Track(
        id = id,
        sourceId = "local",
        playbackUri = "content://media/$id",
        title = "Track $id",
        artist = "Artist",
    )

    private val queue = listOf("a", "b", "c", "d").map(::track)

    @Test
    fun removingBeforeTheCurrentTrackKeepsItPlaying() {
        val edit = removeFromQueue(queue, currentIndex = 2, index = 0)!!

        assertEquals(listOf("b", "c", "d"), edit.queue.map { it.id })
        assertEquals(1, edit.currentIndex)
        assertEquals(track("c"), edit.queue[edit.currentIndex])
    }

    @Test
    fun removingTheCurrentTrackAdvancesToTheNextOne() {
        val edit = removeFromQueue(queue, currentIndex = 1, index = 1)!!

        assertEquals(listOf("a", "c", "d"), edit.queue.map { it.id })
        assertEquals(track("c"), edit.queue[edit.currentIndex])
    }

    @Test
    fun removingTheLastRemainingTrackEmptiesTheQueue() {
        val edit = removeFromQueue(listOf(track("a")), currentIndex = 0, index = 0)!!

        assertTrue(edit.queue.isEmpty())
        assertTrue(edit.restartsPlayback)
        assertNull(removeFromQueue(queue, currentIndex = 0, index = 9))
    }

    @Test
    fun movingTracksKeepsTheSameTrackCurrent() {
        val moveCurrent = moveInQueue(queue, currentIndex = 1, from = 1, to = 3)!!
        assertEquals(listOf("a", "c", "d", "b"), moveCurrent.queue.map { it.id })
        assertEquals(track("b"), moveCurrent.queue[moveCurrent.currentIndex])

        val moveOverCurrent = moveInQueue(queue, currentIndex = 2, from = 0, to = 3)!!
        assertEquals(listOf("b", "c", "d", "a"), moveOverCurrent.queue.map { it.id })
        assertEquals(track("c"), moveOverCurrent.queue[moveOverCurrent.currentIndex])

        val moveUnderCurrent = moveInQueue(queue, currentIndex = 1, from = 3, to = 0)!!
        assertEquals(listOf("d", "a", "b", "c"), moveUnderCurrent.queue.map { it.id })
        assertEquals(track("b"), moveUnderCurrent.queue[moveUnderCurrent.currentIndex])

        assertNull(moveInQueue(queue, currentIndex = 0, from = 1, to = 1))
        assertNull(moveInQueue(queue, currentIndex = 0, from = 0, to = 9))
    }

    @Test
    fun playNextInsertsAfterTheCurrentTrackAndQueueAppends() {
        val next = playNextInQueue(queue, currentIndex = 1, tracks = listOf(track("x"), track("y")))
        assertEquals(listOf("a", "b", "x", "y", "c", "d"), next.queue.map { it.id })
        assertEquals(track("b"), next.queue[next.currentIndex])

        val appended = appendToQueue(queue, currentIndex = 1, tracks = listOf(track("x"), track("y")))
        assertEquals(listOf("a", "b", "c", "d", "x", "y"), appended.queue.map { it.id })
        assertEquals(1, appended.currentIndex)
    }

    @Test
    fun droppedSongsLandWhereTheyWereLetGoAndTheSongKeepsPlaying() {
        val songs = listOf(track("x"), track("y"))
        val before = insertInQueue(queue, currentIndex = 1, at = 0, tracks = songs)
        assertEquals(listOf("x", "y", "a", "b", "c", "d"), before.queue.map { it.id })
        assertEquals(track("b"), before.queue[before.currentIndex])
        val after = insertInQueue(queue, currentIndex = 1, at = 2, tracks = songs)
        assertEquals(listOf("a", "b", "x", "y", "c", "d"), after.queue.map { it.id })
        assertEquals(track("b"), after.queue[after.currentIndex])
        assertEquals("y", insertInQueue(queue, currentIndex = 1, at = 99, tracks = songs).queue.last().id)
        assertEquals(0, insertInQueue(emptyList(), -1, 0, songs).currentIndex)
    }

    @Test
    fun queueingIntoAnEmptyQueueStartsPlayback() {
        assertEquals(QueueOf("x", 0), playNextInQueue(emptyList(), -1, listOf(track("x"))).let { QueueOf(it.queue.single().id, it.currentIndex) })
        assertEquals(QueueOf("x", 0), appendToQueue(emptyList(), -1, listOf(track("x"))).let { QueueOf(it.queue.single().id, it.currentIndex) })
    }

    private data class QueueOf(val id: String, val index: Int)

    @Test
    fun deletedSongsLeaveTheQueueAndTheNextOneTakesOver() {
        val keys = setOf("a", "c").mapTo(mutableSetOf()) { trackKey(track(it)) }

        assertEquals(QueueEdit(listOf(track("b"), track("d")), 0), removeAllFromQueue(queue, 1, keys))
        assertEquals(QueueEdit(listOf(track("b"), track("d")), 1), removeAllFromQueue(queue, 2, keys))
        assertEquals(QueueEdit(emptyList(), -1), removeAllFromQueue(queue, 2, queue.mapTo(mutableSetOf(), ::trackKey)))
        assertNull(removeAllFromQueue(queue, 1, setOf("other")))
    }

    @Test
    fun newDetailsNeverChangeWhereASongPlaysFrom() {
        val edited = track("b").copy(title = "New name", playbackUri = "elsewhere")

        assertEquals(track("b").copy(title = "New name"), queue.withDetailsFrom(listOf(edited))[1])
        assertEquals(queue[0], queue.withDetailsFrom(listOf(edited))[0])
    }

    @Test
    fun theLastSongComesBackWhereItWasLeft() {
        assertEquals(SavedPlace(queue, 2, 42_000), savedPlace(listOf("a", "b", "c", "d"), 2, 42_000, ::track))
        assertNull(savedPlace(listOf("a"), 0, 5_000) { null })
    }

    @Test
    fun theNextSongTakesThePlaceOfALastOneThatIsGone() {
        assertEquals(
            SavedPlace(listOf(track("b"), track("d")), 1, 0),
            savedPlace(listOf("a", "b", "c", "d"), 2, 42_000) { id -> track(id).takeIf { id !in setOf("a", "c") } },
        )
        assertEquals(1, savedPlace(listOf("a", "b", "c"), 2, 9) { id -> track(id).takeIf { id != "c" } }!!.currentIndex)
    }
}
