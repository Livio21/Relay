package dev.relay.music.host

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import okio.Buffer

class FlacTagsTest {
    @Test
    fun readsWhatTheFileSays() {
        val tags = assertNotNull(
            flacTags(
                flac(
                    0 to streamInfo(rate = 44_100, frames = 441_000),
                    4 to comments("title=Këngë", "ARTIST=Ana", "ARTIST=Ben", "ALBUM=Both", "ALBUMARTIST=Ana", "DATE=2024-05-01", "TRACKNUMBER=3/12", "DISCNUMBER=1"),
                    6 to picture(kind = 4, 1, 2),
                    6 to picture(kind = 3, 7, 8, 9),
                ),
            ),
        )
        assertEquals("Këngë", tags.title)
        assertEquals("Ana, Ben", tags.artist)
        assertEquals("Both", tags.album)
        assertEquals("Ana", tags.albumArtist)
        assertEquals("2024-05-01", tags.releaseDate)
        assertEquals(10_000, tags.durationMs)
        assertEquals(3, tags.trackNumber)
        assertEquals(1, tags.discNumber)
        assertContentEquals(byteArrayOf(7, 8, 9), tags.picture)
    }

    @Test
    fun aDamagedPartDoesNotHideTheOthers() {
        val tags = assertNotNull(flacTags(flac(0 to streamInfo(48_000, 48_000), 4 to Buffer().writeIntLe(900), 6 to picture(3, 5))))
        assertNull(tags.title)
        assertEquals(1_000, tags.durationMs)
        assertContentEquals(byteArrayOf(5), tags.picture)
    }

    @Test
    fun otherFilesAreNotFlac() {
        assertNull(flacTags(Buffer().writeUtf8("ID3 and so on")))
        assertNull(flacTags(Buffer()))
    }

    private fun flac(vararg blocks: Pair<Int, Buffer>) = Buffer().apply {
        writeUtf8("fLaC")
        blocks.forEachIndexed { index, (kind, block) ->
            val last = if (index == blocks.lastIndex) 0x80 else 0
            writeInt((last or kind shl 24) or block.size.toInt())
            writeAll(block)
        }
    }

    private fun streamInfo(rate: Long, frames: Long) = Buffer().apply {
        write(ByteArray(10))
        writeLong((rate shl 44) or (1L shl 41) or (15L shl 36) or frames)
        write(ByteArray(16))
    }

    private fun streamInfo(rate: Int, frames: Int) = streamInfo(rate.toLong(), frames.toLong())

    private fun comments(vararg texts: String) = Buffer().apply {
        text("a tool")
        writeIntLe(texts.size)
        texts.forEach { text(it) }
    }

    private fun Buffer.text(text: String) {
        val bytes = text.encodeToByteArray()
        writeIntLe(bytes.size)
        write(bytes)
    }

    private fun picture(kind: Int, vararg bytes: Byte) = Buffer().apply {
        writeInt(kind)
        writeInt(9).writeUtf8("image/png")
        writeInt(0)
        write(ByteArray(16))
        writeInt(bytes.size).write(bytes)
    }
}
