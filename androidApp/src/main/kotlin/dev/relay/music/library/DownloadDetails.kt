package dev.relay.music.library

import dev.relay.music.model.Track
import dev.relay.music.model.TrackMetadataLayer
import dev.relay.music.model.isMeaningfulMetadata
import java.net.URLDecoder

/** Copies what the source says about a song into its download row. The cover is saved separately. */
internal fun OfflineDownloadEntity.withDetails(details: Track): OfflineDownloadEntity = copy(
    title = details.title.detail() ?: title,
    artist = details.artist.detail() ?: artist,
    album = details.album.detail() ?: album,
    albumArtist = details.albumArtist.detail() ?: albumArtist,
    releaseDate = details.releaseDate?.trim()?.takeIf { it.length in 1..64 } ?: releaseDate,
    durationMs = details.durationMs?.takeIf { it > 0 } ?: durationMs,
)

/** Source text is untrusted, so it keeps the limits that a restored backup has. */
private fun String?.detail(): String? = this?.trim()?.take(1_024)?.takeIf { it.isMeaningfulMetadata() }

/** Finds the source's details for a scanned file, by its address or by the code in its name. */
internal class DownloadDetails(
    downloads: List<OfflineDownloadEntity>,
    private val coverExists: (String) -> Boolean = { RelayArtwork.fileOf(it) != null },
) {
    private val byAddress = downloads.associateBy { it.documentUri }
    private val byCode = downloads.associateBy { RelayStorage.downloadCode(it.sourceId, it.trackId) }

    fun layerFor(file: Track): TrackMetadataLayer? {
        val download = downloadOf(file) ?: return null
        val cover = download.artworkUri?.takeIf(coverExists)
        return TrackMetadataLayer(
            title = download.title,
            artist = download.artist,
            album = download.album,
            albumArtist = download.albumArtist,
            releaseDate = download.releaseDate,
            // The length measured from the file is the one that plays.
            durationMs = download.durationMs.takeIf { file.durationMs == null },
            artworkUri = cover,
            artworkHue = download.artworkHue.takeIf { cover != null },
        )
    }

    fun downloadOf(file: Track): OfflineDownloadEntity? = byAddress[file.id] ?: codeInFileName(file.id)?.let(byCode::get)

    /** Also true for a file that an earlier install of Relay downloaded. */
    fun isDownload(file: Track): Boolean = file.id in byAddress || codeInFileName(file.id) != null

    private fun codeInFileName(address: String): String? =
        runCatching { URLDecoder.decode(address, "UTF-8") }.getOrNull()
            ?.let(CODE::find)?.groupValues?.get(1)

    internal companion object {
        /** `Title-0123456789ab.mp3`, or `Title-0123456789ab (replacement 1).mp3`. */
        val CODE = Regex("""-([0-9a-f]{12})(?: \([^)]*\))?\.[A-Za-z0-9]+$""")
    }
}
