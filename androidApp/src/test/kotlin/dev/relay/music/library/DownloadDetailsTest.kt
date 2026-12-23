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
        assertFalse(download.needsDetails)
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
    fun theRepairMessageSaysWhatHappened() {
        assertTrue("already" in downloadRepairSummary(0, 0))
        assertEquals("Repaired the details of 1 download.", downloadRepairSummary(1, 1))
        assertTrue(downloadRepairSummary(2, 5).startsWith("Repaired 2 of 5"))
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
