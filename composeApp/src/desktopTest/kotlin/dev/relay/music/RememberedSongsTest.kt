package dev.relay.music

import dev.relay.music.library.RememberedSongs
import dev.relay.music.library.addedAt
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import okio.FileSystem
import okio.Path.Companion.toOkioPath

class RememberedSongsTest {
    private val folder = Files.createTempDirectory("relay-songs").toFile()
    private val file = folder.resolve("kept/songs.json").toOkioPath()

    @AfterTest
    fun clear() { folder.deleteRecursively() }

    private fun fresh() = RememberedSongs(FileSystem.SYSTEM, file)

    @Test
    fun songsAreThereAtTheNextStartButOnlyForTheirFolder() {
        val songs = sampleTracks.map { it.copy(addedAtEpochMs = 5) }
        fresh().keep("music", songs)
        assertEquals(songs.associateBy { it.id }, fresh().songs("music"))
        assertEquals(emptyMap(), fresh().songs("other"))
    }

    @Test
    fun aDamagedFileMeansReadingTheLibraryAgain() {
        fresh().keep("music", sampleTracks)
        file.toFile().writeText("{\"folder\":\"mus")
        assertEquals(emptyMap(), fresh().songs("music"))
        fresh().keep("music", sampleTracks)
        assertEquals(3, fresh().songs("music").size)
    }

    @Test
    fun onlySongsThatTurnUpLaterAreNewNow() {
        assertEquals(7, addedAt(known = false, before = null, fileDateMs = 7, firstTime = true, nowMs = 100))
        assertEquals(100, addedAt(known = false, before = null, fileDateMs = 7, firstTime = false, nowMs = 100))
        assertEquals(3, addedAt(known = true, before = 3, fileDateMs = 7, firstTime = false, nowMs = 100))
        assertNull(addedAt(known = true, before = null, fileDateMs = 0, firstTime = false, nowMs = 100))
    }
}
