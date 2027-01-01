package dev.relay.music

import dev.relay.music.ui.DepthFinder
import dev.relay.music.settings.Appearance
import dev.relay.music.model.ArtistPicture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import dev.relay.music.extension.ExtensionCatalogEntry
import dev.relay.music.extension.ExtensionSourceResults
import dev.relay.music.extension.ExtensionDownloadProgress
import dev.relay.music.extension.RemoteTrackDownloadProgress
import dev.relay.music.extension.InstalledExtension
import dev.relay.music.extension.SourceBrowseRequest
import dev.relay.music.extension.SourceSettingDefinition
import dev.relay.music.extension.SourceAccountUi
import dev.relay.music.extension.RepositoryDescriptor
import dev.relay.music.extension.RepositoryLookup
import dev.relay.music.extension.SourceAnswer
import dev.relay.music.lastfm.LastFmConnectionState
import dev.relay.music.tracking.ListenBrainzState
import dev.relay.music.model.DetailChoice
import dev.relay.music.model.MetadataFind
import dev.relay.music.model.MetadataOverride
import dev.relay.music.model.AlbumChartSpec
import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.LocalProfile
import dev.relay.music.model.OfflineDownload
import dev.relay.music.model.Playlist
import dev.relay.music.model.SleepTimer
import dev.relay.music.model.SongInfo
import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags
import dev.relay.music.party.PartyRules
import dev.relay.music.playback.PlaybackState
import dev.relay.music.player.HoldPoint
import dev.relay.music.playback.RepeatMode
import dev.relay.music.settings.BackupSchedule
import dev.relay.music.settings.RelaySettings
import dev.relay.music.wallpaper.WallpaperAudioFrame
import dev.relay.music.sync.DiscoveredLanHost
import dev.relay.music.sync.LanPairingLink
import dev.relay.music.ui.applyAppearance
import dev.relay.music.ui.applyThemePack
import androidx.compose.ui.graphics.ImageBitmap

/** Parts of Relay that not every device it runs on has yet. What is missing is left out of the menus. */
enum class HostFeature {
    SOUND_EFFECTS, TRACKING, EDIT_DETAILS, FIND_DETAILS, FIND_LYRICS, BACKUP, DOWNLOADS, SOURCES,

    /** Pictures go to a share menu. Without it they are saved as a file. */
    SHARE_MENU,

    /** Has a widget on the home screen. */
    WIDGET,

    /** The person chooses the folder with the music. Without it Relay has its own, and [RelayAppActions.onChooseStorageRoot] adds songs. */
    MUSIC_FOLDER,
}

/** A folder that adds its songs to the library beside Relay's own. */
data class MusicFolder(val uri: String, val name: String, val reachable: Boolean = true)

