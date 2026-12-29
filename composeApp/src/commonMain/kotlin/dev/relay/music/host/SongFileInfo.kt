package dev.relay.music.host

import dev.relay.music.model.SongFact
import dev.relay.music.model.SongInfo
import dev.relay.music.model.songCredits
import okio.Buffer
import okio.BufferedSource
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8

/**
 * The credits a song file has in it, read from an MP3, FLAC, Ogg, Opus or M4A file. Null for another kind of
 * file. A damaged file gives what could be read before the damage. Pictures are passed over, not read.
 */
fun songFileInfo(source: BufferedSource): SongInfo? {
    val found = Found()
    val kind = runCatching {
        when {
            source.rangeEquals(0, FLAC) -> "FLAC".also { runCatching { found.flac(source) } }
            source.rangeEquals(0, OGG) -> found.ogg(source)
            source.rangeEquals(4, M4A) -> "M4A".also { runCatching { found.boxes(source, Long.MAX_VALUE) } }
            source.rangeEquals(0, ID3) -> "MP3".also { runCatching { found.id3(source) } }
            else -> return null
        }
    }.getOrNull() ?: return null
    return SongInfo(
        credits = songCredits(found.credits),
        about = (found.about + SongFact("file", listOfNotNull(kind, found.quality).joinToString(", "))).distinctBy(SongFact::label),
    )
}

private val FLAC = "fLaC".encodeUtf8()
private val OGG = "OggS".encodeUtf8()
private val M4A = "ftyp".encodeUtf8()
private val ID3 = "ID3".encodeUtf8()
private val VORBIS_START = ByteString.of(1) + "vorbis".encodeUtf8()
private val VORBIS_COMMENTS = ByteString.of(3) + "vorbis".encodeUtf8()
private val OPUS_START = "OpusHead".encodeUtf8()
private val OPUS_COMMENTS = "OpusTags".encodeUtf8()

/** More than any text in a song file needs; only pictures are larger, and those aren't wanted here. */
private const val MAX_TEXT_BYTES = 256 * 1024L
private const val MAX_COMMENTS_BYTES = 24 * 1024 * 1024L

private operator fun ByteString.plus(other: ByteString): ByteString = Buffer().write(this).write(other).readByteString()

private class Found {
    val credits = mutableListOf<SongFact>()
    val about = mutableListOf<SongFact>()
    var quality: String? = null

    /** [name] is what a FLAC, Ogg or M4A file calls it; the names other files use are turned into these. */
    fun add(name: String, value: String) {
        val text = value.replace('\u0000', ' ').trim().take(MAX_VALUE)
        if (text.isEmpty()) return
        val key = name.uppercase().replace(" ", "").replace("_", "")
        ROLES[key]?.let { credits += SongFact(it, text) }
        ABOUT[key]?.let { label ->
            if (label != TEMPO) about += SongFact(label, text) else if ((text.toFloatOrNull() ?: 0f) > 0f) about += SongFact(label, "$text beats a minute")
        }
        // "Nina Simone (piano)"
        if (key == "PERFORMER") PERFORMER.matchEntire(text)?.let { credits += SongFact(it.groupValues[2].trim().lowercase(), it.groupValues[1].trim()) }
    }

    /** Pairs of a role and a name, as MP3 files keep them. */
    fun addPairs(texts: List<String>) = texts.chunked(2).filter { it.size == 2 && it[1].isNotBlank() && it[0].isNotBlank() }.forEach { (role, name) ->
        val key = role.uppercase().replace(" ", "").replace("_", "")
        credits += SongFact(ROLES[key] ?: PAIR_ROLES[key] ?: role.trim().lowercase().take(40), name.trim().take(MAX_VALUE))
    }

    fun comments(block: BufferedSource) {
        block.skip(block.readIntLe().toLong())
        repeat(block.readIntLe()) {
            val size = block.readIntLe().toLong()
            if (size !in 0..MAX_TEXT_BYTES) block.skip(size) else block.readUtf8(size).let { add(it.substringBefore('='), it.substringAfter('=', "")) }
        }
    }

    fun flac(source: BufferedSource) {
        source.skip(4)
        while (true) {
            val head = source.readInt()
            val size = head.toLong() and 0xFFFFFF
            when (head ushr 24 and 0x7F) {
                0 -> {
                    val block = Buffer().apply { write(source, size) }
                    block.skip(10)
                    val packed = block.readLong()
                    val rate = packed ushr 44
                    val depth = (packed ushr 36 and 0x1F) + 1
                    if (rate > 0) quality = "$depth bit, ${kilohertz(rate)}"
                }
                4 -> comments(Buffer().apply { write(source, size) })
                else -> source.skip(size)
            }
            if (head < 0) return
        }
    }

    /** The second packet of an Ogg file has the details. It can run over many pages when there is a cover in it. */
    fun ogg(source: BufferedSource): String? {
        val packets = mutableListOf(Buffer())
        while (packets.size < 3 && packets.last().size < MAX_COMMENTS_BYTES && source.request(27)) {
            if (source.readByteString(4) != OGG) break
            source.skip(22)
            val lengths = source.readByteArray((source.readByte().toInt() and 0xFF).toLong())
            for (length in lengths) {
                val size = length.toInt() and 0xFF
                packets.last().write(source, size.toLong())
                if (size < 255) packets += Buffer()
            }
        }
        val first = packets.first()
        val second = packets.getOrNull(1) ?: return null
        return when {
            first.rangeEquals(0, VORBIS_START) -> "Ogg Vorbis".also { if (second.rangeEquals(0, VORBIS_COMMENTS)) runCatching { second.skip(7); comments(second) } }
            first.rangeEquals(0, OPUS_START) -> "Opus".also { if (second.rangeEquals(0, OPUS_COMMENTS)) runCatching { second.skip(8); comments(second) } }
            else -> null
        }
    }

