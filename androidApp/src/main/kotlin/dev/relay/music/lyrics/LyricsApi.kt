package dev.relay.music.lyrics

import dev.relay.music.model.Track
import dev.relay.music.model.parseLrc
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.url
import io.ktor.http.HttpHeaders
import io.ktor.http.appendPathSegments
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Words found online, and the service they came from. */
data class FoundLyrics(val text: String, val from: String) {
    /** They carry times, so they scroll with the song. */
    val timed: Boolean get() = parseLrc(text) != null
}

/** One answer of LRCLIB's search. */
internal data class LrclibSong(
    val trackName: String? = null,
    val artistName: String? = null,
    val duration: Double? = null,
    val plainLyrics: String? = null,
    val syncedLyrics: String? = null,
)

/** Asks LRCLIB first, which has words with times for many songs, and Lyrics.ovh when it has none. */
class LyricsApi : AutoCloseable {
    private val client = HttpClient(Android) {
        install(HttpTimeout) { requestTimeoutMillis = 15_000L }
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        defaultRequest { header(HttpHeaders.UserAgent, "Relay/0.1 (personal music player)") }
    }

    suspend fun fetch(track: Track): Result<FoundLyrics> {
        val first = attempt { fromLrclib(track) }
        first.getOrNull()?.takeIf { it.timed }?.let { return first.map { found -> found!! } }
        val second = attempt { fromLyricsOvh(track) }
        val found = first.getOrNull() ?: second.getOrNull()
        return when {
            found != null -> Result.success(found)
            first.isFailure -> Result.failure(IllegalStateException("Could not reach LRCLIB to look for lyrics. Try again later.", first.exceptionOrNull()))
            else -> Result.failure(IllegalStateException("No lyrics found for this song."))
        }
    }

    /** It looks for the title as it is written, so "(Remastered)" and the like are left off when that finds nothing. */
    private suspend fun fromLrclib(track: Track): FoundLyrics? =
        listOf(track.title.trim(), track.title.replace(IN_BRACKETS, "").trim()).distinct().filter { it.isNotEmpty() }.firstNotNullOfOrNull { title ->
            val response = client.get("https://lrclib.net/api/search") {
                parameter("track_name", title)
                parameter("artist_name", track.artist.trim())
            }
            check(response.status.isSuccess()) { "LRCLIB answered ${response.status.value}." }
            bestLyrics(lrclibSongs(response.body<JsonArray>()), track)?.let { FoundLyrics(it, "LRCLIB") }
        }

    private suspend fun fromLyricsOvh(track: Track): FoundLyrics? {
        val response = client.get("https://api.lyrics.ovh/v1") {
            // Slash is part of artist/title text, not a path separator (for example AC/DC).
            url { appendPathSegments(track.artist.trim(), track.title.trim(), encodeSlash = true) }
        }
        if (response.status.value == 404) return null
        check(response.status.isSuccess()) { "Lyrics.ovh answered ${response.status.value}." }
        return usable(response.body<JsonObject>()["lyrics"]?.jsonPrimitive?.content)?.let { FoundLyrics(it, "Lyrics.ovh") }
    }

    override fun close() = client.close()
}

internal fun lrclibSongs(answer: JsonArray): List<LrclibSong> = answer.filterIsInstance<JsonObject>().map { song ->
    fun value(name: String) = song[name] as? JsonPrimitive
    LrclibSong(
        value("trackName")?.contentOrNull, value("artistName")?.contentOrNull, value("duration")?.doubleOrNull,
        value("plainLyrics")?.contentOrNull, value("syncedLyrics")?.contentOrNull,
    )
}

/**
 * The words with times from the version that is as long as this song, because other versions run
 * apart from it. Without one, words that don't scroll.
 */
internal fun bestLyrics(answers: List<LrclibSong>, track: Track): String? {
    val same = answers.filter { alike(it.trackName, track.title) && alike(it.artistName, track.artist) }
    val seconds = track.durationMs?.let { it / 1000.0 }
    fun apart(song: LrclibSong) = if (seconds == null || song.duration == null) null else abs(song.duration - seconds)
    val timed = same.filter { song -> usable(song.syncedLyrics)?.let(::parseLrc) != null }
    val fitting = if (seconds == null) timed.firstOrNull() else timed.filter { (apart(it) ?: return@filter false) <= SAME_SONG_SECONDS }.minByOrNull { apart(it)!! }
    return usable(fitting?.syncedLyrics) ?: same.sortedBy { apart(it) ?: Double.MAX_VALUE }.firstNotNullOfOrNull { usable(it.plainLyrics) }
}

/** The same words, whatever the capitals and marks. One may have more to it, like "(Remastered)" or a second artist. */
private fun alike(found: String?, wanted: String): Boolean {
    val a = found.orEmpty().words()
    val b = wanted.words()
    return a.isNotEmpty() && b.isNotEmpty() && (" $a ".contains(" $b ") || " $b ".contains(" $a "))
}

private fun String.words() = lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").trim().replace(SPACES, " ")

private fun usable(text: String?): String? = text?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_LYRICS_LENGTH }

private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    Result.failure(error)
}

private val SPACES = Regex(" +")
private val IN_BRACKETS = Regex("""\s*[(\[][^)\]]*[)\]]""")
private const val SAME_SONG_SECONDS = 3.0
private const val MAX_LYRICS_LENGTH = 50_000
