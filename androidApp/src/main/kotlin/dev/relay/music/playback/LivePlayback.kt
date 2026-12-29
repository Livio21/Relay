package dev.relay.music.playback

import android.os.SystemClock
import androidx.media3.common.Player
import dev.relay.music.model.SleepTimer
import dev.relay.music.model.Track
import dev.relay.music.player.HoldPoint
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * What the screen asks of the playback service beyond a media session's own commands, and what it
 * reads back. Both run in one process, and the service carries on with the screen off or closed.
 */
object LivePlayback {
    /** The arrow being held, or null. */
    val wind = MutableStateFlow<HoldPoint?>(null)

    /** Set while the tape is wound: the player itself is paused or rushing then, so the screen shows this. */
    @Volatile var wound: WindPlace? = null

    val sleep = MutableStateFlow(SleepChoice())

    /** The order the queue had before it was shuffled. */
    @Volatile var startedOrder = emptyList<Track>()

    /** Turn shuffle on or off for the widget: the open app's way, and the service's own while no app is open. */
    @Volatile internal var appShuffle: (suspend (Boolean) -> Unit)? = null
    @Volatile internal var serviceShuffle: (suspend (Boolean) -> Unit)? = null

    /** The sound at the speaker right now, for the visualisers. Null while no service runs. */
    @Volatile internal var tap: SoundTap? = null

    /** True while a song sounds. The wallpaper starts to move with it and rests again without it. */
    internal val sounding = MutableStateFlow(false)

    /** Why the music stopped at a song that can't be played, until something plays again. */
    @Volatile var stoppedBecause: String? = null

    /** Says which song was left out while the music went on. */
    val skipped = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    fun setSleepTimer(timer: SleepTimer) {
        sleep.value = SleepChoice(timer, timer.durationMs?.let { SystemClock.elapsedRealtime() + it })
    }
}

/** A player that stopped at a failed song needs to load it again before it can play. */
internal fun Player.playOrTryAgain() {
    LivePlayback.stoppedBecause = null
    if (playbackState == Player.STATE_IDLE) prepare()
    play()
}

class WindPlace(val wasPlaying: Boolean, val positionMs: Long, val speed: Float)

data class SleepChoice(val timer: SleepTimer = SleepTimer.OFF, val endsAtMs: Long? = null) {
    val leftMs: Long? get() = endsAtMs?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(0) }
}
