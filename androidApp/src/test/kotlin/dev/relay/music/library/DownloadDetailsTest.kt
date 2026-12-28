package dev.relay.music.library

import dev.relay.music.model.MetadataOverride
import dev.relay.music.model.Track
import dev.relay.music.model.resolveEffectiveMetadata
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadDetailsTest {
    private val download = OfflineDownloadEntity(
        sourceId = "extension:fma",
        trackId = "fma:track/1",
        documentUri = "content://relay/downloads/1",
        mimeType = "audio/mpeg",
        sizeBytes = 1,
        downloadedAtEpochMs = 1,
    ).withDetails(source)

    @Test
    fun savesEveryDetailTheSourceSends() {
        assertEquals(
            listOf("Halo", "Beyoncé", "I Am", "Beyoncé", "2008-11-18"),
            listOf(download.title, download.artist, download.album, download.albumArtist, download.releaseDate),
        )
        assertEquals(261_000L, download.durationMs)
    }

    @Test
    fun aSourceThatSendsNothingLeavesTheSavedDetailsAlone() {
        val again = download.withDetails(Track(id = "x", sourceId = "y", playbackUri = "", title = "", artist = "Unknown artist"))

        assertEquals(download, again)
    }

    @Test
    fun findsTheDownloadByAddressAndByTheCodeInItsName() {
        val details = DownloadDetails(listOf(download)) { true }
        val name = RelayStorage.downloadFileName(download.sourceId, download.trackId, "Halo", "mp3")
        val moved = "content://relay/tree/Music%2F" + name.replace(" ", "%20")
        val replaced = moved.replace(".mp3", "%20(replacement%201).mp3")

        listOf(download.documentUri, moved, replaced).forEach { address ->
            assertEquals("I Am", details.layerFor(file(address))?.album, address)
        }
        assertNull(details.layerFor(file("content://relay/tree/Music%2FHalo.mp3")))
    }

    @Test
    fun aMissingCoverFileIsNotShown() {
        val withCover = download.copy(artworkUri = "file:///covers/a", artworkHue = 20)

        assertNull(DownloadDetails(listOf(withCover)) { false }.layerFor(file(download.documentUri))?.artworkUri)
        assertEquals(20, DownloadDetails(listOf(withCover)) { true }.layerFor(file(download.documentUri))?.artworkHue)
    }

    @Test
    fun yourEditWinsOverTheSourceAndTheSourceOverTheFile() {
        val scanned = file(download.documentUri).copy(title = "01 halo", artist = "Unknown artist", album = "Downloads")

        val shown = scanned.resolveEffectiveMetadata(
            userOverride = MetadataOverride(album = "My edit"),
            trustedSource = DownloadDetails(listOf(download)) { true }.layerFor(scanned),
        ).track

        assertEquals("My edit", shown.album)
        assertEquals("Halo", shown.title)
        assertEquals("Beyoncé", shown.artist)
    }

    @Test
    fun findsTheDownloadsWhoseFilesLackDetails() {
        val coded = "content://relay/tree/downloads%2FBlue_Line-0123456789ab.mp3"
        val whole = file(coded).copy(artist = "Someone", album = "Low Tide", artworkUri = "file:///covers/a")
        val untitled = file(coded).copy(title = "")
        val songs = listOf(whole, whole.copy(artworkUri = null), untitled, file("content://relay/tree/Music%2FMine.mp3"), untitled.copy(id = coded.replace("mp3", "wav")))

        val found = downloadsToFix(songs, DownloadDetails(emptyList()))

        assertEquals(listOf("Halo", "Blue_Line-0123456789ab.mp3"), found.map { it.title })
        assertEquals("Blue Line", titleInFileName(coded))
        // The file name is only shown. It never becomes the title.
        assertNull(found.last().asSongTags(null).title)
        assertNull(found.last().asSongTags(null).artist)
    }

    @Test
    fun whatIsKnownIsFilledUpFromTheSource() {
        val known = file("a").copy(artist = "Unknown artist").asKnownMatch()
        val found = known.filledFrom(source.copy(artworkUri = "file:///covers/a").asKnownMatch())

        assertFalse(known.isWhole)
        assertTrue(found.isWhole)
        assertEquals("Halo", found.title)
        assertEquals("Beyoncé", found.artist)
    }

    @Test
    fun theFixMessageSaysWhatHappened() {
        assertEquals("Wrote the details into 1 song.", songFixSummary(1, emptyList()))
        assertEquals(
            "Wrote the details into 3 songs. 2 song files were left as they were: wAV files can't hold song details.".replace("wAV", "WebM"),
            songFixSummary(3, List(2) { "WebM files can't hold song details." }),
        )
    }

    private fun file(address: String) =
        Track(id = address, sourceId = "local", playbackUri = address, title = "Halo", artist = "Unknown artist", durationMs = 260_000)

    private companion object {
        val source = Track(
            id = "fma:track/1",
            sourceId = "extension:fma",
            playbackUri = "",
            title = " Halo ",
            artist = "Beyoncé",
            album = "I Am",
            albumArtist = "Beyoncé",
            releaseDate = "2008-11-18",
            durationMs = 261_000,
        )
    }
}
