package dev.relay.music.playback

import android.os.SystemClock
import dev.relay.music.model.SleepTimer
import dev.relay.music.player.HoldPoint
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

    /** The sound at the speaker right now, for the visualisers. Null while no service runs. */
    @Volatile internal var tap: SoundTap? = null

    fun setSleepTimer(timer: SleepTimer) {
        sleep.value = SleepChoice(timer, timer.durationMs?.let { SystemClock.elapsedRealtime() + it })
    }
}

/** [positionMs] is null when the player's own position is the right one. */
class WindPlace(val wasPlaying: Boolean, val positionMs: Long?)

data class SleepChoice(val timer: SleepTimer = SleepTimer.OFF, val endsAtMs: Long? = null) {
    val leftMs: Long? get() = endsAtMs?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(0) }
}