/** Everything Relay renders. Platform hosts assemble this from their own services and storage. */
data class RelayAppState(
    val tracks: List<Track>,
    val playback: PlaybackState,
    /**
     * Where the song is now, read only by the few parts that show it. A host that supplies it leaves
     * [playback] alone while the song plays on, so the rest of the app has nothing to work out again.
     */
    val livePositionMs: (() -> Long)? = null,
    val library: LibraryUiState,
    /** Relay's own folder in words, or null before one is chosen. */
    val mainFolderName: String? = null,
    val extraFolders: List<MusicFolder> = emptyList(),
    /** Whether the first setup covers the app. */
    val setupOpen: Boolean = false,
    val favoriteTrackKeys: Set<String>,
    val trackFlags: Map<String, TrackFlags>,
    val settings: RelaySettings,
    val features: Set<HostFeature> = HostFeature.entries.toSet(),
    /** True on hosts with source extensions, where the quality preference can be applied. */
    val supportsAudioQuality: Boolean = false,
    val playlists: List<Playlist>,
    /** Resolved tracks per playlist, loaded when a playlist is opened. */
    val playlistTracks: Map<Long, List<Track>> = emptyMap(),
    /** Songs whose details are being looked up, or were in the search that is open. */
    val metadataFinds: Map<String, MetadataFind> = emptyMap(),
    /** What the last change of details was, while it can still be taken back. */
    val detailsUndo: String? = null,
    /** Where the host says and asks things; without it the app keeps its own. */
    val messages: RelayMessages? = null,
    val metadataIgnoredTrackKeys: Set<String>,
    val lyricsText: String?,
    val lyricsTrackKey: String?,
    val lyricsMessage: String?,
    val lastFmConnectionState: LastFmConnectionState,
    val lastFmErrorMessage: String?,
    /** Result of the explicit local-history import; never a tracker/session status. */
    val lastFmHistoryImportMessage: String? = null,
    val listenBrainz: ListenBrainzState = ListenBrainzState(),
    val repositoryCatalogs: Map<String, List<ExtensionCatalogEntry>>,
    val repositoryMessages: Map<String, String>,
    val repositoryLookup: RepositoryLookup? = null,
    /** Bumped when a `relay://add-repo` link arrives, so the UI opens the importer. */
    val openRepositoryImportVersion: Long = 0L,
    /** Goes up each time something outside the app, such as the widget, asks for now playing. */
    val openPlayerVersion: Long = 0L,
    val extensionSourceResults: List<ExtensionSourceResults> = emptyList(),
    val extensionSourceMessage: String? = null,
    val sourceAnswers: List<SourceAnswer> = emptyList(),
    /** Loaded source preference schemas, keyed by extension ID. */
    val sourceSettingSchemas: Map<String, List<SourceSettingDefinition>> = emptyMap(),
    /** Host-managed browser-account state, keyed by extension ID. */
    val sourceAccounts: Map<String, SourceAccountUi> = emptyMap(),
    val extensionDownload: ExtensionDownloadProgress? = null,
    /** The add-on that finds depth on covers. Null where there is none for this device. */
    val depthAddOn: DepthAddOnState? = null,
    val remoteTrackDownloads: List<RemoteTrackDownloadProgress> = emptyList(),
    val downloadedRemoteTrackKeys: Set<String> = emptySet(),
    val offlineDownloads: List<OfflineDownload> = emptyList(),
    /** Downloads whose own file lacks details, as they are in the file. */
    val songsToFix: List<Track> = emptyList(),
    /** What the writing of details into song files is doing; null when none runs. */
    val songFixProgress: String? = null,
    /** What the bulk metadata run is doing; null when none runs. */
    val metadataFillProgress: String? = null,
    val syncConflicts: List<SyncConflictNotice> = emptyList(),
    /** Pictures found so far, by artistPictureKey. */
    val artistPictures: Map<String, ArtistPicture> = emptyMap(),
    /** What was found about songs that were asked about, by [Track.id]. */
    val songInfo: Map<String, SongInfo> = emptyMap(),
    /** The media volume in percent; null where Relay can't change it. */
    val volume: Int? = null,
    /** The window Relay has to itself on a computer. With it, a wide window gets the columns. */
    val window: DesktopWindow? = null,
    val lanSync: LanSyncUiState = LanSyncUiState(),
    val pairedDevices: List<PairedDeviceUi> = emptyList(),
    val playTogether: PlayTogetherUiState = PlayTogetherUiState(),
    val party: PartyUiState = PartyUiState(),
    /** LAN hosts found through network discovery for the active browse. */
    val discoveredLanHosts: List<DiscoveredLanHost> = emptyList(),
    /** Mode currently being browsed; null when discovery is off. */
    val discoveringLanMode: LanPairingLink.Mode? = null,
    /** Host-side join-link QR bitmap; generated by the hosting platform only. */
    val lanPairingQr: ImageBitmap? = null,
    val localProfile: LocalProfile? = null,
    /** Recorded plays behind the insights view. */
    val listeningEvents: List<ListeningEvent> = emptyList(),
    /** Supplied by the host so insight ranges are computed against a real clock. */
    val nowEpochMs: Long = 0L,
    /** Added to [nowEpochMs] where a local wall clock is shown. */
    val utcOffsetMs: Long = 0L,
    /** Saved chart requests; images are generated locally and are not canonical records. */
    val albumChartSpecs: List<AlbumChartSpec> = emptyList(),
    /** Active sleep timer choice; hosts fulfil the actual pause. */
    val sleepTimer: SleepTimer = SleepTimer.OFF,
    /** How long until a timed sleep timer pauses; null without one. Read where it is shown. */
    val sleepLeftMs: () -> Long? = { null },
) {
    val songPositionMs: Long get() = livePositionMs?.invoke() ?: playback.positionMs
}

/** A persisted notice that an incoming sync value was kept separate from this device's value. */
data class SyncConflictNotice(val id: String, val description: String, val canUseReceived: Boolean)

