package dev.relay.music.library

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import dev.relay.music.model.Track
import dev.relay.music.source.MusicSource
import java.io.File
import java.security.MessageDigest
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LocalMusicSource(
    private val context: Context,
    private val storageRootUri: () -> Uri?,
) : MusicSource {
    override val id = ID
    override val displayName = "Relay music"

    /** Kept between starts. The phone's own backup leaves it out, as another phone has other files. */
    private val saved = RememberedSongs(FileSystem.SYSTEM, File(context.noBackupFilesDir, "library.json").toOkioPath())

    /** The songs as they were last read, without looking at the files, or none for another folder. */
    suspend fun remembered(): List<Track> = withContext(Dispatchers.IO) {
        saved.songs(storageRootUri().toString()).values.sortedBy { it.title.lowercase() }
    }

    /** Only files that are new or changed since the last time are opened. */
    override suspend fun tracks(): List<Track> = withContext(Dispatchers.IO) {
        val rootUri = storageRootUri() ?: return@withContext emptyList()
        val musicDirectory = RelayStorage.musicDirectory(context, rootUri)
            ?: error("Relay storage folder is unavailable. Choose it again in Settings.")
        val downloadsDirectory = RelayStorage.downloadsDirectory(context, rootUri)
        val files = listOfNotNull(musicDirectory, downloadsDirectory).flatMap { songFiles(it.uri) }.distinctBy { it.uri }
        val known = saved.songs(rootUri.toString())
        val readInFull = saved.readInFull
        val firstTime = files.none { it.uri.toString() in known }
        val now = System.currentTimeMillis()
        val songs = files.mapNotNull { file ->
            val before = known[file.uri.toString()]
            val song = before?.takeIf { it.sourceRevision == file.revision && it.hasItsCover() && (it.releaseDate != null || readInFull) } ?: read(file) ?: return@mapNotNull null
            song.copy(addedAtEpochMs = addedAt(before != null, before?.addedAtEpochMs, file.modifiedMs, firstTime, now))
        }
        saved.keep(rootUri.toString(), songs)
        songs.sortedBy { it.title.lowercase() }
    }

    private class SongFile(val uri: Uri, val modifiedMs: Long, size: Long) {
        val revision = "$modifiedMs:$size"
    }

    /** Asks for a whole folder at once. Asking file by file takes many times longer in a large library. */
    private fun songFiles(root: Uri): List<SongFile> {
        val pending = ArrayDeque<Uri>().apply { add(root) }
        return buildList {
            while (pending.isNotEmpty()) {
                val folder = pending.removeLast()
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getDocumentId(folder))
                val rows = try {
                    context.contentResolver.query(children, COLUMNS, null, null, null)
                } catch (error: SecurityException) {
                    throw error
                } catch (error: RuntimeException) {
                    Log.w("RelayLibrary", "A folder could not be read", error)
                    null
                }
                rows?.use {
                    while (it.moveToNext()) {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(folder, it.getString(0))
                        val name = it.getString(1)
                        val type = it.getString(2)
                        when {
                            type == DocumentsContract.Document.MIME_TYPE_DIR -> pending.add(uri)
                            // An interrupted download is not music, whatever its extension says.
                            name != null && RelayStorage.isPartialDownloadName(name) -> Unit
                            type?.startsWith("audio/") == true || name.isAudioFileName() -> add(SongFile(uri, it.getLong(3), it.getLong(4)))
                        }
                    }
                }
            }
        }
    }

    private fun Track.hasItsCover() = artworkUri == null || File(Uri.parse(artworkUri).path!!).isFile

    private fun read(file: SongFile): Track? {
        val retriever = MediaMetadataRetriever()
        return try {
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
                releaseDate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR) ?: retriever.dateTag(),
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull(),
                artworkUri = artwork,
                artworkHue = embeddedArtwork?.let(::artworkHue),
                trackNumber = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                    ?.substringBefore('/')?.toIntOrNull(),
                discNumber = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
                    ?.substringBefore('/')?.toIntOrNull(),
                sourceRevision = file.revision,
            )
        } catch (_: RuntimeException) {
            null
        } finally {
            retriever.release()
        }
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

    companion object {
        const val ID = "local"
        private val COLUMNS = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE,
        )
    }
}

/** FLAC and Ogg songs keep their year as a date. Elsewhere that field is when the file was made. */
private fun MediaMetadataRetriever.dateTag(): String? {
    val type = extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
    if (listOf("flac", "ogg", "vorbis", "opus").none { it in type }) return null
    return extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)?.trim()?.takeIf { it.length in 4..64 }
}

private fun String?.isAudioFileName(): Boolean = this
    ?.substringAfterLast('.', missingDelimiterValue = "")
    ?.lowercase() in setOf("aac", "flac", "m4a", "mp3", "ogg", "opus", "wav")
