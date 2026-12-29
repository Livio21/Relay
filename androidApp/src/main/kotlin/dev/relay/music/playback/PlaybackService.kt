package dev.relay.music.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.core.net.toUri
import dev.relay.music.BuildConfig
import dev.relay.music.extension.EXTENSION_STREAM_SCHEME
import dev.relay.music.extension.ExtensionMediaHeaders
import dev.relay.music.extension.ExtensionStreamResolver
import java.io.IOException
import kotlinx.coroutines.runBlocking
import dev.relay.music.lastfm.LastFmApi
import dev.relay.music.lastfm.LastFmStore
import dev.relay.music.lastfm.LastFmTracker
import dev.relay.music.lastfm.SessionKeyStore
import dev.relay.music.library.LocalArtworkCache
import dev.relay.music.library.RelayArtwork
import dev.relay.music.library.RoomNowPlayingSnapshotStore
import dev.relay.music.library.UserLibraryStore
import dev.relay.music.library.asHistoryEntry
import dev.relay.music.playback.parseReplayGainDb
import dev.relay.music.playback.replayGainVolume
import dev.relay.music.playback.CrossfadeStage
import dev.relay.music.playback.crossfadeHandoffPositionMs
import dev.relay.music.playback.crossfadeStage
import dev.relay.music.playback.effectiveCrossfadeMs
import dev.relay.music.settings.RelaySettings
import dev.relay.music.widget.NowPlayingWidget
import dev.relay.music.metadata.ArtworkCache
import dev.relay.music.model.SleepTimer
import dev.relay.music.wallpaper.AlbumWallpaperService
import dev.relay.music.wallpaper.WallpaperAudio
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.channels.Channel
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow

class PlaybackService : MediaSessionService() {
    private var player: ExoPlayer? = null
    /** Not a MediaSession player: it only decodes the next item during a bounded overlap. */
    private var crossfadePreloader: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var audioEffects: NativeAudioEffects? = null
    private var wallpaperAudioVisualizer: WallpaperAudioVisualizer? = null
    private var audioSettings = RelaySettings()
    private var lastFmTracker: LastFmTracker? = null
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val snapshotScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val snapshotWrites = Channel<PendingSnapshot>(Channel.CONFLATED)
    private class PendingSnapshot(val snapshot: NowPlayingSnapshot, val remoteArtwork: String?)
    private val remoteArtworkKeys = ConcurrentHashMap<String, String>()
    @Volatile private var failedArtwork: String? = null
    private var artworkDownload: Job? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var fadeInStartedAtMs: Long? = null
    private var transitionFadePending = false
    /** Fade, ReplayGain and the fine part of the volume all drive one player volume, so they are composed rather than set. */
    private var fadeVolume = 1f
    private var windVolume = 1f
    private var songVolume = 1f
    private var sleepVolume = 1f
    private val deviceVolume by lazy { DeviceVolume.of(this) }
    private var winder: TapeWinder? = null
    private var preloaderFadeVolume = 0f
    private var trackGainDb: Float? = null
    private var preloaderGainDb: Float? = null
    private var crossfadeTargetIndex = -1
    private var crossfadeStartedAtMs: Long? = null
    private var activeCrossfadeDurationMs = 0
    private val snapshotWritePolicy = NowPlayingSnapshotWritePolicy()
    private val snapshotStore by lazy {
        RoomNowPlayingSnapshotStore(UserLibraryStore.database(this).userLibraryDao())
    }
    private val artworkCache by lazy { LocalArtworkCache(RelayArtwork.directory(this)) }
    private val snapshotTick = object : Runnable {
        override fun run() {
            val currentPlayer = player ?: return
            if (!currentPlayer.isPlaying) return
            writeNowPlayingSnapshot(currentPlayer)
            mainHandler.postDelayed(this, SNAPSHOT_WRITE_INTERVAL_MS)
        }
    }

    private val failedSongs = FailedSongs()
    private val playCounter = PlayCounter()

