package dev.relay.music.tracking

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import dev.relay.music.BuildKeys
import dev.relay.music.lastfm.LastFmApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/** Tells the shared [ListenTracker] what Android's player does. */
class PlayerListenTracker(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lastFm = LastFmApi(BuildKeys.LASTFM_API_KEY, BuildKeys.LASTFM_SHARED_SECRET)
    private val listenBrainz = ListenBrainzApi()
    private val tracker = ListenTracker(
        services = listOf(TrackingPlace.LAST_FM to lastFm, TrackingPlace.LISTENBRAINZ to listenBrainz).map { (place, api) ->
            TrackingService(AndroidAccountStore(context, place), AndroidPendingListens(context, place), api)
        },
        scope = scope,
    )
    private var occurrence: PlaybackOccurrence? = null

    fun onPlayerEvent(player: Player) = update(player, player.currentMediaItem, explicitTransition = false)

    fun onMediaItemTransition(player: Player, mediaItem: MediaItem?) = update(player, mediaItem, explicitTransition = true)

    private fun update(player: Player, mediaItem: MediaItem?, explicitTransition: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val next = mediaItem?.let { PlaybackOccurrence(it.mediaId, player.currentMediaItemIndex) }
        if (playbackOccurrenceChanged(occurrence, next, explicitTransition)) {
            occurrence = next
            tracker.songIs(mediaItem?.asPlayingSong(), now)
        }
        tracker.playing(player.isPlaying, player.duration.takeIf { it != C.TIME_UNSET }, now)
    }

    fun sendNow() = tracker.sendNow()

    fun release() {
        runBlocking(Dispatchers.IO) { tracker.stop(SystemClock.elapsedRealtime()) }
        scope.cancel()
        lastFm.close()
        listenBrainz.close()
    }

    private fun MediaItem.asPlayingSong() = playingSong(
        id = mediaId,
        title = mediaMetadata.title?.toString(),
        artist = mediaMetadata.artist?.toString(),
        album = mediaMetadata.albumTitle?.toString(),
    )
}

internal data class PlaybackOccurrence(val mediaId: String, val queueIndex: Int)

internal fun playbackOccurrenceChanged(
    current: PlaybackOccurrence?,
    next: PlaybackOccurrence?,
    explicitTransition: Boolean,
): Boolean = explicitTransition || current != next
