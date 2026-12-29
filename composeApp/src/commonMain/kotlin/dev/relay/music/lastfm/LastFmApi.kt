package dev.relay.music.lastfm

import dev.relay.music.online.attempt
import dev.relay.music.online.onlineClient
import dev.relay.music.online.text
import dev.relay.music.tracking.PlayingSong
import dev.relay.music.tracking.TrackingAccount
import dev.relay.music.tracking.TrackingApi
import dev.relay.music.tracking.TrackingResult
import io.ktor.client.call.body
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.http.Parameters
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

data class LastFmHistoryTrack(
    val artist: String,
    val title: String,
    val album: String?,
    val playedAtEpochMs: Long,
    val recordingId: String?,
)

internal data class LastFmHistoryPage(
    val tracks: List<LastFmHistoryTrack>,
    val totalPages: Int,
)

class LastFmApi(
    private val apiKey: String,
    private val sharedSecret: String,
) : TrackingApi, AutoCloseable {
    private val client = onlineClient()

    val isConfigured: Boolean
        get() = apiKey.isNotBlank() && sharedSecret.isNotBlank()

    suspend fun requestToken(): TrackingResult<String> = request(
        method = "auth.getToken",
        parameters = emptyMap(),
    ).map { response ->
        response.text("token")?.let { TrackingResult.Success(it) } ?: TrackingResult.Failure(
            TrackingResult.Kind.PERMANENT,
            "Last.fm did not return an authorization token.",
        )
    }

    fun authorizationUrl(token: String): String =
        "https://www.last.fm/api/auth/?api_key=$apiKey&token=$token"

    suspend fun createSession(token: String): TrackingResult<TrackingAccount> = request(
        method = "auth.getSession",
        parameters = mapOf("token" to token),
    ).map { response ->
        val session = response["session"] as? JsonObject
            ?: return TrackingResult.Failure(
                TrackingResult.Kind.PERMANENT,
                "Last.fm did not return a session.",
            )
        val username = session.text("name")
        val key = session.text("key")
        if (username == null || key == null) {
            TrackingResult.Failure(TrackingResult.Kind.PERMANENT, "Last.fm returned an incomplete session.")
        } else {
            TrackingResult.Success(TrackingAccount(username, key))
        }
    }

    override suspend fun nowPlaying(key: String, song: PlayingSong, durationMs: Long): TrackingResult<Unit> = request(
        method = "track.updateNowPlaying",
        parameters = buildMap {
            put("sk", key)
            put("artist", song.artist)
            put("track", song.title)
            song.album?.let { put("album", it) }
            durationMs.takeIf { it > 0 }?.let { put("duration", (it / 1_000).toString()) }
        },
    ).map { TrackingResult.Success(Unit) }

    override suspend fun scrobble(key: String, listen: PendingScrobble): TrackingResult<Unit> = request(
        method = "track.scrobble",
        parameters = buildMap {
            put("sk", key)
            put("artist", listen.artist)
            put("track", listen.track)
            put("timestamp", listen.startedAtEpochSeconds.toString())
            put("duration", (listen.durationMs / 1_000).toString())
            listen.album?.takeIf { it.isNotBlank() }?.let { put("album", it) }
        },
    ).map { TrackingResult.Success(Unit) }

    /** Explicit, bounded import only; this public endpoint is never used for scrobbling. */
    suspend fun recentHistory(username: String, maxTracks: Int = MAX_HISTORY_IMPORT_TRACKS): TrackingResult<List<LastFmHistoryTrack>> {
        if (!isConfigured) return TrackingResult.Failure(TrackingResult.Kind.PERMANENT, "Last.fm API credentials are not configured.")
        val collected = mutableListOf<LastFmHistoryTrack>()
        var page = 1
        var totalPages = 1
        while (page <= totalPages && collected.size < maxTracks) {
            when (val result = publicRequest(
                method = "user.getrecenttracks",
                requestParameters = mapOf("user" to username, "page" to page.toString(), "limit" to HISTORY_PAGE_SIZE.toString()),
            )) {
                is TrackingResult.Failure -> return result
                is TrackingResult.Success -> {
                    val historyPage = parseRecentTracks(result.value)
                    collected += historyPage.tracks
                    totalPages = historyPage.totalPages.coerceAtLeast(1)
                    if (historyPage.tracks.isEmpty()) break
                    page += 1
                }
            }
        }
        return TrackingResult.Success(collected.take(maxTracks))
    }

    override fun close() {
        client.close()
    }

    private suspend fun request(
        method: String,
        parameters: Map<String, String>,
    ): TrackingResult<JsonObject> {
        if (!isConfigured) {
            return TrackingResult.Failure(TrackingResult.Kind.TEMPORARY, "Last.fm API credentials are not configured.")
        }
        val signedParameters = parameters + mapOf(
            "api_key" to apiKey,
            "method" to method,
        )
        val requestParameters = signedParameters + mapOf(
            "api_sig" to lastFmSignature(signedParameters, sharedSecret),
            "format" to "json",
        )

        return answer {
            client.submitForm(API_URL, Parameters.build { requestParameters.forEach { (key, value) -> append(key, value) } })
        }
    }

    private suspend fun publicRequest(method: String, requestParameters: Map<String, String>): TrackingResult<JsonObject> = answer {
        client.get(API_URL) {
            requestParameters.forEach { (key, value) -> parameter(key, value) }
            parameter("method", method)
            parameter("api_key", apiKey)
            parameter("format", "json")
        }
    }

    private suspend fun answer(ask: suspend () -> HttpResponse): TrackingResult<JsonObject> {
        val response = attempt(ask).getOrElse { return TrackingResult.Failure(TrackingResult.Kind.TEMPORARY, "Could not reach Last.fm.") }
        val body = attempt { response.body<JsonObject>() }.getOrNull()
        val errorCode = body?.text("error")?.toIntOrNull()
        return when {
            errorCode != null -> TrackingResult.Failure(errorKind(errorCode), body.text("message") ?: "Last.fm request failed.")
            !response.status.isSuccess() || body == null -> TrackingResult.Failure(TrackingResult.Kind.TEMPORARY, "Last.fm is unavailable.")
            else -> TrackingResult.Success(body)
        }
    }

    private fun errorKind(code: Int): TrackingResult.Kind = when (code) {
        9 -> TrackingResult.Kind.INVALID_SESSION
        11, 16, 29 -> TrackingResult.Kind.TEMPORARY
        else -> TrackingResult.Kind.PERMANENT
    }

    private inline fun <T, R> TrackingResult<T>.map(transform: (T) -> TrackingResult<R>): TrackingResult<R> =
        when (this) {
            is TrackingResult.Success -> transform(value)
            is TrackingResult.Failure -> this
        }

    private companion object {
        const val API_URL = "https://ws.audioscrobbler.com/2.0/"
        const val HISTORY_PAGE_SIZE = 200
        const val MAX_HISTORY_IMPORT_TRACKS = 1_000
    }
}

