package dev.relay.music.host

import dev.relay.music.model.SongFact
import dev.relay.music.model.SongInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import okio.Buffer
import okio.ByteString.Companion.encodeUtf8

class SongFileInfoTest {
    private fun frame(id: String, text: ByteArray, size: (Int) -> Int = { it }) = Buffer().writeUtf8(id).writeInt(size(text.size)).writeShort(0).write(text)

    private fun mp3(version: Int, vararg frames: Buffer): Buffer {
        val body = Buffer().apply { frames.forEach { writeAll(it) } }
        return Buffer().writeUtf8("ID3").writeByte(version).writeByte(0).writeByte(0).writeInt(syncsafe(body.size.toInt())).apply { writeAll(body); write(ByteArray(64)) }
    }

    private fun syncsafe(value: Int) = (0..3).fold(0) { sum, index -> sum or ((value ushr (7 * index) and 0x7F) shl (8 * index)) }

    private fun comments(vararg lines: String) = Buffer().writeIntLe(4).writeUtf8("test").writeIntLe(lines.size).apply {
        lines.forEach { val line = it.encodeUtf8(); writeIntLe(line.size).write(line) }
    }

    private fun SongInfo?.credit(label: String) = this?.credits?.firstOrNull { it.label == label }?.value
    private fun SongInfo?.about(label: String) = this?.about?.firstOrNull { it.label == label }?.value

    @Test
    fun readsAnMp3sCreditsPastItsCover() {
        val latin = byteArrayOf(0)
        val info = songFileInfo(
            mp3(
                3,
                frame("APIC", ByteArray(500_000)),
                frame("TCOM", latin + "Ana B\u00E9la".map { it.code.toByte() }),
                frame("IPLS", latin + "producer\u0000Cid Dorn\u0000guitar\u0000Eve Faro".encodeToByteArray()),
                frame("TBPM", latin + "0".encodeToByteArray()),
                // Two bytes a letter, the low one first.
                frame("TCON", byteArrayOf(1, 0xFF.toByte(), 0xFE.toByte()) + "Jazz".flatMap { listOf(it.code.toByte(), 0) }),
            ),
        )
        assertEquals("Ana B\u00E9la", info.credit("composer"))
        assertEquals("Cid Dorn", info.credit("producer"))
        assertEquals("Eve Faro", info.credit("guitar"))
        assertEquals("Jazz", info.about("genre"))
        assertNull(info.about("tempo"))
        assertEquals("MP3", info.about("file"))
    }

    @Test
    fun readsTheNewerKindOfMp3() {
        val names = byteArrayOf(3) + ("Long name ".repeat(20) + "\u0000Other").encodeToByteArray()
        val info = songFileInfo(mp3(4, frame("TEXT", names, ::syncsafe), frame("TXXX", byteArrayOf(3) + "PRODUCER\u0000Gil".encodeToByteArray(), ::syncsafe)))
        assertEquals("Long name ".repeat(20).trim() + ", Other", info.credit("lyrics"))
        assertEquals("Gil", info.credit("producer"))
    }

    @Test
    fun readsFlacWithItsQuality() {
        val stream = Buffer().write(ByteArray(10)).writeLong((44_100L shl 44) or (1L shl 41) or (15L shl 36) or 1_000L).write(ByteArray(16))
        val texts = comments("PERFORMER=Hana (piano)", "PERFORMER=Ivo (piano)", "composer=Jan", "LABEL=Kite", "BPM=120")
        val file = Buffer().writeUtf8("fLaC").writeInt(stream.size.toInt()).apply { writeAll(stream) }
            .writeInt((0x84 shl 24) or texts.size.toInt()).apply { writeAll(texts) }
        val info = songFileInfo(file)
        assertEquals("Hana, Ivo", info.credit("piano"))
        assertEquals(listOf("composer", "piano"), info!!.credits.map(SongFact::label))
        assertEquals("FLAC, 16 bit, 44.1 kHz", info.about("file"))
        assertEquals("120 beats a minute", info.about("tempo"))
    }

    @Test
    fun readsOpusDetailsThatRunOverPages() {
        val packet = Buffer().writeUtf8("OpusTags").apply { writeAll(comments("LYRICIST=Kim", "PICTURE=" + "x".repeat(70_000))) }
        fun page(body: Buffer, lengths: List<Int>) = Buffer().writeUtf8("OggS").write(ByteArray(22)).writeByte(lengths.size)
            .apply { lengths.forEach { writeByte(it) }; write(body, lengths.sum().toLong()) }
        val file = page(Buffer().writeUtf8("OpusHead").write(ByteArray(11)), listOf(19))
        while (packet.size > 0) {
            val whole = minOf(packet.size / 255, 255).toInt()
            val lengths = List(whole) { 255 } + if (whole < 255) listOf((packet.size - whole * 255).toInt()) else emptyList()
            file.writeAll(page(packet, lengths))
        }
        val info = songFileInfo(file)
        assertEquals("Kim", info.credit("lyrics"))
        assertEquals("Opus", info.about("file"))
    }

    @Test
    fun readsM4aDetailsAfterTheMusic() {
        fun box(type: String, body: Buffer) = Buffer().writeInt(body.size.toInt() + 8).write(ByteArray(4) { type[it].code.toByte() }).apply { writeAll(body) }
        fun data(text: String) = box("data", Buffer().writeInt(1).writeInt(0).writeUtf8(text))
        val own = Buffer().apply {
            writeAll(box("mean", Buffer().writeInt(0).writeUtf8("com.apple.iTunes")))
            writeAll(box("name", Buffer().writeInt(0).writeUtf8("PRODUCER")))
            writeAll(data("Lea"))
        }
        val list = Buffer().apply { writeAll(box("covr", Buffer().write(ByteArray(300_000)))); writeAll(box("\u00A9wrt", data("Mio"))); writeAll(box("----", own)) }
        val meta = Buffer().writeInt(0).apply { writeAll(box("hdlr", Buffer().write(ByteArray(25)))); writeAll(box("ilst", list)) }
        val file = box("ftyp", Buffer().writeUtf8("M4A ").writeInt(0)).apply {
            writeAll(box("mdat", Buffer().write(ByteArray(9_000))))
            writeAll(box("moov", Buffer().apply { writeAll(box("mvhd", Buffer().write(ByteArray(100)))); writeAll(box("udta", box("meta", meta))) }))
        }
        val info = songFileInfo(file)
        assertEquals("Mio", info.credit("composer"))
        assertEquals("Lea", info.credit("producer"))
    }

    @Test
    fun aDamagedFileGivesWhatCouldBeRead() {
        assertNull(songFileInfo(Buffer().writeUtf8("not a song at all")))
        assertNull(songFileInfo(Buffer()))
        val cut = mp3(3, frame("TCOM", byteArrayOf(0) + "Noa".encodeToByteArray()), frame("TPUB", ByteArray(90)))
        assertEquals("Noa", songFileInfo(Buffer().apply { write(cut, 60) }).credit("composer"))
    }

    @Test
    fun whatIsLookedUpOnlyFillsGaps() {
        val inFile = SongInfo(credits = listOf(SongFact("producer", "Ola")))
        val both = inFile.with(listOf(SongFact("producer", "Someone else"), SongFact("written by", "Pia")))
        assertEquals(listOf(SongFact("written by", "Pia"), SongFact("producer", "Ola")), both.credits)
        assertTrue(both.lookedUp)
        assertEquals(inFile, inFile.with(emptyList()))
    }
}
