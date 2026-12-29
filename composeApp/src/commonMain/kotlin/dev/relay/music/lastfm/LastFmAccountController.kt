package dev.relay.music.lastfm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.ListeningOrigin
import dev.relay.music.model.effectiveFingerprint
import dev.relay.music.model.newListeningEventsForImport
import dev.relay.music.tracking.AccountStore
import dev.relay.music.tracking.NOT_KEPT_MESSAGE
import dev.relay.music.tracking.TrackingResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Listening from before Relay, or from other players, that is kept beside Relay's own. */
interface ImportedHistory {
    suspend fun known(): List<ListeningEvent>
    suspend fun add(events: List<ListeningEvent>)

    /** Shows whose history it is; null forgets it. */
    suspend fun link(username: String?)
    suspend fun removeImported()
}

/** The Last.fm account: connecting through Last.fm's own page, disconnecting, and importing what was heard before. */
class LastFmAccountController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val api: LastFmApi,
    private val accounts: AccountStore,
    private val history: ImportedHistory,
    private val openPage: (url: String) -> Boolean,
) : AutoCloseable {
    var connectionState by mutableStateOf(LastFmConnectionState.SETUP_REQUIRED)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set
    var historyImportMessage by mutableStateOf<String?>(null)
        private set

    private var authorizationToken: String? = null

    // The player signs out by itself when Last.fm turns it away.
    private val watching = accounts.observeChanges { scope.launch { checkStillConnected() } }

    /** Looks up whether an account is kept, at the start and after a restored backup. */
    fun refresh() {
        connectionState = if (api.isConfigured) LastFmConnectionState.DISCONNECTED else LastFmConnectionState.SETUP_REQUIRED
        if (api.isConfigured) scope.launch {
            if (kept() != null && connectionState == LastFmConnectionState.DISCONNECTED) connectionState = LastFmConnectionState.CONNECTED
        }
    }

    private suspend fun checkStillConnected() {
        if (connectionState != LastFmConnectionState.CONNECTED || kept() != null) return
        if (connectionState != LastFmConnectionState.CONNECTED) return
        connectionState = LastFmConnectionState.ERROR
        errorMessage = "Your Last.fm session expired. Connect it again to continue scrobbling."
    }

    private suspend fun kept() = withContext(io) { accounts.read() }

    override fun close() = watching.close()

    fun handleAction() {
        when (connectionState) {
            LastFmConnectionState.SETUP_REQUIRED -> Unit
            LastFmConnectionState.CONNECTED -> {
                connectionState = LastFmConnectionState.DISCONNECTED
                errorMessage = null
                scope.launch(io) { accounts.clear() }
            }
            LastFmConnectionState.AUTHORIZING -> finishConnection()
            LastFmConnectionState.DISCONNECTED,
            LastFmConnectionState.ERROR,
            -> beginConnection()
        }
    }

    fun importHistory() {
        scope.launch {
            val username = kept()?.username ?: run {
                historyImportMessage = "Connect Last.fm before importing history."
                return@launch
            }
            historyImportMessage = "Importing the latest 1000 Last.fm scrobbles…"
            historyImportMessage = when (val result = api.recentHistory(username)) {
                is TrackingResult.Failure -> result.message
                is TrackingResult.Success -> {
                    val known = history.known()
                    val fresh = withContext(io) { newListeningEventsForImport(known, result.value.map { it.asImportedListeningEvent() }) }
                    history.add(fresh)
                    history.link(username)
                    if (fresh.isEmpty()) "No new Last.fm scrobbles to import." else "Imported ${fresh.size} Last.fm scrobbles into local history."
                }
            }
        }
    }

    fun unlink(removeImportedEvents: Boolean) {
        scope.launch {
            history.link(null)
            if (removeImportedEvents) history.removeImported()
            historyImportMessage = if (removeImportedEvents) {
                "Last.fm association and imported history removed from this device."
            } else {
                "Last.fm association removed. Imported listening history remains local."
            }
        }
    }

    private fun beginConnection() {
        connectionState = LastFmConnectionState.AUTHORIZING
        errorMessage = null
        authorizationToken = null
        scope.launch {
            when (val result = api.requestToken()) {
                is TrackingResult.Failure -> {
                    errorMessage = result.message
                    connectionState = LastFmConnectionState.ERROR
                }
                is TrackingResult.Success -> {
                    authorizationToken = result.value
                    if (!openPage(api.authorizationUrl(result.value))) {
                        errorMessage = "Could not open a browser for Last.fm authorization."
                        connectionState = LastFmConnectionState.ERROR
                    }
                }
            }
        }
    }

    private fun finishConnection() {
        val token = authorizationToken ?: run {
            connectionState = LastFmConnectionState.ERROR
            return
        }
        scope.launch {
            when (val result = api.createSession(token)) {
                is TrackingResult.Failure -> {
                    errorMessage = result.message
                    connectionState = LastFmConnectionState.ERROR
                }
                is TrackingResult.Success -> {
                    val saved = withContext(io) { accounts.save(result.value) }
                    authorizationToken = null
                    errorMessage = if (saved) null else NOT_KEPT_MESSAGE
                    connectionState = LastFmConnectionState.CONNECTED
                }
            }
        }
    }
}

const val LASTFM_IMPORT_SOURCE_ID = "lastfm"

internal fun LastFmHistoryTrack.asImportedListeningEvent(): ListeningEvent {
    val event = ListeningEvent(
        sourceId = LASTFM_IMPORT_SOURCE_ID,
        trackId = recordingId ?: "$artist\u0000$title",
        playedAtEpochMs = playedAtEpochMs,
        title = title,
        artist = artist,
        album = album,
        origin = ListeningOrigin.LASTFM_IMPORT,
        identityFingerprint = recordingId,
    )
    return event.copy(identityFingerprint = event.identityFingerprint ?: event.effectiveFingerprint())
}
