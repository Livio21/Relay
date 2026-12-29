package dev.relay.music.library

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import okio.ByteString.Companion.toByteString

/** The details to put into a song file. Null leaves what the file already says. */
internal class SongTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val date: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    /** A JPEG or PNG picture. */
    val cover: ByteArray? = null,
) {
    val coverIsPng: Boolean get() = cover != null && cover.size > 4 && cover[0] == 0x89.toByte() && cover[1] == 'P'.code.toByte()
    val coverMime: String get() = if (coverIsPng) "image/png" else "image/jpeg"
}

internal enum class SongFormat(val label: String, val holdsTags: Boolean) {
    MP3("MP3", true),
    FLAC("FLAC", true),
    M4A("M4A", true),
    OGG("OGG", true),
    WAV("WAV", false),
    AAC("AAC", false),
    WEBM("WebM", false),
    OTHER("this kind of", false),
}

/** The file is built in a way that Relay does not change, so it is left alone. */
internal class UnusualSongFile(message: String) : IOException(message)

/**
 * Writes tags into a copy of a song file. The audio is copied byte for byte and never encoded again.
 * What a file is comes from its first bytes, because a download's name can be wrong about it.
 */
internal object SongTagWriter {
    fun formatOf(file: File): SongFormat = RandomAccessFile(file, "r").use { it.format() }

    /** Writes [from] with [tags] to [to]. Details that are not in [tags] stay as they are in the file. */
    fun write(from: File, to: File, tags: SongTags) {
        RandomAccessFile(from, "r").use { song ->
            to.outputStream().buffered(COPY_BYTES).use { out ->
                when (val format = song.format()) {
                    SongFormat.MP3 -> writeMp3(song, out, tags)
                    SongFormat.FLAC -> writeFlac(song, out, tags)
                    SongFormat.M4A -> writeM4a(song, out, tags)
                    SongFormat.OGG -> writeOgg(song, out, tags)
                    else -> throw UnusualSongFile("${format.label} files can't hold song details.")
                }
            }
        }
    }

    /** The same for two files whose audio is the same, whatever their tags say. */
    fun audioDigest(file: File): ByteArray = RandomAccessFile(file, "r").use { song ->
        val digest = MessageDigest.getInstance("SHA-256")
        val sink = object : OutputStream() {
            override fun write(b: Int) = digest.update(b.toByte())
            override fun write(b: ByteArray, off: Int, len: Int) = digest.update(b, off, len)
        }
        when (song.format()) {
            SongFormat.MP3 -> song.copyTo(sink, song.id3End(), song.length())
            SongFormat.FLAC -> song.copyTo(sink, song.flacBlocks().second, song.length())
            SongFormat.M4A -> digestM4a(song, sink)
            SongFormat.OGG -> digestOgg(song, sink)
            else -> song.copyTo(sink, 0, song.length())
        }
        digest.digest()
    }

    private fun RandomAccessFile.format(): SongFormat {
        val head = bytesAt(0, minOf(12L, length()).toInt())
        fun has(text: String, at: Int = 0) = head.size >= at + text.length && text.indices.all { head[at + it] == text[it].code.toByte() }
        return when {
            has("fLaC") -> SongFormat.FLAC
            has("ftyp", 4) -> SongFormat.M4A
            has("OggS") -> SongFormat.OGG
            has("RIFF") && has("WAVE", 8) -> SongFormat.WAV
            head.size >= 4 && head.int(0) == 0x1A45DFA3 -> SongFormat.WEBM
            else -> {
                val start = firstSound(if (has("ID3")) id3End() else 0)
                val sync = if (start + 2 <= length()) bytesAt(start, 2) else ByteArray(2)
                val second = sync[1].toInt() and 0xFF
                when {
                    sync[0] != 0xFF.toByte() || second and 0xE0 != 0xE0 -> SongFormat.OTHER
                    second and 0x06 == 0 -> SongFormat.AAC
                    else -> SongFormat.MP3
                }
            }
        }
    }

