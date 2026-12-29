package dev.relay.music.widget

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dev.relay.music.library.FavoriteTrackEntity
import dev.relay.music.library.UserLibraryDao
import dev.relay.music.library.UserLibraryStore
import dev.relay.music.playback.LivePlayback
import dev.relay.music.playback.PlaybackService
import dev.relay.music.playback.SavedModes
import dev.relay.music.playback.playOrTryAgain
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal enum class WidgetButton { PREVIOUS, PLAY, NEXT, SHUFFLE, LIKE }

internal val WIDGET_BUTTON = ActionParameters.Key<String>("relay.widget.button")

class WidgetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val button = WidgetButton.entries.firstOrNull { it.name == parameters[WIDGET_BUTTON] } ?: return
        if (button == WidgetButton.LIKE) {
            withContext(Dispatchers.IO) { likeOrUnlike(UserLibraryStore.database(context).userLibraryDao()) }
        } else {
            // A media controller only answers on the thread it was made for.
            withContext(Dispatchers.Main) {
                val controller = connect(context) ?: return@withContext
                try {
                    if (button == WidgetButton.SHUFFLE) shuffle(context) else controller.press(button)
                } finally {
                    controller.release()
                }
            }
        }
        NowPlayingWidget.refresh(context)
    }

    private suspend fun likeOrUnlike(dao: UserLibraryDao) {
        val key = dao.nowPlayingSnapshot()?.trackKey ?: return
        val liked = dao.favoriteSnapshot().firstOrNull { "${it.sourceId}:${it.trackId}" == key }
        if (liked != null) return dao.removeFavorite(liked.sourceId, liked.trackId)
        val song = dao.queueEntries().firstOrNull { "${it.sourceId}:${it.trackId}" == key } ?: return
        dao.addFavorite(FavoriteTrackEntity(song.sourceId, song.trackId))
    }

    /** The open app orders its own queue. Without it the service does the same. */
    private suspend fun shuffle(context: Context) {
        val on = !SavedModes.shuffle(context)
        (LivePlayback.appShuffle ?: LivePlayback.serviceShuffle)?.invoke(on)
        SavedModes.save(context, SavedModes.repeat(context), on)
    }

    private suspend fun connect(context: Context): MediaController? {
        val coming = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        val controller = withTimeoutOrNull(CONNECT_MS) {
            suspendCancellableCoroutine { waiting ->
                coming.addListener({ if (waiting.isActive) waiting.resume(runCatching { coming.get() }.getOrNull()) }, ContextCompat.getMainExecutor(context))
            }
        }
        if (controller == null) MediaController.releaseFuture(coming)
        return controller
    }

    private suspend fun Player.press(button: WidgetButton) {
        val closed = mediaItemCount == 0
        if (closed) {
            // Relay was closed: play has the service bring back the queue that was left.
            play()
            waitUntil { mediaItemCount > 0 }
        }
        when (button) {
            WidgetButton.PREVIOUS -> seekToPreviousMediaItem()
            WidgetButton.NEXT -> seekToNextMediaItem()
            else -> if (closed) Unit else if (playWhenReady && playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED) pause() else playOrTryAgain()
        }
        // The service only stays once it plays, so the connection is held until then.
        if (playWhenReady) waitUntil { isPlaying || !playWhenReady }
    }

    private suspend fun waitUntil(done: () -> Boolean) {
        withTimeoutOrNull(START_MS) { while (!done()) delay(CHECK_MS) }
    }

    private companion object {
        const val CONNECT_MS = 3_000L
        // Android gives a press on a widget about ten seconds in all.
        const val START_MS = 3_000L
        const val CHECK_MS = 100L
    }
}
