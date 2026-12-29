package dev.relay.music.tracking

import dev.relay.music.lastfm.PendingScrobble
import dev.relay.music.model.isMeaningfulMetadata
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Who is signed in to a service that keeps what was heard, and the secret that proves it. */
data class TrackingAccount(val username: String, val key: String) {
    /** Never the secret, so that it can't end up in a log. */
    override fun toString() = "TrackingAccount($username)"
}

sealed interface TrackingResult<out T> {
    data class Success<T>(val value: T) : TrackingResult<T>
    data class Failure(val kind: Kind, val message: String) : TrackingResult<Nothing>

    enum class Kind { TEMPORARY, INVALID_SESSION, PERMANENT }
}

/** Keeps one account where the device keeps secrets, never among Relay's own files or in a backup. */
interface AccountStore {
    fun read(): TrackingAccount?

    /** False when the device would not keep it. It then works until Relay is closed. */
    fun save(account: TrackingAccount): Boolean
    fun clear()

    /** [onChanged] may run on any thread. */
    fun observeChanges(onChanged: () -> Unit): AutoCloseable
}

/** Songs that were heard but have not reached the service yet. */
interface PendingListens {
    suspend fun add(listen: PendingScrobble)
    suspend fun waiting(): List<PendingScrobble>
    suspend fun remove(id: String)
}

class PlayingSong(val id: String, val title: String, val artist: String, val album: String?)

/** Null for a song without a real title and artist, which no service can place. */
fun playingSong(id: String, title: String?, artist: String?, album: String?): PlayingSong? {
    if (!title.isMeaningfulMetadata() || !artist.isMeaningfulMetadata()) return null
    return PlayingSong(id, title!!.trim(), artist!!.trim(), album?.trim()?.takeIf { it.isNotBlank() })
}

interface TrackingApi {
    suspend fun nowPlaying(key: String, song: PlayingSong, durationMs: Long): TrackingResult<Unit>
    suspend fun scrobble(key: String, listen: PendingScrobble): TrackingResult<Unit>
}

/** One service, its account and what still has to be sent there. */
class TrackingService(val accounts: AccountStore, private val pending: PendingListens, private val api: TrackingApi) {
    private val sending = Mutex()

    suspend fun nowPlaying(song: PlayingSong, durationMs: Long) {
        val account = accounts.read() ?: return
        val result = api.nowPlaying(account.key, song, durationMs)
        if (result is TrackingResult.Failure && result.kind == TrackingResult.Kind.INVALID_SESSION) accounts.clear()
    }

    /** Only what is heard while connected: nobody expects a service to learn of the time before it. */
    suspend fun keep(listen: PendingScrobble) {
        if (accounts.read() != null) pending.add(listen)
    }

    suspend fun sendWaiting() = sending.withLock {
        val account = accounts.read() ?: return@withLock
        for (listen in pending.waiting()) {
            val result = api.scrobble(account.key, listen)
            if (result is TrackingResult.Failure) when (pendingFailureAction(result.kind)) {
                PendingFailureAction.RETAIN_AND_STOP -> return@withLock
                PendingFailureAction.INVALIDATE_AND_STOP -> {
                    accounts.clear()
                    return@withLock
                }
                PendingFailureAction.DISCARD_AND_CONTINUE -> Unit
            }
            pending.remove(listen.id)
        }
    }
}

internal enum class PendingFailureAction { RETAIN_AND_STOP, INVALIDATE_AND_STOP, DISCARD_AND_CONTINUE }

internal fun pendingFailureAction(kind: TrackingResult.Kind): PendingFailureAction = when (kind) {
    TrackingResult.Kind.TEMPORARY -> PendingFailureAction.RETAIN_AND_STOP
    TrackingResult.Kind.INVALID_SESSION -> PendingFailureAction.INVALIDATE_AND_STOP
    TrackingResult.Kind.PERMANENT -> PendingFailureAction.DISCARD_AND_CONTINUE
}