/** Ephemeral, user-visible state for one explicit local-network data-sync session. */
data class LanSyncUiState(
    val message: String? = null,
    val hostAddress: String? = null,
    val pairingCode: String? = null,
    val peerFingerprint: String? = null,
    val awaitingConfirmation: Boolean = false,
    val active: Boolean = false,
    val preparedMusicBytes: Long? = null,
    val warning: String? = null,
)

data class PairedDeviceUi(val id: String, val name: String)

/** Ephemeral state for a foreground-only synchronized-playback session. */
data class PlayTogetherUiState(
    val message: String? = null,
    val hostAddress: String? = null,
    val pairingCode: String? = null,
    val peerFingerprint: String? = null,
    val awaitingConfirmation: Boolean = false,
    val active: Boolean = false,
    val driftMs: Long? = null,
    val resyncRequired: Boolean = false,
)

/** User intents emitted by the shared UI. Platform hosts decide how each intent is fulfilled. */
data class RelayAppActions(
    val onTrackSelected: (Track) -> Unit,
    /** Plays a specific list (album or artist) at [startIndex]; falls back to [onTrackSelected] when absent. */
    val onPlayTracks: ((List<Track>, Int) -> Unit)? = null,
    val onPlayPause: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onSeekTo: (Long) -> Unit,
    val onRetry: () -> Unit,
    val onFavoriteToggle: (Track) -> Unit,
    val onLikedChange: (List<Track>, Boolean) -> Unit = { _, _ -> },
    /** Changes the marks of each song, starting from the ones it has. */
    val onTrackFlagsChange: (List<Track>, (TrackFlags) -> TrackFlags) -> Unit,
    /** Deletes the songs' files from the device; null where Relay doesn't own the files. */
    val onDeleteTracks: ((List<Track>) -> Unit)? = null,
    val onResumeQueueChange: (Boolean) -> Unit,
    val onChooseStorageRoot: () -> Unit,
    /** Null where Relay reads one folder only. */
    val onAddMusicFolder: (() -> Unit)? = null,
    val onRemoveMusicFolder: (String) -> Unit = {},
    val onFinishSetup: () -> Unit = {},
    /** Null where there is no setup. */
    val onRunSetup: (() -> Unit)? = null,
    val onBackupExport: () -> Unit,
    val onBackupImport: () -> Unit,
    val onSyncExport: (() -> Unit)? = null,
    val onSyncImport: (() -> Unit)? = null,
    val onDismissSyncConflict: (String) -> Unit = {},
    val onUseReceivedSyncConflict: (String) -> Unit = {},
    val onStartLanSyncHost: () -> Unit = {},
    val onJoinLanSync: (String) -> Unit = {},
    val onConfirmLanSync: (Boolean) -> Unit = {},
    val onCancelLanSync: () -> Unit = {},
    val onUnpairDevice: (String) -> Unit = {},
    val onSelectMusicTransfer: () -> Unit = {},
    val onImportMusicTransfer: () -> Unit = {},
    val onPrepareLanMusicTransfer: () -> Unit = {},
    val onStartPlayTogetherHost: () -> Unit = {},
    val onJoinPlayTogether: (String) -> Unit = {},
    val onConfirmPlayTogether: (Boolean) -> Unit = {},
    val onLeavePlayTogether: () -> Unit = {},
    val onResyncPlayTogether: () -> Unit = {},
    /** Null where the app can't host a party. */
    val onStartParty: (() -> Unit)? = null,
    val onEndParty: () -> Unit = {},
    val onPartyRulesChange: (PartyRules) -> Unit = {},
    /** Toggles NSD browsing for LAN sessions of one mode; tapping a result joins it. */
    val onScanNetwork: (LanPairingLink.Mode) -> Unit = {},
    val onJoinDiscovered: (DiscoveredLanHost) -> Unit = {},
    /** Android hosts open an in-app QR scanner; other platforms leave this unavailable. */
    val onScanPairingLink: (() -> Unit)? = null,
    val onBackupScheduleChange: (BackupSchedule) -> Unit,
    val onAutoBackupExpiryChange: (Int) -> Unit,
    val onCreatePlaylist: (String) -> Unit,
    val onAddToPlaylist: (Long, List<Track>) -> Unit,
    val onCreateAndAddToPlaylist: (String, List<Track>) -> Unit = { _, _ -> },
    val onOpenPlaylist: (Long) -> Unit = {},
    val onPlayPlaylist: (Long, Int) -> Unit = { _, _ -> },
    val onRemovePlaylistEntry: (Long, Int) -> Unit = { _, _ -> },
    /** From one place in the playlist to another. */
    val onMovePlaylistEntry: (Long, Int, Int) -> Unit = { _, _, _ -> },
    /** Puts a song back into a playlist at a place; null where that can't be done. */
    val onInsertPlaylistEntry: ((Long, Int, Track) -> Unit)? = null,
    val onRenamePlaylist: (Long, String) -> Unit = { _, _ -> },
    val onDeletePlaylist: (Long) -> Unit = {},
    /** Saves what was typed by hand; see [dev.relay.music.model.withEdits]. */
    val onSaveMetadataOverride: (Track, MetadataOverride) -> Unit,
    /** Looks up every one of these songs, one after another. */
    val onFindDetails: (List<Track>) -> Unit = {},
    /** Looks up one song again, with other words. */
    val onSearchMetadata: (Track, String, String) -> Unit,
    val onStopFindingDetails: () -> Unit = {},
    val onApplyDetails: (List<DetailChoice>) -> Unit = {},
    val onResetDetails: (Track) -> Unit = {},
    val onUndoDetails: () -> Unit = {},
    val onMetadataReviewIgnored: (Track) -> Unit,
    val onLoadLyrics: (Track) -> Unit,
    val onSaveLyrics: (Track, String) -> Unit,
    val onFetchLyrics: (Track) -> Unit,
    /** Android hosts open file pickers for `.lrc` content; other platforms leave these unavailable. */
    val onImportLyricsFile: (() -> Unit)? = null,
    val onExportLyricsFile: (() -> Unit)? = null,
    val onSelectSleepTimer: ((SleepTimer) -> Unit)? = null,
    val onLastFmAction: () -> Unit,
    val onConnectListenBrainz: (token: String) -> Unit = {},
    val onDisconnectListenBrainz: () -> Unit = {},
    val onImportLastFmHistory: () -> Unit = {},
    val onProfileNameChange: (String) -> Unit = {},
    val onUnlinkLastFmHistory: (Boolean) -> Unit = {},
    val onRemoveAlbumChart: (String) -> Unit = {},
    /** Hands a finished JPEG picture to the share menu, or saves it where there is none. */
    val onSharePicture: (name: String, jpeg: ByteArray) -> Unit = { _, _ -> },
    val onBackActionChanged: ((() -> Unit)?) -> Unit,
    /** What follows the system's back gesture: a share of the page's width, or null when it is let go undone. */
    val onBackPullChanged: (((Float?) -> Unit)?) -> Unit = {},
    val onDebugScrobble: (() -> Unit)? = null,
    val onAddTrustedRepository: (RepositoryDescriptor) -> Unit = {},
    /** Looks up what was typed for review; the answer arrives as the state's repository lookup. */
    val onLookUpRepository: (String) -> Unit = {},
    val onRemoveTrustedRepository: (String) -> Unit = {},
    val onRefreshRepository: (RepositoryDescriptor) -> Unit = {},
    val onInstallExtension: (RepositoryDescriptor, ExtensionCatalogEntry) -> Unit = { _, _ -> },
    val onSetExtensionEnabled: (InstalledExtension, Boolean) -> Unit = { _, _ -> },
    val onUninstallExtension: (InstalledExtension) -> Unit = {},
    val onSearchExtensionSources: (SourceBrowseRequest) -> Unit = {},
    val onLoadSourceSettings: (String) -> Unit = {},
    val onSourceSettingsChange: (String, Map<String, String>) -> Unit = { _, _ -> },
    val onSourceAccountAction: (String) -> Unit = {},
    val onSourceAccountCancel: (String) -> Unit = {},
    val onRefreshExtensions: () -> Unit = {},
    val onDownloadRemoteTrack: (Track) -> Unit = {},
    val onCancelRemoteDownload: (Track) -> Unit = {},
    /** Looks for the details that the files of these downloads lack. */
    val onFindSongFixes: (List<Track>) -> Unit = {},
    /** Writes the chosen details into the song files. */
    val onFixSongs: (List<DetailChoice>) -> Unit = {},
    /** Starts the bulk metadata run, or stops the one that is running. */
    val onFillMetadata: (() -> Unit)? = null,
    val onDeleteDownload: (String, String) -> Unit = { _, _ -> },
    val onDeleteAllDownloads: () -> Unit = {},
    val onDownloadLimitChange: (Int) -> Unit = {},
    val onDownloadAutoCleanupChange: (Boolean) -> Unit = {},
    val onEvictExceededDownloads: () -> Unit = {},
    val onAudioSettingsChange: ((RelaySettings) -> Unit)? = null,
    val onShuffleEnabledChange: (Boolean) -> Unit = {},
    val onRepeatModeChange: (RepeatMode) -> Unit = {},
    val onShuffleQueue: () -> Unit = {},
    val onPlayQueueIndex: (Int) -> Unit = {},
    val onRemoveQueueIndex: (Int) -> Unit = {},
    /** From one place in the queue to another. */
    val onMoveQueueIndex: (Int, Int) -> Unit = { _, _ -> },
    val onClearQueue: () -> Unit = {},
    /** Brings back a whole queue: its songs, which one played, how far, and whether it was playing. */
    val onRestoreQueue: ((List<Track>, Int, Long, Boolean) -> Unit)? = null,
    /** Keeps the queue as a playlist with this name. */
    val onSaveQueue: ((String) -> Unit)? = null,
    /** What is sounding now, for the pictures of the music. Null where the player can't say. */
    val soundFrame: (() -> WallpaperAudioFrame)? = null,
    /** Winds the song while an arrow is held; null lets go. Without it, winding seeks in steps. */
    val onWind: ((HoldPoint?) -> Unit)? = null,
    val onPlayNext: (List<Track>) -> Unit = {},
    val onEnqueue: (List<Track>) -> Unit = {},
    /** Puts songs into the queue before the one at this place. */
    val onInsertInQueue: (List<Track>, Int) -> Unit = { _, _ -> },
    /** Asks for a picture to shuffle from, for the profile with this id or for one of its own. */
    val onPickShuffleSeed: ((String?) -> Unit)? = null,
    val onImportThemePack: (() -> Unit)? = null,
    /** Asks for the file of a visualizer pack. */
    val onImportVisualizerPack: (() -> Unit)? = null,
    val onApplyThemePack: (String?) -> Unit = {},
    val onRemoveThemePack: (String) -> Unit = {},
    /** Android hosts open an image picker; the validated copy lands in Relay-owned storage. */
    val onImportThemeBackground: ((String) -> Unit)? = null,
    /** Exports the local diagnostics ring buffer; other platforms leave this unavailable. */
    val onExportDiagnostics: (() -> Unit)? = null,
    /** Opens a validated HTTPS page declared by a signed extension catalog. */
    val onOpenExternalUrl: (String) -> Unit = {},
    /** Looks up an artist's picture by its artistPictureKey, once per artist. */
    val onFindArtistPicture: (String) -> Unit = {},
    /** Reads a song's credits from its file, and looks them up where that is possible. */
    val onFindSongInfo: (Track) -> Unit = {},
    /** Makes the device louder by this many of its own levels, or quieter below zero. */
    val onVolumeStep: (Int) -> Unit = {},
    /** Saves the listener's own choices for how Relay looks. */
    val onAppearanceChange: (Appearance) -> Unit = {},
    /** Asks for the add-on's file and installs it. */
    val onGetDepthAddOn: () -> Unit = {},
    val onRemoveDepthAddOn: () -> Unit = {},
    /** Only asked while the add-on is installed. */
    val depthFinder: DepthFinder? = null,
    /** Opens a picker for the listener's own background picture; null where there is none. */
    val onPickOwnPicture: (() -> Unit)? = null,
    val onWallpaperSettingsChange: ((RelaySettings) -> Unit)? = null,
    /** Android hosts open the system wallpaper preview; other platforms leave this unavailable. */
    val onOpenAlbumWallpaperPicker: (() -> Unit)? = null,
)

@Composable
fun RelayApp(state: RelayAppState, actions: RelayAppActions, modifier: Modifier = Modifier) {
    SideEffect {
        applyThemePack(state.settings.themePacks.firstOrNull { it.id == state.settings.activeThemePackId })
        applyAppearance(state.settings.appearance)
    }
    RelayAppContent(state, actions, modifier)
}
