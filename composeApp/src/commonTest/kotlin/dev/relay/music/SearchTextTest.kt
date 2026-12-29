package dev.relay.music

import dev.relay.music.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchTextTest {
    @Test
    fun accentsAndCaseDoNotMatter() {
        assertTrue(Search("celesi").matches("Çelësi"))
        assertTrue(Search("ÇELËSI").matches("celesi i artë"))
        assertTrue(Search("bjork").matches("Björk"))
        assertTrue(Search("sigur ros").matches("Sigur Rós"))
        // The same letters written as a plain letter and a mark after it.
        assertTrue(Search("çelësi").matches("C\u0327ele\u0308si"))
        assertFalse(Search("celesi").matches("Dera", null))
    }

    @Test
    fun otherAlphabetsAreLeftAlone() {
        assertTrue(Search("кино").matches("Кино"))
        assertEquals("東京", searchText("東京"))
    }

    @Test
    fun anEmptySearchKeepsEverything() = assertTrue(Search("  ").matches(null))

    @Test
    fun theLibraryAndPlaylistsUseIt() {
        val song = Track(id = "1", sourceId = "local", playbackUri = "file:///1", title = "Çelësi", artist = "Elina Duni", album = "Partir")
        assertEquals(listOf(song), libraryView(listOf(song), emptyMap(), query = "celesi"))
        assertEquals(1, filteredPlaylistEntries(listOf(song), "celesi").size)
        assertEquals(1, filterAlbums(albumGroups(listOf(song.copy(album = "Këngë"))), "kenge").size)
        assertEquals(1, filterArtists(artistGroups(listOf(song.copy(artist = "Sigur Rós"))), "ros").size)
    }
}
