package dev.relay.music.tracking

import dev.relay.music.lastfm.PendingScrobble
import dev.relay.music.lastfm.ScrobbleListenTimer
import dev.relay.music.lastfm.ScrobbleRule
import dev.relay.music.lastfm.pendingScrobbleId
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Follows the player and tells every connected service what was heard. Call it from one thread; the
 * sending runs in [scope]. The times are of a clock that only goes forward.
 */
class ListenTracker(
    private val services: List<TrackingService>,
    private val scope: CoroutineScope,
    private val epochSeconds: () -> Long = { Clock.System.now().epochSeconds },
) {
    private var active: Active? = null

    init {
        send()
    }

    /** Another song, or the same one from the start. It ends the one before. */
    fun songIs(song: PlayingSong?, nowMs: Long) {
        val heard = finish(nowMs)
        active = song?.let(::Active)
        send(heard)
    }

    fun playing(isPlaying: Boolean, durationMs: Long?, nowMs: Long) {
        val current = active ?: return
        durationMs?.takeIf { it > 0 }?.let { current.durationMs = it }
        current.timer.setPlaying(isPlaying, nowMs)
        if (isPlaying && current.startedAt == null) {
            current.startedAt = epochSeconds()
            val duration = current.durationMs ?: 0
            services.forEach { scope.launch { it.nowPlaying(current.song, duration) } }
        }
    }

    /** Ends the song without waiting for the services; it is sent the next time Relay runs. */
    suspend fun stop(nowMs: Long) {
        finish(nowMs)?.let { listen -> services.forEach { it.keep(listen) } }
    }

    /** Sends the song that plays as if it had been heard, to try a connection out. */
    fun sendNow() {
        val current = active ?: return
        val duration = current.durationMs?.takeIf { ScrobbleRule.isEligible(it, it) } ?: return
        send(current.asListen("${current.song.id}:debug", duration, epochSeconds()))
    }

    private fun send(listen: PendingScrobble? = null) = services.forEach { service ->
        scope.launch {
            listen?.let { service.keep(it) }
            service.sendWaiting()
        }
    }

    private fun finish(nowMs: Long): PendingScrobble? {
        val current = active ?: return null
        active = null
        val startedAt = current.startedAt ?: return null
        val duration = current.durationMs ?: return null
        if (!ScrobbleRule.isEligible(duration, current.timer.listenedMs(nowMs))) return null
        return current.asListen(current.song.id, duration, startedAt)
    }

    private class Active(val song: PlayingSong) {
        val timer = ScrobbleListenTimer()
        var durationMs: Long? = null
        var startedAt: Long? = null

        fun asListen(id: String, duration: Long, at: Long) =
            PendingScrobble(pendingScrobbleId(id, at), song.artist, song.title, song.album, duration, at)
    }
}