    /** Goes through the boxes of an M4A file that lead to its details, and past all others. */
    fun boxes(source: BufferedSource, room: Long) {
        var left = room
        while (left >= 8 && source.request(8)) {
            val short = source.readInt().toLong() and 0xFFFFFFFFL
            val type = source.readByteString(4)
            val name = type.latin()
            val size = if (short == 1L) source.readLong() - 16 else if (short == 0L) return else short - 8
            left -= size + if (short == 1L) 16 else 8
            if (size < 0) return
            when (name) {
                "moov", "udta", "ilst" -> boxes(source, size)
                "meta" -> { source.skip(4); boxes(source, size - 4) }
                "\u00A9wrt", "\u00A9gen", "cprt", "tmpo", "----" ->
                    if (size > MAX_TEXT_BYTES) source.skip(size) else detail(name, Buffer().apply { write(source, size) })
                else -> source.skip(size)
            }
        }
    }

    private fun detail(type: String, box: Buffer) {
        var name = type
        while (box.size >= 8) {
            val size = box.readInt().toLong() - 8
            val kind = box.readUtf8(4)
            if (size !in 0..box.size) return
            val part = Buffer().apply { write(box, size) }
            when (kind) {
                "name" -> { part.skip(4); name = part.readUtf8() }
                "data" -> { part.skip(8); add(name, if (type == "tmpo") part.readShort().toString() else part.readUtf8()) }
            }
        }
    }

    fun id3(source: BufferedSource) {
        source.skip(3)
        val version = source.readByte().toInt()
        source.skip(1)
        val flags = source.readByte().toInt()
        var left = source.readInt().syncsafe()
        if (version !in 3..4 || flags and 0x80 != 0) return
        if (flags and 0x40 != 0) {
            val size = source.readInt()
            val more = if (version == 4) size.syncsafe() - 4 else size.toLong()
            source.skip(more)
            left -= more + 4
        }
        while (left > 10) {
            val id = source.readByteString(4).latin()
            if (!id.all { it in 'A'..'Z' || it in '0'..'9' }) return
            val raw = source.readInt()
            val size = if (version == 4) raw.syncsafe() else raw.toLong()
            val frameFlags = source.readShort().toInt()
            left -= size + 10
            if (size < 0 || left < 0) return
            val wanted = id in FRAMES || id == "TXXX" || id in PAIR_FRAMES
            // Squeezed, locked or split frames are rare, and none of them is needed.
            if (!wanted || size !in 2..MAX_TEXT_BYTES || frameFlags and 0xFF != 0) { source.skip(size); continue }
            val texts = texts(source.readByteArray(size))
            when (id) {
                "TXXX" -> if (texts.size > 1) add(texts[0], texts[1])
                in PAIR_FRAMES -> addPairs(texts)
                else -> texts.forEach { add(FRAMES.getValue(id), it) }
            }
        }
    }

    private fun texts(data: ByteArray): List<String> {
        val body = Buffer().write(data, 1, data.size - 1)
        val text = when (data[0].toInt()) {
            0 -> body.readByteString().latin()
            3 -> body.readUtf8()
            1, 2 -> buildString {
                var little = false
                while (body.size >= 2) {
                    val unit = body.readShort().toInt() and 0xFFFF
                    when {
                        unit == 0xFEFF -> little = false
                        unit == 0xFFFE -> little = true
                        little -> append((unit shl 8 and 0xFF00 or (unit ushr 8)).toChar())
                        else -> append(unit.toChar())
                    }
                }
            }
            else -> ""
        }
        return text.trimEnd('\u0000').split('\u0000')
    }
}

private fun ByteString.latin(): String = buildString { for (index in 0 until size) append((this@latin[index].toInt() and 0xFF).toChar()) }
private fun Int.syncsafe(): Long = (0..3).fold(0L) { value, index -> value or ((this ushr (8 * index) and 0x7F).toLong() shl (7 * index)) }
private fun kilohertz(rate: Long): String = if (rate % 1000 == 0L) "${rate / 1000} kHz" else "${rate / 1000}.${rate % 1000 / 100} kHz"

private const val MAX_VALUE = 300
private const val TEMPO = "tempo"
private val PERFORMER = Regex("(.+?)\\s*\\(([^()]+)\\)")
private val ROLES = mapOf(
    "WRITER" to "written by", "AUTHOR" to "written by", "SONGWRITER" to "written by",
    "COMPOSER" to "composer", "\u00A9WRT" to "composer",
    "LYRICIST" to "lyrics", "PRODUCER" to "producer", "ARRANGER" to "arranged by", "CONDUCTOR" to "conductor",
    "REMIXER" to "remixed by", "ENGINEER" to "engineer", "MIXER" to "mixed by", "MIX" to "mixed by",
)
private val PAIR_ROLES = mapOf("DJMIX" to "mixed by", "MASTERING" to "mastered by")
private val ABOUT = mapOf(
    "GENRE" to "genre", "\u00A9GEN" to "genre", "LABEL" to "label", "PUBLISHER" to "label", "ORGANIZATION" to "label",
    "BPM" to TEMPO, "TMPO" to TEMPO, "ISRC" to "ISRC", "COPYRIGHT" to "copyright", "CPRT" to "copyright",
)
private val FRAMES = mapOf(
    "TCOM" to "COMPOSER", "TEXT" to "LYRICIST", "TPE3" to "CONDUCTOR", "TPE4" to "REMIXER", "TCON" to "GENRE",
    "TPUB" to "LABEL", "TBPM" to "BPM", "TSRC" to "ISRC", "TCOP" to "COPYRIGHT",
)
private val PAIR_FRAMES = setOf("TIPL", "IPLS", "TMCL")
