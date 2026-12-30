package dev.relay.music.host

import okio.Source
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import dev.relay.music.DesktopWindow
import dev.relay.music.HostFeature
import dev.relay.music.RelayApp
import dev.relay.music.RelayAppActions
import dev.relay.music.RelayAppState
import dev.relay.music.model.LocalProfile
import dev.relay.music.playback.appendToQueue
import dev.relay.music.playback.insertInQueue
import dev.relay.music.playback.moveInQueue
import dev.relay.music.playback.playNextInQueue
import dev.relay.music.playback.removeFromQueue
import dev.relay.music.trackKey
import kotlinx.coroutines.delay

/** What the app around the screens does for them, and what it can't do yet. */
class LocalHost(
    val features: Set<HostFeature>,
    /** Chooses the folder with the songs, or adds songs to Relay's own folder where [HostFeature.MUSIC_FOLDER] is missing. */
    val onChooseMusic: () -> Unit,
    val onImportLyrics: () -> Unit,
    val changesVolume: Boolean,
    val deletes: Boolean = true,
    val onSharePicture: (name: String, jpeg: ByteArray) -> Unit,
    /** Lets the listener choose a picture and hands over what is in the file. */
    val onChoosePicture: (onChosen: (Source) -> Unit) -> Unit,
)

/** Relay's screens over the songs in a folder on this device. */
@Composable
fun LocalRelayApp(
    relay: LocalRelay,
    host: LocalHost,
    window: DesktopWindow? = null,
    onBack: ((() -> Unit)?) -> Unit = {},
) {
    val engine = relay.engine
    val store = relay.store
    // While a song simply plays on, only its time moves; the rest of the app is left alone.
    val live = engine.state.collectAsState()
    val playback by remember { derivedStateOf { live.value.copy(positionMs = 0, bufferedPositionMs = 0) } }
    val livePositionMs = remember { { relay.positionMs } }
    val now by produceState(epochMs()) {
        while (true) { delay(60_000); value = epochMs() }
    }
    val tracks = relay.tracks
    RelayApp(
        state = RelayAppState(
            tracks = tracks,
            playback = playback,
            livePositionMs = livePositionMs,
            library = relay.library,
            favoriteTrackKeys = store.data.liked,
            trackFlags = relay.flags,
            settings = relay.settings,
            features = host.features,
            messages = relay.messages,
            playlists = relay.playlists,
            playlistTracks = relay.playlistTracks,
            metadataIgnoredTrackKeys = emptySet(),
            songInfo = relay.songInfo,
            lyricsText = relay.lyrics.text,
            lyricsTrackKey = relay.lyrics.trackKey,
            lyricsMessage = relay.lyrics.message,
            lastFmConnectionState = relay.tracking.lastFm.connectionState,
            lastFmErrorMessage = relay.tracking.lastFm.errorMessage,
            lastFmHistoryImportMessage = relay.tracking.lastFm.historyImportMessage,
            listenBrainz = relay.tracking.listenBrainz.state,
            repositoryCatalogs = emptyMap(),
            repositoryMessages = emptyMap(),
            volume = store.data.volume.takeIf { host.changesVolume },
            window = window,
            localProfile = LocalProfile(store.data.profileName, store.data.createdAtEpochMs, store.data.lastFmUsername),
            listeningEvents = relay.listeningEvents,
            nowEpochMs = now,
            utcOffsetMs = utcOffsetMs(now),
            sleepTimer = relay.sleepTimer,
            sleepLeftMs = relay::sleepLeftMs,
        ),
        actions = RelayAppActions(
            onTrackSelected = { track -> tracks.indexOf(track).takeIf { it >= 0 }?.let { relay.startQueue(tracks, it) } },
            onPlayTracks = relay::startQueue,
            onPlayPause = relay::playPause,
            onPrevious = engine::skipPrevious,
            onNext = engine::skipNext,
            onSeekTo = engine::seekTo,
            onRetry = { relay.readLibrary() },
            onFavoriteToggle = { track -> trackKey(track).let { store.update { withLiked(listOf(it), it !in liked) } } },
            onLikedChange = { songs, on -> store.update { withLiked(songs.map(::trackKey), on) } },
            onTrackFlagsChange = { songs, change -> store.update { withFlags(songs.map(::trackKey), change) } },
            onResumeQueueChange = { relay.changeSettings(relay.settings.copy(resumeQueue = it)) },
            onChooseStorageRoot = host.onChooseMusic,
            onBackupExport = {},
            onBackupImport = {},
            onBackupScheduleChange = {},
            onAutoBackupExpiryChange = {},
            onCreatePlaylist = { name -> store.update { withPlaylist(name) } },
            onAddToPlaylist = relay::addToPlaylist,
            onCreateAndAddToPlaylist = { name, songs -> store.update { withPlaylist(name, songs.map(::trackKey)) } },
            onPlayPlaylist = { id, index -> relay.playlistTracks[id]?.takeIf { it.isNotEmpty() }?.let { relay.startQueue(it, index) } },
            onRemovePlaylistEntry = relay::removePlaylistEntry,
            onMovePlaylistEntry = relay::movePlaylistEntry,
            onRenamePlaylist = { id, name ->
                name.trim().take(100).takeIf { it.isNotEmpty() }?.let { store.update { changePlaylist(id) { list -> list.copy(name = it) } } }
            },
            onDeletePlaylist = { id -> store.update { copy(playlists = playlists.filterNot { it.id == id }) } },
            onInsertPlaylistEntry = relay::insertPlaylistEntry,
            onSaveMetadataOverride = relay::saveDetails,
            onResetDetails = relay::resetDetails,
            onDeleteTracks = relay::delete.takeIf { host.deletes },
            onSearchMetadata = { _, _, _ -> },
            onMetadataReviewIgnored = {},
            onLoadLyrics = relay.lyrics::load,
            onSaveLyrics = relay.lyrics::save,
            onFetchLyrics = relay.lyrics::fetch,
            onFindSongInfo = relay::findSongInfo,
            onImportLyricsFile = host.onImportLyrics,
            onSelectSleepTimer = relay::sleep,
            onLastFmAction = relay.tracking.lastFm::handleAction,
            onImportLastFmHistory = relay.tracking.lastFm::importHistory,
            onUnlinkLastFmHistory = relay.tracking.lastFm::unlink,
            onConnectListenBrainz = relay.tracking.listenBrainz::connect,
            onDisconnectListenBrainz = relay.tracking.listenBrainz::disconnect,
            onProfileNameChange = { name -> store.update { copy(profileName = name.trim().take(40)) } },
            onBackActionChanged = onBack,
            onAudioSettingsChange = relay::changeSettings,
            onPickShuffleSeed = { profile -> host.onChoosePicture { relay.shuffleFromPicture(it, profile) } },
            onShuffleEnabledChange = relay::changeShuffle,
            onRepeatModeChange = engine::setRepeatMode,
            onShuffleQueue = relay::shuffleQueue,
            onPlayQueueIndex = engine::seekToIndex,
            onRemoveQueueIndex = { index -> relay.applyQueueEdit(removeFromQueue(playback.queue, playback.currentIndex, index)) },
            onMoveQueueIndex = { from, to -> relay.applyQueueEdit(moveInQueue(playback.queue, playback.currentIndex, from, to)) },
            onClearQueue = relay::clearQueue,
            onRestoreQueue = relay::bringBackQueue,
            onSaveQueue = relay::saveQueue,
            soundFrame = engine::soundFrame,
            onPlayNext = { songs -> relay.applyQueueEdit(playNextInQueue(playback.queue, playback.currentIndex, songs)) },
            onEnqueue = { songs -> relay.applyQueueEdit(appendToQueue(playback.queue, playback.currentIndex, songs)) },
            onInsertInQueue = { songs, at -> relay.applyQueueEdit(insertInQueue(playback.queue, playback.currentIndex, at, songs)) },
            onApplyThemePack = { id -> relay.changeSettings(relay.settings.copy(activeThemePackId = id)) },
            onOpenExternalUrl = { url -> if (url.startsWith("https://")) relay.device.openPage(url) },
            onVolumeStep = relay::changeVolume,
            onSharePicture = host.onSharePicture,
            onAppearanceChange = { relay.changeSettings(relay.settings.copy(appearance = it)) },
        ),
    )
}
