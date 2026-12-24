package dev.relay.music

import dev.relay.music.metadata.MetadataSearchTarget
import dev.relay.music.metadata.SearchWords
import dev.relay.music.metadata.cleanArtist
import dev.relay.music.metadata.cleanTitle
import dev.relay.music.metadata.couldBe
import dev.relay.music.metadata.rankMetadataCandidates
import dev.relay.music.metadata.searchProblem
import dev.relay.music.metadata.searchQueries
import dev.relay.music.metadata.searchWords
import dev.relay.music.model.MetadataCandidate
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SongSearchTest {
    @Test
    fun messyNamesBecomeTheSongsOwnName() {
        mapOf(
            "Paper Lantern (Official Video) [HD]" to "Paper Lantern",
            "Paper Lantern (feat. Mira) (Official Music Video)" to "Paper Lantern",
            "Paper Lantern ft. Mira" to "Paper Lantern",
            "Paper Lantern - 2011 Remaster" to "Paper Lantern",
            "Paper Lantern - Remastered 2009" to "Paper Lantern",
            "Paper Lantern | Official Audio" to "Paper Lantern",
            "Paper Lantern (Official Video) [dQw4w9WgXcQ]" to "Paper Lantern",
            "03 - Paper_Lantern.mp3" to "Paper Lantern",
            "Fanar letre (Video Zyrtare)" to "Fanar letre",
            "Paper Lantern (Live)" to "Paper Lantern (Live)",
            "Paper Lantern (Orbit Remix)" to "Paper Lantern (Orbit Remix)",
            // Numbers and noise words that are the name stay.
            "99 Lanterns" to "99 Lanterns",
            "7 Rooms" to "7 Rooms",
            "Video" to "Video",
            "Clean" to "Clean",
        ).forEach { (messy, clean) -> assertEquals(clean, cleanTitle(messy)) }
    }

    @Test
    fun placeholdersAndChannelsAreNotArtists() {
        assertEquals(null, cleanArtist("<unknown>"))
        assertEquals(null, cleanArtist("Unknown artist"))
        assertEquals("Mira", cleanArtist("Mira - Topic"))
        assertEquals("Mira", cleanArtist("MiraVEVO"))
        assertEquals("Mira", cleanArtist("Mira feat. Orbit"))
    }

    @Test
    fun theArtistIsReadOutOfTheTitle() {
        assertEquals(SearchWords("Paper Lantern", "Mira"), searchWords("Mira - Paper Lantern (Official Video)", "<unknown>").first())
        assertEquals(SearchWords("Paper Lantern", "Mira"), searchWords("Mira - Paper Lantern", "Mira").first())
        // Posted by someone else's channel: both readings are tried.
        assertTrue(SearchWords("Paper Lantern", "Mira") in searchWords("Mira - Paper Lantern", "Best Songs"))
    }

    @Test
    fun theAlbumLiftsAMatchButNeverRulesOneOut() {
        val queries = searchQueries(target("Paper Lantern", "Mira", album = "Downloads"))
        assertTrue(queries.first().startsWith("+((+recording:\"Paper Lantern\" +artist:\"Mira\" release:\"Downloads\")^4"), queries.first())
        assertFalse(queries.any { "+release" in it || "AND release" in it })
        assertFalse(searchQueries(target("Paper Lantern", "Mira", album = "Unknown album")).any { "release" in it })
        // Quotes in a name can't end the phrase early.
        assertTrue(searchQueries(target("Say \"Yes\" Twice", "Mira")).first().startsWith("+((+recording:\"Say Yes Twice\" +artist:\"Mira\")^4"))
    }

    @Test
    fun onlySongsThatCanBeTheSameComeBack() {
        val wanted = target("Mira - Paper Lantern (Official Video)", "<unknown>", durationMs = 200_000)
        assertTrue(couldBe(wanted, song("Paper Lantern", "Mira")))
        assertTrue(couldBe(wanted, song("Paper Lantern (album version)", "Mira feat. Orbit")))
        assertFalse(couldBe(wanted, song("Paper Lantern", "Someone Else")))
        assertFalse(couldBe(wanted, song("Glass Harbour", "Mira")))
        // Without an artist the length has to agree.
        assertTrue(couldBe(target("Paper Lantern", "<unknown>", durationMs = 200_000), song("Paper Lantern", "Mira", 202_000)))
        assertFalse(couldBe(target("Paper Lantern", "<unknown>", durationMs = 200_000), song("Paper Lantern", "Mira", 320_000)))
    }

    @Test
    fun theStudioSongWinsOverALiveOneUnlessLiveWasAskedFor() {
        val studio = song("Paper Lantern", "Mira")
        val live = song("Paper Lantern (live)", "Mira")
        assertEquals(studio, rankMetadataCandidates(target("Paper Lantern", "Mira"), listOf(live, studio)).candidates.first())
        assertEquals(live, rankMetadataCandidates(target("Paper Lantern (Live)", "Mira"), listOf(studio, live)).candidates.first())
    }

    @Test
    fun aFailedSearchSaysWhatWentWrong() {
        val offline = searchProblem(UnknownHostException())
        val slow = searchProblem(SocketTimeoutException())
        assertNotEquals(offline, slow)
        assertTrue("connection" in offline)
        assertTrue("too long" in slow)
    }

    private fun target(title: String, artist: String, album: String? = null, durationMs: Long? = null) =
        MetadataSearchTarget(title, artist, album, durationMs, null, null, null, null)

    private fun song(title: String, artist: String, durationMs: Long? = null) =
        MetadataCandidate(title, artist, album = "Album", albumArtist = artist, recordingId = "$title/$artist", durationMs = durationMs)

    @Test
    fun aRemixBySomeoneElseIsNotSure() {
        val wanted = target("Mira - Paper Lantern (Orbit Remix)", "Mira")
        assertTrue(rankMetadataCandidates(wanted, listOf(song("Paper Lantern (Orbit remix)", "Mira"))).songIsSure)
        assertFalse(rankMetadataCandidates(wanted, listOf(song("Paper Lantern (Tide remix)", "Mira"))).songIsSure)
        assertFalse(rankMetadataCandidates(target("Paper Lantern", "Mira"), listOf(song("Paper Lantern", "Mira").copy(note = "live, 1996"))).songIsSure)
    }

    @Test
    fun theSongsOwnAlbumComesBeforeBootlegsCollectionsAndSingles() {
        val own = song("Paper Lantern", "Mira").copy(album = "Harbour", releaseDate = "1999")
        val others = listOf(
            own.copy(album = "Summer Hits", releaseDate = "1998", compilation = true),
            own.copy(album = "Night at the Pier", releaseDate = "1997", official = false),
            own.copy(album = "Paper Lantern", releaseDate = "1998", single = true),
        )
        // "Downloads" is a folder, and it shares letters with all of them.
        assertEquals("Harbour", rankMetadataCandidates(target("Paper Lantern", "Mira", album = "Downloads"), others + own).candidates.first().album)
    }

    @Test
    fun aTitleInJapaneseQuotesIsReadAsOne() {
        assertTrue(searchWords("Mira「夜の灯」 Official Music Video", "<unknown>").any { it == SearchWords("夜の灯", "Mira") })
    }
}
