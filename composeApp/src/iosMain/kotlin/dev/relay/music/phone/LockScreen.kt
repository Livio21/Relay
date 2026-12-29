@file:OptIn(ExperimentalForeignApi::class)

package dev.relay.music.phone

import androidx.compose.runtime.snapshotFlow
import dev.relay.music.host.LocalRelay
import dev.relay.music.model.Track
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionOptionKey
import platform.AVFAudio.AVAudioSessionInterruptionOptionShouldResume
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionRouteChangeNotification
import platform.AVFAudio.AVAudioSessionRouteChangeReasonKey
import platform.AVFAudio.AVAudioSessionRouteChangeReasonOldDeviceUnavailable
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.MediaPlayer.MPChangePlaybackPositionCommandEvent
import platform.MediaPlayer.MPMediaItemArtwork
import platform.MediaPlayer.MPMediaItemPropertyAlbumTitle
import platform.MediaPlayer.MPMediaItemPropertyArtist
import platform.MediaPlayer.MPMediaItemPropertyArtwork
import platform.MediaPlayer.MPMediaItemPropertyPlaybackDuration
import platform.MediaPlayer.MPMediaItemPropertyTitle
import platform.MediaPlayer.MPNowPlayingInfoCenter
import platform.MediaPlayer.MPNowPlayingInfoPropertyElapsedPlaybackTime
import platform.MediaPlayer.MPNowPlayingInfoPropertyPlaybackRate
import platform.MediaPlayer.MPRemoteCommand
import platform.MediaPlayer.MPRemoteCommandCenter
import platform.MediaPlayer.MPRemoteCommandEvent
import platform.MediaPlayer.MPRemoteCommandHandlerStatusSuccess
import platform.UIKit.UIImage

/** Shows the song on the lock screen and in Control Center, and does what their buttons, and those on headphones, ask. */
internal class LockScreen(private val relay: LocalRelay, private val scope: CoroutineScope) {
    private val engine = relay.engine
    private var coverUri: String? = null
    private var cover: MPMediaItemArtwork? = null
    private var stoppedByOthers = false

    fun start() {
        val commands = MPRemoteCommandCenter.sharedCommandCenter()
        commands.playCommand.does { engine.play() }
        commands.pauseCommand.does { engine.pause() }
        commands.togglePlayPauseCommand.does { relay.playPause() }
        commands.nextTrackCommand.does { engine.skipNext() }
        commands.previousTrackCommand.does { engine.skipPrevious() }
        commands.changePlaybackPositionCommand.does { event ->
            (event as? MPChangePlaybackPositionCommandEvent)?.let { engine.seekTo((it.positionTime * 1000).toLong()) }
        }
        scope.launch {
            // The state changes when something happens to the song; in between the iPhone counts the time itself.
            combine(engine.state, snapshotFlow { relay.settings.playbackSpeed }) { _, _ -> }.collect { show() }
        }
        on(AVAudioSessionInterruptionNotification, ::interrupted)
        on(AVAudioSessionRouteChangeNotification) { news ->
            // Headphones that are pulled out or switched off stop the music, as in every other player.
            if (news.number(AVAudioSessionRouteChangeReasonKey) == AVAudioSessionRouteChangeReasonOldDeviceUnavailable) engine.pause()
        }
    }

    /** A call or an alarm: the music stops, and goes on afterwards when the iPhone says it may. */
    private fun interrupted(news: NSNotification) {
        if (news.number(AVAudioSessionInterruptionTypeKey) == AVAudioSessionInterruptionTypeBegan) {
            stoppedByOthers = engine.state.value.isPlaying
            engine.pause()
        } else {
            val mayResume = (news.number(AVAudioSessionInterruptionOptionKey) ?: 0uL) and AVAudioSessionInterruptionOptionShouldResume != 0uL
            if (stoppedByOthers && mayResume) engine.play()
            stoppedByOthers = false
        }
    }

    private suspend fun show() {
        val state = engine.state.value
        val track = state.currentTrack
        if (track == null) {
            MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = null
            return
        }
        if (track.artworkUri != coverUri) {
            coverUri = track.artworkUri
            cover = null
            // Shown without its cover first, so the title never waits for a large picture.
            show(track)
            cover = track.artworkUri?.let { uri -> withContext(relay.device.io) { picture(uri) } }
        }
        show(track)
    }

    private fun show(track: Track) {
        val state = engine.state.value
        if (state.currentTrack != track) return
        MPNowPlayingInfoCenter.defaultCenter().nowPlayingInfo = buildMap<Any?, Any?> {
            put(MPMediaItemPropertyTitle, track.title)
            put(MPMediaItemPropertyArtist, track.artist)
            track.album?.let { put(MPMediaItemPropertyAlbumTitle, it) }
            put(MPMediaItemPropertyPlaybackDuration, state.durationMs / 1000.0)
            put(MPNowPlayingInfoPropertyElapsedPlaybackTime, engine.livePositionMs() / 1000.0)
            put(MPNowPlayingInfoPropertyPlaybackRate, if (state.isPlaying) relay.settings.playbackSpeed.toDouble() else 0.0)
            cover?.let { put(MPMediaItemPropertyArtwork, it) }
        }
    }

    private fun picture(uri: String): MPMediaItemArtwork? {
        val image = NSURL.URLWithString(uri)?.path?.let(UIImage::imageWithContentsOfFile) ?: return null
        return MPMediaItemArtwork(boundsSize = image.size) { image }
    }

    private fun MPRemoteCommand.does(act: (MPRemoteCommandEvent?) -> Unit) {
        enabled = true
        addTargetWithHandler { event ->
            act(event)
            MPRemoteCommandHandlerStatusSuccess
        }
    }

    private fun on(name: String?, act: (NSNotification) -> Unit) {
        NSNotificationCenter.defaultCenter.addObserverForName(name, `object` = null, queue = NSOperationQueue.mainQueue) { it?.let(act) }
    }

    private fun NSNotification.number(key: String?) = (userInfo?.get(key) as? NSNumber)?.unsignedLongValue
}
