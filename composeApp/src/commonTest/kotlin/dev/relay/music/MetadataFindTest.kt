package dev.relay.music

import dev.relay.music.model.DetailField
import dev.relay.music.model.MetadataCandidate
import dev.relay.music.model.MetadataFind
import dev.relay.music.model.MetadataOverride
import dev.relay.music.model.Track
import dev.relay.music.model.changesFrom
import dev.relay.music.model.editedFields
import dev.relay.music.model.matchesTogether
import dev.relay.music.model.suggestedFields
import dev.relay.music.model.withEdits
import dev.relay.music.model.withMatch
import kotlin.test.Test
import kotlin.test.assertEquals

class MetadataFindTest {
    private val song = Track(id = "1", sourceId = "local", playbackUri = "file:///1", title = "Paper Lantern (Official Video)", artist = "<unknown>", album = "Glass Harbour", durationMs = 200_000, artworkUri = "file:///own.jpg")
    private val match = MetadataCandidate(
        title = "Paper Lantern", artist = "Mira", album = "Glass Harbour", albumArtist = "Mira", recordingId = "rec",
        releaseId = "rel", artworkUri = "https://covers/rel", trackNumber = 3, artistId = "art",
    )

    @Test
    fun onlyDetailsThatDifferAreOffered() {
        val changes = song.changesFrom(match).associateBy { it.field }
        assertEquals(setOf(DetailField.COVER, DetailField.TITLE, DetailField.ARTIST, DetailField.ALBUM_ARTIST, DetailField.TRACK_NUMBER), changes.keys)
        assertEquals(null, changes.getValue(DetailField.ARTIST).now)
    }

    @Test
    fun editsMadeBeforeAndCoversThatAreThereStartWithoutATick() {
        assertEquals(
            setOf(DetailField.ARTIST, DetailField.ALBUM_ARTIST, DetailField.TRACK_NUMBER),
            song.suggestedFields(match, edited = setOf(DetailField.TITLE)),
        )
        assertEquals(true, DetailField.COVER in song.copy(artworkUri = null).suggestedFields(match, emptySet()))
        // A song on a collection keeps the album it has.
        assertEquals(setOf(DetailField.TITLE, DetailField.ARTIST), song.suggestedFields(match.copy(title = "Other", artist = "Someone", album = "Summer Hits", compilation = true), emptySet()))
    }

    @Test
    fun aMatchChangesOnlyTheTickedDetails() {
        val saved = MetadataOverride(title = "My own name", album = "My own album")
        val result = saved.withMatch(match, setOf(DetailField.ARTIST))
        assertEquals("My own name", result.title)
        assertEquals("My own album", result.album)
        assertEquals("Mira", result.artist)
        assertEquals("art", result.musicBrainzArtistId)
        assertEquals("rec", result.musicBrainzId)
        // The cover and the release belong to an album that wasn't taken.
        assertEquals(null, result.artworkUri)
        assertEquals(null, result.musicBrainzReleaseId)
    }

    @Test
    fun typingChangesOneDetailAndEmptyingItBringsTheFilesOwnBack() {
        val saved = MetadataOverride(title = "Old", artist = "Mira", musicBrainzArtistId = "art", trackNumber = 4)
        assertEquals(saved.copy(title = "New"), saved.withEdits(MetadataOverride(title = " New ")))
        assertEquals(saved.copy(title = null, trackNumber = null), saved.withEdits(MetadataOverride(title = "", trackNumber = 0)))
        assertEquals(null, saved.withEdits(MetadataOverride(artist = "Orbit")).musicBrainzArtistId)
    }

    @Test
    fun savedValuesThatEqualTheFilesOwnAreNotEdits() {
        assertEquals(setOf(DetailField.ARTIST), MetadataOverride(title = song.title, artist = "Mira", album = song.album).editedFields(song))
    }

    @Test
    fun songsOfOneAlbumGetTheReleaseThatHoldsMostOfThem() {
        fun find(vararg releases: String) = MetadataFind(matches = releases.map { match.copy(releaseId = it) })
        val finds = listOf(find("single", "album"), find("album", "best"), find("best", "album"), MetadataFind())
        assertEquals(listOf("album", "album", "album", null), matchesTogether(finds, oneAlbum = true).map { it?.releaseId })
        assertEquals(listOf("single", "album", "best", null), matchesTogether(finds, oneAlbum = false).map { it?.releaseId })
    }
}
