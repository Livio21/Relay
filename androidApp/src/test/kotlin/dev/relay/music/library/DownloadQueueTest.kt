package dev.relay.music.library

import dev.relay.music.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DownloadQueueTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val queue = DownloadQueue(scope)
    private val ends = mutableListOf<DownloadEnd>().also { list -> scope.launch { queue.ends.collect(list::add) } }
    private val gates = mutableMapOf<String, CompletableDeferred<Unit>>()

    private fun song(id: String) = Track(id = id, sourceId = "extension:x:y", playbackUri = "", title = "Song $id", artist = "Artist")

    private fun add(id: String) = queue.add(song(id)) { progress ->
        progress(1, 2)
        gates.getOrPut(id) { CompletableDeferred() }.await()
    }

    private val line get() = queue.songs.value.map { it.trackId to it.waiting }

    @Test
    fun songsWaitTheirTurn() {
        assertTrue(add("a"))
        assertTrue(add("b"))
        assertFalse(add("b"))
        assertEquals(listOf("a" to false, "b" to true), line)
        assertEquals(0.5f, queue.songs.value.first().fraction)

        gates.getValue("a").complete(Unit)
        assertEquals(listOf("b" to false), line)
        gates.getValue("b").complete(Unit)
        assertEquals(emptyList(), line)
        assertEquals(listOf("Song a" to 1, "Song b" to 0), ends.map { it.title to it.left })
    }

    @Test
    fun aFailedSongDoesNotHoldUpTheRest() {
        add("a")
        add("b")
        gates.getValue("a").completeExceptionally(IllegalStateException("No connection."))
        assertEquals("No connection.", ends.single().error)
        assertEquals(listOf("b" to false), line)
    }

    @Test
    fun aRunningOrWaitingSongCanBeCancelled() {
        add("a")
        add("b")
        add("c")
        assertTrue(queue.cancel(song("b")))
        assertEquals(listOf("a" to false, "c" to true), line)
        assertTrue(queue.cancel(song("a")))
        assertEquals(listOf("c" to false), line)
        assertFalse(queue.cancel(song("a")))
        assertTrue(ends.isEmpty())
        assertTrue(add("a"))
    }
}
