package dev.relay.music

import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags
import kotlin.test.Test
import kotlin.test.assertEquals

class LibraryViewTest {
    private fun track(id: String, title: String, artist: String, album: String? = null) = Track(
        id = id,
        sourceId = "local",
        playbackUri = "content://media/$id",
        title = title,
        artist = artist,
        album = album,
    )

    private val library = listOf(
        track("1", "Wideband", "Relay Demo", "Samples"),
        track("2", "Night Transfer", "aurora", "Bside"),
        track("3", "Signal Test", "Relay Demo", null),
        track("4", "Hidden Track", "Ghost", "Ghosts"),
    )

    private val flags = mapOf(
        trackKey(library[3]) to TrackFlags(hidden = true),
        trackKey(library[2]) to TrackFlags(pinned = true),
    )

    @Test
    fun hidesHiddenTracksAndKeepsPinnedFirst() {
        val view = libraryView(library, flags)

        assertEquals(listOf("Signal Test", "Night Transfer", "Wideband"), view.map { it.title })
    }

    @Test
    fun searchMatchesTitleArtistAndAlbumCaseInsensitively() {
        assertEquals(listOf("Night Transfer"), libraryView(library, flags, query = "AURORA").map { it.title })
        assertEquals(listOf("Wideband"), libraryView(library, flags, query = "samples").map { it.title })
        assertEquals(listOf("Signal Test"), libraryView(library, flags, query = "signal").map { it.title })
        assertEquals(emptyList(), libraryView(library, flags, query = "nothing here").map { it.title })
        // A hidden track stays hidden even when it matches.
        assertEquals(emptyList(), libraryView(library, flags, query = "ghost").map { it.title })
    }

    @Test
    fun likedTracksKeepOnlyFavoritesInLibraryOrder() {
        val favorites = setOf(trackKey(library[0]), trackKey(library[2]))

        assertEquals(
            listOf("Signal Test", "Wideband"),
            likedTracks(libraryView(library, flags), favorites).map { it.title },
        )
        assertEquals(emptyList(), likedTracks(libraryView(library, flags), emptySet()))
    }

    @Test
    fun playlistSearchMatchesAndPreservesOriginalIndexes() {
        val entries = filteredPlaylistEntries(library, "relay")
        assertEquals(listOf(0, 2), entries.map { it.index })
        assertEquals(listOf("Wideband", "Signal Test"), entries.map { it.value.title })
        assertEquals(emptyList(), filteredPlaylistEntries(library, "missing"))
    }

    @Test
    fun excludesArchivedTracksEvenWhenTheyMatch() {
        val archivedFlags = flags + (trackKey(library[0]) to TrackFlags(archived = true))

        assertEquals(
            listOf("Signal Test", "Night Transfer"),
            libraryView(library, archivedFlags).map { it.title },
        )
        assertEquals(
            emptyList(),
            libraryView(library, archivedFlags, query = "wideband").map { it.title },
        )
    }

    @Test
    fun sortsByTheChosenFieldWithBlanksLast() {
        val noFlags = emptyMap<String, TrackFlags>()
        val visible = library.dropLast(1)

        assertEquals(
            listOf("Night Transfer", "Signal Test", "Wideband"),
            libraryView(visible, noFlags, sort = LibrarySort.TITLE).map { it.title },
        )
        assertEquals(
            listOf("aurora", "Relay Demo", "Relay Demo"),
            libraryView(visible, noFlags, sort = LibrarySort.ARTIST).map { it.artist },
        )
        assertEquals(
            listOf("Bside", "Samples", null),
            libraryView(visible, noFlags, sort = LibrarySort.ALBUM).map { it.album },
        )
    }

    @Test
    fun recentlyAddedStartsWithTheNewestAndLeavesOutUnknownDates() {
        val songs = listOf(library[0].copy(addedAtEpochMs = 1), library[1], library[2].copy(addedAtEpochMs = 9))
        assertEquals(listOf("3", "1"), recentlyAdded(songs).map { it.id })
        assertEquals(listOf("3"), recentlyAdded(songs, limit = 1).map { it.id })
    }

    @Test
    fun recentlyPlayedHasEachSongOnceAndOnlyThoseStillThere() {
        fun play(id: String, at: Long) = ListeningEvent("local", id, at)
        val events = listOf(play("1", 1), play("2", 2), play("1", 3), play("gone", 4))
        assertEquals(listOf("1", "2"), recentlyPlayed(library, events).map { it.id })
    }
}
