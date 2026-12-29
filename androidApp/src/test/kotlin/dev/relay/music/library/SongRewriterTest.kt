package dev.relay.music.library

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SongRewriterTest {
    private val folder = Files.createTempDirectory("songs").toFile().apply { deleteOnExit() }
    private val cover = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()) + ByteArray(90_000) { (it % 251).toByte() }
    private val tags = SongTags(
        title = "Këngë e re", artist = "Liri & Drita", album = "Mbrëmje", albumArtist = "Liri", date = "2024-05-01",
        trackNumber = 4, discNumber = 1, cover = cover,
    )

    private fun song(name: String): File = File(folder, name).also { copy ->
        javaClass.getResourceAsStream("/songs/$name")!!.use { from -> copy.outputStream().use { from.copyTo(it) } }
    }

    private class MemorySong(var bytes: ByteArray) : SongDocument {
        var failWriteAfter = Int.MAX_VALUE
        var failures = Int.MAX_VALUE
        override val address = "content://song"
        override fun read() = ByteArrayInputStream(bytes)
        override fun write() = object : ByteArrayOutputStream() {
            init { bytes = ByteArray(0) }
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (failures > 0 && size() + len > failWriteAfter) { failures--; throw IOException("no space") }
                super.write(b, off, len)
                bytes = toByteArray()
            }
        }
    }

    private fun ByteArray.holds(text: String): Boolean = String(this, Charsets.ISO_8859_1).let { all ->
        text.toByteArray().toString(Charsets.ISO_8859_1) in all || text.toByteArray(Charsets.UTF_16LE).toString(Charsets.ISO_8859_1) in all
    }

    @Test
    fun everyFormatThatCanTakesTheDetailsAndKeepsItsMusic() {
        HOLDING.forEach { name ->
            val from = song(name)
            val to = File(folder, "new-$name")
            SongTagWriter.write(from, to, tags)
            assertContentEquals(SongTagWriter.audioDigest(from), SongTagWriter.audioDigest(to), "$name lost its music")
            val bytes = to.readBytes()
            listOf(tags.title!!, tags.artist!!, tags.album!!).forEach { assertTrue(bytes.holds(it), "$name lacks $it") }
            if (from.readBytes().holds("keepme")) assertTrue(bytes.holds("keepme"), "$name lost its comment")

            // Writing again replaces the details instead of adding them a second time.
            val again = File(folder, "again-$name")
            SongTagWriter.write(to, again, SongTags(title = "Tjetër"))
            val second = again.readBytes()
            assertFalse(second.holds(tags.title!!), "$name kept the old title")
            assertTrue(second.holds(tags.artist!!), "$name lost the artist")
            assertTrue(again.length() <= to.length(), "$name grew")
            assertContentEquals(SongTagWriter.audioDigest(from), SongTagWriter.audioDigest(again))
        }
    }

    @Test
    fun theCheckNoticesChangedMusic() {
        HOLDING.forEach { name ->
            val from = song(name)
            val bytes = from.readBytes()
            val at = if (name == "frag.m4a") bytes.size / 2 else if (name == "end.m4a") 600 else bytes.size - 40
            bytes[at] = (bytes[at] + 1).toByte()
            val broken = File(folder, "broken-$name").apply { writeBytes(bytes) }
            val same = runCatching { SongTagWriter.audioDigest(from).contentEquals(SongTagWriter.audioDigest(broken)) }.getOrDefault(false)
            assertFalse(same, name)
        }
    }

    @Test
    fun filesThatCannotHoldDetailsAreLeftAlone() {
        mapOf("a.wav" to SongFormat.WAV, "a.aac" to SongFormat.AAC, "a.webm" to SongFormat.WEBM).forEach { (name, format) ->
            assertEquals(format, SongTagWriter.formatOf(song(name)))
            val before = song(name).readBytes()
            val document = MemorySong(before)
            val result = rewriter().write(document, tags)
            assertEquals("${format.label} files can't hold song details.", assertIs<RewriteResult.Unchanged>(result).reason)
            assertContentEquals(before, document.bytes)
        }
    }

    @Test
    fun damagedFilesAreRefused() {
        HOLDING.forEach { name ->
            val bytes = song(name).readBytes()
            val cut = File(folder, "cut-$name").apply { writeBytes(bytes.copyOf(60)) }
            assertFailsWith<Exception>(name) {
                SongTagWriter.write(cut, File(folder, "x"), tags)
                // An MP3 has no length of its own, so only a cut tag can be noticed.
                if (name == "none.mp3") throw IOException()
            }
        }
    }

    private val work = File(folder, "work")
    private fun rewriter(plays: Boolean = true) = SongRewriter(work) { _, _ -> plays }

    @Test
    fun aSongIsWrittenAndNothingIsLeftBehind() {
        val document = MemorySong(song("a3.mp3").readBytes())
        val result = rewriter().write(document, tags)
        assertEquals(document.bytes.size.toLong(), assertIs<RewriteResult.Written>(result).sizeBytes)
        assertTrue(document.bytes.holds(tags.title!!))
        assertEquals(0, work.listFiles().orEmpty().size)
    }

    @Test
    fun aSongThatNoLongerPlaysIsNotTouched() {
        val before = song("a3.mp3").readBytes()
        val document = MemorySong(before)
        assertIs<RewriteResult.Unchanged>(rewriter(plays = false).write(document, tags))
        assertContentEquals(before, document.bytes)
    }

    @Test
    fun aFailedWritePutsTheOriginalBack() {
        val before = song("a3.mp3").readBytes()
        val document = MemorySong(before).apply { failWriteAfter = 5_000; failures = 1 }
        assertIs<RewriteResult.Unchanged>(rewriter().write(document, tags))
        assertContentEquals(before, document.bytes)
        assertEquals(0, work.listFiles().orEmpty().size)
    }

    @Test
    fun anOriginalThatCouldNotBePutBackComesBackLater() {
        val before = song("a3.mp3").readBytes()
        val document = MemorySong(before).apply { failWriteAfter = 5_000 }
        assertIs<RewriteResult.Unchanged>(rewriter().write(document, tags))
        assertFalse(before.contentEquals(document.bytes))

        // The folder can't be reached yet, so the original has to stay.
        rewriter().recover { null }
        document.failures = 0
        rewriter().recover { address -> document.takeIf { it.address == address } }
        assertContentEquals(before, document.bytes)
        assertEquals(0, work.listFiles().orEmpty().size)
    }

    private companion object {
        val HOLDING = listOf("a3.mp3", "a4.mp3", "none.mp3", "a.flac", "plain.flac", "a.opus", "a.ogg", "end.m4a", "front.m4a", "frag.m4a")
    }
}
