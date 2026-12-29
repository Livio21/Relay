@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.relay.music.phone

import androidx.compose.ui.graphics.asComposeImageBitmap
import dev.relay.music.host.LocalDevice
import dev.relay.music.host.SongTags
import dev.relay.music.host.flacTags
import dev.relay.music.host.tagNumber
import dev.relay.music.tracking.SecretPlace
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import platform.AVFoundation.AVMetadataCommonKeyAlbumName
import platform.AVFoundation.AVMetadataCommonKeyArtist
import platform.AVFoundation.AVMetadataCommonKeyArtwork
import platform.AVFoundation.AVMetadataCommonKeyTitle
import platform.AVFoundation.AVMetadataItem
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.AVURLAssetPreferPreciseDurationAndTimingKey
import platform.AVFoundation.availableMetadataFormats
import platform.AVFoundation.commonKey
import platform.AVFoundation.dataValue
import platform.AVFoundation.duration
import platform.AVFoundation.metadataForFormat
import platform.AVFoundation.numberValue
import platform.AVFoundation.stringValue
import platform.CoreMedia.CMTimeGetSeconds
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTimeZone
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone
import platform.UIKit.UIApplication
import platform.posix.memcpy

/** An iPhone. The songs are the files in Relay's own folder, which the Files app and the Finder show too. */
internal object PhoneDevice : LocalDevice {
    override val files = FileSystem.SYSTEM
    override val io = Dispatchers.IO
    override val sourceId = "phone-local"
    override val musicFolder: Path = folder(NSDocumentDirectory)
    override val playable = setOf("mp3", "flac", "wav", "m4a", "m4b", "aac", "aif", "aiff")

    /** Where Relay keeps what it saves, out of the person's sight. */
    val relayFolder: Path = folder(NSApplicationSupportDirectory) / "Relay"

    override fun uri(path: Path): String = NSURL.fileURLWithPath(path.toString()).absoluteString!!
    override fun path(uri: String): Path = NSURL.URLWithString(uri)!!.path!!.toPath()

    /** An update of the app moves its folder, so a song goes by its place inside it. */
    override fun songId(path: Path) = path.relativeTo(musicFolder).toString()

    // Reading many files on one thread would otherwise keep all their covers in memory until the last one.
    override fun tags(path: Path): SongTags = autoreleasepool {
        val name = path.name.lowercase()
        if (name.endsWith(".flac")) files.read(path) { flacTags(this) }?.let { return@autoreleasepool it }
        val asset = AVURLAsset(
            uRL = NSURL.fileURLWithPath(path.toString()),
            options = mapOf<Any?, Any>(AVURLAssetPreferPreciseDurationAndTimingKey to true),
        )
        val items = asset.availableMetadataFormats.flatMap { asset.metadataForFormat(it as String) }.filterIsInstance<AVMetadataItem>()
        fun common(key: String?) = items.firstOrNull { it.commonKey == key && it.text != null }?.text
        fun named(vararg names: String) = items.firstOrNull { it.identifier in names }
        SongTags(
            title = common(AVMetadataCommonKeyTitle),
            artist = common(AVMetadataCommonKeyArtist),
            album = common(AVMetadataCommonKeyAlbumName),
            albumArtist = named("id3/TPE2", "itsk/aART")?.text,
            releaseDate = named("id3/TDRC", "id3/TYER", "itsk/%A9day")?.text,
            durationMs = CMTimeGetSeconds(asset.duration).takeIf { it.isFinite() }?.let { (it * 1000).toLong() },
            trackNumber = named("id3/TRCK", "itsk/trkn")?.place,
            discNumber = named("id3/TPOS", "itsk/disk")?.place,
            picture = items.firstOrNull { it.commonKey == AVMetadataCommonKeyArtwork }?.dataValue?.toByteArray(),
        )
    }

    override fun smallPixels(picture: ByteArray): IntArray? = runCatching {
        val image = Image.makeFromEncoded(picture)
        val scale = 48f / maxOf(image.width, image.height, 48)
        val width = (image.width * scale).toInt().coerceAtLeast(1)
        val height = (image.height * scale).toInt().coerceAtLeast(1)
        val surface = Surface.makeRasterN32Premul(width, height)
        surface.canvas.drawImageRect(
            image,
            Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
            Rect.makeWH(width.toFloat(), height.toFloat()),
            SamplingMode.LINEAR,
            null,
            true,
        )
        val bitmap = Bitmap().apply { allocN32Pixels(width, height) }
        surface.readPixels(bitmap, 0, 0)
        IntArray(width * height).also { bitmap.asComposeImageBitmap().readPixels(it) }.also {
            surface.close()
            image.close()
        }
    }.getOrNull()

    override val hasTrash = false

    override fun delete(path: Path): Boolean {
        files.delete(path, mustExist = true)
        return true
    }

    override fun openPage(url: String): Boolean {
        val page = NSURL.URLWithString(url) ?: return false
        UIApplication.sharedApplication.openURL(page, options = emptyMap<Any?, Any>(), completionHandler = null)
        return true
    }

    override fun secretPlace(service: String): SecretPlace = PhoneSecret(service)

    override fun utcOffsetMs(epochMs: Long): Long =
        NSTimeZone.localTimeZone.secondsFromGMTForDate(NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0)) * 1000L

    private fun folder(kind: NSSearchPathDirectory): Path =
        (NSSearchPathForDirectoriesInDomains(kind, NSUserDomainMask, true).first() as String).toPath()
}

private val AVMetadataItem.text: String? get() = stringValue?.trim()?.takeIf { it.isNotEmpty() }

/** "3/12" as text in an MP3; in an M4A the number is the third and fourth byte. */
private val AVMetadataItem.place: Int?
    get() = tagNumber(text)
        ?: dataValue?.toByteArray()?.takeIf { it.size >= 4 }?.let { (it[2].toInt() and 255 shl 8) or (it[3].toInt() and 255) }?.takeIf { it > 0 }
        ?: numberValue?.intValue

internal fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    return ByteArray(size).also { bytes -> bytes.usePinned { memcpy(it.addressOf(0), this.bytes, size.convert()) } }
}
