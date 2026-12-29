package dev.relay.music.desktop

import dev.relay.music.host.LocalDevice
import dev.relay.music.host.SongTags
import dev.relay.music.host.tagNumber
import java.awt.Desktop
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import dev.relay.music.tracking.SecretPlace
import java.io.File
import java.net.URI
import java.util.TimeZone
import java.util.logging.Level
import java.util.logging.Logger
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag

/** A Mac, or another computer for running and testing Relay on. */
internal object ComputerDevice : LocalDevice {
    override val files = FileSystem.SYSTEM
    override val io = Dispatchers.IO
    override val sourceId = "desktop-local"
    override val musicFolder get() = File(System.getProperty("user.home"), "Music").takeIf(File::isDirectory)?.toOkioPath()

    /** AAC and Apple Lossless are read by macOS itself, so other computers leave them out. */
    override val playable = setOf("mp3", "flac", "wav") + if (isMac) setOf("m4a", "m4b", "aac", "aif", "aiff") else emptySet()

    override fun uri(path: Path) = path.toFile().absoluteFile.toURI().toString()
    override fun path(uri: String) = File(URI(uri)).toOkioPath()
    override fun songId(path: Path) = uri(path)

    override fun tags(path: Path): SongTags {
        val file = path.toFile()
        val audio = AudioFileIO.readAs(file, file.extension.lowercase())
        val tag = audio.tag
        return SongTags(
            title = tag.text(FieldKey.TITLE),
            artist = tag.text(FieldKey.ARTIST),
            album = tag.text(FieldKey.ALBUM),
            albumArtist = tag.text(FieldKey.ALBUM_ARTIST),
            releaseDate = tag.text(FieldKey.YEAR),
            durationMs = (audio.audioHeader.preciseTrackLength * 1000).toLong(),
            trackNumber = tagNumber(tag.text(FieldKey.TRACK)),
            discNumber = tagNumber(tag.text(FieldKey.DISC_NO)),
            picture = runCatching { tag?.firstArtwork?.binaryData }.getOrNull(),
        )
    }

    override fun smallPixels(picture: ByteArray): IntArray? {
        val image = runCatching { ImageIO.read(picture.inputStream()) }.getOrNull() ?: return null
        val scale = 48.0 / maxOf(image.width, image.height, 48)
        val width = (image.width * scale).toInt().coerceAtLeast(1)
        val height = (image.height * scale).toInt().coerceAtLeast(1)
        val small = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        small.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(image, 0, 0, width, height, null)
            dispose()
        }
        return small.getRGB(0, 0, width, height, null, 0, width)
    }

    override val hasTrash = true
    override fun delete(path: Path) = Desktop.getDesktop().moveToTrash(path.toFile())
    override fun utcOffsetMs(epochMs: Long) = TimeZone.getDefault().getOffset(epochMs).toLong()

    override fun openPage(url: String) = runCatching { Desktop.getDesktop().browse(URI(url)) }.isSuccess
    override fun secretPlace(service: String): SecretPlace =
        if (isMac) KeychainSecret(service) else FileSecret(File(relayFolder(), "accounts/$service"))

    /** The tag reader writes a line for every step; held here, since Java forgets what a logger nobody holds was told. */
    private val tagReaderLog: Logger = Logger.getLogger("org.jaudiotagger").apply { level = Level.OFF }
}

private fun Tag?.text(key: FieldKey): String? =
    runCatching { this?.getFirst(key)?.trim(' ', '\u0000') }.getOrNull()?.takeIf { it.isNotBlank() }

/** Where a Mac app keeps its own files, and the usual place elsewhere. RELAY_HOME moves it, for tests. */
internal fun relayFolder(): File {
    System.getenv("RELAY_HOME")?.let { return File(it) }
    val home = File(System.getProperty("user.home"))
    return if (isMac) File(home, "Library/Application Support/Relay") else File(home, ".local/share/relay")
}

internal val isMac = System.getProperty("os.name").startsWith("Mac")
