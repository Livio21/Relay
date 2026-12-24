package dev.relay.music

import androidx.compose.runtime.Immutable
import dev.relay.music.model.SleepTimer
import dev.relay.music.model.Track
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.playback.PlaybackState
import dev.relay.music.playback.RepeatMode
import dev.relay.music.playback.VolumeLevel
import dev.relay.music.player.HoldPoint
import dev.relay.music.player.PressPoint
import dev.relay.music.player.TurnPoint
import kotlin.math.roundToInt

/**
 * What the player does, apart from how it looks. Every playing layout, the small player and the
 * lyrics page connect to this list and to nothing else, so a fix here reaches all of them.
 */
@Immutable
internal class PlayerFunctions(
    val playback: PlaybackState,
    val favourite: Boolean = false,
    val lyricsOpen: Boolean = false,
    /** The submenu that is open under the player. */
    val sheet: PlayerSheet? = null,
    val lyricsText: String? = null,
    val lyricsMessage: String? = null,
    val options: PlayerOptions = PlayerOptions(),
    val held: HeldOptions = HeldOptions(),
    /** What the round artist picture shows; null when the picture is switched off. */
    val artistPicture: String? = null,
    private val presses: Map<PressPoint, () -> Unit>,
    val onSeekTo: (Long) -> Unit,
    val onPlayQueueIndex: (Int) -> Unit = {},
    /** Opens the page for changing the queue. */
    val onEditQueue: () -> Unit = {},
    val onLoadLyrics: ((Track) -> Unit)? = null,
    /** The device's media volume; null where Relay can't change it. */
    private val volume: VolumeLevel? = null,
    private val onVolumeStep: (Int) -> Unit = {},
    /** Winds the song as long as an arrow is held, and stops with null. Without it, winding seeks in steps. */
    val onWind: ((HoldPoint?) -> Unit)? = null,
    /** Opens a submenu under the player, from wherever the control is; null closes it. */
    val onSheet: (PlayerSheet?) -> Unit = {},
    private val livePositionMs: (() -> Long)? = null,
    /** The rest of the music, for a player with a menu of its own. */
    val pocket: PocketLibrary = PocketLibrary(),
) {
    /** Where the song is now. Reading it while drawing is cheapest; the rest of [playback] changes far less often. */
    val positionMs: Long get() = livePositionMs?.invoke() ?: playback.positionMs
    val track: Track? = playback.currentTrack
    private val shown = track?.resolveEffectiveMetadata()
    val title: String = shown?.display?.title ?: "NO TRACK SELECTED"
    val artist: String = shown?.display?.artist.orEmpty()
    val album: String = shown?.display?.album.orEmpty()
    val cover: String? = shown?.track?.artworkUri

    fun has(point: PressPoint) = point in presses

    fun press(point: PressPoint) {
        presses[point]?.invoke()
    }

    fun showSheet(sheet: PlayerSheet) = onSheet(sheet)

    /** The options a held control opens, or null where holding does nothing. */
    fun heldSheet(point: PressPoint): PlayerSheet? = when (point) {
        PressPoint.SHUFFLE -> PlayerSheet.SHUFFLE
        PressPoint.REPEAT -> PlayerSheet.REPEAT
        PressPoint.FAVOURITE -> PlayerSheet.PLAYLISTS
        PressPoint.QUEUE -> PlayerSheet.QUEUE_OPTIONS
        PressPoint.PLAY_PAUSE, PressPoint.PLAY, PressPoint.PAUSE -> PlayerSheet.SLEEP.takeIf { options.onSelectSleepTimer != null }
        else -> null
    }?.takeIf { track != null }

    fun has(point: TurnPoint) = when (point) {
        TurnPoint.VOLUME -> volume != null
        TurnPoint.POSITION -> true
    }

    /** One step of a wheel or a strip: a phone with many fine levels moves several at once. */
    private val volumeStep: Int get() = volume?.let { (it.max / VOLUME_STEPS).coerceAtLeast(1) } ?: 1

    /** How far the point is turned, from 0 to 1. */
    fun fraction(point: TurnPoint): Float = when (point) {
        TurnPoint.VOLUME -> volume?.run { level.toFloat() / max } ?: 0f
        TurnPoint.POSITION -> playbackProgress(positionMs, playback.durationMs)
    }

    /** The value beside the point's name. */
    fun reading(point: TurnPoint): String = when (point) {
        TurnPoint.VOLUME -> "${(fraction(point) * 100).roundToInt()}%"
        TurnPoint.POSITION -> "${formatDuration(positionMs)} / ${formatDuration(playback.durationMs)}"
    }

    fun turnTo(point: TurnPoint, fraction: Float) {
        when (point) {
            TurnPoint.VOLUME -> volume?.let { onVolumeStep((fraction * it.max).roundToInt() - it.level) }
            TurnPoint.POSITION -> if (playback.durationMs > 0) onSeekTo((playback.durationMs * fraction.coerceIn(0f, 1f)).toLong())
        }
    }

    /** The point's own name, as a wheel or a strip shows it. */
    fun name(point: TurnPoint): String = when (point) {
        TurnPoint.VOLUME -> "volume"
        TurnPoint.POSITION -> "seek"
    }

    fun label(point: TurnPoint): String = when (point) {
        TurnPoint.VOLUME -> "Volume"
        TurnPoint.POSITION -> "Position in the song"
    }

    fun label(point: HoldPoint): String = when (point) {
        HoldPoint.WIND_BACK -> "Wind back"
        HoldPoint.WIND_FORWARD -> "Wind forward"
    }

    /**
     * One turn, slide or hold under way. Several steps can arrive before playback reports the first,
     * so the position is counted on from here.
     */
    class Move(private val player: () -> PlayerFunctions) {
        private var position: Long? = null

        fun begin() {
            position = null
        }

        /** [pace] lets a fast turn go further through a song. The volume never jumps that way. */
        fun turn(point: TurnPoint, steps: Int, pace: Int = 1) = when (point) {
            TurnPoint.VOLUME -> player().run { onVolumeStep(steps * volumeStep) }
            TurnPoint.POSITION -> seekBy(steps * pace * SEEK_STEP_MS)
        }

        fun wind(point: HoldPoint) = seekBy(if (point == HoldPoint.WIND_BACK) -WIND_STEP_MS else WIND_STEP_MS)

        private fun seekBy(ms: Long) {
            val now = player()
            if (now.playback.durationMs <= 0) return
            val next = ((position ?: now.positionMs) + ms).coerceIn(0, now.playback.durationMs)
            position = next
            now.onSeekTo(next)
        }
    }

    /** True while the function is switched on or its page is open, so a control can show it. */
    fun isOn(point: PressPoint): Boolean = when (point) {
        PressPoint.PLAY_PAUSE, PressPoint.PLAY -> playback.isPlaying
        PressPoint.PAUSE -> !playback.isPlaying
        PressPoint.SHUFFLE -> playback.shuffleEnabled
        PressPoint.REPEAT -> playback.repeatMode != RepeatMode.OFF
        PressPoint.FAVOURITE -> favourite
        PressPoint.LYRICS -> lyricsOpen
        PressPoint.OPTIONS -> sheet == PlayerSheet.OPTIONS
        PressPoint.QUEUE -> sheet == PlayerSheet.QUEUE
        PressPoint.PREVIOUS, PressPoint.NEXT, PressPoint.COVERS, PressPoint.BACK -> false
    }

    /** What a screen reader says for the function. */
    fun label(point: PressPoint): String = when (point) {
        PressPoint.PLAY_PAUSE -> if (playback.isPlaying) "Pause" else "Play"
        PressPoint.PLAY -> "Play"
        PressPoint.PAUSE -> "Pause"
        PressPoint.PREVIOUS -> "Previous track"
        PressPoint.NEXT -> "Next track"
        PressPoint.SHUFFLE -> "Toggle shuffle"
        PressPoint.REPEAT -> "Change repeat mode"
        PressPoint.FAVOURITE -> if (favourite) "Remove from liked songs" else "Add to liked songs"
        PressPoint.LYRICS -> if (lyricsOpen) "Close lyrics" else "Open lyrics"
        PressPoint.COVERS -> "Browse covers"
        PressPoint.QUEUE -> if (isOn(point)) "Close the queue" else "Open the play queue"
        PressPoint.OPTIONS -> if (isOn(point)) "Close player options" else "Open player options"
        PressPoint.BACK -> "Back"
    }
}