    /** Some files have empty bytes between the tag and the music. */
    private fun RandomAccessFile.firstSound(from: Long): Long {
        val gap = bytesAt(from, minOf(4096L, length() - from).coerceAtLeast(0).toInt())
        return from + gap.indexOfFirst { it != 0.toByte() }.coerceAtLeast(0)
    }

    // MP3: an ID3 tag in front of the music.

    private fun RandomAccessFile.id3End(): Long {
        if (length() < 10) return 0
        val head = bytesAt(0, 10)
        if (String(head, 0, 3, Charsets.ISO_8859_1) != "ID3") return 0
        val footer = if (head[3] >= 4 && head[5].toInt() and 0x10 != 0) 10 else 0
        return (10L + head.syncsafe(6) + footer).also { if (it > length()) throw UnusualSongFile("The song's tag is damaged.") }
    }

    private class Id3Frame(val id: String, val flags: ByteArray, val data: ByteArray)

    private fun writeMp3(song: RandomAccessFile, out: OutputStream, tags: SongTags) {
        val end = song.id3End()
        val version = if (end == 0L) 3 else song.bytesAt(3, 1)[0].toInt()
        val old = if (end == 0L) emptyList() else song.id3Frames(version)
        val new = buildList {
            fun text(id: String, value: String?) {
                value ?: return
                val data = when {
                    value.all { it.code in 1..126 } -> byteArrayOf(0) + value.toByteArray(Charsets.ISO_8859_1)
                    version == 4 -> byteArrayOf(3) + value.toByteArray(Charsets.UTF_8)
                    else -> byteArrayOf(1, 0xFF.toByte(), 0xFE.toByte()) + value.toByteArray(Charsets.UTF_16LE)
                }
                add(Id3Frame(id, ByteArray(2), data))
            }
            text("TIT2", tags.title)
            text("TPE1", tags.artist)
            text("TALB", tags.album)
            text("TPE2", tags.albumArtist)
            if (version == 4) text("TDRC", tags.date) else text("TYER", tags.date?.take(4)?.takeIf { year -> year.length == 4 && year.all(Char::isDigit) })
            fun numbered(id: String, number: Int?) = text(id, number?.let { withTotal(it, old.firstOrNull { frame -> frame.id == id }?.plainText()) })
            numbered("TRCK", tags.trackNumber)
            numbered("TPOS", tags.discNumber)
            tags.cover?.let { cover ->
                add(Id3Frame("APIC", ByteArray(2), byteArrayOf(0) + tags.coverMime.toByteArray() + byteArrayOf(0, FRONT_COVER.toByte(), 0) + cover))
            }
        }
        val replaced = new.mapTo(hashSetOf()) { it.id }
        val kept = old.filterNot { it.id in replaced && (it.id != "APIC" || it.pictureKind() in setOf(0, FRONT_COVER)) }
        val body = ByteArrayOutputStream()
        (new + kept).forEach { frame ->
            body.write(frame.id.toByteArray(Charsets.ISO_8859_1))
            body.write(if (version == 4) syncsafe(frame.data.size) else frame.data.size.bigEndian())
            body.write(frame.flags)
            body.write(frame.data)
        }
        body.write(ByteArray(PADDING))
        out.write("ID3".toByteArray())
        out.write(byteArrayOf(version.toByte(), 0, 0))
        out.write(syncsafe(body.size()))
        body.writeTo(out)
        song.copyTo(out, end, song.length())
    }

