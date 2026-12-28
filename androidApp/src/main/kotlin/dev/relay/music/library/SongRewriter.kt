package dev.relay.music.library

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID

/** A song file in the Relay folder, which Android only lets Relay reach as a stream. */
internal interface SongDocument {
    val address: String
    fun read(): InputStream
    /** Starts the file again from nothing. */
    fun write(): OutputStream
}

internal sealed interface RewriteResult {
    data class Written(val sizeBytes: Long) : RewriteResult
    /** The song is as it was. */
    data class Unchanged(val reason: String) : RewriteResult
}

/**
 * Puts details into a song file without ever risking the song. The new file is made and checked
 * beside the old one in Relay's own storage. The song's file is only written once that is done, and
 * the original stays in Relay's storage until the written file has been read back and compared.
 */
internal class SongRewriter(
    private val workFolder: File,
    /** Whether the phone plays both files and gets the same sound out of them. */
    private val playsTheSame: (original: File, changed: File) -> Boolean,
) {
    @Synchronized
    fun write(song: SongDocument, tags: SongTags): RewriteResult {
        val job = File(workFolder, UUID.randomUUID().toString()).apply { mkdirs() }
        val original = File(job, ORIGINAL)
        val changed = File(job, "changed")
        var keepOriginal = false
        try {
            val before = song.read().use { copy(it, original) }
            val format = SongTagWriter.formatOf(original)
            if (!format.holdsTags) return RewriteResult.Unchanged("${format.label} files can't hold song details.")
            if (workFolder.usableSpace < original.length() + SPARE_BYTES) return RewriteResult.Unchanged("The phone doesn't have enough free space.")
            SongTagWriter.write(original, changed, tags)
            if (!SongTagWriter.audioDigest(original).contentEquals(SongTagWriter.audioDigest(changed)) || !playsTheSame(original, changed)) {
                return RewriteResult.Unchanged("The changed file didn't pass the check.")
            }
            val wanted = changed.inputStream().use(::digest)
            // From here until the check below, a crash leaves the original to be put back by recover().
            File(job, ADDRESS).writeText(song.address)
            keepOriginal = true
            val written = runCatching {
                song.write().use { out -> changed.inputStream().use { it.copyTo(out) } }
                song.read().use(::digest).contentEquals(wanted)
            }.getOrDefault(false)
            if (written) {
                keepOriginal = false
                return RewriteResult.Written(changed.length())
            }
            keepOriginal = !putBack(song, original, before)
            return RewriteResult.Unchanged("Android didn't let Relay write the file.")
        } catch (error: Exception) {
            return RewriteResult.Unchanged((error as? UnusualSongFile)?.message ?: "The file couldn't be read.")
        } finally {
            if (keepOriginal) changed.delete() else job.deleteRecursively()
        }
    }

    /** Puts songs back whose writing was cut off, for example because the phone ran out of battery. */
    @Synchronized
    fun recover(open: (address: String) -> SongDocument?) {
        workFolder.listFiles().orEmpty().filter { it.isDirectory }.forEach { job ->
            val address = File(job, ADDRESS)
            val original = File(job, ORIGINAL)
            if (!address.isFile || address.length() == 0L || !original.isFile) {
                job.deleteRecursively()
                return@forEach
            }
            val song = open(address.readText()) ?: return@forEach
            if (putBack(song, original, original.inputStream().use(::digest))) job.deleteRecursively()
        }
    }

    private fun putBack(song: SongDocument, original: File, wanted: ByteArray): Boolean = runCatching {
        song.write().use { out -> original.inputStream().use { it.copyTo(out) } }
        song.read().use(::digest).contentEquals(wanted)
    }.getOrDefault(false)

    /** Copies the song and makes sure that it is on the disk. */
    private fun copy(from: InputStream, to: File): ByteArray {
        val digested = DigestInputStream(from, MessageDigest.getInstance("SHA-256"))
        to.outputStream().use { out ->
            digested.copyTo(out)
            out.fd.sync()
        }
        return digested.messageDigest.digest()
    }

    private fun digest(from: InputStream): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(256 * 1024)
        while (true) {
            val read = from.read(buffer)
            if (read < 0) return digest.digest()
            digest.update(buffer, 0, read)
        }
    }

    private companion object {
        const val ORIGINAL = "original"
        const val ADDRESS = "address"
        const val SPARE_BYTES = 32 * 1024 * 1024L
    }
}
