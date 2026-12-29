package dev.relay.music

import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags

enum class LibrarySort { TITLE, ARTIST, ALBUM }

/**
 * What the library list shows: hidden and archived tracks removed, an optional search over
 * title/artist/album that ignores case and accents, then pinned tracks first and the chosen field ordered with
 * blanks last.
 */
fun libraryView(
    tracks: List<Track>,
    flags: Map<String, TrackFlags>,
    query: String = "",
    sort: LibrarySort = LibrarySort.TITLE,
): List<Track> {
    val search = Search(query)
    return tracks
        .asSequence()
        .filterNot { flags[trackKey(it)]?.hidden == true }
        .filterNot { flags[trackKey(it)]?.archived == true }
        .filter { search.matches(it.title, it.artist, it.album) }
        .sortedWith(
            compareByDescending<Track> { flags[trackKey(it)]?.pinned == true }.then(trackOrder(sort)),
        )
        .toList()
}

/** By the chosen field, with songs that don't have it last, and by title where it is the same. */
internal fun trackOrder(sort: LibrarySort): Comparator<Track> =
    compareBy({ it.sortField(sort).isEmpty() }, { it.sortField(sort) }, { it.title.trim().lowercase() })

private fun Track.sortField(sort: LibrarySort): String = when (sort) {
    LibrarySort.TITLE -> title
    LibrarySort.ARTIST -> albumArtist ?: artist
    LibrarySort.ALBUM -> album.orEmpty()
}.trim().lowercase()


/** The playlists that fill themselves. They stand above the listener's own. */
enum class AutoList(val title: String, val empty: String) {
    LIKED("liked", "No liked tracks yet. Tap the heart on a track to add one."),
    ADDED("recently added", "Songs you add to your music folder from now on show up here."),
    PLAYED("recently played", "Nothing played yet. Songs show up here once you play them."),
}

/** The newest songs in the library first. Songs whose date isn't known are left out. */
fun recentlyAdded(tracks: List<Track>, limit: Int = RECENT_SONGS): List<Track> =
    tracks.filter { it.addedAtEpochMs != null }.sortedByDescending { it.addedAtEpochMs }.take(limit)

/** The songs heard last, each once, as long as they are still in the library. */
fun recentlyPlayed(tracks: List<Track>, events: List<ListeningEvent>, limit: Int = RECENT_SONGS): List<Track> {
    val byKey = tracks.associateBy { it.sourceId to it.id }
    return events.sortedByDescending { it.playedAtEpochMs }.asSequence()
        .mapNotNull { byKey[it.sourceId to it.trackId] }
        .distinct()
        .take(limit)
        .toList()
}

private const val RECENT_SONGS = 100

/** Liked Songs view: preserves the filtered/sorted library order and keeps only favorites. */
fun likedTracks(tracks: List<Track>, favoriteTrackKeys: Set<String>): List<Track> =
    tracks.filter { trackKey(it) in favoriteTrackKeys }
