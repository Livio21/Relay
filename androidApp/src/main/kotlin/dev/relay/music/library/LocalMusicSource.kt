package dev.relay.music.library

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import dev.relay.music.model.Track
import dev.relay.music.source.MusicSource
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LocalMusicSource(
    private val context: Context,
    private val storageRootUri: () -> Uri?,
) : MusicSource {
    override val id = "local"
    override val displayName = "Relay music"

    /**
     * Tracks whose file revision (`lastModified:length`) is unchanged are reused between scans,
     * so a refresh skips metadata/artwork work for the vast majority of an unchanged library.
     */
    private val revisionCache = mutableMapOf<String, Pair<String, Track>>()

    override suspend fun tracks(): List<Track> = withContext(Dispatchers.IO) {
        val rootUri = storageRootUri() ?: return@withContext emptyList()
        val musicDirectory = RelayStorage.musicDirectory(context, rootUri)
            ?: error("Relay storage folder is unavailable. Choose it again in Settings.")
        val downloadsDirectory = RelayStorage.downloadsDirectory(context, rootUri)
        listOfNotNull(musicDirectory, downloadsDirectory).flatMap(::documentTracks).sortedBy { it.title.lowercase() }
    }

    private fun documentTracks(root: DocumentFile): List<Track> {
        val pending = ArrayDeque<DocumentFile>().apply { add(root) }
        return buildList {
            while (pending.isNotEmpty()) {
                val item = pending.removeLast()
                if (item.isDirectory) {
                    item.listFiles().forEach(pending::add)
                } else if (item.name?.let(RelayStorage::isPartialDownloadName) == true) {
                    // An interrupted download is not music, whatever its extension says.
                } else if (item.type?.startsWith("audio/") == true || item.name.isAudioFileName()) {
                    documentTrack(item)?.let(::add)
                }
            }
        }.sortedBy { it.title.lowercase() }
    }

    private fun documentTrack(file: DocumentFile): Track? {
        val revision = "${file.lastModified()}:${file.length()}"
        revisionCache[file.uri.toString()]?.takeIf { (cachedRevision, cachedTrack) ->
            cachedRevision == revision &&
                (cachedTrack.artworkUri == null || File(Uri.parse(cachedTrack.artworkUri).path!!).isFile)
        }?.let { return it.second }

        val retriever = MediaMetadataRetriever()
        val track = try {
            retriever.setDataSource(context, file.uri)
            val embeddedArtwork = retriever.embeddedPicture
            val artwork = embeddedArtwork?.let { embeddedArtworkUri(it) }
            Track(
                id = file.uri.toString(),
                sourceId = id,
                playbackUri = file.uri.toString(),
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty(),
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty(),
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                releaseDate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR),
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull(),
                artworkUri = artwork,
                artworkHue = embeddedArtwork?.let(::artworkHue),
                trackNumber = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                    ?.substringBefore('/')?.toIntOrNull(),
                discNumber = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
                    ?.substringBefore('/')?.toIntOrNull(),
                sourceRevision = revision,
            )
        } catch (_: RuntimeException) {
            null
        } finally {
            retriever.release()
        }
        if (track != null) revisionCache[file.uri.toString()] = revision to track
        return track
    }

    private fun embeddedArtworkUri(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        // Named by content, so the songs of one album share one file.
        val name = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val artworkFile = File(RelayArtwork.directory(context), name)
        artworkFile.parentFile?.mkdirs()
        if (!artworkFile.isFile || artworkFile.length() != bytes.size.toLong()) {
            artworkFile.outputStream().use { it.write(bytes) }
        }
        return Uri.fromFile(artworkFile).toString()
    }
}

private fun String?.isAudioFileName(): Boolean = this
    ?.substringAfterLast('.', missingDelimiterValue = "")
    ?.lowercase() in setOf("aac", "flac", "m4a", "mp3", "ogg", "opus", "wav")
