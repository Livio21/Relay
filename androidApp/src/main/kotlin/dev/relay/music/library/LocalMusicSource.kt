package dev.relay.music.library

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.documentfile.provider.DocumentFile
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
    /** Relay's own folder. It also holds the downloads, the backups and sync. */
    private val mainFolder: () -> Uri?,
    /** Folders that only add their songs to the library. */
    private val extraFolders: () -> List<Uri> = { emptyList() },
) : MusicSource {
    override val id = ID
    override val displayName = "Relay music"

    /** Kept between starts. The phone's own backup leaves it out, as another phone has other files. */
    private val saved = RememberedSongs(FileSystem.SYSTEM, File(context.noBackupFilesDir, "library.json").toOkioPath())

    /** The added folders that couldn't be read the last time, such as one on a card that is out. */
    @Volatile
    var awayFolders: Set<Uri> = emptySet()
        private set

    /** Whether the song's folder is only away, so that the song is not gone. */
    fun isAway(track: Track): Boolean = awayFolders.any { track.isIn(it) }

    /** The songs as they were last read, without looking at the files, or none for another folder. */
    suspend fun remembered(): List<Track> = withContext(Dispatchers.IO) {
        val folders = listOfNotNull(mainFolder()) + extraFolders()
        saved.songs(mainFolder().toString()).values.filter { song -> folders.any { song.isIn(it) } }.sortedBy { it.title.lowercase() }
    }

    /** Only files that are new or changed since the last time are opened. */
    override suspend fun tracks(): List<Track> = withContext(Dispatchers.IO) {
        val main = mainFolder() ?: return@withContext emptyList()
        if (!main.isReadableFolder()) throw SecurityException("The Relay folder can't be read.")
        // A song in two of the folders is one song, and it belongs to the first of them.
        val seen = mutableSetOf<Pair<String?, String>>()
        val away = mutableSetOf<Uri>()
        val files = (listOf(main) + extraFolders()).map { folder ->
            val found = if (folder == main) {
                songFiles(folder, skipped = RelayStorage.foldersWithoutMusic)
            } else {
                runCatching { if (folder.isReadableFolder()) songFiles(folder) else null }.getOrNull() ?: emptyList<SongFile>().also { away += folder }
            }
            found.filter { seen.add(it.uri.authority to DocumentsContract.getDocumentId(it.uri)) }
        }
        awayFolders = away
        val known = saved.songs(main.toString())
        val readInFull = saved.readInFull
        val now = System.currentTimeMillis()
        val songs = files.flatMap { inFolder ->
            val firstTime = inFolder.none { it.uri.toString() in known }
            inFolder.mapNotNull { file ->
                val before = known[file.uri.toString()]
                val song = before?.takeIf { it.sourceRevision == file.revision && it.hasItsCover() && (it.releaseDate != null || readInFull) } ?: read(file) ?: return@mapNotNull null
                song.copy(addedAtEpochMs = addedAt(before != null, before?.addedAtEpochMs, file.modifiedMs, firstTime, now))
            }
        }
        // What is only away keeps the date it was added for when it comes back.
        saved.keep(main.toString(), songs + known.values.filter(::isAway))
        songs.sortedBy { it.title.lowercase() }
    }

    private fun Uri.isReadableFolder() = DocumentFile.fromTreeUri(context, this)?.let { it.isDirectory && it.canRead() } == true

    /** Android puts the picked folder's own address in front of the address of every file in it. */
    private fun Track.isIn(folder: Uri) = id.startsWith("$folder/document/")

    private class SongFile(val uri: Uri, val modifiedMs: Long, size: Long) {
        val revision = "$modifiedMs:$size"
    }

    /** Asks for a whole folder at once. Asking file by file takes many times longer in a large library. */
    private fun songFiles(tree: Uri, skipped: Set<String> = emptySet()): List<SongFile> {
        val top = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val pending = ArrayDeque<Uri>().apply { add(top) }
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
                            type == DocumentsContract.Document.MIME_TYPE_DIR -> if (folder != top || name !in skipped) pending.add(uri)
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
