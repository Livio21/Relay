package dev.relay.music.desktop

import dev.relay.music.model.Track
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.security.MessageDigest
import java.util.logging.Level
import java.util.logging.Logger
import javax.imageio.ImageIO
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag

/** What a music file says about itself, kept so that the next start only reads files that changed. */
@Serializable
internal data class FileDetails(
    val revision: String,
    val title: String,
    val artist: String = "",
    val album: String? = null,
    val albumArtist: String? = null,
    val releaseDate: String? = null,
    val durationMs: Long? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    /** Name of the cover in Relay's own folder. */
    val cover: String? = null,
    val coverHue: Int? = null,
)

/** Reads the songs in a folder and the folders inside it. Covers and details land in [folder]. */
internal class DesktopLibrary(private val folder: File) {
    private val covers = File(folder, "covers")
    private val detailsFile = File(folder, "library.json")
    private var known: Map<String, FileDetails> =
        runCatching { json.decodeFromString<Map<String, FileDetails>>(detailsFile.readText()) }.getOrDefault(emptyMap())

    suspend fun tracks(root: File): List<Track> = withContext(Dispatchers.IO) {
        require(root.isDirectory && root.canRead()) { "The music folder can't be opened." }
        val files = root.walkTopDown()
            .onEnter { !it.name.startsWith(".") }
            .filter { it.isFile && !it.name.startsWith(".") && it.extension.lowercase() in PLAYABLE }
            .toList()
        val found = coroutineScope {
            files.chunked((files.size / READERS + 1)).map { part ->
                async { part.map { file -> file.uri() to details(file) } }
            }.awaitAll().flatten().toMap()
        }
        if (found != known) {
            known = found
            folder.mkdirs()
            detailsFile.writeText(json.encodeToString(found))
        }
        found.map { (uri, details) -> details.asTrack(uri) }.sortedBy { it.title.lowercase() }
    }

    private fun details(file: File): FileDetails {
        val revision = "${file.lastModified()}:${file.length()}"
        known[file.uri()]?.takeIf { it.revision == revision && (it.cover == null || File(covers, it.cover).isFile) }?.let { return it }
        // The file may still play when its tags can't be read, so it is listed under its own name.
        val nameOnly = FileDetails(revision, file.nameWithoutExtension)
        return runCatching {
            val audio = AudioFileIO.readAs(file, file.extension.lowercase())
            val tag = audio.tag
            val picture = runCatching { tag?.firstArtwork?.binaryData }.getOrNull()?.takeIf { it.isNotEmpty() }
            nameOnly.copy(
                title = tag.text(FieldKey.TITLE) ?: nameOnly.title,
                artist = tag.text(FieldKey.ARTIST).orEmpty(),
                album = tag.text(FieldKey.ALBUM),
                albumArtist = tag.text(FieldKey.ALBUM_ARTIST),
                releaseDate = tag.text(FieldKey.YEAR),
                durationMs = (audio.audioHeader.preciseTrackLength * 1000).toLong().takeIf { it > 0 },
                trackNumber = tag.number(FieldKey.TRACK),
                discNumber = tag.number(FieldKey.DISC_NO),
                cover = picture?.let(::saveCover),
                coverHue = picture?.let(::coverHue),
            )
        }.getOrDefault(nameOnly)
    }

    /** Named by content, so the songs of one album share one file. */
    private fun saveCover(bytes: ByteArray): String {
        val name = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val file = File(covers, name)
        if (file.length() != bytes.size.toLong()) {
            covers.mkdirs()
            val part = File.createTempFile("cover", null, covers)
            part.writeBytes(bytes)
            if (!part.renameTo(file)) part.delete()
        }
        return name
    }

    private fun FileDetails.asTrack(uri: String) = Track(
        id = uri,
        sourceId = LOCAL_SOURCE,
        playbackUri = uri,
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        releaseDate = releaseDate,
        durationMs = durationMs,
        artworkUri = cover?.let { File(covers, it).uri() },
        artworkHue = coverHue,
        trackNumber = trackNumber,
        discNumber = discNumber,
        sourceRevision = revision,
    )

    private companion object {
        const val READERS = 8

        /** The tag reader writes a line for every step; held here, since Java forgets what a logger nobody holds was told. */
        val tagReaderLog: Logger = Logger.getLogger("org.jaudiotagger").apply { level = Level.OFF }
    }
}

/** AAC and Apple Lossless are read by macOS itself, so other computers leave them out. */
private val PLAYABLE = setOf("mp3", "flac", "wav") + if (isMac) setOf("m4a", "m4b", "aac", "aif", "aiff") else emptySet()

internal const val LOCAL_SOURCE = "desktop-local"

private fun File.uri() = absoluteFile.toURI().toString()

private fun Tag?.text(key: FieldKey): String? =
    runCatching { this?.getFirst(key)?.trim(' ', '\u0000') }.getOrNull()?.takeIf { it.isNotBlank() }

private fun Tag?.number(key: FieldKey): Int? = text(key)?.substringBefore('/')?.trim()?.toIntOrNull()

/** The cover's main colour in degrees, or null when it has none. The same sum as on Android. */
internal fun coverHue(bytes: ByteArray): Int? {
    val image = runCatching { ImageIO.read(bytes.inputStream()) }.getOrNull() ?: return null
    val scale = 48.0 / maxOf(image.width, image.height, 48)
    val small = BufferedImage(
        (image.width * scale).toInt().coerceAtLeast(1),
        (image.height * scale).toInt().coerceAtLeast(1),
        BufferedImage.TYPE_INT_RGB,
    )
    small.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        drawImage(image, 0, 0, small.width, small.height, null)
        dispose()
    }
    var x = 0.0
    var y = 0.0
    val hsb = FloatArray(3)
    for (row in 0 until small.height) for (column in 0 until small.width) {
        val color = Color(small.getRGB(column, row))
        Color.RGBtoHSB(color.red, color.green, color.blue, hsb)
        val weight = hsb[1] * hsb[2]
        val angle = Math.toRadians(hsb[0] * 360.0)
        x += cos(angle) * weight
        y += sin(angle) * weight
    }
    return if (x == 0.0 && y == 0.0) null else ((Math.toDegrees(atan2(y, x)) + 360) % 360).roundToInt()
}
