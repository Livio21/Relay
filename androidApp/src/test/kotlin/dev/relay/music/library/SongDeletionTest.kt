package dev.relay.music.library

import dev.relay.music.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals

class SongDeletionTest {
    private fun file(id: String) = Track(id = id, sourceId = "local", playbackUri = id, title = id, artist = "A")
    private fun entry(playlist: Long, position: Int, id: String, source: String = "local") =
        PlaylistEntryEntity(playlistId = playlist, position = position, sourceId = source, trackId = id)

    @Test
    fun aDownloadedSongIsForgottenAsTheFileAndAsTheSourcesSong() {
        val downloads = listOf(
            OfflineDownloadEntity(sourceId = "web", trackId = "7", documentUri = "one", mimeType = "audio/mpeg", sizeBytes = 1, downloadedAtEpochMs = 1),
            OfflineDownloadEntity(sourceId = "web", trackId = "8", documentUri = "two", mimeType = "audio/mpeg", sizeBytes = 1, downloadedAtEpochMs = 1),
        )
        assertEquals(setOf(SongId("local", "one"), SongId("web", "7")), songsToForget(listOf(file("one")), downloads))
    }

    @Test
    fun nothingIsForgottenWhenNoFileWasDeleted() {
        assertEquals(emptySet(), songsToForget(emptyList(), emptyList()))
    }

    @Test
    fun playlistsCloseTheGapAndOthersAreLeftAlone() {
        val entries = listOf(entry(1, 0, "a"), entry(1, 1, "b"), entry(1, 2, "c"), entry(2, 0, "c"), entry(3, 0, "b"), entry(4, 0, "b", source = "web"))
        val left = playlistsWithout(entries, setOf(SongId("local", "b")))
        assertEquals(setOf(1L, 3L), left.keys)
        assertEquals(listOf(entry(1, 0, "a"), entry(1, 1, "c")), left[1L])
        assertEquals(emptyList(), left[3L])
    }

    @Test
    fun theMessageSaysHowManyFilesWentAndHowManyStayed() {
        assertEquals("Deleted 1 song from the phone.", deletionMessage(1, 1))
        assertEquals("Deleted 12 songs from the phone.", deletionMessage(12, 12))
        assertEquals("Deleted 3 of 5. Android wouldn't let Relay delete the others.", deletionMessage(5, 3))
        assertEquals(true, deletionMessage(5, 0).startsWith("Android wouldn't let"))
    }
}
