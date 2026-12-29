package dev.relay.music.tracking

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.relay.music.lastfm.PendingScrobble
import dev.relay.music.online.attempt
import dev.relay.music.online.onlineClient
import dev.relay.music.online.text
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Sends to ListenBrainz with the token from the person's own settings page, so Relay needs no key of its own. */
class ListenBrainzApi : TrackingApi, AutoCloseable {
    private val client = onlineClient()

    /** Whose token it is. */
    suspend fun account(token: String): TrackingResult<TrackingAccount> {
        val response = attempt { client.get("$API_URL/validate-token") { signedWith(token) } }.getOrElse { return unreachable }
        if (!response.status.isSuccess()) return TrackingResult.Failure(listenBrainzFailure(response.status.value), "ListenBrainz answered ${response.status.value}. Try again later.")
        return listenBrainzAccount(attempt { response.body<JsonObject>() }.getOrNull(), token)
    }

    override suspend fun nowPlaying(key: String, song: PlayingSong, durationMs: Long) =
        submit(key, listenBrainzListen(song.artist, song.title, song.album, durationMs, startedAtEpochSeconds = null))

    override suspend fun scrobble(key: String, listen: PendingScrobble) =
        submit(key, listenBrainzListen(listen.artist, listen.track, listen.album, listen.durationMs, listen.startedAtEpochSeconds))

    private suspend fun submit(token: String, listen: JsonObject): TrackingResult<Unit> {
        val response = attempt {
            client.post("$API_URL/submit-listens") {
                signedWith(token)
                contentType(ContentType.Application.Json)
                setBody(listen)
            }
        }.getOrElse { return unreachable }
        return if (response.status.isSuccess()) TrackingResult.Success(Unit)
        else TrackingResult.Failure(listenBrainzFailure(response.status.value), "ListenBrainz answered ${response.status.value}.")
    }

    private fun HttpRequestBuilder.signedWith(token: String) = header(HttpHeaders.Authorization, "Token $token")

    override fun close() = client.close()

    private companion object {
        const val API_URL = "https://api.listenbrainz.org/1"
        val unreachable = TrackingResult.Failure(TrackingResult.Kind.TEMPORARY, "Could not reach ListenBrainz.")
    }
}

/** Only a listen it can't read is thrown away; anything else waits for a better moment. */
internal fun listenBrainzFailure(status: Int): TrackingResult.Kind = when (status) {
    400 -> TrackingResult.Kind.PERMANENT
    401 -> TrackingResult.Kind.INVALID_SESSION
    else -> TrackingResult.Kind.TEMPORARY
}

internal fun listenBrainzAccount(answer: JsonObject?, token: String): TrackingResult<TrackingAccount> {
    val valid = answer?.get("valid")?.jsonPrimitive?.booleanOrNull
    val username = answer?.text("user_name")
    return when {
        valid == false -> TrackingResult.Failure(TrackingResult.Kind.INVALID_SESSION, "ListenBrainz doesn't know this token. Copy it again from your settings page there.")
        valid == null || username == null -> TrackingResult.Failure(TrackingResult.Kind.TEMPORARY, "ListenBrainz gave an answer Relay can't read. Try again later.")
        else -> TrackingResult.Success(TrackingAccount(username, token))
    }
}

/** A song that plays now has no start time, as ListenBrainz asks. Empty fields are left out. */
internal fun listenBrainzListen(artist: String, title: String, album: String?, durationMs: Long, startedAtEpochSeconds: Long?): JsonObject = buildJsonObject {
    put("listen_type", if (startedAtEpochSeconds == null) "playing_now" else "single")
    putJsonArray("payload") {
        addJsonObject {
            startedAtEpochSeconds?.let { put("listened_at", it) }
            putJsonObject("track_metadata") {
                put("artist_name", artist)
                put("track_name", title)
                album?.takeIf { it.isNotBlank() }?.let { put("release_name", it) }
                putJsonObject("additional_info") {
                    put("media_player", "Relay")
                    put("submission_client", "Relay")
                    if (durationMs > 0) put("duration_ms", durationMs)
                }
            }
        }
    }
}

/** What the tracking page shows of the ListenBrainz account. */
data class ListenBrainzState(val username: String? = null, val checking: Boolean = false, val message: String? = null)

class ListenBrainzAccountController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val accounts: AccountStore,
    private val find: suspend (token: String) -> TrackingResult<TrackingAccount>,
) : AutoCloseable {
    var state by mutableStateOf(ListenBrainzState())
        private set

    // The player signs out by itself when ListenBrainz turns it away.
    private val watching = accounts.observeChanges {
        scope.launch {
            if (state.username != null && kept() == null && state.username != null) {
                state = ListenBrainzState(message = "ListenBrainz no longer takes your token. Paste a new one to go on.")
            }
        }
    }

    fun refresh() {
        scope.launch { state = ListenBrainzState(username = kept()?.username) }
    }

    fun connect(typed: String) {
        val token = typed.trim()
        if (token.isEmpty() || state.checking) return
        state = ListenBrainzState(checking = true)
        scope.launch {
            state = when (val result = find(token)) {
                is TrackingResult.Failure -> ListenBrainzState(message = result.message)
                is TrackingResult.Success -> {
                    val saved = withContext(io) { accounts.save(result.value) }
                    ListenBrainzState(username = result.value.username, message = if (saved) null else NOT_KEPT_MESSAGE)
                }
            }
        }
    }

    fun disconnect() {
        state = ListenBrainzState()
        scope.launch(io) { accounts.clear() }
    }

    private suspend fun kept() = withContext(io) { accounts.read() }

    override fun close() = watching.close()
}

internal const val NOT_KEPT_MESSAGE = "Connected, but this device would not keep the sign-in. You'll need to connect again after closing Relay."
