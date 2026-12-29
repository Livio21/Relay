package dev.relay.music.host

import dev.relay.music.library.addedAt
import dev.relay.music.model.Track
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okio.ByteString.Companion.toByteString
import okio.Path

/** What a music file says about itself. */
class SongTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val releaseDate: String? = null,
    val durationMs: Long? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val picture: ByteArray? = null,
)

/** The [SongTags] of a file as they are kept, so that the next start only reads files that changed. */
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
    val addedAtEpochMs: Long? = null,
)

/** Reads the songs in a folder and the folders inside it. Covers and details land in [folder]. */
class LocalLibrary(private val folder: Path, private val device: LocalDevice) {
    private val files = device.files
    private val covers = folder / "covers"
    private val detailsFile = folder / "library.json"
    private val savingCover = newLock()
    private var known: Map<String, FileDetails> =
        runCatching { json.decodeFromString<Map<String, FileDetails>>(files.read(detailsFile) { readUtf8() }) }.getOrDefault(emptyMap())

    suspend fun tracks(root: Path): List<Track> = withContext(device.io) {
        requireNotNull(files.listOrNull(root)) { "The music folder can't be opened." }
        val songs = buildList { addSongsIn(root) }
        val firstTime = songs.none { device.songId(it) in known }
        val now = epochMs()
        val found = coroutineScope {
            songs.chunked(songs.size / READERS + 1).map { part ->
                async { part.map { Triple(device.songId(it), it, details(it).withDate(it, firstTime, now)) } }
            }.awaitAll().flatten()
        }
        val latest = found.associate { (id, _, details) -> id to details }
        if (latest != known) {
            known = latest
            files.createDirectories(folder)
            files.write(detailsFile) { writeUtf8(json.encodeToString(latest)) }
        }
        found.map { (id, song, details) -> details.asTrack(id, song) }.sortedBy { it.title.lowercase() }
    }

    private fun MutableList<Path>.addSongsIn(directory: Path) {
        for (path in files.listOrNull(directory).orEmpty()) {
            if (path.name.startsWith(".")) continue
            val about = metadata(path) ?: continue
            if (about.isDirectory) addSongsIn(path)
            else if (about.isRegularFile && path.name.substringAfterLast('.', "").lowercase() in device.playable) add(path)
        }
    }

    /** Of the file a link leads to, when it is a link. */
    private fun metadata(path: Path) = runCatching {
        files.metadata(path).let { if (it.symlinkTarget == null) it else files.metadata(files.canonicalize(path)) }
    }.getOrNull()

    private fun details(song: Path): FileDetails {
        val revision = metadata(song).let { "${it?.lastModifiedAtMillis}:${it?.size}" }
        known[device.songId(song)]?.takeIf { it.revision == revision && (it.cover == null || files.exists(covers / it.cover)) }?.let { return it }
        // The file may still play when its tags can't be read, so it is listed under its own name.
        val nameOnly = FileDetails(revision, song.name.substringBeforeLast('.'))
        return runCatching {
            val tags = device.tags(song)
            val picture = tags.picture?.takeIf { it.isNotEmpty() }
            nameOnly.copy(
                title = tags.title ?: nameOnly.title,
                artist = tags.artist.orEmpty(),
                album = tags.album,
                albumArtist = tags.albumArtist,
                releaseDate = tags.releaseDate,
                durationMs = tags.durationMs?.takeIf { it > 0 },
                trackNumber = tags.trackNumber,
                discNumber = tags.discNumber,
                cover = picture?.let(::saveCover),
                coverHue = picture?.let(device::smallPixels)?.let(::mainHue),
            )
        }.getOrDefault(nameOnly)
    }

    private fun FileDetails.withDate(song: Path, firstTime: Boolean, now: Long): FileDetails {
        val before = known[device.songId(song)]
        return copy(addedAtEpochMs = addedAt(before != null, before?.addedAtEpochMs, metadata(song)?.lastModifiedAtMillis, firstTime, now))
    }

    /** Named by content, so the songs of one album share one file. */
    private fun saveCover(bytes: ByteArray): String {
        val name = bytes.toByteString().sha256().hex()
        val file = covers / name
        savingCover.holding {
            if (files.metadataOrNull(file)?.size != bytes.size.toLong()) {
                files.createDirectories(covers)
                val part = covers / "$name.new"
                files.write(part) { write(bytes) }
                files.atomicMove(part, file)
            }
        }
        return name
    }

    private fun FileDetails.asTrack(id: String, song: Path) = Track(
        id = id,
        sourceId = device.sourceId,
        playbackUri = device.uri(song),
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        releaseDate = releaseDate,
        durationMs = durationMs,
        artworkUri = cover?.let { device.uri(covers / it) },
        artworkHue = coverHue,
        trackNumber = trackNumber,
        discNumber = discNumber,
        sourceRevision = revision,
        addedAtEpochMs = addedAtEpochMs,
    )
}

private const val READERS = 8

/** "3/12", as many files have it, is number 3. */
fun tagNumber(text: String?): Int? = text?.substringBefore('/')?.trim()?.toIntOrNull()

/** The main colour of ARGB [pixels] in degrees, or null when they have none. The same sum as on Android. */
fun mainHue(pixels: IntArray): Int? {
    var x = 0.0
    var y = 0.0
    for (pixel in pixels) {
        val red = pixel shr 16 and 255
        val green = pixel shr 8 and 255
        val blue = pixel and 255
        val most = maxOf(red, green, blue)
        val range = most - minOf(red, green, blue)
        if (range == 0) continue
        val sixth = when (most) {
            red -> (green - blue).toDouble() / range
            green -> 2 + (blue - red).toDouble() / range
            else -> 4 + (red - green).toDouble() / range
        }
        // Saturation times brightness, which comes down to the range.
        x += cos(sixth * PI / 3) * range
        y += sin(sixth * PI / 3) * range
    }
    return if (x == 0.0 && y == 0.0) null else ((atan2(y, x) * 180 / PI + 360) % 360).roundToInt()
}
