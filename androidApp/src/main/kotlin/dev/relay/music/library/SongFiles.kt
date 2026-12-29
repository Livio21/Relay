package dev.relay.music.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.net.toUri
import dev.relay.music.model.MetadataCandidate
import dev.relay.music.model.Track
import dev.relay.music.model.isMeaningfulMetadata
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Writes details into the song files of the Relay folder. */
internal object SongFiles {
    @Volatile
    private var rewriter: SongRewriter? = null

    /** One for the whole app, so putting songs back never crosses a song that is being written. */
    private fun rewriter(context: Context): SongRewriter = rewriter ?: synchronized(this) {
        rewriter ?: SongRewriter(File(context.noBackupFilesDir, "song-rescue"), ::playsTheSame).also { rewriter = it }
    }

    suspend fun write(context: Context, address: String, song: Track): RewriteResult = withContext(Dispatchers.IO) {
        rewriter(context).write(ContentSong(context, address), song.asSongTags(RelayArtwork.fileOf(song.artworkUri)?.let(::coverForSong)))
    }

    /** Puts back songs whose writing was cut off when the app or the phone stopped. */
    suspend fun recover(context: Context) = withContext(Dispatchers.IO) {
        rewriter(context).recover { ContentSong(context, it) }
    }

    private class ContentSong(private val context: Context, override val address: String) : SongDocument {
        private val uri: Uri = address.toUri()

        override fun read(): InputStream = context.contentResolver.openInputStream(uri) ?: throw IOException("No access")

        override fun write(): OutputStream =
            (runCatching { context.contentResolver.openOutputStream(uri, "rwt") }.getOrNull() ?: context.contentResolver.openOutputStream(uri, "wt"))
                ?: throw IOException("No access")
    }

    /** Song files hold JPEG and PNG covers, so any other kind is turned into a JPEG. */
    private fun coverForSong(file: File): ByteArray? {
        val bytes = file.readBytes()
        val jpeg = bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
        val png = bytes.size > 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()
        if (jpeg || png) return bytes
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray().also { bitmap.recycle() }
    }

    private fun playsTheSame(original: File, changed: File): Boolean {
        val before = sound(original) ?: return false
        val after = sound(changed) ?: return false
        return before.first == after.first && abs(before.second - after.second) <= 200
    }

    /** What Android's own player finds in the file: the kind of sound, and its length in milliseconds. */
    private fun sound(file: File): Pair<List<Any?>, Long>? = runCatching {
        val extractor = MediaExtractor()
        val kind = try {
            extractor.setDataSource(file.path)
            (0 until extractor.trackCount).map(extractor::getTrackFormat)
                .first { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                .let { listOf(it.getString(MediaFormat.KEY_MIME), it.getInteger(MediaFormat.KEY_SAMPLE_RATE), it.getInteger(MediaFormat.KEY_CHANNEL_COUNT)) }
        } finally {
            extractor.release()
        }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            kind to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
        } finally {
            retriever.release()
        }
    }.getOrNull()
}

/** The details to put into the file. What isn't known is left as the file has it. */
internal fun Track.asSongTags(cover: ByteArray?) = SongTags(
    title = title.takeIf { it.isMeaningfulMetadata() && it != fileNameOf(id) },
    artist = artist.takeIf { it.isMeaningfulMetadata() },
    album = album?.takeIf { it.isMeaningfulMetadata() },
    albumArtist = albumArtist?.takeIf { it.isMeaningfulMetadata() },
    date = releaseDate?.takeIf { it.isNotBlank() },
    trackNumber = trackNumber?.takeIf { it > 0 },
    discNumber = discNumber?.takeIf { it > 0 },
    cover = cover,
)

internal fun fileNameOf(address: String): String =
    (runCatching { URLDecoder.decode(address, "UTF-8") }.getOrNull() ?: address).substringAfterLast('/')

/** The title that a download's file name starts with. */
internal fun titleInFileName(address: String): String =
    fileNameOf(address).replace(DownloadDetails.CODE, "").replace('_', ' ').trim()

/**
 * The downloads whose own file lacks its title, artist, album or cover, as they are in the file. A
 * file without a title goes by its file name.
 */
internal fun downloadsToFix(files: List<Track>, details: DownloadDetails): List<Track> = files.filter { file ->
    details.isDownload(file) && !file.id.endsWith(".wav", ignoreCase = true) && (
        file.artworkUri == null || !file.title.isMeaningfulMetadata() ||
            !file.artist.isMeaningfulMetadata() || !file.album.isMeaningfulMetadata()
        )
}.map { if (it.title.isMeaningfulMetadata()) it else it.copy(title = fileNameOf(it.id)) }

/** What Relay already knows about a song, offered like a match that was looked up. */
internal fun Track.asKnownMatch() = MetadataCandidate(
    title = title.takeIf { it.isMeaningfulMetadata() } ?: titleInFileName(id),
    artist = artist.takeIf { it.isMeaningfulMetadata() }.orEmpty(),
    album = album?.takeIf { it.isMeaningfulMetadata() },
    albumArtist = albumArtist?.takeIf { it.isMeaningfulMetadata() },
    recordingId = musicBrainzId.orEmpty(),
    releaseId = musicBrainzReleaseId,
    artworkUri = artworkUri,
    trackNumber = trackNumber,
    discNumber = discNumber,
    durationMs = durationMs,
    releaseDate = releaseDate,
)

internal fun MetadataCandidate.filledFrom(other: MetadataCandidate) = copy(
    title = title.ifBlank { other.title },
    artist = artist.ifBlank { other.artist },
    album = album ?: other.album,
    albumArtist = albumArtist ?: other.albumArtist,
    artworkUri = artworkUri ?: other.artworkUri,
    trackNumber = trackNumber ?: other.trackNumber,
    discNumber = discNumber ?: other.discNumber,
    releaseDate = releaseDate ?: other.releaseDate,
)

internal val MetadataCandidate.isWhole: Boolean
    get() = artist.isNotBlank() && album != null && artworkUri != null

/** Says what became of the songs, with the reason when one was left as it was. */
internal fun songFixSummary(fixed: Int, reasons: List<String>): String = buildList {
    if (fixed > 0) add("Wrote the details into $fixed song${if (fixed == 1) "" else "s"}.")
    reasons.groupingBy { it }.eachCount().forEach { (reason, count) ->
        add("$count song file${if (count == 1) " was" else "s were"} left as ${if (count == 1) "it was" else "they were"}: ${reason.trimEnd('.')}.")
    }
}.joinToString(" ")
