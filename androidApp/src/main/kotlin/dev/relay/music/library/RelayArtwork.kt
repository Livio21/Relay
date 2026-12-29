package dev.relay.music.library

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import dev.relay.music.model.Track
import java.io.File
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The one place Relay keeps covers, shared by the scanner, the player, the wallpaper and the
 * widget. It is not the cache folder, because Android may empty that and an offline song would
 * lose its cover. It is not part of Android's own app backup either, which stops at 25 MB.
 */
internal object RelayArtwork {
    private const val FOLDER = "relay-artwork"

    /** Where the folder sat up to Relay 1.3, and where it is now, as they appear in saved addresses. */
    private const val OLD_ADDRESS = "/cache/$FOLDER/"
    private const val ADDRESS = "/no_backup/$FOLDER/"

    @Volatile
    private var folder: File? = null

    fun directory(context: Context): File = folder ?: synchronized(this) {
        folder ?: File(context.noBackupFilesDir, FOLDER).also { current ->
            moveCovers(File(context.cacheDir, FOLDER), current)
            folder = current
        }
    }

    /** Points an address saved by Relay 1.3 or older, or by its backups, at the present folder. */
    fun currentAddress(address: String?): String? =
        if (address?.startsWith("file:") == true) address.replace(OLD_ADDRESS, ADDRESS) else address

    /** The same change as [currentAddress], for every row of a table. */
    fun currentAddressSql(table: String): String =
        "UPDATE $table SET artworkUri = replace(artworkUri, '$OLD_ADDRESS', '$ADDRESS') WHERE artworkUri LIKE 'file:%$OLD_ADDRESS%'"

    fun fileOf(address: String?): File? = address?.takeIf { it.startsWith("file:") }
        ?.let { runCatching { File(URI(it)) }.getOrNull() }
        ?.takeIf { it.isFile }

    /**
     * Deletes covers that no song, edit, playlist, queue or download still points to. Recent ones
     * stay, because the cover of a streamed song is saved before anything refers to it.
     */
    fun deleteUnused(directory: File, usedAddresses: Set<String>, now: Long = System.currentTimeMillis()) {
        val used = usedAddresses.mapNotNullTo(hashSetOf()) { fileOf(it)?.name }
        directory.listFiles().orEmpty()
            .filter { it.isFile && it.name !in used && now - it.lastModified() > UNUSED_KEPT_MS }
            .forEach(File::delete)
    }

    internal fun moveCovers(from: File, to: File) {
        if (!from.isDirectory) return
        to.parentFile?.mkdirs()
        if (!to.exists() && from.renameTo(to)) return
        to.mkdirs()
        from.listFiles().orEmpty().forEach { cover ->
            val target = File(to, cover.name)
            if (target.exists()) cover.delete() else cover.renameTo(target)
        }
        from.delete()
    }

    private const val UNUSED_KEPT_MS = 7 * 24 * 60 * 60 * 1000L
}

/**
 * The colour of each cover that isn't known yet, such as one the listener chose. Covers are named by
 * their content or chosen anew, so an address is looked at once.
 */
internal fun List<Track>.withCoverHues(): List<Track> = map { track ->
    if (track.artworkHue != null) return@map track
    val file = RelayArtwork.fileOf(track.artworkUri) ?: return@map track
    val hue = coverHues.getOrPut(file.path) { runCatching { artworkHue(file.readBytes()) }.getOrNull() ?: NO_HUE }
    if (hue == NO_HUE) track else track.copy(artworkHue = hue)
}

private val coverHues = ConcurrentHashMap<String, Int>()
private const val NO_HUE = -1

/** The main colour of a cover in degrees, for rainbow shuffle. Null for grey or unreadable covers. */
internal fun artworkHue(bytes: ByteArray): Int? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > 64 || bounds.outHeight / sample > 64) sample *= 2
    val bitmap = BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    ) ?: return null
    return try {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        var x = 0.0
        var y = 0.0
        pixels.forEach { color ->
            val hsv = FloatArray(3)
            Color.colorToHSV(color, hsv)
            val weight = hsv[1] * hsv[2]
            x += cos(Math.toRadians(hsv[0].toDouble())) * weight
            y += sin(Math.toRadians(hsv[0].toDouble())) * weight
        }
        if (x == 0.0 && y == 0.0) null else ((Math.toDegrees(atan2(y, x)) + 360) % 360).roundToInt() % 360
    } finally {
        bitmap.recycle()
    }
}