private const val SEEK_STEP_MS = 4_000L
private const val VOLUME_STEPS = 25
private const val WIND_STEP_MS = 3_000L

/** The functions that live in the player options, whatever the layout shows. */
internal class PlayerOptions(
    val shuffleProfileName: String = "DEFAULT",
    val sleepTimer: SleepTimer = SleepTimer.OFF,
    /** Counts down while a timed choice runs. */
    val sleepLeftMs: () -> Long? = { null },
    val onShuffleEnabledChange: ((Boolean) -> Unit)? = null,
    val onRepeatModeChange: ((RepeatMode) -> Unit)? = null,
    val onReshuffle: (() -> Unit)? = null,
    val onOpenShuffleSettings: (() -> Unit)? = null,
    val onEditLyrics: (() -> Unit)? = null,
    val onFetchLyrics: ((Track) -> Unit)? = null,
    val onImportLyricsFile: (() -> Unit)? = null,
    val onExportLyricsFile: (() -> Unit)? = null,
    val onSelectSleepTimer: ((SleepTimer) -> Unit)? = null,
) {
    /** The timer in a few words: how long is left, or the choice itself. */
    val sleepValue: String get() = sleepLeftMs()?.takeIf { sleepTimer.durationMs != null }?.let(::sleepLeft) ?: sleepTimer.label.lowercase()
}
