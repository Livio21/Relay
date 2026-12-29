package dev.relay.music.host

import okio.BufferedSource

private const val FLAC_MARK = 0x664C6143 // "fLaC"
private const val STREAM_INFO = 0
private const val COMMENTS = 4
private const val PICTURE = 6
private const val FRONT_COVER = 3
private const val MAX_BLOCK_BYTES = 0xFFFFFFL

/** What a FLAC file says about itself, or null when [source] isn't one. For devices whose own reader leaves FLAC details out. */
fun flacTags(source: BufferedSource): SongTags? {
    if (!source.request(4) || source.readInt() != FLAC_MARK) return null
    var durationMs: Long? = null
    var texts = emptyMap<String, String>()
    var picture: ByteArray? = null
    var pictureIsFront = false
    while (source.request(4)) {
        val head = source.readInt()
        val size = head.toLong() and MAX_BLOCK_BYTES
        if (!source.request(size)) break
        val block = okio.Buffer().apply { write(source, size) }
        // A block that isn't what it says is passed over; the others still count.
        runCatching {
            when (head ushr 24 and 0x7F) {
                STREAM_INFO -> {
                    block.skip(10)
                    // 20 bits of rate, 3 of channels, 5 of depth and 36 of length.
                    val packed = block.readLong()
                    val rate = packed ushr 44
                    if (rate > 0) durationMs = (packed and 0xFFFFFFFFFL) * 1000 / rate
                }
                COMMENTS -> {
                    block.skip(block.readIntLe().toLong())
                    texts = buildMap {
                        repeat(block.readIntLe()) {
                            val text = block.readUtf8(block.readIntLe().toLong())
                            val name = text.substringBefore('=').uppercase()
                            val value = text.substringAfter('=', "").trim()
                            // A song with several artists says ARTIST several times.
                            if (value.isNotEmpty()) put(name, if (name == "ARTIST" && name in this) "${this[name]}, $value" else this[name] ?: value)
                        }
                    }
                }
                PICTURE -> {
                    val front = block.readInt() == FRONT_COVER
                    repeat(2) { block.skip(block.readInt().toLong()) } // its kind and its description
                    block.skip(16) // its measures
                    val bytes = block.readByteArray(block.readInt().toLong())
                    if (picture == null || front && !pictureIsFront) {
                        picture = bytes
                        pictureIsFront = front
                    }
                }
            }
        }
        if (head < 0) break // the last block
    }
    return SongTags(
        title = texts["TITLE"],
        artist = texts["ARTIST"],
        album = texts["ALBUM"],
        albumArtist = texts["ALBUMARTIST"] ?: texts["ALBUM ARTIST"],
        releaseDate = texts["DATE"] ?: texts["YEAR"],
        durationMs = durationMs,
        trackNumber = tagNumber(texts["TRACKNUMBER"]),
        discNumber = tagNumber(texts["DISCNUMBER"]),
        picture = picture,
    )
}