internal fun parseRecentTracks(response: JsonObject): LastFmHistoryPage {
    val recent = response["recenttracks"] as? JsonObject ?: return LastFmHistoryPage(emptyList(), 1)
    val totalPages = ((recent["@attr"] as? JsonObject)?.text("totalPages")?.toIntOrNull() ?: 1).coerceAtLeast(1)
    val rawTracks = when (val raw = recent["track"]) {
        is JsonArray -> raw
        is JsonObject -> JsonArray(listOf(raw))
        else -> JsonArray(emptyList())
    }
    return LastFmHistoryPage(
        tracks = rawTracks.mapNotNull { raw ->
            val track = raw as? JsonObject ?: return@mapNotNull null
            if ((track["@attr"] as? JsonObject)?.text("nowplaying") == "true") return@mapNotNull null
            val artist = track.textValue("artist")?.take(MAX_TEXT_LENGTH) ?: return@mapNotNull null
            val title = track.text("name")?.take(MAX_TEXT_LENGTH) ?: return@mapNotNull null
            val seconds = (track["date"] as? JsonObject)?.text("uts")?.toLongOrNull() ?: return@mapNotNull null
            if (seconds !in 0..Long.MAX_VALUE / 1_000L) return@mapNotNull null
            LastFmHistoryTrack(
                artist = artist,
                title = title,
                album = track.textValue("album")?.take(MAX_TEXT_LENGTH),
                playedAtEpochMs = seconds * 1_000L,
                recordingId = track.text("mbid")?.take(MAX_RECORDING_ID_LENGTH),
            )
        },
        totalPages = totalPages,
    )
}

private fun JsonObject.textValue(name: String): String? =
    text(name) ?: (get(name) as? JsonObject)?.text("#text")

private const val MAX_TEXT_LENGTH = 256
private const val MAX_RECORDING_ID_LENGTH = 128
