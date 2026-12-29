package dev.relay.music

import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.Track

/**
 * Finds what was played in the library as it is now. A play imported from Last.fm only has names, so those
 * are what it is found by; the same goes for a song whose file has moved.
 */
internal class PlayedMusic(tracks: List<Track>, albums: List<AlbumGroup>, artists: List<ArtistGroup>) {
    private val songs = tracks.associateBy(::trackKey)
    private val songsByName = tracks.associateBy { nameOf(it.title, it.artist) }
    private val albumsByKey = albums.associateBy { it.key }
    private val albumsByTitle = albums.groupBy { it.title.lowercase() }
    private val artistsByName = artists.associateBy { it.name.lowercase() }

    fun song(play: ListeningEvent): Track? =
        songs["${play.sourceId}\u0000${play.trackId}"] ?: play.title?.let { songsByName[nameOf(it, play.artist)] }

    fun album(play: ListeningEvent): AlbumGroup? {
        song(play)?.albumKey()?.let { key -> albumsByKey[key]?.let { return it } }
        val sameTitle = albumsByTitle[play.album?.trim()?.lowercase() ?: return null] ?: return null
        val artist = play.artist?.trim() ?: return sameTitle.singleOrNull()
        return sameTitle.firstOrNull { it.artist.equals(artist, ignoreCase = true) }
            ?: sameTitle.firstOrNull { album -> album.tracks.any { it.artist.trim().equals(artist, ignoreCase = true) } }
    }

    fun artist(play: ListeningEvent): ArtistGroup? = play.artist?.trim()?.lowercase()?.let(artistsByName::get)

    /** The same for every play of one song, wherever the play was recorded. */
    fun songId(play: ListeningEvent): String =
        song(play)?.let(::trackKey) ?: play.title?.let { nameOf(it, play.artist) } ?: "${play.sourceId}\u0000${play.trackId}"

    /** The same for every play of one album, and null for a song without one. */
    fun albumId(play: ListeningEvent): String? = album(play)?.key ?: play.album?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    private fun nameOf(title: String, artist: String?) = "${title.trim().lowercase()}\u0000${artist.orEmpty().trim().lowercase()}"
}
