package dev.relay.music

import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals

class PlaylistViewTest {
    private fun song(id: String, title: String) = Track(id, "local", "", title, "Artist")

    @Test
    fun sortingAPlaylistKeepsEachSongsOwnPlace() {
        val songs = listOf(song("1", "Sea"), song("2", "Air"), song("1", "Sea"))
        assertEquals(listOf(0, 1, 2), sortedPlaylistEntries(songs, null).map { it.index })
        assertEquals(listOf(1, 0, 2), sortedPlaylistEntries(songs, LibrarySort.TITLE).map { it.index })
    }

    @Test
    fun playlistsAreFoundWithoutAccentsAndSorted() {
        val lists = listOf(Playlist(1, "Verë", trackCount = 2), Playlist(2, "autumn", trackCount = 9))
        assertEquals(listOf(1L, 2L), playlistsView(lists, "", PlaylistSort.OWN).map { it.id })
        assertEquals(listOf(2L, 1L), playlistsView(lists, "", PlaylistSort.NAME).map { it.id })
        assertEquals(listOf(2L, 1L), playlistsView(lists, "", PlaylistSort.SONGS).map { it.id })
        assertEquals(listOf(1L), playlistsView(lists, "vere", PlaylistSort.OWN).map { it.id })
    }
}