    private fun RandomAccessFile.id3Frames(version: Int): List<Id3Frame> {
        if (version != 3 && version != 4) throw UnusualSongFile("The song has an old kind of tag that Relay can't change.")
        val head = bytesAt(0, 10)
        var body = bytesAt(10, head.syncsafe(6))
        val flags = head[5].toInt()
        // In version 4 each frame says this for itself.
        if (version == 3 && flags and 0x80 != 0) body = body.withoutUnsynchronisation()
        var at = if (flags and 0x40 == 0 || body.size < 4) 0 else if (version == 3) 4 + body.int(0) else body.syncsafe(0)
        val damaged = { throw UnusualSongFile("The song's tag is damaged.") }
        if (at !in 0..body.size) damaged()
        return buildList {
            while (at + 10 <= body.size && body[at] != 0.toByte()) {
                val id = String(body, at, 4, Charsets.ISO_8859_1)
                if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) damaged()
                if (version == 4 && (4..7).any { body[at + it] < 0 }) damaged()
                val size = if (version == 4) body.syncsafe(at + 4) else body.int(at + 4)
                if (size < 0 || size > body.size - at - 10) damaged()
                add(Id3Frame(id, body.copyOfRange(at + 8, at + 10), body.copyOfRange(at + 10, at + 10 + size)))
                at += 10 + size
            }
        }
    }

    private fun Id3Frame.plainText(): String? = data.takeIf { it.isNotEmpty() && (it[0] == 0.toByte() || it[0] == 3.toByte()) }
        ?.let { String(it, 1, it.size - 1, Charsets.UTF_8).trimEnd('\u0000') }

    private fun Id3Frame.pictureKind(): Int? {
        val mimeEnd = (1 until data.size).firstOrNull { data[it] == 0.toByte() } ?: return null
        return data.getOrNull(mimeEnd + 1)?.toInt()
    }

    private fun ByteArray.withoutUnsynchronisation(): ByteArray {
        val plain = ByteArrayOutputStream(size)
        forEachIndexed { index, byte ->
            if (byte != 0.toByte() || index == 0 || this[index - 1] != 0xFF.toByte()) plain.write(byte.toInt())
        }
        return plain.toByteArray()
    }

    /** Keeps the total of a number such as `3/12`. */
    private fun withTotal(number: Int, old: String?): String =
        old?.substringAfter('/', "")?.toIntOrNull()?.let { "$number/$it" } ?: number.toString()

    // FLAC and OGG share the way their comments are written.

    private fun commentsWith(old: ByteArray?, tags: SongTags, coverInside: Boolean): ByteArray {
        var vendor = "Relay".toByteArray()
        val lines = mutableListOf<ByteArray>()
        if (old != null) {
            var at = 0
            fun next(): ByteArray {
                if (at + 4 > old.size) throw UnusualSongFile("The song's details are damaged.")
                val size = old.littleEndian(at)
                if (size < 0 || size > old.size - at - 4) throw UnusualSongFile("The song's details are damaged.")
                return old.copyOfRange(at + 4, at + 4 + size).also { at += 4 + size }
            }
            vendor = next()
            if (at + 4 > old.size) throw UnusualSongFile("The song's details are damaged.")
            val count = old.littleEndian(at)
            at += 4
            repeat(count) { lines += next() }
        }
        val new = buildList {
            fun line(key: String, value: String?) { if (value != null) add(key to value) }
            line("TITLE", tags.title)
            line("ARTIST", tags.artist)
            line("ALBUM", tags.album)
            line("ALBUMARTIST", tags.albumArtist)
            line("DATE", tags.date)
            line("TRACKNUMBER", tags.trackNumber?.toString())
            line("DISCNUMBER", tags.discNumber?.toString())
            if (coverInside && tags.cover != null) line("METADATA_BLOCK_PICTURE", picture(tags).toByteString().base64())
        }
        val replaced = new.mapTo(hashSetOf()) { it.first }
        if ("METADATA_BLOCK_PICTURE" in replaced) replaced += "COVERART"
        val kept = lines.filterNot { String(it, 0, minOf(it.size, 64), Charsets.UTF_8).substringBefore('=').uppercase() in replaced }
        val out = ByteArrayOutputStream()
        fun put(bytes: ByteArray) { out.write(bytes.size.littleEndian()); out.write(bytes) }
        put(vendor)
        out.write((kept.size + new.size).littleEndian())
        new.forEach { (key, value) -> put("$key=$value".toByteArray()) }
        kept.forEach(::put)
        return out.toByteArray()
    }

    private fun picture(tags: SongTags): ByteArray {
        val cover = tags.cover!!
        val mime = tags.coverMime.toByteArray()
        // Width, height, depth and colours may be zero, which means that the reader looks for itself.
        return FRONT_COVER.bigEndian() + mime.size.bigEndian() + mime + 0.bigEndian() + ByteArray(16) + cover.size.bigEndian() + cover
    }

    /** The blocks before the music, and where the music starts. */
    private fun RandomAccessFile.flacBlocks(): Pair<List<Pair<Int, ByteArray>>, Long> {
        var at = 4L
        val blocks = mutableListOf<Pair<Int, ByteArray>>()
        while (true) {
            if (at + 4 > length()) throw UnusualSongFile("The song file is damaged.")
            val head = bytesAt(at, 4).int(0)
            val size = head and 0xFFFFFF
            if (at + 4 + size > length()) throw UnusualSongFile("The song file is damaged.")
            blocks += (head ushr 24 and 0x7F) to bytesAt(at + 4, size)
            at += 4 + size
            if (head < 0) return blocks to at
        }
    }

    private fun writeFlac(song: RandomAccessFile, out: OutputStream, tags: SongTags) {
        val (old, music) = song.flacBlocks()
        val kept = old.filterNot { (type, data) ->
            type == FLAC_PADDING || type == FLAC_COMMENTS ||
                (type == FLAC_PICTURE && tags.cover != null && data.size >= 4 && data.int(0) in setOf(0, FRONT_COVER))
        }
        val comments = commentsWith(old.firstOrNull { it.first == FLAC_COMMENTS }?.second, tags, coverInside = false)
        // The first block has to stay the first.
        val blocks = kept.take(1) + (FLAC_COMMENTS to comments) + kept.drop(1) +
            listOfNotNull(tags.cover?.let { FLAC_PICTURE to picture(tags) }) + (FLAC_PADDING to ByteArray(PADDING))
        out.write("fLaC".toByteArray())
        blocks.forEachIndexed { index, (type, data) ->
            if (data.size > 0xFFFFFF) throw UnusualSongFile("The cover is too large for a FLAC file.")
            out.write(((if (index == blocks.lastIndex) 0x80 else 0) or type shl 24 or data.size).bigEndian())
            out.write(data)
        }
        song.copyTo(out, music, song.length())
    }

    // OGG: the comments are the second packet, so its pages are laid out again and the rest renumbered.

    private class OggPage(val head: ByteArray, val body: ByteArray) {
        val flags get() = head[5].toInt()
        val serial get() = head.littleEndian(14)
        val number get() = head.littleEndian(18)
        val lengths get() = head.copyOfRange(27, head.size).map { it.toInt() and 0xFF }
    }

    private fun RandomAccessFile.oggPage(at: Long): OggPage {
        val damaged = UnusualSongFile("The song file is damaged.")
        if (at + 27 > length()) throw damaged
        val start = bytesAt(at, 27)
        if (String(start, 0, 4, Charsets.ISO_8859_1) != "OggS") throw damaged
        val head = start + bytesAt(at + 27, start[26].toInt() and 0xFF)
        val size = head.drop(27).sumOf { it.toInt() and 0xFF }
        if (at + head.size + size > length()) throw damaged
        return OggPage(head, bytesAt(at + head.size, size))
    }

    private class OggStart(val packets: List<ByteArray>, val serial: Int, val pages: Int, val music: Long)

    private fun RandomAccessFile.oggStart(): OggStart {
        val packets = mutableListOf<ByteArray>()
        val open = ByteArrayOutputStream()
        var at = 0L
        var pages = 0
        var serial = 0
        var needed = 2
        while (packets.size < needed) {
            val page = oggPage(at)
            if (pages == 0) serial = page.serial else if (page.serial != serial) throw UnusualSongFile("The song file holds more than one stream.")
            var inBody = 0
            page.lengths.forEach { length ->
                open.write(page.body, inBody, length)
                inBody += length
                if (length < 255) { packets += open.toByteArray(); open.reset() }
            }
            if (pages == 0) needed = when {
                packets.size == 1 && packets[0].startsWith("OpusHead") -> 2
                packets.size == 1 && packets[0].startsWith("\u0001vorbis") -> 3
                else -> throw UnusualSongFile("Relay can't put details into this kind of OGG file.")
            }
            pages++
            at += page.head.size + page.body.size
            if (open.size() > MAX_HEADER) throw UnusualSongFile("The song's details are too large.")
        }
        if (packets.size != needed || open.size() > 0) throw UnusualSongFile("The song file is laid out in an unusual way.")
        return OggStart(packets, serial, pages, at)
    }

    private fun writeOgg(song: RandomAccessFile, out: OutputStream, tags: SongTags) {
        val start = song.oggStart()
        val opus = start.packets.size == 2
        val mark = if (opus) "OpusTags" else "\u0003vorbis"
        val old = start.packets[1]
        if (!old.startsWith(mark)) throw UnusualSongFile("The song's details are damaged.")
        val comments = mark.toByteArray(Charsets.ISO_8859_1) +
            commentsWith(old.copyOfRange(mark.length, old.size), tags, coverInside = true) + if (opus) ByteArray(0) else byteArrayOf(1)
        var number = 0
        fun page(flags: Int, position: Long, lengths: ByteArray, body: ByteArray) {
            val head = ByteArray(27 + lengths.size)
            "OggS".toByteArray().copyInto(head)
            head[5] = flags.toByte()
            repeat(8) { head[6 + it] = (position ushr (8 * it)).toByte() }
            start.serial.littleEndian().copyInto(head, 14)
            number++.littleEndian().copyInto(head, 18)
            head[26] = lengths.size.toByte()
            lengths.copyInto(head, 27)
            checksum(head, body).littleEndian().copyInto(head, 22)
            out.write(head)
            out.write(body)
        }
        val first = start.packets[0]
        page(2, 0, byteArrayOf(first.size.toByte()), first)
        val rest = listOf(comments) + start.packets.drop(2)
        val lengths = rest.flatMap { packet -> List(packet.size / 255) { 255 } + packet.size % 255 }
        val body = rest.reduce(ByteArray::plus)
        var written = 0
        lengths.chunked(255).forEachIndexed { index, part ->
            val size = part.sum()
            val continues = index > 0 && lengths[index * 255 - 1] == 255
            val finishes = part.any { it < 255 }
            page(if (continues) 1 else 0, if (finishes) 0 else -1, ByteArray(part.size) { part[it].toByte() }, body.copyOfRange(written, written + size))
            written += size
        }
        val shift = number - start.pages
        song.oggMusic(start) { page ->
            (page.number + shift).littleEndian().copyInto(page.head, 18)
            0.littleEndian().copyInto(page.head, 22)
            checksum(page.head, page.body).littleEndian().copyInto(page.head, 22)
            out.write(page.head)
            out.write(page.body)
        }
    }

    private fun RandomAccessFile.oggMusic(start: OggStart, each: (OggPage) -> Unit) {
        var at = start.music
        while (at < length()) {
            val page = oggPage(at)
            if (page.serial != start.serial || page.flags and 2 != 0) throw UnusualSongFile("The song file holds more than one stream.")
            at += page.head.size + page.body.size
            each(page)
        }
    }

    private fun digestOgg(song: RandomAccessFile, sink: OutputStream) {
        val start = song.oggStart()
        sink.write(start.packets[0])
        start.packets.drop(2).forEach { sink.write(it) }
        song.oggMusic(start) { page ->
            sink.write(page.head, 5, 9)
            sink.write(page.head, 26, page.head.size - 26)
            sink.write(page.body)
        }
    }

    private val CHECKSUMS = IntArray(256) { index ->
        var value = index shl 24
        repeat(8) { value = if (value < 0) value shl 1 xor 0x04C11DB7 else value shl 1 }
        value
    }

    private fun checksum(vararg parts: ByteArray): Int {
        var sum = 0
        parts.forEach { part -> part.forEach { sum = sum shl 8 xor CHECKSUMS[(sum ushr 24 xor it.toInt()) and 0xFF] } }
        return sum
    }

    // M4A: boxes inside boxes. The one with the details grows, so what points past it moves along.

    private class Box(val type: String, val start: Long, val size: Long)

    private fun RandomAccessFile.boxes(): List<Box> = buildList {
        var at = 0L
        while (at < length()) {
            if (at + 8 > length()) throw UnusualSongFile("The song file is damaged.")
            val head = bytesAt(at, 8)
            val size = when (val short = head.int(0).toLong() and 0xFFFFFFFFL) {
                0L -> length() - at
                1L -> bytesAt(at + 8, 8).long(0)
                else -> short
            }
            if (size < 8 || size > length() - at) throw UnusualSongFile("The song file is damaged.")
            add(Box(String(head, 4, 4, Charsets.ISO_8859_1), at, size))
            at += size
        }
    }

    private class Atom(val type: String, val data: ByteArray)

    private fun atoms(data: ByteArray, from: Int = 0): List<Atom> = buildList {
        var at = from
        while (at + 8 <= data.size) {
            val size = data.int(at)
            // Four empty bytes may end a list.
            if (size == 0) break
            if (size < 8 || size > data.size - at) throw UnusualSongFile("The song's details are damaged.")
            add(Atom(String(data, at + 4, 4, Charsets.ISO_8859_1), data.copyOfRange(at + 8, at + size)))
            at += size
        }
    }

    private fun atom(type: String, vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write((8 + parts.sumOf { it.size }).bigEndian())
        out.write(type.toByteArray(Charsets.ISO_8859_1))
        parts.forEach { out.write(it) }
        return out.toByteArray()
    }

    private fun List<Atom>.bytes(): ByteArray = ByteArrayOutputStream().also { out -> forEach { out.write(atom(it.type, it.data)) } }.toByteArray()

    /** Puts [change] of the first box of [type] in its place, or adds one at the end. */
    private fun List<Atom>.changing(type: String, change: (ByteArray?) -> ByteArray): List<Atom> {
        val index = indexOfFirst { it.type == type }
        return if (index < 0) this + Atom(type, change(null)) else mapIndexed { at, atom -> if (at == index) Atom(type, change(atom.data)) else atom }
    }

    private fun RandomAccessFile.moov(boxes: List<Box>): Pair<Box, ByteArray> {
        val moov = boxes.singleOrNull { it.type == "moov" } ?: throw UnusualSongFile("The song file is damaged.")
        if (moov.size > MAX_HEADER) throw UnusualSongFile("The song's details are too large.")
        val head = if (bytesAt(moov.start, 4).int(0) == 1) 16 else 8
        return moov to bytesAt(moov.start + head, (moov.size - head).toInt())
    }

    private fun writeM4a(song: RandomAccessFile, out: OutputStream, tags: SongTags) {
        val boxes = song.boxes()
        val (moov, old) = song.moov(boxes)
        val changed = atoms(old).changing("udta") { udta ->
            atoms(udta ?: ByteArray(0)).changing("meta") { meta ->
                // Apple's own files leave out the four bytes of the version.
                val plain = meta != null && meta.size >= 8 && String(meta, 4, 4, Charsets.ISO_8859_1) == "hdlr"
                val items = when {
                    meta == null -> listOf(Atom("hdlr", ByteArray(8) + "mdirappl".toByteArray() + ByteArray(9)))
                    else -> atoms(meta, if (plain) 0 else 4)
                }
                (if (plain) ByteArray(0) else meta?.copyOf(4) ?: ByteArray(4)) + items.changing("ilst") { details(it, tags) }.bytes()
            }.bytes()
        }.bytes()
        val grown = changed.size + 8 - moov.size
        val end = moov.start + moov.size
        if (boxes.any { it.type == "sidx" && it.start < moov.start }) throw UnusualSongFile("The song file is laid out in an unusual way.")
        boxes.filter { it.type == "moof" }.forEach { song.checkFragment(it) }
        moveChunks(changed) { if (it >= end) it + grown else it }
        boxes.forEach { box ->
            when (box.type) {
                "moov" -> { out.write((changed.size + 8).bigEndian()); out.write("moov".toByteArray()); out.write(changed) }
                // An index of places that have moved. Players do without it.
                "mfra" -> { song.copyTo(out, box.start, box.start + 4); out.write("free".toByteArray()); song.copyTo(out, box.start + 8, box.start + box.size) }
                else -> song.copyTo(out, box.start, box.start + box.size)
            }
        }
    }

    private fun details(old: ByteArray?, tags: SongTags): ByteArray {
        val items = atoms(old ?: ByteArray(0))
        fun value(kind: Int, data: ByteArray) = atom("data", kind.bigEndian(), ByteArray(4), data)
        val new = buildList {
            fun text(type: String, value: String?) { if (value != null) add(Atom(type, value(1, value.toByteArray()))) }
            text("\u00A9nam", tags.title)
            text("\u00A9ART", tags.artist)
            text("\u00A9alb", tags.album)
            text("aART", tags.albumArtist)
            text("\u00A9day", tags.date)
            fun numbered(type: String, number: Int?, size: Int) {
                number ?: return
                // 8 bytes of the inner box's head, 8 of its kind, then two empty ones, the number and the total.
                val total = items.firstOrNull { it.type == type }?.data?.takeIf { it.size >= 22 }?.copyOfRange(20, 22) ?: ByteArray(2)
                add(Atom(type, value(0, (byteArrayOf(0, 0, (number shr 8).toByte(), number.toByte()) + total).copyOf(size))))
            }
            numbered("trkn", tags.trackNumber, 8)
            numbered("disk", tags.discNumber, 6)
            tags.cover?.let { add(Atom("covr", value(if (tags.coverIsPng) 14 else 13, it))) }
        }
        val replaced = new.mapTo(hashSetOf()) { it.type }
        return (new + items.filterNot { it.type in replaced }).bytes()
    }

    /** Fragments that say where they are from the start of the file would point to the wrong place. */
    private fun RandomAccessFile.checkFragment(moof: Box) {
        if (moof.size > MAX_HEADER) throw UnusualSongFile("The song file is damaged.")
        atoms(bytesAt(moof.start + 8, (moof.size - 8).toInt())).filter { it.type == "traf" }.forEach { traf ->
            atoms(traf.data).filter { it.type == "tfhd" && it.data.size >= 4 }.forEach {
                if (it.data.int(0) and 1 != 0) throw UnusualSongFile("The song file is laid out in an unusual way.")
            }
        }
    }

    /** Calls [move] with where each piece of music is, and writes its answer in the place of it. */
    private fun moveChunks(data: ByteArray, from: Int = 0, to: Int = data.size, move: (Long) -> Long) {
        var at = from
        while (at + 8 <= to) {
            val size = data.int(at)
            if (size == 0) break
            if (size < 8 || size > to - at) throw UnusualSongFile("The song file is damaged.")
            when (String(data, at + 4, 4, Charsets.ISO_8859_1)) {
                "trak", "mdia", "minf", "stbl" -> moveChunks(data, at + 8, at + size, move)
                "stco" -> repeat(chunkCount(data, at, size, 4)) { index ->
                    val moved = move(data.int(at + 16 + index * 4).toLong() and 0xFFFFFFFFL)
                    if (moved > 0xFFFFFFFFL) throw UnusualSongFile("The song file is too large.")
                    moved.toInt().bigEndian().copyInto(data, at + 16 + index * 4)
                }
                "co64" -> repeat(chunkCount(data, at, size, 8)) { index ->
                    val moved = move(data.long(at + 16 + index * 8))
                    (moved ushr 32).toInt().bigEndian().copyInto(data, at + 16 + index * 8)
                    moved.toInt().bigEndian().copyInto(data, at + 20 + index * 8)
                }
                "saio" -> throw UnusualSongFile("The song file is protected.")
            }
            at += size
        }
    }

    private fun chunkCount(data: ByteArray, at: Int, size: Int, width: Int): Int {
        val count = if (size >= 16) data.int(at + 12) else -1
        if (count < 0 || count > (size - 16) / width) throw UnusualSongFile("The song file is damaged.")
        return count
    }

    private fun digestM4a(song: RandomAccessFile, sink: OutputStream) {
        val boxes = song.boxes()
        boxes.filterNot { it.type in setOf("moov", "mfra", "free") }.forEach { song.copyTo(sink, it.start, it.start + it.size) }
        val (_, moov) = song.moov(boxes)
        // What describes the sound, then the first bytes of each piece as the file itself finds them.
        val places = mutableListOf<Long>()
        moveChunks(moov) { places += it; 0 }
        atoms(moov).filterNot { it.type == "udta" }.forEach { sink.write(atom(it.type, it.data)) }
        places.forEach { at ->
            if (at !in 0 until song.length()) throw UnusualSongFile("The song file is damaged.")
            sink.write(song.bytesAt(at, minOf(16L, song.length() - at).toInt()))
        }
    }

    // Bytes.

    private fun RandomAccessFile.bytesAt(at: Long, size: Int): ByteArray = ByteArray(size).also { seek(at); readFully(it) }

    private fun RandomAccessFile.copyTo(out: OutputStream, from: Long, to: Long) {
        seek(from)
        val buffer = ByteArray(COPY_BYTES)
        var left = to - from
        while (left > 0) {
            val read = read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (read < 0) throw IOException("The song file ended too early.")
            out.write(buffer, 0, read)
            left -= read
        }
    }

    private fun ByteArray.startsWith(text: String) = size >= text.length && text.indices.all { this[it] == text[it].code.toByte() }
    private fun ByteArray.int(at: Int): Int = (0..3).fold(0) { value, index -> value shl 8 or (this[at + index].toInt() and 0xFF) }
    private fun ByteArray.long(at: Int): Long = int(at).toLong() shl 32 or (int(at + 4).toLong() and 0xFFFFFFFFL)
    private fun ByteArray.littleEndian(at: Int): Int = (3 downTo 0).fold(0) { value, index -> value shl 8 or (this[at + index].toInt() and 0xFF) }
    private fun ByteArray.syncsafe(at: Int): Int = (0..3).fold(0) { value, index -> value shl 7 or (this[at + index].toInt() and 0x7F) }
    private fun Int.bigEndian() = ByteArray(4) { (this ushr (24 - 8 * it)).toByte() }
    private fun Int.littleEndian() = ByteArray(4) { (this ushr (8 * it)).toByte() }
    private fun syncsafe(value: Int): ByteArray {
        if (value > 0x0FFFFFFF) throw UnusualSongFile("The cover is too large.")
        return ByteArray(4) { (value ushr (21 - 7 * it) and 0x7F).toByte() }
    }

    private const val FRONT_COVER = 3
    private const val FLAC_PADDING = 1
    private const val FLAC_COMMENTS = 4
    private const val FLAC_PICTURE = 6
    private const val PADDING = 1024
    private const val COPY_BYTES = 256 * 1024
    private const val MAX_HEADER = 64 * 1024 * 1024
}
