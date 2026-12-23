package dev.relay.music.model

/** A saved picture of an artist from Wikimedia Commons, with the credit its licence asks for. */
data class ArtistPicture(
    val uri: String,
    /** The photographer and the licence, ready to show. */
    val credit: String,
    /** The picture's own page on Wikimedia Commons. */
    val pageUrl: String,
)

/**
 * What an artist's picture is looked up by: the artist's MusicBrainz ID, or the matched
 * recording's, which leads to the artist. Never the name, because two artists can share one.
 */
fun Track.artistPictureKey(): String? =
    musicBrainzArtistId?.let { "artist/$it" } ?: musicBrainzId?.let { "recording/$it" }
