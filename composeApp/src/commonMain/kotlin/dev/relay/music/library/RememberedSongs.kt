package dev.relay.music.library

import dev.relay.music.model.Track
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path

/** The songs of one folder as they were last read, kept in [file], so that a start needn't read them all again. */
class RememberedSongs(private val files: FileSystem, private val file: Path) {
    @Serializable
    private class Kept(val folder: String, val songs: List<Track>, val reading: Int = 0)

    private var kept: Kept? = null

    /** By their id. Empty when nothing was kept, or it was another folder. */
    fun songs(folder: String): Map<String, Track> {
        val last = kept ?: runCatching { json.decodeFromString<Kept>(files.read(file) { readUtf8() }) }.getOrNull()
        kept = last
        return last?.takeIf { it.folder == folder }?.songs.orEmpty().associateBy { it.id }
    }

    /** False when a newer Relay finds more in a file than the one that kept these songs did. */
    val readInFull: Boolean get() = kept?.reading == READING

    fun keep(folder: String, songs: List<Track>) {
        if (readInFull && kept?.folder == folder && kept?.songs == songs) return
        val latest = Kept(folder, songs, READING)
        kept = latest
        // A library that can't be kept is only read again.
        runCatching {
            val directory = file.parent!!
            files.createDirectories(directory)
            val part = directory / "${file.name}.new"
            files.write(part) { writeUtf8(json.encodeToString(latest)) }
            files.atomicMove(part, file)
        }
    }

    private companion object {
        /** Goes up when reading a file finds more than before. 1: the year of FLAC and Ogg songs. */
        const val READING = 1
        val json = Json { ignoreUnknownKeys = true }
    }
}

/**
 * When a file came into the library. A file that Relay finds in a folder it already knows is new now;
 * for the others the file's own date is the best there is. A file that changes keeps its date.
 */
fun addedAt(known: Boolean, before: Long?, fileDateMs: Long?, firstTime: Boolean, nowMs: Long): Long? = when {
    before != null -> before
    known || firstTime -> fileDateMs?.takeIf { it > 0 }
    else -> nowMs
}