    /** The player pauses by itself when the headphones are gone. While the tape is wound, the tape is what sounds. */
    private val headphonesGone = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (winder?.winding != true) return
            winder?.abandon(silent = true)
            LivePlayback.wind.value = null
        }
    }

    override fun onCreate() {
        super.onCreate()
        sessionPlaying = false
        snapshotScope.launch {
            for (snapshot in snapshotWrites) publishSnapshot(snapshot)
        }
        player = ExoPlayer.Builder(this, TappedRenderersFactory(this) { LivePlayback.tap = it })
            .setMediaSourceFactory(DefaultMediaSourceFactory(playbackDataSourceFactory()))
            .build()
            .apply {
                setAudioAttributes(AudioAttributes.DEFAULT, true)
                setHandleAudioBecomingNoisy(true)
            }
        ContextCompat.registerReceiver(
            this, headphonesGone, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        winder = TapeWinder(
            requireNotNull(player),
            mainHandler,
            tap = { LivePlayback.tap },
            normalSpeed = { audioSettings.playbackSpeed },
            setVolume = { windVolume = it; applyVolume() },
            songVolume = { songVolume },
        )
        mainScope.launch { LivePlayback.wind.collect { winder?.wind(it) } }
        mainScope.launch { deviceVolume.trim.collect { applyVolume() } }
        mainScope.launch { LivePlayback.sleep.collectLatest(::runSleepTimer) }
        // A new wallpaper on screen starts capture; Relay coming to the front retries a refused one.
        mainScope.launch {
            combine(WallpaperAudio.visibleEngines, WallpaperAudio.appShown) { _, _ -> }.collect { updateWallpaperVisualizer() }
        }
        observePlaybackSettings()
        lastFmTracker = LastFmTracker(
            api = LastFmApi(BuildConfig.LASTFM_API_KEY, BuildConfig.LASTFM_SHARED_SECRET),
            sessionKeyStore = SessionKeyStore(this),
            database = LastFmStore.database(this),
        )
        player?.addListener(
            object : androidx.media3.common.Player.Listener {
                override fun onEvents(player: androidx.media3.common.Player, events: androidx.media3.common.Player.Events) {
                    lastFmTracker?.onPlayerEvent(player)
                    writeNowPlayingSnapshot(
                        player,
                        force = events.contains(Player.EVENT_POSITION_DISCONTINUITY) ||
                            events.contains(Player.EVENT_MEDIA_METADATA_CHANGED) ||
                            events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.playbackState != Player.STATE_READY,
                    )
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    this@PlaybackService.player?.let { lastFmTracker?.onMediaItemTransition(it, mediaItem) }
                    playCounter.songIs(mediaItem?.mediaId, startsOver = reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
                    if (this@PlaybackService.player?.isPlaying == true) countPlay()
                    winder?.abandon()
                    // Only a song that follows by itself continues the sound; every other one restarts its clock.
                    if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) LivePlayback.tap?.forget()
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                        this@PlaybackService.player?.let(::finishCrossfadeIfNeeded) == true
                    ) return
                    cancelCrossfade()
                    trackGainDb = null
                    transitionFadePending = true
                    if (this@PlaybackService.player?.isPlaying == true) startTrackFadeIn()
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) cancelCrossfade()
                }

                override fun onMetadata(metadata: Metadata) {
                    metadata.replayGainTrackGainDb()?.let { db ->
                        trackGainDb = db
                        applyVolume()
                    }
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) LivePlayback.setSleepTimer(SleepTimer.OFF)
                }

                override fun onPlayerError(error: PlaybackException) = leaveFailedSong(error)

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (isPlaying) {
                        failedSongs.songPlays()
                        LivePlayback.stoppedBecause = null
                        countPlay()
                    }
                    sessionPlaying = isPlaying
                    updateWallpaperVisualizer()
                    mainHandler.removeCallbacks(snapshotTick)
                    if (isPlaying) mainHandler.postDelayed(snapshotTick, SNAPSHOT_WRITE_INTERVAL_MS)
                    if (isPlaying) {
                        if (transitionFadePending) startTrackFadeIn() else scheduleTrackFade()
                    } else {
                        cancelCrossfade()
                        mainHandler.removeCallbacks(trackFadeRunnable)
                        resetTrackVolume()
                    }
                }

                override fun onAudioSessionIdChanged(audioSessionId: Int) {
                    attachAudioEffects(audioSessionId)
                    attachWallpaperAudioVisualizer(audioSessionId)
                }
            },
        )
        attachAudioEffects(requireNotNull(player).audioSessionId)
        attachWallpaperAudioVisualizer(requireNotNull(player).audioSessionId)
        mediaSession = MediaSession.Builder(this, requireNotNull(player)).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DEBUG_SCROBBLE -> if (BuildConfig.DEBUG) {
                player?.let { currentPlayer -> lastFmTracker?.debugScrobble(currentPlayer) }
            }
            ACTION_WIDGET_PREVIOUS -> player?.seekToPreviousMediaItem()
            ACTION_WIDGET_PLAY_PAUSE -> player?.let { if (it.isPlaying) it.pause() else it.playOrTryAgain() }
            ACTION_WIDGET_NEXT -> player?.seekToNextMediaItem()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onDestroy() {
        sessionPlaying = false
        unregisterReceiver(headphonesGone)
        winder?.abandon()
        winder = null
        LivePlayback.wound = null
        LivePlayback.tap = null
        LivePlayback.setSleepTimer(SleepTimer.OFF)
        mainHandler.removeCallbacksAndMessages(null)
        releaseCrossfadePreloader()
        mediaSession?.release()
        lastFmTracker?.release()
        snapshotWrites.close()
        snapshotScope.cancel()
        audioEffects?.release()
        wallpaperAudioVisualizer?.release()
        mainScope.cancel()
        player?.release()
        mediaSession = null
        player = null
        lastFmTracker = null
        super.onDestroy()
    }

    /** Goes on with the next song, or stops with a reason when that is no use. */
    private fun leaveFailedSong(error: PlaybackException) {
        val player = player ?: return
        winder?.abandon()
        Log.w(TAG, "A song could not be played", error)
        // Nobody asked to hear it yet; pressing play tries it again.
        if (!player.playWhenReady) return
        val title = player.currentMediaItem?.mediaMetadata?.title?.toString()
        when (val step = failedSongs.after(player.currentMediaItemIndex, player.mediaItemCount, player.repeatMode)) {
            is FailedSongs.Step.Skip -> {
                LivePlayback.skipped.tryEmit(couldNotPlay(title))
                player.seekTo(step.to, 0)
                player.prepare()
            }
            is FailedSongs.Step.Stop -> {
                LivePlayback.stoppedBecause = if (step.failed == 1) couldNotPlay(title) else couldNotPlayAny(step.failed)
                player.pause()
                if (step.first != player.currentMediaItemIndex) player.seekTo(step.first, 0)
            }
        }
    }

    /** Insights count here, so a play counts with the screen off or the app closed too. */
    private fun countPlay() {
        val track = player?.currentMediaItem?.asTrack() ?: return
        if (!playCounter.heard()) return
        val entry = track.asHistoryEntry(System.currentTimeMillis())
        snapshotScope.launch { UserLibraryStore.database(this@PlaybackService).userLibraryDao().addHistory(entry) }
    }

    private fun observePlaybackSettings() {
        snapshotScope.launch {
            UserLibraryStore.database(this@PlaybackService).userLibraryDao().settings().distinctUntilChanged().collect { entity ->
                val settings = entity?.asSettings() ?: RelaySettings()
                mainHandler.post {
                    audioSettings = settings
                    if (winder?.winding != true) player?.setPlaybackSpeed(settings.playbackSpeed)
                    crossfadePreloader?.setPlaybackSpeed(settings.playbackSpeed)
                    audioEffects?.apply(settings)
                    updateWallpaperVisualizer()
                    if (!canCrossfade()) cancelCrossfade()
                    applyVolume()
                }
            }
        }
    }

    /** Counts down here, so it holds with the screen off or the app closed. The last seconds fade out. */
    private suspend fun runSleepTimer(choice: SleepChoice) {
        sleepVolume = 1f
        applyVolume()
        player?.pauseAtEndOfMediaItems = choice.timer == SleepTimer.END_OF_TRACK
        if (choice.endsAtMs == null) return
        while (true) {
            val left = choice.leftMs ?: return
            if (left <= 0) break
            if (left <= SLEEP_FADE_MS) {
                sleepVolume = left / SLEEP_FADE_MS.toFloat()
                applyVolume()
            }
            delay(if (left <= SLEEP_FADE_MS) TRACK_FADE_TICK_MS else minOf(1_000L, left - SLEEP_FADE_MS))
        }
        player?.pause()
        LivePlayback.setSleepTimer(SleepTimer.OFF)
    }

    private fun attachAudioEffects(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET) return
        audioEffects?.release()
        audioEffects = NativeAudioEffects(audioSessionId).also { it.apply(audioSettings) }
    }

    private fun attachWallpaperAudioVisualizer(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET) return
        wallpaperAudioVisualizer?.release()
        wallpaperAudioVisualizer = WallpaperAudioVisualizer(this, audioSessionId)
        updateWallpaperVisualizer()
    }

    private fun updateWallpaperVisualizer() {
        val preset = audioSettings.wallpaperPreset
        val wanted = preset.soundReactive && !preset.batterySaver
        wallpaperAudioVisualizer?.update(
            wanted = wanted,
            capturing = wanted && player?.isPlaying == true && WallpaperAudio.visibleEngines.value > 0,
        )
    }

    private fun startTrackFadeIn() {
        if (player == null) return
        transitionFadePending = false
        if (audioSettings.fadeInMs <= 0) {
            resetTrackVolume()
            scheduleTrackFade()
            return
        }
        fadeInStartedAtMs = SystemClock.elapsedRealtime()
        fadeVolume = 0f
        applyVolume()
        scheduleTrackFade()
    }

    private fun resetTrackVolume() {
        fadeInStartedAtMs = null
        fadeVolume = 1f
        preloaderFadeVolume = 0f
        applyVolume()
    }

    /** ReplayGain only attenuates, so a track without tags keeps its original level. */
    private fun applyVolume() {
        val gain = if (audioSettings.loudnessNormalization) {
            trackGainDb?.let(::replayGainVolume) ?: 1f
        } else {
            1f
        }
        val highestBoostDb = audioSettings.equalizerBandLevels.maxOrNull()?.coerceAtLeast(0)?.div(100f) ?: 0f
        // ponytail: output headroom limits EQ boosts; add a real PCM limiter only if clipping is observed.
        val equalizerHeadroom = if (audioSettings.equalizerEnabled) 10.0.pow(-highestBoostDb / 20.0).toFloat() else 1f
        val shared = sleepVolume * deviceVolume.trim.value * equalizerHeadroom
        songVolume = (gain * shared).coerceIn(0f, 1f)
        player?.volume = (fadeVolume * windVolume * songVolume).coerceIn(0f, 1f)
        val preloaderGain = if (audioSettings.loudnessNormalization) preloaderGainDb?.let(::replayGainVolume) ?: 1f else 1f
        crossfadePreloader?.volume = (preloaderFadeVolume * preloaderGain * shared).coerceIn(0f, 1f)
    }

    private fun Metadata.replayGainTrackGainDb(): Float? {
        for (index in 0 until length()) {
            val raw = when (val entry = get(index)) {
                is TextInformationFrame ->
                    entry.values.firstOrNull().takeIf { entry.description.equals(REPLAY_GAIN_TAG, ignoreCase = true) }
                is VorbisComment -> entry.value.takeIf { entry.key.equals(REPLAY_GAIN_TAG, ignoreCase = true) }
                else -> null
            }
            parseReplayGainDb(raw)?.let { return it }
        }
        return null
    }

    private fun scheduleTrackFade() {
        mainHandler.removeCallbacks(trackFadeRunnable)
        mainHandler.post(trackFadeRunnable)
    }

    private val trackFadeRunnable = object : Runnable {
        override fun run() {
            val currentPlayer = player ?: return
            if (!currentPlayer.isPlaying) return
            val now = SystemClock.elapsedRealtime()
            if (updateCrossfade(currentPlayer, now)) {
                mainHandler.postDelayed(this, TRACK_FADE_TICK_MS)
                return
            }
            val fadeInStartedAt = fadeInStartedAtMs
            if (fadeInStartedAt != null) {
                val progress = ((now - fadeInStartedAt).toFloat() / audioSettings.fadeInMs).coerceIn(0f, 1f)
                fadeVolume = progress
                applyVolume()
                if (progress >= 1f) fadeInStartedAtMs = null
            } else {
                val remainingMs = currentPlayer.duration.takeIf { it != C.TIME_UNSET }?.minus(currentPlayer.currentPosition)
                // Crossfade owns the outgoing volume; applying both would raise the outgoing track
                // back to full volume at the start of the overlap.
                val fadeOutMs = if (canCrossfade()) 0 else audioSettings.fadeOutMs
                fadeVolume = if (fadeOutMs > 0 && remainingMs != null && remainingMs in 0..fadeOutMs.toLong()) {
                    remainingMs.toFloat() / fadeOutMs
                } else {
                    1f
                }
                applyVolume()
            }
            mainHandler.postDelayed(this, TRACK_FADE_TICK_MS)
        }
    }

    /** Resolves local and extension streams identically for the session player and its preloader. */
    private fun playbackDataSourceFactory() = ResolvingDataSource.Factory(
        DefaultDataSource.Factory(this, DefaultHttpDataSource.Factory()),
    ) { dataSpec ->
        if (dataSpec.uri.scheme == EXTENSION_STREAM_SCHEME) {
            val resolved = try {
                runBlocking { ExtensionStreamResolver.resolve(this@PlaybackService, dataSpec.uri.toString()) }
            } catch (error: Throwable) {
                throw IOException(error.message ?: "This track could not be resolved.", error)
            }
            dataSpec.withUri(resolved.url.toUri()).withAdditionalHeaders(resolved.headers)
        } else {
            val headers = ExtensionMediaHeaders.headersFor(dataSpec.uri.toString())
            if (headers.isEmpty()) dataSpec else dataSpec.withAdditionalHeaders(headers)
        }
    }

    private fun canCrossfade(): Boolean =
        audioSettings.crossfadeMs > 0 && winder?.winding != true && LivePlayback.sleep.value.timer != SleepTimer.END_OF_TRACK && !audioSettings.equalizerEnabled && audioSettings.bassBoostStrength == 0

    private fun updateCrossfade(currentPlayer: ExoPlayer, nowMs: Long): Boolean {
        if (!canCrossfade()) return false
        val durationMs = currentPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        val configuredDuration = effectiveCrossfadeMs(durationMs, audioSettings.crossfadeMs)
        val duration = activeCrossfadeDurationMs.takeIf { crossfadeStartedAtMs != null } ?: configuredDuration
        val remainingMs = durationMs?.minus(currentPlayer.currentPosition)
        when (crossfadeStage(remainingMs, duration)) {
            CrossfadeStage.NONE -> Unit
            CrossfadeStage.PRELOAD, CrossfadeStage.OVERLAP -> prepareCrossfadePreloader(currentPlayer)
        }
        if (crossfadeStage(remainingMs, duration) != CrossfadeStage.OVERLAP) return false
        val preloader = crossfadePreloader ?: return false
        if (crossfadeStartedAtMs == null && preloader.playbackState == Player.STATE_READY) {
            fadeInStartedAtMs = null
            fadeVolume = 1f
            preloaderFadeVolume = 0f
            crossfadeStartedAtMs = nowMs
            activeCrossfadeDurationMs = duration
            preloader.play()
        }
        val startedAt = crossfadeStartedAtMs ?: return false
        val progress = ((nowMs - startedAt).toFloat() / duration).coerceIn(0f, 1f)
        fadeVolume = 1f - progress
        preloaderFadeVolume = progress
        applyVolume()
        return true
    }

    private fun prepareCrossfadePreloader(currentPlayer: ExoPlayer) {
        if (crossfadePreloader != null) return
        val nextIndex = currentPlayer.nextMediaItemIndex
        if (nextIndex !in 0 until currentPlayer.mediaItemCount || nextIndex == currentPlayer.currentMediaItemIndex) return
        val nextItem = currentPlayer.getMediaItemAt(nextIndex)
        crossfadeTargetIndex = nextIndex
        preloaderGainDb = null
        crossfadePreloader = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(playbackDataSourceFactory()))
            .build()
            .apply {
                setAudioAttributes(AudioAttributes.DEFAULT, false)
                setPlaybackSpeed(audioSettings.playbackSpeed)
                volume = 0f
                addListener(object : Player.Listener {
                    override fun onMetadata(metadata: Metadata) {
                        metadata.replayGainTrackGainDb()?.let { gain ->
                            preloaderGainDb = gain
                            applyVolume()
                        }
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        cancelCrossfade()
                    }
                })
                setMediaItem(nextItem)
                prepare()
            }
    }

    private fun finishCrossfadeIfNeeded(currentPlayer: Player): Boolean {
        val startedAt = crossfadeStartedAtMs ?: return false
        if (currentPlayer.currentMediaItemIndex != crossfadeTargetIndex) return false
        val nextTrackGainDb = preloaderGainDb
        val handoffPositionMs = crossfadeHandoffPositionMs(
            SystemClock.elapsedRealtime() - startedAt,
            activeCrossfadeDurationMs,
        )
        releaseCrossfadePreloader()
        fadeVolume = 1f
        preloaderFadeVolume = 0f
        trackGainDb = nextTrackGainDb
        transitionFadePending = false
        applyVolume()
        if (handoffPositionMs > 0) currentPlayer.seekTo(handoffPositionMs)
        scheduleTrackFade()
        return true
    }

    private fun cancelCrossfade() {
        if (crossfadePreloader == null && crossfadeStartedAtMs == null) return
        releaseCrossfadePreloader()
        resetTrackVolume()
    }

    private fun releaseCrossfadePreloader() {
        crossfadePreloader?.release()
        crossfadePreloader = null
        crossfadeTargetIndex = -1
        crossfadeStartedAtMs = null
        activeCrossfadeDurationMs = 0
        preloaderGainDb = null
        preloaderFadeVolume = 0f
    }

    /**
     * Saves what is playing and tells the widget and wallpaper. They read only saved covers, so a
     * streamed song's cover is downloaded once and the snapshot published again with it.
     */
    private suspend fun publishSnapshot(pending: PendingSnapshot) {
        val downloaded = pending.remoteArtwork?.let(remoteArtworkKeys::get)
        val snapshot = pending.snapshot.copy(artworkCacheKey = pending.snapshot.artworkCacheKey ?: downloaded)
        snapshotStore.write(snapshot)
        NowPlayingWidget().updateAll(this)
        sendBroadcast(Intent(AlbumWallpaperService.ACTION_SNAPSHOT_CHANGED).setPackage(packageName))
        val remote = pending.remoteArtwork?.takeIf { snapshot.artworkCacheKey == null && it != failedArtwork } ?: return
        if (artworkDownload?.isActive == true) return
        artworkDownload = snapshotScope.launch {
            val key = runCatching { artworkCache.cacheKey(ArtworkCache.fetch(this@PlaybackService, remote)) }.getOrNull()
            if (key == null) failedArtwork = remote else remoteArtworkKeys[remote] = key
            mainHandler.post { player?.let { writeNowPlayingSnapshot(it, force = true) } }
        }
    }

    private fun writeNowPlayingSnapshot(currentPlayer: androidx.media3.common.Player, force: Boolean = false) {
        val item = currentPlayer.currentMediaItem
        val trackKey = item?.mediaId?.takeIf { it.isNotBlank() }
        val metadata = item?.mediaMetadata
        val snapshot = nowPlayingSnapshot(
            trackKey = trackKey,
            title = metadata?.title?.toString()?.takeIf { it.isNotBlank() },
            artist = metadata?.artist?.toString()?.takeIf { it.isNotBlank() },
            album = metadata?.albumTitle?.toString()?.takeIf { it.isNotBlank() },
            artworkCacheKey = artworkCache.cacheKey(metadata?.artworkUri?.toString()),
            isPlaying = currentPlayer.isPlaying,
            positionMs = currentPlayer.currentPosition.coerceAtLeast(0),
            durationMs = currentPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0,
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        if (snapshotWritePolicy.shouldWrite(snapshot, SystemClock.elapsedRealtime(), force)) {
            val remote = metadata?.artworkUri?.toString()?.takeIf { it.startsWith("https://") }
            snapshotWrites.trySend(PendingSnapshot(snapshot, remote))
        }
    }

    companion object {
        @Volatile
        internal var sessionPlaying: Boolean = false
            private set

        private const val TAG = "RelayPlayback"
        const val ACTION_DEBUG_SCROBBLE = "dev.relay.music.action.DEBUG_SCROBBLE"
        const val ACTION_WIDGET_NEXT = "dev.relay.music.action.WIDGET_NEXT"
        const val ACTION_WIDGET_PLAY_PAUSE = "dev.relay.music.action.WIDGET_PLAY_PAUSE"
        const val ACTION_WIDGET_PREVIOUS = "dev.relay.music.action.WIDGET_PREVIOUS"
        private const val TRACK_FADE_TICK_MS = 50L
        private const val SLEEP_FADE_MS = 10_000L
        private const val REPLAY_GAIN_TAG = "replaygain_track_gain"
    }
}
