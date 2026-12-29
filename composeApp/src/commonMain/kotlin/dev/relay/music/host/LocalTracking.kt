package dev.relay.music.host

import dev.relay.music.BuildKeys
import dev.relay.music.lastfm.ImportedHistory
import dev.relay.music.lastfm.LastFmAccountController
import dev.relay.music.lastfm.LastFmApi
import dev.relay.music.lastfm.PendingScrobble
import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.ListeningOrigin
import dev.relay.music.model.Track
import dev.relay.music.trackKey
import dev.relay.music.tracking.KeptAccount
import dev.relay.music.tracking.ListenBrainzAccountController
import dev.relay.music.tracking.ListenBrainzApi
import dev.relay.music.tracking.ListenTracker
import dev.relay.music.tracking.PendingListens
import dev.relay.music.tracking.TrackingService
import dev.relay.music.tracking.playingSong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The services that keep what was heard, on a computer or an iPhone. */
class LocalTracking(private val store: RelayStore, private val device: LocalDevice, private val scope: CoroutineScope) {
    private val lastFmApi = LastFmApi(BuildKeys.LASTFM_API_KEY, BuildKeys.LASTFM_SHARED_SECRET)
    private val listenBrainzApi = ListenBrainzApi()
    private val lastFmKept = KeptAccount(device.secretPlace(LAST_FM))
    private val listenBrainzKept = KeptAccount(device.secretPlace(LISTENBRAINZ))
    private var tracker: ListenTracker? = null

    val lastFm = LastFmAccountController(scope, device.io, lastFmApi, lastFmKept, SavedHistory(store), device::openPage)
    val listenBrainz = ListenBrainzAccountController(scope, device.io, listenBrainzKept, listenBrainzApi::account)

    fun start() {
        lastFm.refresh()
        listenBrainz.refresh()
        scope.launch {
            // The first look at a device's secrets can be slow; after it the accounts are in memory.
            withContext(device.io) { lastFmKept.read(); listenBrainzKept.read() }
            tracker = ListenTracker(
                listOf(
                    TrackingService(lastFmKept, SavedListens(store, LAST_FM), lastFmApi),
                    TrackingService(listenBrainzKept, SavedListens(store, LISTENBRAINZ), listenBrainzApi),
                ),
                scope,
            )
        }
    }

    /** Tells which song plays and how long it has played, a few times a second. True once the services follow along. */
    fun songIs(track: Track?, nowMs: Long): Boolean {
        val tracker = tracker ?: return false
        tracker.songIs(track?.let { playingSong(trackKey(it), it.title, it.artist, it.album) }, nowMs)
        return true
    }

    fun playing(isPlaying: Boolean, durationMs: Long, nowMs: Long) = tracker?.playing(isPlaying, durationMs, nowMs)

    /** Keeps the song that plays, to be sent the next time. Nothing in it waits, so it is done when this returns. */
    fun close(nowMs: Long) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { tracker?.stop(nowMs) }
        listOf(lastFm, listenBrainz, lastFmApi, listenBrainzApi).forEach { it.close() }
    }

    private companion object {
        const val LAST_FM = "lastfm"
        const val LISTENBRAINZ = "listenbrainz"
    }
}

internal class SavedListens(private val store: RelayStore, private val service: String) : PendingListens {
    override suspend fun add(listen: PendingScrobble) =
        store.update { changeWaitingListens(service) { waiting -> if (waiting.any { it.id == listen.id }) waiting else waiting + listen } }

    override suspend fun waiting() = store.data.waitingListens[service].orEmpty()
    override suspend fun remove(id: String) = store.update { changeWaitingListens(service) { waiting -> waiting.filterNot { it.id == id } } }
}

private class SavedHistory(private val store: RelayStore) : ImportedHistory {
    override suspend fun known() = store.data.plays.map(SavedPlay::asEvent)
    override suspend fun add(events: List<ListeningEvent>) = store.update { withImportedPlays(events) }
    override suspend fun link(username: String?) = store.update { copy(lastFmUsername = username) }
    override suspend fun removeImported() = store.update { copy(plays = plays.filterNot { it.origin == ListeningOrigin.LASTFM_IMPORT }) }
}
