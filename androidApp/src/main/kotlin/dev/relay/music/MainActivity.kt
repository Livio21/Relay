package dev.relay.music

import dev.relay.music.settings.DepthSource
import dev.relay.music.extension.DepthAddOn
import dev.relay.music.party.PartyRules
import dev.relay.music.party.PartyServer
import dev.relay.music.party.partyAddress
import dev.relay.music.party.smallCover
import dev.relay.music.playback.DeviceVolume
import android.content.Intent
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.content.Context
import android.app.WallpaperManager
import android.net.Uri
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.os.PowerManager
import android.view.View
import android.view.ViewTreeObserver
import android.net.ConnectivityManager
import android.provider.Settings
import android.widget.Toast
import java.io.File
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.Collections
import java.util.UUID
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.BackEventCompat
import dev.relay.music.ui.RelayColors
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.ImageBitmap
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.relay.music.library.LocalMusicSource
import dev.relay.music.library.DownloadDetails
import dev.relay.music.library.DownloadsController
import dev.relay.music.library.deleteDocument
import dev.relay.music.library.deleteSongs
import dev.relay.music.library.deletionMessage
import dev.relay.music.library.FavoriteTrackEntity
import dev.relay.music.library.ListeningHistoryEntity
import dev.relay.music.library.UserLibraryStore
import dev.relay.music.library.RoomSettingsStore
import dev.relay.music.library.RelayBackupArchive
import dev.relay.music.library.RelayBackupContents
import dev.relay.music.library.RelayBackupSection
import dev.relay.music.library.RelayRestorePlan
import dev.relay.music.library.RelaySyncArchive
import dev.relay.music.SyncConflictNotice
import dev.relay.music.library.RelayStorage
import dev.relay.music.library.DownloadEnd
import dev.relay.music.library.RemoteTrackDownloadClient
import dev.relay.music.library.SongDownloads
import dev.relay.music.library.RemoteTrackDownloadResult
import dev.relay.music.library.RelayArtwork
import dev.relay.music.library.withCoverHues
import dev.relay.music.library.RewriteResult
import dev.relay.music.model.changesFrom
import dev.relay.music.library.filledFrom
import dev.relay.music.library.fileNameOf
import dev.relay.music.library.SongFiles
import dev.relay.music.library.asKnownMatch
import dev.relay.music.library.downloadsToFix
import dev.relay.music.library.isWhole
import dev.relay.music.library.songFixSummary
import dev.relay.music.library.titleInFileName
import dev.relay.music.library.PlaylistEntryEntity
import dev.relay.music.library.AutomaticBackupScheduler
import dev.relay.music.library.BackupRestoreCoordinator
import dev.relay.music.library.AutomaticBackupFailureStore
import dev.relay.music.library.AlbumChartSpecEntity
import dev.relay.music.library.LanSyncIdentityStore
import dev.relay.music.library.LanSyncTransport
import dev.relay.music.library.RelayMusicTransferArchive
import dev.relay.music.library.TrackContentDigestStore
import dev.relay.music.library.LanPlayTogetherTransport
import dev.relay.music.sync.DiscoveredLanHost
import dev.relay.music.sync.LanAdvertiser
import dev.relay.music.sync.LanBrowser
import dev.relay.music.sync.LanPairingLink
import dev.relay.music.sync.PlayTogetherCommand
import dev.relay.music.sync.generateLanQr
import dev.relay.music.sync.PlayTogetherCoordinator
import dev.relay.music.sync.PlayTogetherApplyResult
import dev.relay.music.wallpaper.WallpaperAudioFrame
import dev.relay.music.wallpaper.AlbumWallpaperService
import dev.relay.music.wallpaper.withSoundReactive
import dev.relay.music.lastfm.LastFmApi
import dev.relay.music.lastfm.LastFmConnectionState
import dev.relay.music.lastfm.LastFmAccountController
import dev.relay.music.haptics.LocalRelayHaptics
import dev.relay.music.haptics.resolveHaptic
import dev.relay.music.metadata.ArtistPictures
import dev.relay.music.metadata.ArtworkCache
import dev.relay.music.metadata.MetadataRepairCoordinator
import dev.relay.music.platform.AndroidHaptics
import dev.relay.music.platform.DiagnosticsLog
import dev.relay.music.platform.UserMessenger
import androidx.lifecycle.Lifecycle
import dev.relay.music.playback.insertInQueue
import dev.relay.music.metadata.MusicBrainzApi
import dev.relay.music.metadata.loadCoversOnline
import dev.relay.music.metadata.credits
import dev.relay.music.host.songFileInfo
import dev.relay.music.model.SongInfo
import okio.buffer
import okio.source
import dev.relay.music.model.ArtistPicture
import dev.relay.music.metadata.AppleSearchApi
import dev.relay.music.library.AndroidImportedHistory
import dev.relay.music.library.asListeningEvent
import dev.relay.music.lyrics.AndroidLyricsStore
import dev.relay.music.lyrics.LyricsApi
import dev.relay.music.tracking.AndroidAccountStore
import dev.relay.music.tracking.ListenBrainzAccountController
import dev.relay.music.tracking.ListenBrainzApi
import dev.relay.music.tracking.TrackingPlace
import dev.relay.music.lyrics.LyricsController
import dev.relay.music.library.MetadataOverrideEntity
import dev.relay.music.library.TrackFlagsEntity
import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags
import dev.relay.music.model.DetailChoice
import dev.relay.music.model.MetadataFind
import dev.relay.music.model.MetadataOverride
import dev.relay.music.model.editedFields
import dev.relay.music.model.withEdits
import dev.relay.music.model.withMatch
import dev.relay.music.model.withMetadataOverride
import dev.relay.music.extension.RepositoryDescriptor
import dev.relay.music.extension.ExtensionCatalogEntry
import dev.relay.music.extension.ThemeAssetStore
import dev.relay.music.extension.importOwnPicture
import dev.relay.music.extension.ThemeBackground
import dev.relay.music.extension.ExtensionInstallCoordinator
import dev.relay.music.extension.RepositoryCatalogClient
import dev.relay.music.extension.CatalogRefreshResult
import dev.relay.music.extension.RepositoryDescriptorClient
import dev.relay.music.extension.RepositoryImportResult
import dev.relay.music.extension.isSecureExternalUrl
import dev.relay.music.extension.RepositoryLookup
import dev.relay.music.extension.SourceAnswer
import dev.relay.music.extension.SourceState
import dev.relay.music.extension.repositoryDescriptorUrl
import dev.relay.music.extension.repositoryDescriptorUrls
import dev.relay.music.extension.AndroidExtensionInstaller
import dev.relay.music.extension.AndroidExtensionLoader
import dev.relay.music.extension.ExtensionArtifactClient
import dev.relay.music.extension.asInstalled
import dev.relay.music.extension.disabled
import dev.relay.music.extension.isCompatible
import dev.relay.music.extension.resolvedCatalogEntry
import dev.relay.music.extension.validate
import dev.relay.music.extension.repositoryTrustError
import dev.relay.music.extension.AccountSignInOutcome
import dev.relay.music.extension.DeviceSignInPrompt
import dev.relay.music.extension.ExtensionAccountManager
import dev.relay.music.extension.SourceAccountStatus
import dev.relay.music.extension.SourceAccountUi
import dev.relay.music.source.api.RelaySourceAccountSpec
import dev.relay.music.extension.ExtensionSourceResults
import dev.relay.music.extension.SourceQueryFailure
import dev.relay.music.extension.InstalledExtension
import dev.relay.music.extension.ExtensionSourceCoordinator
import dev.relay.music.extension.ExtensionStreamResolver
import dev.relay.music.extension.extensionStreamPlaceholder
import dev.relay.music.extension.SourceBrowseRequest
import dev.relay.music.extension.SourceSettingDefinition
import dev.relay.music.extension.ThemePackReader
import dev.relay.music.extension.THEME_PACK_MAX_BYTES
import dev.relay.music.extension.ExtensionKind
import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.ListeningOrigin
import dev.relay.music.model.LocalProfile
import dev.relay.music.model.AlbumChartSpec
import dev.relay.music.model.InsightsRange
import dev.relay.music.model.OfflineDownload
import dev.relay.music.model.Playlist
import dev.relay.music.model.MetadataHealth
import dev.relay.music.model.metadataHealth
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.MAX_PACK_BYTES
import dev.relay.music.settings.VisualizerPack
import dev.relay.music.settings.readVisualizerPack
import dev.relay.music.settings.withPack
import dev.relay.music.settings.BackgroundChoice
import dev.relay.music.settings.RelaySettings
import dev.relay.music.settings.withActiveShuffleProfile
import dev.relay.music.playback.ordersLike
import dev.relay.music.settings.activeShuffleProfile
import dev.relay.music.settings.BackupSchedule
import dev.relay.music.update.AvailableComponent
import dev.relay.music.update.ComponentIdentity
import dev.relay.music.update.InstalledComponent
import dev.relay.music.update.findComponentUpdates
import dev.relay.music.playback.AndroidPlayerEngine
import dev.relay.music.playback.RepeatMode
import dev.relay.music.playback.removeAllFromQueue
import dev.relay.music.playback.SavedModes
import dev.relay.music.widget.NowPlayingWidget
import dev.relay.music.playback.savedQueue
import dev.relay.music.playback.LivePlayback
import dev.relay.music.playback.QueueEdit
import dev.relay.music.playback.appendToQueue
import dev.relay.music.playback.moveInQueue
import dev.relay.music.playback.playNextInQueue
import dev.relay.music.playback.removeFromQueue
import dev.relay.music.playback.fromPicture
import dev.relay.music.playback.pictureSeed
import dev.relay.music.playback.queueToStart
import dev.relay.music.playback.shuffledQueue
import dev.relay.music.playback.unshuffledQueue
import dev.relay.music.playback.PlaybackService
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import dev.relay.music.update.toUpdatableComponentKind

private data class PendingPlayTogetherResync(
    val command: PlayTogetherCommand,
    val leaderMinusLocalMs: Long,
    val track: Track?,
)

private const val MINUTE_MS = 60_000L

class MainActivity : ComponentActivity() {
    private val activityScope = MainScope()
    private val localMusicSource by lazy {
        LocalMusicSource(this, { relaySettings.storageRootUri?.toUri() }, { relaySettings.extraFolderUris.map { it.toUri() } })
    }
    private val playerEngine by lazy { AndroidPlayerEngine(this) }
    private val lastFmApi by lazy { LastFmApi(BuildKeys.LASTFM_API_KEY, BuildKeys.LASTFM_SHARED_SECRET) }
    private val lastFmStore by lazy { AndroidAccountStore(this, TrackingPlace.LAST_FM) }
    private val lastFmAccount by lazy {
        LastFmAccountController(
            scope = activityScope,
            io = Dispatchers.IO,
            api = lastFmApi,
            accounts = lastFmStore,
            history = AndroidImportedHistory(userLibraryDao),
            openPage = { url -> runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }.isSuccess },
        )
    }
    private val listenBrainzApi by lazy { ListenBrainzApi() }
    private val listenBrainzAccount by lazy {
        ListenBrainzAccountController(activityScope, Dispatchers.IO, AndroidAccountStore(this, TrackingPlace.LISTENBRAINZ), listenBrainzApi::account)
    }
    private val musicBrainzApi by lazy { MusicBrainzApi() }
    private val appleSearchApi by lazy { AppleSearchApi() }
    private val lyricsApi by lazy { LyricsApi() }
    private val repositoryCatalogClient by lazy { RepositoryCatalogClient(applicationContext) }
    private val repositoryDescriptorClient by lazy { RepositoryDescriptorClient() }
    private val extensionArtifactClient by lazy { ExtensionArtifactClient(applicationContext) }
    private val extensionInstaller by lazy { AndroidExtensionInstaller(applicationContext) }
    private val extensionLoader by lazy { AndroidExtensionLoader(applicationContext) }
    private val extensionAccounts by lazy { ExtensionAccountManager(applicationContext) }
    private val extensionSources by lazy {
        ExtensionSourceCoordinator(
            extensionLoader,
            { relaySettings.sourceSettings[it].orEmpty() },
            extensionAccounts,
            { relaySettings.audioQuality },
        )
    }
    private val remoteTrackDownloadClient by lazy { RemoteTrackDownloadClient(applicationContext) }
    private val metadataRepair by lazy {
        MetadataRepairCoordinator(applicationContext, userLibraryDao, musicBrainzApi, appleSearchApi)
    }
    private val artistPictureFinder by lazy {
        ArtistPictures(
            index = File(noBackupFilesDir, "relay-artists.json"),
            musicBrainz = musicBrainzApi::entry,
            wikimedia = musicBrainzApi::wikimedia,
            save = { ArtworkCache.fetch(applicationContext, it) },
        )
    }
    private val deviceVolume by lazy { DeviceVolume.of(this) }
    private var songInfo by mutableStateOf(emptyMap<String, SongInfo>())
    private var artistPictures by mutableStateOf(emptyMap<String, ArtistPicture>())
    private val userLibraryDao by lazy { UserLibraryStore.database(this).userLibraryDao() }
    private val settingsStore by lazy { RoomSettingsStore(userLibraryDao) }
    private var loadJob: Job? = null
    private var appearanceJob: Job? = null
    private var sourceSearchJob: Job? = null
    private var tracks by mutableStateOf(emptyList<Track>())
    private var awayFolders by mutableStateOf(emptySet<Uri>())
    private var setupOpen by mutableStateOf(false)
    private var libraryState by mutableStateOf<LibraryUiState>(LibraryUiState.Loading)
    /** The settings are read and the folder is in order, so the library can be looked through. */
    private var opened = false
    /** There is something to show. Until then Android's own opening picture stays. */
    private var firstPageReady = false
    private var favoriteTrackKeys by mutableStateOf(emptySet<String>())
    private var trackFlags by mutableStateOf(emptyMap<String, TrackFlags>())
    private var relaySettings by mutableStateOf(RelaySettings())
    private var playlists by mutableStateOf(emptyList<Playlist>())
    private var playlistTracks by mutableStateOf(emptyMap<Long, List<Track>>())
    private var metadataFinds by mutableStateOf(emptyMap<String, MetadataFind>())
    private var detailsUndo by mutableStateOf<DetailsUndo?>(null)
    private val findJobs = mutableListOf<Job>()
    /** Each song as its file and its source describe it, without the edits made in Relay. */
    private var originalTracks = emptyMap<String, Track>()
    private var songsToFix by mutableStateOf(emptyList<Track>())
    private var songFixProgress by mutableStateOf<String?>(null)
    /** Files that turned out not to take details. They aren't offered again until the app restarts. */
    private val unfixableSongs = mutableSetOf<String>()
    private var repositoryCatalogs by mutableStateOf<Map<String, List<ExtensionCatalogEntry>>>(emptyMap())
    private var repositoryMessages by mutableStateOf<Map<String, String>>(emptyMap())
    private var repositoryLookup by mutableStateOf<RepositoryLookup?>(null)
    private var repositoryLookupJob: Job? = null
    private var openRepositoryImportVersion by mutableStateOf(0L)
    private var openPlayerVersion by mutableStateOf(0L)
    private var extensionSourceResults by mutableStateOf(emptyList<ExtensionSourceResults>())
    private var extensionSourceMessage by mutableStateOf<String?>(null)
    private var sourceAnswers by mutableStateOf(emptyList<SourceAnswer>())
    private var sourceSettingSchemas by mutableStateOf<Map<String, List<SourceSettingDefinition>>>(emptyMap())
    private var sourceAccounts by mutableStateOf<Map<String, SourceAccountUi>>(emptyMap())
    private var sourceAccountSpecs = emptyMap<String, RelaySourceAccountSpec>()
    private val deviceSignInJobs = mutableMapOf<String, Job>()
    private var downloadedRemoteTrackKeys by mutableStateOf(emptySet<String>())
    private var offlineDownloadUris = emptyMap<String, String>()
    private var offlineDownloads by mutableStateOf(emptyList<OfflineDownload>())
    private var syncConflicts by mutableStateOf(emptyList<SyncConflictNotice>())
    private var lanSync by mutableStateOf(LanSyncUiState())
    private var pairedDevices by mutableStateOf(emptyList<PairedDeviceUi>())
    private var pendingLanConfirmation: CompletableDeferred<Boolean>? = null
    private var lanSyncServer: ServerSocket? = null
    private var lanSyncConnection: AutoCloseable? = null
    private var playTogether by mutableStateOf(PlayTogetherUiState())
    private var pendingPlayTogetherConfirmation: CompletableDeferred<Boolean>? = null
    @Volatile private var playTogetherRunning = false
    private var playTogetherConnection: AutoCloseable? = null
    private var playTogetherServer: ServerSocket? = null
    private var pendingPlayTogetherResync: PendingPlayTogetherResync? = null
    private var playHistory by mutableStateOf(emptyList<ListeningHistoryEntity>())
    private var localProfile by mutableStateOf<LocalProfile?>(null)
    private var albumChartSpecs by mutableStateOf(emptyList<AlbumChartSpec>())
    private var metadataIgnoredTrackKeys by mutableStateOf(emptySet<String>())
    private var metadataFillProgress by mutableStateOf<String?>(null)
    private var metadataFillJob: Job? = null
    private var queueRestored = false
    private var lastQueue: List<Track>? = null
    private var lastQueueIndex = -1
    private var lastQueueWriteElapsedMs = 0L
    private var appBackAction: (() -> Unit)? = null
    private var appBackPull: ((Float?) -> Unit)? = null
    private val extensionInstallStatusAction = "$ACTION_EXTENSION_INSTALL_STATUS.${UUID.randomUUID()}"
    private val backupRestore by lazy {
        BackupRestoreCoordinator(
            context = this,
            scope = activityScope,
            dao = userLibraryDao,
            messenger = messenger,
            onRestored = { restoredSchedule, trackersRequiringReconnect ->
                activityScope.launch {
                    settingsStore.load()
                    relaySettings = settingsStore.settings.value
                    if (trackersRequiringReconnect.isNotEmpty()) {
                        lastFmStore.clear()
                        lastFmAccount.refresh()
                    }
                    AutomaticBackupScheduler.update(this@MainActivity, restoredSchedule)
                    refreshLibrary()
                }
            },
        )
    }
    private val extensionInstallCoordinator by lazy {
        ExtensionInstallCoordinator(
            context = this,
            scope = activityScope,
            installer = extensionInstaller,
            loader = extensionLoader,
            artifactClient = extensionArtifactClient,
            messenger = messenger,
            statusAction = extensionInstallStatusAction,
            trustedCatalogEntry = { repository, entry -> isCurrentTrustedEntry(repository, entry) },
            persistReplaced = { updated ->
                settingsStore.save(
                    relaySettings.copy(
                        installedExtensions = relaySettings.installedExtensions
                            .filterNot { it.repositoryId == updated.repositoryId && it.extensionId == updated.extensionId } + updated,
                    ),
                )
            },
            onSourcesInvalidated = { extensionSourceResults = emptyList() },
        )
    }
    private var pendingExtensionUninstallPackage: String? = null

    private var lanPairingQr by mutableStateOf<ImageBitmap?>(null)
    private var party by mutableStateOf(PartyUiState())
    private var partyServer: PartyServer? = null
    private var partyJob: Job? = null
    private var discoveredLanHosts by mutableStateOf(emptyList<DiscoveredLanHost>())
    private var discoveringLanMode by mutableStateOf<LanPairingLink.Mode?>(null)
    private val lanAdvertiser by lazy { LanAdvertiser(this) }
    private val lanBrowser by lazy { LanBrowser(this) { hosts -> discoveredLanHosts = hosts } }
    /** The profile a picture is being chosen for; null for one of its own. */
    private var pendingShuffleProfileId: String? = null
    /** The order the current queue was started in, to return to when shuffle is turned off. */
    private var startedOrder by LivePlayback::startedOrder
    private var pendingBackupSections = RelayBackupSection.all
    private var pendingMusicTransferUris = emptyList<android.net.Uri>()
    private var preparingLanMusic = false
    private var lanMusicArchive: File? = null
    private val trackContentDigests by lazy { TrackContentDigestStore(applicationContext) }
    private val playTogetherCoordinator by lazy {
        PlayTogetherCoordinator(playerEngine, ::resolvePlayTogetherTrack, activityScope)
    }

    private val themeAssets by lazy { dev.relay.music.extension.ThemeAssetStore(applicationContext) }
    private var pendingBackgroundPackId: String? = null

    // Feature controllers: behavior moved out of the activity body, wired below and in onCreate.
    private val diagnosticsLog by lazy { DiagnosticsLog() }
    private val relayMessages = RelayMessages()
    private val messenger by lazy {
        UserMessenger(diagnosticsLog) { message, longLength ->
            // While another app is in front, Android's own message is the only one that is seen.
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) relayMessages.say(message, longLength)
            else Toast.makeText(this, message, if (longLength) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
        }
    }
    // Theme packs remap patterns per action in a later schema; the override hook is ready now.
    private val haptics by lazy {
        AndroidHaptics(window.decorView) { action -> resolveHaptic(action, null, relaySettings.hapticIntensity) }
    }
    private val lyricsController by lazy {
        LyricsController(
            scope = activityScope,
            store = AndroidLyricsStore(userLibraryDao),
            find = lyricsApi::fetch,
            say = { messenger.info(it) },
            onFailed = { messenger.quietError("Lyrics fetch failed", it) },
        )
    }
    private val downloadsController by lazy {
        DownloadsController(
            context = applicationContext,
            scope = activityScope,
            dao = userLibraryDao,
            currentSettings = { relaySettings },
            modifySettings = { transform -> settingsStore.save(transform(relaySettings)) },
            onLibraryChanged = ::refreshLibrary,
            messenger = messenger,
            sources = extensionSources,
            enabledSources = { enabledSourceEntries() },
        )
    }

    private val backupExportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        uri ?: return@registerForActivityResult
        activityScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use {
                        backupRestore.writeTo(it, pendingBackupSections)
                    }
                        ?: error("Could not open the selected backup file.")
                }
            }
            messenger.info(if (result.isSuccess) "Backup saved." else "Backup failed.", longLength = false)
        }
    }

    private val syncExportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        uri ?: return@registerForActivityResult
        activityScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { backupRestore.writeSyncTo(it) }
                        ?: error("Could not open the selected sync file.")
                }
            }
            messenger.info(if (result.isSuccess) "Sync file saved." else "Could not create sync file.", longLength = true)
        }
    }

    private val musicTransferExportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri ?: return@registerForActivityResult
        activityScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) {
                contentResolver.openOutputStream(uri)?.use { RelayMusicTransferArchive.write(this@MainActivity, pendingMusicTransferUris, it) }
                    ?: error("Could not create music transfer.")
            } }
            messenger.info(if (result.isSuccess) "Music transfer saved." else "Could not create music transfer.", longLength = true)
        }
    }
    private val musicTransferSelectionLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        pendingMusicTransferUris = uris
        if (preparingLanMusic) {
            preparingLanMusic = false
            activityScope.launch {
                val result = runCatching { withContext(Dispatchers.IO) {
                    File(cacheDir, "lan-music").apply { mkdirs() }.resolve("selected.relaymusic").also { file ->
                        file.outputStream().use { RelayMusicTransferArchive.write(this@MainActivity, uris, it) }
                    }
                } }
                lanMusicArchive = result.getOrNull()
                lanSync = LanSyncUiState(
                    message = if (lanMusicArchive != null) "Selected music is ready for LAN sync." else "Could not prepare selected music.",
                    preparedMusicBytes = lanMusicArchive?.length(),
                )
                messenger.info(if (lanMusicArchive != null) "Music ready for the next LAN sync." else "Could not prepare selected music.", longLength = true)
            }
        } else musicTransferExportLauncher.launch("relay-music-${System.currentTimeMillis()}.relaymusic")
    }
    private val musicTransferImportLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        val root = relaySettings.storageRootUri?.toUri() ?: run { messenger.info("Choose a Relay folder before importing music.", longLength = true); return@registerForActivityResult }
        activityScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) {
                contentResolver.openInputStream(uri)?.use { RelayMusicTransferArchive.read(this@MainActivity, it, root) }
                    ?: error("Could not read music transfer.")
            } }
            if (result.isSuccess) refreshLibrary()
            messenger.info(result.fold({ "Imported $it music files." }, { "Music transfer is invalid or incomplete." }), longLength = true)
        }
    }

    private val lyricsImportLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        importLyricsFrom(uri)
    }
    private val lyricsExportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/lrc"),
    ) { uri ->
        uri ?: return@registerForActivityResult
        exportLyricsTo(uri)
    }

    private val themeAssetLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        val packId = pendingBackgroundPackId ?: return@registerForActivityResult
        activityScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Could not read the selected image.")
                    themeAssets.import(packId, bytes).getOrThrow()
                }
            }
            result.fold(
                onSuccess = { token ->
                    val updated = relaySettings.themePacks.map { pack ->
                        if (pack.id != packId) {
                            pack
                        } else {
                            pack.copy(
                                presentation = pack.presentation.copy(
                                    background = ThemeBackground.ASSET,
                                    backgroundAsset = token,
                                ),
                            )
                        }
                    }
                    settingsStore.save(relaySettings.copy(themePacks = updated))
                    messenger.info("Theme background imported.", longLength = false)
                },
                onFailure = { error -> messenger.error(error.message ?: "Could not import the background image.", error) },
            )
        }
    }

    private val ownPictureLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        activityScope.launch {
            withContext(Dispatchers.IO) { themeAssets.importOwnPicture(this@MainActivity, uri) }.fold(
                onSuccess = {
                    saveAppearance(relaySettings.appearance.copy(background = BackgroundChoice.PICTURE, picture = it))
                },
                onFailure = { error -> messenger.error("Relay can't use that picture.", error) },
            )
        }
    }

    private val pairingScanLauncher = registerForActivityResult(ScanContract()) { result ->
        val link = LanPairingLink.parse(result.contents)
        if (link == null) {
            messenger.info("That QR code is not a Relay pairing code.", longLength = true)
        } else {
            when (link.mode) {
                LanPairingLink.Mode.SYNC -> joinLanSync(link.address())
                LanPairingLink.Mode.PLAY -> joinPlayTogether(link.address())
            }
        }
    }

    private val diagnosticsExportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        uri ?: return@registerForActivityResult
        activityScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { output ->
                        output.write(diagnosticsLog.snapshot().joinToString("\n").toByteArray(Charsets.UTF_8))
                    } ?: error("Could not open the selected file.")
                }
            }
            messenger.info(if (result.isSuccess) "Diagnostics exported." else "Could not export diagnostics.")
        }
    }

    private val themePackLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@registerForActivityResult
        activityScope.launch {
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(uri)?.use { it.readBounded(THEME_PACK_MAX_BYTES).toString(Charsets.UTF_8) }
                }.getOrNull()?.let { json -> ThemePackReader.parse(json) }
            }
            when {
                parsed == null -> messenger.info("Could not read that theme pack file.", longLength = true)
                parsed.isFailure -> messenger.info(parsed.exceptionOrNull()?.message ?: "Theme pack is invalid.", longLength = true)
                else -> {
                    val pack = parsed.getOrThrow()
                    if (dev.relay.music.extension.isBuiltInThemePack(pack.id)) {
                        messenger.info("Built-in themes cannot be replaced.", longLength = true)
                        return@launch
                    }
                    if (relaySettings.installedExtensions.any { it.kind == ExtensionKind.THEME_PACK && it.extensionId == pack.id }) {
                        messenger.info("Remove the repository-installed copy before importing this theme manually.", longLength = true)
                        return@launch
                    }
                    settingsStore.save(
                        relaySettings.copy(
                            themePacks = dev.relay.music.extension.mergedThemePacks(
                                relaySettings.themePacks.filterNot { it.id == pack.id } + pack,
                            ),
                            activeThemePackId = pack.id,
                        ),
                    )
                    messenger.info("Theme \"${pack.name}\" imported and applied.", longLength = true)
                }
            }
        }
    }

    private val visualizerPackLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@registerForActivityResult
        activityScope.launch {
            addVisualizerPack {
                val raw = runCatching {
                    contentResolver.openInputStream(uri)?.use { it.readBounded(MAX_PACK_BYTES).toString(Charsets.UTF_8) }
                }.getOrNull()
                readVisualizerPack(requireNotNull(raw) { "This file is too large or can't be opened." })
            }
        }
    }

    private val shuffleSeedLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@registerForActivityResult
        activityScope.launch {
            val picture = withContext(Dispatchers.IO) {
                runCatching { contentResolver.openInputStream(uri)?.use { pictureSeed(it.source()) } }.getOrNull()
            }
            if (picture == null) {
                messenger.info("Relay couldn't read that picture. Try another one.", longLength = true)
                return@launch
            }
            // Android may have closed Relay while the picture was chosen; its settings are read first.
            settingsStore.load()
            relaySettings = settingsStore.settings.value
            val profile = relaySettings.shuffleProfiles.fromPicture(picture, pendingShuffleProfileId)
            saveAudioSettings(relaySettings.withActiveShuffleProfile(profile))
            if (!playerEngine.state.value.shuffleEnabled) setShuffleEnabled(true)
            messenger.info("Shuffling from your picture.")
        }
    }

    private val extensionInstallLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { }

    private val extensionUninstallLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        val packageName = pendingExtensionUninstallPackage ?: return@registerForActivityResult
        pendingExtensionUninstallPackage = null
        if (isPackageInstalled(packageName)) {
            messenger.info("Extension uninstall was cancelled.", longLength = true)
        } else {
            activityScope.launch {
                settingsStore.save(
                    relaySettings.copy(
                        installedExtensions = relaySettings.installedExtensions.filterNot { it.androidPackageName == packageName },
                    ),
                )
                extensionSourceResults = emptyList()
                extensionSourceMessage = "Extension uninstalled."
            }
        }
    }

    private val depthAddOn by lazy { DepthAddOn(applicationContext) }

    private val depthAddOnFileLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        activityScope.launch {
            depthAddOn.installer(uri).fold(
                onSuccess = { runCatching { depthAddOnLauncher.launch(it) }.onFailure { messenger.error("Android's installer did not open.") } },
                onFailure = { messenger.error(it.message ?: "The add-on could not be read.") },
            )
        }
    }

    /** Back from Android's own question to install or to remove it. */
    private val depthAddOnLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { depthAddOn.refresh() }
    private val depthAddOnRemoval = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        depthAddOn.refresh()
        if (depthAddOn.state?.installed == false) saveAppearance(relaySettings.appearance.copy(depthSource = DepthSource.GUESS))
    }

    private val extensionInstallReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = handleExtensionInstallStatus(intent)
    }

    private val storageRootLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        uri ?: return@registerForActivityResult
        val sameFolder = relaySettings.storageRootUri == uri.toString()
        activityScope.launch {
            val result = runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
                check(withContext(Dispatchers.IO) { RelayStorage.prepare(this@MainActivity, uri) }) {
                    "Relay could not create its folders here."
                }
                // An added folder that lies in the new main one is read with it.
                val (inside, kept) = relaySettings.extraFolderUris.partition { RelayStorage.covers(uri, it.toUri()) }
                withContext(Dispatchers.IO) {
                    settingsStore.save(relaySettings.copy(storageRootUri = uri.toString(), extraFolderUris = kept))
                }
                inside.filter { it != uri.toString() }.forEach { releaseFolder(it.toUri()) }
                AutomaticBackupScheduler.update(this@MainActivity, relaySettings.backupSchedule)
            }
            messenger.info(
                if (result.isSuccess) "Relay storage folder selected." else "Could not use that folder.",
                longLength = true,
            )
            if (result.isSuccess) {
                refreshLibrary()
                // Choosing the same folder again only renews Android's permission.
                if (!sameFolder) offerFoundBackup(uri)
            }
        }
    }

    /** Adds a folder's songs beside the main folder, which keeps the downloads, backups and sync. */
    private val musicFolderLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        uri ?: return@registerForActivityResult
        val main = relaySettings.storageRootUri?.toUri() ?: return@registerForActivityResult
        val name = RelayStorage.folderName(uri)
        if (uri.toString() != main.toString() && uri.toString() !in relaySettings.extraFolderUris &&
            (listOf(main) + relaySettings.extraFolderUris.map { it.toUri() }).any { RelayStorage.covers(it, uri) }
        ) {
            messenger.info("The songs in $name are already in your library.", longLength = true)
            return@registerForActivityResult
        }
        if (uri == main) {
            messenger.info("$name is already your main folder.")
            return@registerForActivityResult
        }
        activityScope.launch {
            val result = runCatching {
                // Writing is only for changing song details, so a folder that can only be read is fine too.
                runCatching {
                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }.getOrElse { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                val (inside, kept) = relaySettings.extraFolderUris.partition { RelayStorage.covers(uri, it.toUri()) }
                withContext(Dispatchers.IO) { settingsStore.save(relaySettings.copy(extraFolderUris = kept + uri.toString())) }
                inside.filter { it != uri.toString() }.forEach { releaseFolder(it.toUri()) }
            }
            messenger.info(if (result.isSuccess) "$name was added to your library." else "Could not use that folder.")
            if (result.isSuccess) refreshLibrary()
        }
    }

    /** Takes a folder out of the library. Its files stay on the phone. */
    private fun removeMusicFolder(folder: String) {
        if (folder !in relaySettings.extraFolderUris) return
        activityScope.launch {
            withContext(Dispatchers.IO) { settingsStore.save(relaySettings.copy(extraFolderUris = relaySettings.extraFolderUris - folder)) }
            releaseFolder(folder.toUri())
            messenger.info("${RelayStorage.folderName(folder.toUri())} was taken out of your library.")
            refreshLibrary()
        }
    }

    private fun releaseFolder(folder: Uri) {
        val held = contentResolver.persistedUriPermissions.firstOrNull { it.uri == folder } ?: return
        val flags = (if (held.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
            (if (held.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
        runCatching { contentResolver.releasePersistableUriPermission(folder, flags) }
    }

    private fun finishSetup() {
        setupOpen = false
        if (relaySettings.setupSeen) return
        activityScope.launch(Dispatchers.IO) { settingsStore.save(relaySettings.copy(setupSeen = true)) }
    }

    private suspend fun offerFoundBackup(folder: Uri) {
        val found = backupRestore.newestBackup(folder) ?: return
        val day = android.text.format.DateUtils.formatDateTime(
            this, found.savedAtEpochMs, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_ABBREV_MONTH,
        )
        chooseRestoreSections(
            found.contents,
            title = "Found a backup from $day",
            text = "Do you want to restore it? Choose what to bring back.",
            yes = "RESTORE",
            no = "NOT NOW",
        )
    }

    private val backupImportLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@registerForActivityResult
        activityScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use(RelayBackupArchive::inspect)
                        ?: error("Could not open the selected backup file.")
                }
            }
            result.fold(
                onSuccess = { chooseRestoreSections(it) },
                onFailure = {
                    messenger.info("Backup is invalid or could not be read.", longLength = true)
                },
            )
        }
    }

    private val syncImportLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@registerForActivityResult
        contentResolver.openInputStream(uri)?.let { stream ->
            backupRestore.mergeSyncFrom(stream) { refreshLibrary() }
        }
    }

    /** Leaves both system bars clear, so the app's own background runs from edge to edge behind them. */
    private fun colourSystemBars(lightIcons: Boolean) {
        val clear = android.graphics.Color.TRANSPARENT
        // Only Android versions that cannot draw dark icons show the shade.
        val style = if (lightIcons) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, android.graphics.Color.argb(120, 0, 0, 0))
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadCoversOnline(this)
        dev.relay.music.ui.RelayPresentation.assetResolver = { packId, token -> themeAssets.resolve(packId, token) }
        colourSystemBars(lightIcons = true)
        AutomaticBackupFailureStore.consume(this)?.let { message ->
            messenger.info(message, longLength = true)
        }
        lastFmAccount.refresh()
        listenBrainzAccount.refresh()
        registerExtensionInstallReceiver()
        observeLibraryPersistence()
        refreshPairedDevices()
        handleRepositoryLink(intent)
        handleSourceAccountLink(intent)
        handleWidgetTap(intent)
        LivePlayback.appShuffle = appShuffle
        holdFirstPage()

        setContent {
            // The song's position moves several times a second and only a few parts show it, so it goes to
            // them on its own. Everything else is worked out again only when something else changes.
            val live = playerEngine.state.collectAsState()
            val livePositionMs = remember { { live.value.positionMs } }
            val playbackState by remember { derivedStateOf { live.value.copy(positionMs = 0, bufferedPositionMs = 0) } }
            // Once a minute, and at once when another play is counted.
            val nowEpochMs by produceState(System.currentTimeMillis(), playHistory) {
                while (true) {
                    value = System.currentTimeMillis()
                    delay(MINUTE_MS - value % MINUTE_MS)
                }
            }
            val volume by deviceVolume.percent.collectAsState()
            val sleep by LivePlayback.sleep.collectAsState()
            val remoteTrackDownloads by SongDownloads.queue.songs.collectAsState()
            val sleepLeft = produceState(sleep.leftMs, sleep) {
                while (sleep.endsAtMs != null) {
                    value = sleep.leftMs
                    delay(1_000)
                }
                value = null
            }
            // Plays recorded before snapshots existed still name their track when it is in the library.
            val listeningEvents = remember(playHistory, tracks) {
                val libraryByKey = tracks.associateBy { it.key() }
                playHistory.map { entry ->
                    val known = libraryByKey["${entry.sourceId}\u0000${entry.trackId}"]
                    ListeningEvent(
                        sourceId = entry.sourceId,
                        trackId = entry.trackId,
                        playedAtEpochMs = entry.playedAtEpochMs,
                        title = entry.title ?: known?.title,
                        artist = entry.artist ?: known?.artist,
                        album = entry.album ?: known?.album,
                        durationMs = entry.durationMs ?: known?.durationMs,
                        origin = ListeningOrigin.entries.firstOrNull { it.name == entry.origin } ?: ListeningOrigin.LOCAL,
                        identityFingerprint = entry.identityFingerprint,
                    )
                }
            }
            // The background is always chosen so that text reads on it, and so do icons as light or dark as the text.
            val lightIcons = RelayColors.Paper.luminance() > 0.5f
            LaunchedEffect(lightIcons) { colourSystemBars(lightIcons) }
            PredictiveBackHandler { gesture ->
                val width = window.decorView.width.coerceAtLeast(1)
                try {
                    var start = Float.NaN
                    gesture.collect { event ->
                        val travelled = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) event.touchX else width - event.touchX
                        if (start.isNaN()) start = travelled
                        appBackPull?.invoke((travelled - start) / width)
                    }
                } catch (cancelled: CancellationException) {
                    appBackPull?.invoke(null)
                    throw cancelled
                }
                appBackAction?.invoke() ?: confirmExit()
            }
            CompositionLocalProvider(LocalRelayHaptics provides haptics) {
            RelayApp(
                state = RelayAppState(
                    tracks = tracks,
                    playback = playbackState,
                    livePositionMs = livePositionMs,
                    library = libraryState,
                    mainFolderName = relaySettings.storageRootUri?.let { RelayStorage.folderName(it.toUri()) },
                    extraFolders = relaySettings.extraFolderUris.map { folder ->
                        val uri = folder.toUri()
                        MusicFolder(folder, RelayStorage.folderName(uri), reachable = uri !in awayFolders)
                    },
                    setupOpen = setupOpen,
                    favoriteTrackKeys = favoriteTrackKeys,
                    trackFlags = trackFlags,
                    settings = relaySettings,
                    supportsAudioQuality = true,
                    playlists = playlists,
                    playlistTracks = playlistTracks,
                    metadataFinds = metadataFinds,
                    detailsUndo = detailsUndo?.text,
                    messages = relayMessages,
                    metadataIgnoredTrackKeys = metadataIgnoredTrackKeys,
                    lyricsText = lyricsController.text,
                    lyricsTrackKey = lyricsController.trackKey,
                    lyricsMessage = lyricsController.message,
                    artistPictures = artistPictures,
                    songInfo = songInfo,
                    volume = volume,
                    sleepTimer = sleep.timer,
                    sleepLeftMs = { sleepLeft.value },
                    lastFmConnectionState = lastFmAccount.connectionState,
                    lastFmErrorMessage = lastFmAccount.errorMessage,
                    lastFmHistoryImportMessage = lastFmAccount.historyImportMessage,
                    listenBrainz = listenBrainzAccount.state,
                    repositoryCatalogs = repositoryCatalogs,
                    repositoryMessages = repositoryMessages,
                    repositoryLookup = repositoryLookup,
                    openRepositoryImportVersion = openRepositoryImportVersion,
                    openPlayerVersion = openPlayerVersion,
                    extensionSourceResults = extensionSourceResults,
                    extensionSourceMessage = extensionSourceMessage,
                    sourceAnswers = sourceAnswers,
                    sourceSettingSchemas = sourceSettingSchemas,
                    sourceAccounts = sourceAccounts,
                    extensionDownload = extensionInstallCoordinator.downloadProgress,
                    depthAddOn = depthAddOn.state,
                    remoteTrackDownloads = remoteTrackDownloads,
                    downloadedRemoteTrackKeys = downloadedRemoteTrackKeys,
                    offlineDownloads = offlineDownloads,
                    songsToFix = songsToFix,
                    songFixProgress = songFixProgress,
                    metadataFillProgress = metadataFillProgress,
                    syncConflicts = syncConflicts,
                    lanSync = lanSync,
                    pairedDevices = pairedDevices,
                    playTogether = playTogether,
                    discoveredLanHosts = discoveredLanHosts,
                    discoveringLanMode = discoveringLanMode,
                    lanPairingQr = lanPairingQr,
                    party = party,
                    localProfile = localProfile,
                    listeningEvents = listeningEvents,
                    nowEpochMs = nowEpochMs,
                    utcOffsetMs = java.util.TimeZone.getDefault().getOffset(nowEpochMs).toLong(),
                    albumChartSpecs = albumChartSpecs,
                ),
                actions = RelayAppActions(
                    onTrackSelected = ::selectTrack,
                    onPlayTracks = ::startQueue,
                    onPlayPause = { if (playbackState.isPlaying) playerEngine.pause() else playerEngine.play() },
                    onPrevious = playerEngine::skipPrevious,
                    onNext = playerEngine::skipNext,
                    onSeekTo = playerEngine::seekTo,
                    onRetry = ::refreshLibrary,
                    onFavoriteToggle = ::toggleFavorite,
                    onLikedChange = ::setLiked,
                    onTrackFlagsChange = ::saveTrackFlags,
                    onDeleteTracks = ::deleteTracks,
                    onResumeQueueChange = ::setResumeQueue,
                    onChooseStorageRoot = { storageRootLauncher.launch(null) },
                    onAddMusicFolder = { musicFolderLauncher.launch(null) },
                    onRemoveMusicFolder = ::removeMusicFolder,
                    onFinishSetup = ::finishSetup,
                    onRunSetup = { setupOpen = true },
                    onBackupExport = ::exportBackup,
                    onBackupImport = { backupImportLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                    onSyncExport = ::exportSync,
                    onSyncImport = { syncImportLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                    onDismissSyncConflict = ::dismissSyncConflict,
                    onUseReceivedSyncConflict = ::useReceivedSyncConflict,
                    onStartLanSyncHost = ::hostLanSync,
                    onJoinLanSync = ::joinLanSync,
                    onConfirmLanSync = ::confirmLanSync,
                    onCancelLanSync = ::cancelLanSync,
                    onUnpairDevice = ::unpairDevice,
                    onSelectMusicTransfer = { musicTransferSelectionLauncher.launch(arrayOf("audio/*")) },
                    onImportMusicTransfer = { musicTransferImportLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                    onPrepareLanMusicTransfer = { preparingLanMusic = true; musicTransferSelectionLauncher.launch(arrayOf("audio/*")) },
                    onStartPlayTogetherHost = ::hostPlayTogether,
                    onJoinPlayTogether = ::joinPlayTogether,
                    onConfirmPlayTogether = ::confirmPlayTogether,
                    onLeavePlayTogether = ::leavePlayTogether,
                    onResyncPlayTogether = ::resyncPlayTogether,
                    onStartParty = ::startParty,
                    onEndParty = ::endParty,
                    onPartyRulesChange = ::changePartyRules,
                    onScanNetwork = ::toggleLanDiscovery,
                    onJoinDiscovered = ::joinDiscovered,
                    onScanPairingLink = { scanPairingLink() },
                    onBackupScheduleChange = ::setBackupSchedule,
                    onAutoBackupExpiryChange = ::setAutoBackupExpiry,
                    onCreatePlaylist = ::createPlaylist,
                    onAddToPlaylist = ::addToPlaylist,
                    onCreateAndAddToPlaylist = ::createAndAddToPlaylist,
                    onOpenPlaylist = ::openPlaylist,
                    onPlayPlaylist = ::playPlaylist,
                    onRemovePlaylistEntry = { playlistId, index -> updatePlaylistEntries(playlistId) { it.removeAt(index) } },
                    onMovePlaylistEntry = ::movePlaylistEntry,
                    onInsertPlaylistEntry = { id, index, track -> updatePlaylistEntries(id) { it.add(index.coerceAtMost(it.size), track) } },
                    onRenamePlaylist = ::renamePlaylist,
                    onDeletePlaylist = ::deletePlaylist,
                    onSaveMetadataOverride = ::saveMetadataOverride,
                    onFindDetails = ::findDetails,
                    onSearchMetadata = { track, title, artist -> findJobs += activityScope.launch { findDetails(track, title, artist, refresh = true) } },
                    onStopFindingDetails = ::stopFindingDetails,
                    onApplyDetails = ::applyDetails,
                    onResetDetails = { track -> changeDetails(listOf(track), "Took back the changes to ${track.title}") { metadataRepair.restore(track, null); null } },
                    onUndoDetails = ::undoDetails,
                    onMetadataReviewIgnored = ::ignoreMetadataReview,
                    onLoadLyrics = lyricsController::load,
                    onFindArtistPicture = ::findArtistPicture,
                    onFindSongInfo = ::findSongInfo,
                    onVolumeStep = deviceVolume::step,
                    onSaveLyrics = lyricsController::save,
                    onFetchLyrics = lyricsController::fetch,
                    onSelectSleepTimer = LivePlayback::setSleepTimer,
                    onWind = playerEngine::wind,
                    soundFrame = { LivePlayback.tap?.frameNow() ?: WallpaperAudioFrame.Silent },
                    onSaveQueue = ::saveQueueAsPlaylist,
                    onImportLyricsFile = { lyricsImportLauncher.launch(arrayOf("text/plain", "application/octet-stream")) },
                    onExportLyricsFile = ::launchLyricsExport,
                    onLastFmAction = lastFmAccount::handleAction,
                    onConnectListenBrainz = listenBrainzAccount::connect,
                    onDisconnectListenBrainz = listenBrainzAccount::disconnect,
                    onImportLastFmHistory = lastFmAccount::importHistory,
                    onProfileNameChange = ::saveProfileName,
                    onUnlinkLastFmHistory = lastFmAccount::unlink,
                    onRemoveAlbumChart = ::removeAlbumChart,
                    onSharePicture = ::sharePicture,
                    onBackActionChanged = { appBackAction = it },
                    onBackPullChanged = { appBackPull = it },
                    onDebugScrobble = if (
                        BuildConfig.DEBUG && lastFmAccount.connectionState == LastFmConnectionState.CONNECTED && playbackState.currentTrack != null
                    ) ::debugScrobble else null,
                    onAddTrustedRepository = ::addTrustedRepository,
                    onLookUpRepository = ::lookUpRepository,
                    onRemoveTrustedRepository = ::removeTrustedRepository,
                    onRefreshRepository = ::refreshRepository,
                    onInstallExtension = ::confirmExtensionInstall,
                    onSetExtensionEnabled = ::setExtensionEnabled,
                    onUninstallExtension = ::uninstallExtension,
                    onSearchExtensionSources = ::searchExtensionSources,
                    onLoadSourceSettings = ::loadSourceSettingSchema,
                    onSourceSettingsChange = ::saveSourceSettings,
                    onSourceAccountAction = ::handleSourceAccountAction,
                    onSourceAccountCancel = ::handleSourceAccountCancel,
                    onRefreshExtensions = { refreshAllRepositories(announceUpdates = false) },
                    onDownloadRemoteTrack = ::downloadRemoteTrack,
                    onCancelRemoteDownload = ::cancelRemoteDownload,
                    onFillMetadata = ::fillMetadata,
                    onFindSongFixes = ::findSongFixes,
                    onFixSongs = ::fixSongs,
                    onDeleteDownload = downloadsController::delete,
                    onDeleteAllDownloads = downloadsController::deleteAll,
                    onDownloadLimitChange = downloadsController::setStorageLimit,
                    onDownloadAutoCleanupChange = downloadsController::setAutoCleanup,
                    onEvictExceededDownloads = downloadsController::evictExceeded,
                    onAudioSettingsChange = ::saveAudioSettings,
                    onShuffleEnabledChange = ::setShuffleEnabled,
                    onRepeatModeChange = playerEngine::setRepeatMode,
                    onShuffleQueue = ::shuffleQueue,
                    onPlayQueueIndex = playerEngine::seekToIndex,
                    onRemoveQueueIndex = ::removeQueueIndex,
                    onMoveQueueIndex = ::moveQueueIndex,
                    onInsertInQueue = ::insertInQueue,
                    onRestoreQueue = ::restoreQueue,
                    onClearQueue = { playerEngine.setQueue(emptyList(), 0) },
                    onPlayNext = ::playNext,
                    onEnqueue = ::enqueue,
                    onImportThemePack = { themePackLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    onImportVisualizerPack = { visualizerPackLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    onApplyThemePack = ::applyThemePackId,
                    onRemoveThemePack = ::removeThemePack,
                    onImportThemeBackground = ::launchThemeBackgroundImport,
                    onExportDiagnostics = ::launchDiagnosticsExport,
                    onOpenExternalUrl = ::openExternalUrl,
                    onPickShuffleSeed = ::pickShuffleSeed,
                    onAppearanceChange = ::saveAppearance,
                    onGetDepthAddOn = { depthAddOnFileLauncher.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) },
                    onRemoveDepthAddOn = { depthAddOnRemoval.launch(depthAddOn.remover()) },
                    depthFinder = depthAddOn,
                    onPickOwnPicture = { ownPictureLauncher.launch(arrayOf("image/jpeg", "image/png", "image/webp")) },
                    onWallpaperSettingsChange = ::saveWallpaperSettings,
                    onOpenAlbumWallpaperPicker = ::openAlbumWallpaperPicker,
                ),
            )
            }
        }
    }

    private fun openAlbumWallpaperPicker() {
        startActivity(
            Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(
                    WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                    ComponentName(this, AlbumWallpaperService::class.java),
                ),
        )
    }

    private fun openExternalUrl(value: String) {
        if (!value.isSecureExternalUrl()) {
            messenger.info("That support link is not a valid HTTPS address.", longLength = true)
            return
        }
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, value.toUri())) }
            .onFailure { messenger.info("Could not open that support page.", longLength = true) }
    }

    /** Nothing is drawn before there is something to show, but never for longer than [LONGEST_HOLD_MS]. */
    private fun holdFirstPage() {
        val content = findViewById<View>(android.R.id.content)
        val from = SystemClock.uptimeMillis()
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!firstPageReady && SystemClock.uptimeMillis() - from < LONGEST_HOLD_MS) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }

    override fun onStart() {
        super.onStart()
        deviceVolume.onAppShown(true)
        depthAddOn.refresh()
        refreshLibrary()
    }

    override fun onStop() {
        deviceVolume.onAppShown(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleRepositoryLink(intent)
        handleSourceAccountLink(intent)
        handleWidgetTap(intent)
    }

    private val appShuffle: suspend (Boolean) -> Unit = ::setShuffleEnabled

    /** Only once per tap, so turning the phone later doesn't open now playing again. */
    private fun handleWidgetTap(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) != true) return
        intent.removeExtra(EXTRA_OPEN_PLAYER)
        openPlayerVersion += 1
    }

    /**
     * `relay://add-repo?url=...` fetches the descriptor and opens it for review. It deliberately
     * stops short of trusting: a link from a web page must not be able to add a signing identity.
     */
    private fun handleRepositoryLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "relay" || data.host != "add-repo") return
        val url = data.getQueryParameter("url")?.trim()
        if (url == null || repositoryDescriptorUrl(url) == null) {
            messenger.info("That repository link is not a valid HTTPS address.", longLength = true)
            return
        }
        lookUpRepository(url)
        openRepositoryImportVersion += 1
    }

    private fun confirmExit() {
        relayMessages.ask(RelayQuestion("Exit Relay?", "The music stops.", yes = "EXIT") { finishAndRemoveTask() })
    }

    private fun saveAudioSettings(settings: RelaySettings) {
        playerEngine.setPlaybackSpeed(settings.playbackSpeed)
        val before = relaySettings.activeShuffleProfile()
        relaySettings = settings
        val playback = playerEngine.state.value
        val reorders = playback.shuffleEnabled && playback.queue.size > 1
        if (reorders && !settings.activeShuffleProfile().ordersLike(before)) shuffleQueue()
        activityScope.launch(Dispatchers.IO) {
            settingsStore.save(settings)
        }
    }

    /** Shows the choice at once and then stores it, so quick presses in a row build on each other. */
    private fun saveAppearance(appearance: Appearance) {
        val widgetChanged = appearance.widgetColour != relaySettings.appearance.widgetColour
        val chosen = relaySettings.copy(appearance = appearance)
        relaySettings = chosen
        appearanceJob?.cancel()
        appearanceJob = activityScope.launch {
            settingsStore.save(chosen)
            if (widgetChanged) NowPlayingWidget.refresh(applicationContext)
        }
    }

    private fun saveWallpaperSettings(settings: RelaySettings) {
        activityScope.launch(Dispatchers.IO) {
            settingsStore.save(settings)
            sendBroadcast(Intent(AlbumWallpaperService.ACTION_PRESET_CHANGED).setPackage(packageName))
        }
    }

    override fun onDestroy() {
        if (LivePlayback.appShuffle === appShuffle) LivePlayback.appShuffle = null
        loadJob?.cancel()
        activityScope.cancel()
        lastFmAccount.close()
        lastFmApi.close()
        listenBrainzAccount.close()
        listenBrainzApi.close()
        musicBrainzApi.close()
        appleSearchApi.close()
        lyricsApi.close()
        partyServer?.close()
        playerEngine.release()
        runCatching { unregisterReceiver(extensionInstallReceiver) }
        lanAdvertiser.unregister()
        lanBrowser.stop()
        lanPairingQr = null
        super.onDestroy()
    }

    private fun refreshLibrary() {
        // Opening looks through the library itself. Before that nobody knows yet whether there is a folder.
        if (!opened) return
        if (relaySettings.storageRootUri == null) {
            tracks = emptyList()
            libraryState = LibraryUiState.StorageRequired
            return
        }
        loadJob?.cancel()
        loadJob = activityScope.launch {
            try {
                // What the library held last time is there at once; the files are looked at after it.
                if (tracks.isEmpty()) localMusicSource.remembered().takeIf { it.isNotEmpty() }?.let { showSongs(it) }
                val sourceTracks = localMusicSource.tracks()
                awayFolders = localMusicSource.awayFolders
                showSongs(sourceTracks)
                forgetMissingSongs()
                withContext(Dispatchers.IO) {
                    RelayArtwork.deleteUnused(
                        RelayArtwork.directory(this@MainActivity),
                        userLibraryDao.savedArtworkUris().toSet() + artistPictureFinder.savedAddresses() +
                            (sourceTracks + tracks + playerEngine.state.value.queue).mapNotNull { it.artworkUri } +
                            detailsUndo?.before.orEmpty().mapNotNull { (_, entry) -> entry?.artworkUri },
                    )
                }
            } catch (_: SecurityException) {
                libraryState = LibraryUiState.Error("Relay folder access was removed. Choose it again in Settings.")
            } catch (_: Exception) {
                libraryState = LibraryUiState.Error("Could not index music from device storage.")
            }
        }
    }

    /** Puts the listener's own details over what the files say and shows the result. */
    private suspend fun showSongs(sourceTracks: List<Track>) {
        val (overrides, lookups) = withContext(Dispatchers.IO) {
            userLibraryDao.metadataOverrides().associateBy { it.sourceId + "\u0000" + it.trackId } to
                userLibraryDao.metadataLookups().associateBy { it.sourceId + "\u0000" + it.trackId }
        }
        val downloads = withContext(Dispatchers.IO) { DownloadDetails(userLibraryDao.offlineDownloadList()) }
        // Worked out beside the screen: with a large library this takes longer than a frame.
        val (ignored, byKey, shown) = withContext(Dispatchers.Default) {
            val originals = sourceTracks.map { it.resolveEffectiveMetadata(trustedSource = downloads.layerFor(it)).track }
            Triple(
                sourceTracks.filter { track ->
                    lookups[track.key()]?.let { it.suppressed && it.sourceRevision == track.sourceRevision } == true
                }.mapTo(mutableSetOf()) { it.key() },
                originals.associateBy { it.key() },
                originals.map { it.withMetadataOverride(overrides[it.key()]?.asOverride()) },
            )
        }
        val fixable = withContext(Dispatchers.Default) { downloadsToFix(sourceTracks, downloads) }
        val coloured = withContext(Dispatchers.IO) { shown.withCoverHues() }
        metadataIgnoredTrackKeys = ignored
        originalTracks = byKey
        songsToFix = fixable.filterNot { it.id in unfixableSongs }
        tracks = coloured
        libraryState = LibraryUiState.Ready
        playerEngine.refreshMetadata(tracks)
    }

    private fun observeLibraryPersistence() {
        activityScope.launch(Dispatchers.IO) {
            userLibraryDao.ensureLocalProfile("Relay", System.currentTimeMillis())
        }
        activityScope.launch {
            settingsStore.load()
            relaySettings = settingsStore.settings.value
            setupOpen = !relaySettings.setupSeen
            // A song file that was being written when the app ended is whole again before anything plays it.
            if (relaySettings.storageRootUri != null) SongFiles.recover(this@MainActivity)
            // What the app was left with comes first: the song, then the songs the library held last time.
            // Everything below asks the phone's storage or the internet and can take seconds.
            restoreQueueIfAvailable()
            if (relaySettings.storageRootUri != null) {
                runCatching { localMusicSource.remembered().takeIf { it.isNotEmpty() }?.let { showSongs(it) } }
                    .onFailure { if (it is CancellationException) throw it }
            } else {
                libraryState = LibraryUiState.StorageRequired
            }
            firstPageReady = true
            val cachedCatalogs = withContext(Dispatchers.IO) {
                relaySettings.trustedRepositories.mapNotNull { repository ->
                    repositoryCatalogClient.cachedCatalog(repository)?.let { repository.id to it.extensions }
                }.toMap()
            }
            repositoryCatalogs = cachedCatalogs
            repositoryMessages = cachedCatalogs.keys.associateWith { "CACHED" }
            reconcileInstalledExtensionSnapshots(disableMissing = false)
            relaySettings.storageRootUri?.toUri()?.let { root ->
                val ready = withContext(Dispatchers.IO) {
                    RelayStorage.prepare(this@MainActivity, root).also { prepared ->
                        if (prepared) {
                            RelayStorage.deletePartialDownloads(this@MainActivity, root)
                        }
                    }
                }
                if (!ready) {
                    messenger.info(
                        "Relay could not repair its folder structure. Check storage access in Settings.",
                        longLength = true,
                    )
                }
            }
            AutomaticBackupScheduler.update(this@MainActivity, settingsStore.settings.value.backupSchedule)
            opened = true
            refreshLibrary()
            refreshAllRepositories(announceUpdates = true)
            settingsStore.settings.collect { settings ->
                val extensionsChanged = settings.installedExtensions != relaySettings.installedExtensions ||
                    settings.sourceSettings != relaySettings.sourceSettings
                val audioQualityChanged = settings.audioQuality != relaySettings.audioQuality
                val removedSourceIds = relaySettings.installedExtensions
                    .asSequence()
                    .filter { it.kind == ExtensionKind.SOURCE }
                    .map { it.extensionId }
                    .toSet() - settings.installedExtensions
                    .asSequence()
                    .filter { it.kind == ExtensionKind.SOURCE }
                    .map { it.extensionId }
                    .toSet()
                relaySettings = settings
                if (extensionsChanged || audioQualityChanged) ExtensionStreamResolver.clearCache()
                if (removedSourceIds.isNotEmpty()) {
                    removedSourceIds.forEach { deviceSignInJobs.remove(it)?.cancel() }
                    activityScope.launch {
                        removedSourceIds.forEach { extensionAccounts.clearForExtension(it) }
                    }
                    sourceAccounts = sourceAccounts - removedSourceIds
                    sourceAccountSpecs = sourceAccountSpecs - removedSourceIds
                    sourceSettingSchemas = sourceSettingSchemas - removedSourceIds
                }
            }
        }
        activityScope.launch {
            userLibraryDao.playlists().collect { entries ->
                playlists = entries.map { Playlist(it.id, it.name, it.trackCount) }
            }
        }
        activityScope.launch {
            userLibraryDao.favorites().collect { favorites ->
                favoriteTrackKeys = favorites.mapTo(mutableSetOf()) { it.key() }
                refreshWidget()
            }
        }
        activityScope.launch {
            userLibraryDao.flags().collect { flags ->
                trackFlags = flags.associate { it.key() to TrackFlags(it.hidden, it.pinned, it.archived) }
            }
        }
        activityScope.launch {
            userLibraryDao.recentHistory().collect { history -> playHistory = history }
        }
        activityScope.launch {
            userLibraryDao.observeLocalProfile().collect { profile ->
                localProfile = profile?.let { LocalProfile(it.displayName, it.createdAtEpochMs, it.lastFmUsername) }
            }
        }
        activityScope.launch {
            userLibraryDao.albumChartSpecs().collect { specs ->
                albumChartSpecs = specs.map { it.asSpec() }
            }
        }
        activityScope.launch {
            userLibraryDao.offlineDownloads().collect { downloads ->
                downloadedRemoteTrackKeys = downloads.mapTo(linkedSetOf()) { "${it.sourceId}\u0000${it.trackId}" }
                offlineDownloadUris = downloads.associate { "${it.sourceId}\u0000${it.trackId}" to it.documentUri }
                offlineDownloads = downloads
                    .sortedByDescending { it.downloadedAtEpochMs }
                    .map { OfflineDownload(it.sourceId, it.trackId, it.title ?: it.trackId, it.sizeBytes) }
            }
        }
        activityScope.launch {
            userLibraryDao.syncConflicts().collect { conflicts ->
                syncConflicts = conflicts.map { SyncConflictNotice(it.id, it.description, it.receivedPayload != null) }
            }
        }
        activityScope.launch {
            playerEngine.state.collect { state -> persistPlaybackState(state) }
        }
        activityScope.launch { LivePlayback.skipped.collect { messenger.info(it) } }
        activityScope.launch { SongDownloads.queue.ends.collect(::downloadEnded) }
    }

    private suspend fun persistPlaybackState(state: dev.relay.music.playback.PlaybackState) {
        // The queue that was left is still to be read; an empty player at launch must not wipe it.
        if (!queueRestored && state.queue.isEmpty()) return
        if (SavedModes.save(this, state.repeatMode, state.shuffleEnabled)) refreshWidget()
        val now = SystemClock.elapsedRealtime()
        val queueChanged = state.queue !== lastQueue || state.currentIndex != lastQueueIndex
        if (queueChanged || !state.isPlaying || now - lastQueueWriteElapsedMs >= QUEUE_SAVE_INTERVAL_MS) {
            lastQueue = state.queue
            lastQueueIndex = state.currentIndex
            lastQueueWriteElapsedMs = now
            withContext(Dispatchers.IO) {
                userLibraryDao.replaceQueue(state.queue, state.currentIndex, state.positionMs)
            }
        }
    }

    /** Takes songs out of the queue whose files are gone from the phone. The one that is playing can stay to its end. */
    private fun forgetMissingSongs() {
        val state = playerEngine.state.value
        val there = tracks.mapTo(mutableSetOf()) { it.key() }
        val gone = state.queue.filter { it.sourceId == localMusicSource.id && it.key() !in there && !localMusicSource.isAway(it) }.mapTo(mutableSetOf()) { it.key() }
        if (state.isPlaying) state.currentTrack?.let { gone -= it.key() }
        val edit = removeAllFromQueue(state.queue, state.currentIndex, gone) ?: return
        applyQueueEdit(edit, state.isPlaying, state.positionMs, keepPosition = state.currentTrack?.key() !in gone)
    }

    private suspend fun restoreQueueIfAvailable() {
        if (queueRestored) return
        if (relaySettings.resumeQueue) {
            val place = savedQueue(this)
            if (playerEngine.state.value.queue.isEmpty()) {
                playerEngine.setRepeatMode(SavedModes.repeat(this))
                playerEngine.setShuffleEnabled(SavedModes.shuffle(this))
                place?.let { playerEngine.restoreQueueIfIdle(it.queue, it.currentIndex, it.positionMs) }
            }
        }
        queueRestored = true
    }

    private fun refreshWidget() {
        activityScope.launch { NowPlayingWidget.refresh(applicationContext) }
    }

    private fun toggleFavorite(track: Track) {
        activityScope.launch(Dispatchers.IO) {
            if (userLibraryDao.isFavorite(track.sourceId, track.id)) {
                userLibraryDao.removeFavorite(track.sourceId, track.id)
            } else {
                userLibraryDao.addFavorite(FavoriteTrackEntity(track.sourceId, track.id))
            }
        }
    }

    private fun setLiked(songs: List<Track>, liked: Boolean) {
        activityScope.launch(Dispatchers.IO) {
            songs.forEach { track ->
                if (liked) userLibraryDao.addFavorite(FavoriteTrackEntity(track.sourceId, track.id))
                else userLibraryDao.removeFavorite(track.sourceId, track.id)
            }
        }
    }

    private fun saveTrackFlags(songs: List<Track>, change: (TrackFlags) -> TrackFlags) {
        activityScope.launch(Dispatchers.IO) {
            songs.forEach { track ->
                val saved = userLibraryDao.trackFlags(track.sourceId, track.id)
                val flags = change(saved?.let { TrackFlags(it.hidden, it.pinned, it.archived) } ?: TrackFlags())
                userLibraryDao.saveTrackFlags(
                    TrackFlagsEntity(track.sourceId, track.id, flags.hidden, flags.pinned, flags.archived),
                )
            }
        }
    }

    /** Deletes files for good. The app asked first; songs Android refuses to delete stay as they were. */
    private fun deleteTracks(songs: List<Track>) {
        val local = songs.filter { it.sourceId == localMusicSource.id }
        if (local.isEmpty()) return
        activityScope.launch {
            val gone = deleteSongs(local, userLibraryDao) { deleteDocument(this@MainActivity, it) }
            val keys = gone.mapTo(mutableSetOf()) { "${it.sourceId}\u0000${it.trackId}" }
            if (keys.isNotEmpty()) {
                tracks = tracks.filterNot { it.key() in keys }
                startedOrder = startedOrder.filterNot { it.key() in keys }
                val state = playerEngine.state.value
                removeAllFromQueue(state.queue, state.currentIndex, keys)?.let { edit ->
                    applyQueueEdit(edit, state.isPlaying, state.positionMs, keepPosition = state.currentTrack?.key() !in keys)
                }
                playlistTracks.keys.toList().forEach { reloadPlaylistTracks(it) }
                refreshLibrary()
            }
            messenger.info(deletionMessage(local.size, local.count { it.key() in keys }))
        }
    }

    private fun setResumeQueue(enabled: Boolean) {
        activityScope.launch(Dispatchers.IO) {
            settingsStore.save(relaySettings.copy(resumeQueue = enabled))
        }
    }

    private fun setBackupSchedule(schedule: BackupSchedule) {
        val settings = relaySettings.copy(backupSchedule = schedule)
        activityScope.launch {
            withContext(Dispatchers.IO) { settingsStore.save(settings) }
            AutomaticBackupScheduler.update(this@MainActivity, schedule)
        }
    }

    private fun setAutoBackupExpiry(days: Int) {
        activityScope.launch(Dispatchers.IO) {
            settingsStore.save(relaySettings.copy(autoBackupExpiryDays = days.coerceIn(7, 90)))
        }
    }

    private fun addTrustedRepository(repository: RepositoryDescriptor) {
        repositoryTrustError(relaySettings.trustedRepositories, repository)?.let { error ->
            messenger.info(error, longLength = true)
            return
        }
        activityScope.launch {
            settingsStore.save(relaySettings.copy(trustedRepositories = relaySettings.trustedRepositories + repository))
            repositoryLookup = null
            refreshRepositoryNow(repository)
        }
    }

    /** Finds the repository behind what was typed, and what it offers, for review. Trusts nothing. */
    private fun lookUpRepository(address: String) {
        repositoryLookupJob?.cancel()
        repositoryLookup = RepositoryLookup(address, looking = true)
        repositoryLookupJob = activityScope.launch {
            repositoryLookup = when (val found = repositoryDescriptorClient.import(repositoryDescriptorUrls(address))) {
                is RepositoryImportResult.Failure -> RepositoryLookup(address, problem = found.message)
                is RepositoryImportResult.Success -> when (val list = repositoryCatalogClient.look(found.descriptor)) {
                    is CatalogRefreshResult.Success -> RepositoryLookup(address, repository = found.descriptor, extensions = list.catalog.extensions)
                    is CatalogRefreshResult.Failure -> RepositoryLookup(address, repository = found.descriptor, problem = list.message)
                }
            }
        }
    }

    private fun removeTrustedRepository(id: String) {
        activityScope.launch {
            settingsStore.save(relaySettings.copy(trustedRepositories = relaySettings.trustedRepositories.filterNot { it.id == id }))
            repositoryCatalogs = repositoryCatalogs - id
            repositoryMessages = repositoryMessages - id
        }
    }

    private fun refreshRepository(repository: RepositoryDescriptor) {
        activityScope.launch {
            refreshRepositoryNow(repository)
            reconcileInstalledExtensionSnapshots(disableMissing = false)
        }
    }

    private fun refreshAllRepositories(announceUpdates: Boolean) {
        activityScope.launch {
            val hasUpdate = relaySettings.trustedRepositories.map { async { refreshRepositoryNow(it) } }.awaitAll().any { it }
            reconcileInstalledExtensionSnapshots(disableMissing = true)
            if (announceUpdates && hasUpdate) messenger.info("Extension updates available.", longLength = true)
        }
    }

    private suspend fun reconcileInstalledExtensionSnapshots(disableMissing: Boolean) {
        val updated = relaySettings.installedExtensions.map { installed ->
            if (installed.catalogSnapshot != null) return@map installed
            val snapshot = installed.resolvedCatalogEntry(repositoryCatalogs[installed.repositoryId].orEmpty())
            when {
                snapshot != null -> installed.copy(catalogSnapshot = snapshot)
                disableMissing && installed.enabled -> installed.disabled(
                    "Trusted install details are unavailable. Refresh its repository or reinstall the extension.",
                )
                else -> installed
            }
        }
        if (updated != relaySettings.installedExtensions) {
            settingsStore.save(relaySettings.copy(installedExtensions = updated))
            relaySettings = settingsStore.settings.value
        }
    }

    private suspend fun refreshRepositoryNow(repository: RepositoryDescriptor): Boolean {
        if (repositoryMessages[repository.id] == "REFRESHING…") return false
        repositoryMessages = repositoryMessages + (repository.id to "REFRESHING…")
        return when (val result = repositoryCatalogClient.refresh(repository)) {
            is CatalogRefreshResult.Success -> {
                repositoryCatalogs = repositoryCatalogs + (repository.id to result.catalog.extensions)
                repositoryMessages = repositoryMessages + (
                    repository.id to if (result.fromCache) "CACHED — REFRESH FAILED" else "${result.catalog.extensions.size} AVAILABLE"
                )
                !result.fromCache && findComponentUpdates(
                    installed = relaySettings.installedExtensions
                        .filter { it.repositoryId == repository.id }
                        .map { installed ->
                            InstalledComponent(
                                ComponentIdentity(installed.kind.toUpdatableComponentKind(), installed.repositoryId, installed.extensionId),
                                installed.version,
                            )
                        },
                    candidates = result.catalog.extensions.map { entry ->
                        AvailableComponent(
                            ComponentIdentity(entry.kind.toUpdatableComponentKind(), repository.id, entry.id),
                            entry.version,
                            entry.isCompatible,
                            entry,
                        )
                    },
                ).any { it.isActionable }
            }
            is CatalogRefreshResult.Failure -> {
                val message = if (repositoryCatalogs.containsKey(repository.id)) {
                    "CACHED — ${result.message}"
                } else {
                    result.message
                }
                repositoryMessages = repositoryMessages + (repository.id to message)
                false
            }
        }
    }

    private fun confirmExtensionInstall(repository: RepositoryDescriptor, entry: ExtensionCatalogEntry) {
        if (!isCurrentTrustedEntry(repository, entry)) {
            messenger.info("Refresh this trusted repository before installing.", longLength = true)
            return
        }
        if (entry.kind == ExtensionKind.THEME_PACK) {
            if (dev.relay.music.extension.isBuiltInThemePack(entry.id)) {
                messenger.info("Built-in themes cannot be replaced.", longLength = true)
                return
            }
            val conflict = relaySettings.installedExtensions.firstOrNull {
                it.kind == ExtensionKind.THEME_PACK && it.extensionId == entry.id && it.repositoryId != repository.id
            }
            if (conflict != null) {
                messenger.info("Remove the copy from ${conflict.repositoryId} before installing this one.", longLength = true)
                return
            }
        } else if (entry.kind == ExtensionKind.SOURCE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            relayMessages.ask(
                RelayQuestion(
                    "Allow extension installs",
                    "Relay installs only APKs verified against a trusted repository, but Android still requires your approval before it can request an installation.",
                    yes = "OPEN SETTINGS",
                ) {
                    extensionInstallLauncher.launch(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:$packageName".toUri()),
                    )
                },
            )
            return
        }
        val installed = relaySettings.installedExtensions.firstOrNull {
            it.repositoryId == repository.id && it.extensionId == entry.id
        }
        val addedPermissions = installed?.permissions?.let { entry.permissions - it }.orEmpty()
        val signerChanged = installed?.androidSigningCertificateSha256 != null &&
            installed.androidSigningCertificateSha256 != entry.androidSigningCertificateSha256
        val summary = buildList {
            add("Repository: ${repository.name}")
            add(
                "Type: " + when (entry.kind) {
                    ExtensionKind.THEME_PACK -> "data-only theme pack"
                    ExtensionKind.VISUALIZER_PACK -> "visualiser pack, settings and colours only"
                    ExtensionKind.SOURCE -> "Android source extension"
                },
            )
            add("Version: ${entry.version}")
            add("Permissions: ${entry.permissions.joinToString { it.name.replace('_', ' ') }.ifBlank { "NONE" }}")
            if (addedPermissions.isNotEmpty()) add("New permissions: ${addedPermissions.joinToString { it.name.replace('_', ' ') }}")
            if (entry.kind == ExtensionKind.THEME_PACK) add("Relay will parse only bounded host-rendered theme options; code, assets, CSS, and shaders are not accepted.")
            if (signerChanged) add("APK signer changed. Android may require replacement instead of an update.")
        }.joinToString("\n")
        relayMessages.ask(
            RelayQuestion(
                when {
                    entry.kind == ExtensionKind.VISUALIZER_PACK -> "Get visualiser pack?"
                    entry.kind == ExtensionKind.THEME_PACK && installed == null -> "Install theme pack?"
                    entry.kind == ExtensionKind.THEME_PACK -> "Update theme pack?"
                    installed == null -> "Install extension?"
                    else -> "Update extension?"
                },
                summary,
                yes = if (installed == null) "INSTALL" else "UPDATE",
            ) {
                extensionInstallCoordinator.downloadAndStage(repository, entry) { file ->
                    activityScope.launch {
                        if (entry.kind == ExtensionKind.VISUALIZER_PACK) installVisualizerPack(repository, entry, file)
                        else installThemePack(repository, entry, file)
                    }
                }
            },
        )
    }

    private fun setExtensionEnabled(installed: InstalledExtension, enabled: Boolean) {
        if (installed.kind != ExtensionKind.SOURCE) return
        activityScope.launch {
            val updated = extensionInstallCoordinator.setEnabled(
                installed,
                enabled,
                repositoryCatalogs[installed.repositoryId].orEmpty(),
            )
            extensionSourceMessage = if (updated.enabled) "Extension enabled." else "Extension disabled."
            if (enabled && !updated.enabled) {
                messenger.error("Extension could not be enabled: ${updated.disabledReason}")
            }
        }
    }

    private fun uninstallExtension(installed: InstalledExtension) {
        if (installed.kind == ExtensionKind.THEME_PACK) {
            relayMessages.ask(
                RelayQuestion(
                    "Remove theme pack?",
                    "${installed.catalogSnapshot?.name ?: installed.extensionId} will be removed from Relay.",
                    yes = "REMOVE",
                    danger = true,
                ) { removeThemePack(installed.extensionId) },
            )
            return
        }
        val packageName = installed.androidPackageName ?: return
        pendingExtensionUninstallPackage = packageName
        extensionUninstallLauncher.launch(
            Intent(Intent.ACTION_DELETE)
                .setData("package:$packageName".toUri())
                .putExtra(Intent.EXTRA_RETURN_RESULT, true),
        )
    }

    private fun registerExtensionInstallReceiver() {
        val filter = IntentFilter(extensionInstallStatusAction)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(extensionInstallReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(extensionInstallReceiver, filter)
        }
    }

    private fun handleExtensionInstallStatus(intent: Intent) {
        extensionInstallCoordinator.handleStatus(intent)?.let(extensionInstallLauncher::launch)
    }

    private suspend fun installThemePack(repository: RepositoryDescriptor, entry: ExtensionCatalogEntry, artifact: File) {
        runCatching {
            require(isCurrentTrustedEntry(repository, entry)) { "The signed catalog changed; review this theme pack again." }
            val pack = withContext(Dispatchers.IO) {
                ThemePackReader.parseCatalogArtifact(artifact.readText(Charsets.UTF_8), entry.id, entry.version).getOrThrow()
            }
            require(!dev.relay.music.extension.isBuiltInThemePack(pack.id)) { "Built-in themes cannot be replaced." }
            settingsStore.save(relaySettings.withRepositoryThemePack(repository.id, entry, pack))
            pack
        }.fold(
            onSuccess = { messenger.info("Theme \"${it.name}\" installed and applied.", longLength = true) },
            onFailure = { messenger.info(it.message ?: "Theme pack installation failed.", longLength = true) },
        )
    }

    private suspend fun installVisualizerPack(repository: RepositoryDescriptor, entry: ExtensionCatalogEntry, artifact: File) =
        addVisualizerPack {
            require(isCurrentTrustedEntry(repository, entry)) { "The signed catalog changed. Look at this pack again." }
            val pack = readVisualizerPack(artifact.readText(Charsets.UTF_8))
            require(pack.id == entry.id && pack.version.toString() == entry.version) { "This pack doesn't match what the repository offers." }
            pack
        }

    /** [read] fails with words for the user. */
    private suspend fun addVisualizerPack(read: () -> VisualizerPack) {
        runCatching { withContext(Dispatchers.IO) { read() } }.fold(
            onSuccess = {
                saveAppearance(relaySettings.appearance.withPack(it))
                messenger.info("Added \"${it.name}\". It is under packs.", longLength = true)
            },
            onFailure = {
                messenger.info((it as? IllegalArgumentException)?.message ?: "Could not read that visualiser pack.", longLength = true)
            },
        )
    }

    private fun isCurrentTrustedEntry(repository: RepositoryDescriptor, entry: ExtensionCatalogEntry): Boolean =
        repository in relaySettings.trustedRepositories && entry in repositoryCatalogs[repository.id].orEmpty() && entry.validate() == null

    private fun searchExtensionSources(request: SourceBrowseRequest) {
        sourceSearchJob?.cancel()
        extensionSourceMessage = null
        sourceSearchJob = activityScope.launch {
            val shown = extensionSourceResults
            val entries = enabledSourceEntries(request.extensionId)
                .filter { (_, entry) -> !request.appendsResults || shown.any { it.extensionId == entry.id && it.hasNextPage } }
            if (entries.isEmpty()) {
                if (request.appendsResults) return@launch
                extensionSourceResults = emptyList()
                sourceAnswers = emptyList()
                extensionSourceMessage = "Install a source extension, then refresh its repository if it is not listed here."
                return@launch
            }
            val asked = entries.map { (_, entry) -> SourceAnswer(entry.id, entry.name, SourceState.SEARCHING) }
            sourceAnswers = if (request.appendsResults) {
                sourceAnswers.map { answer -> asked.firstOrNull { it.extensionId == answer.extensionId } ?: answer }
            } else {
                asked
            }
            val found = mutableMapOf<String, List<ExtensionSourceResults>>()
            val broken = extensionSources.query(entries, request, shown) { answer, results ->
                sourceAnswers = sourceAnswers.map { if (it.extensionId == answer.extensionId) answer else it }
                if (request.appendsResults) {
                    extensionSourceResults = extensionSourceResults.map { existing ->
                        results.firstOrNull { it.sourceKey == existing.sourceKey }
                            ?.let { next ->
                                val known = existing.tracks.mapTo(hashSetOf(), ::trackKey)
                                next.copy(tracks = existing.tracks + next.tracks.filter { trackKey(it) !in known }, listings = existing.listings)
                            }
                            ?: existing
                    }
                } else {
                    // The songs of the last search stay until there is something to show instead.
                    found[answer.extensionId] = results
                    if (results.any { it.tracks.isNotEmpty() } || found.size == entries.size) {
                        extensionSourceResults = entries.flatMap { (_, entry) -> found[entry.id].orEmpty() }
                    }
                }
            }
            disableContractViolatingSources(broken)
        }
    }

    /**
     * A network failure, timeout or signed-out source says nothing about the extension's
     * contract. Only a response the host rejected may persistently disable the source.
     */
    private suspend fun disableContractViolatingSources(broken: List<SourceQueryFailure>) {
        if (broken.isEmpty()) return
        val reasons = broken.associate { failure ->
            Triple(failure.installed.repositoryId, failure.installed.extensionId, failure.installed.version) to
                (failure.error.message?.takeIf { it.isNotBlank() } ?: "The source returned an invalid response.")
        }
        val updated = relaySettings.installedExtensions.map { installed ->
            val reason = reasons[Triple(installed.repositoryId, installed.extensionId, installed.version)]
                ?: return@map installed
            installed.disabled(reason)
        }
        settingsStore.save(relaySettings.copy(installedExtensions = updated))
    }

    private fun selectTrack(selected: Track) {
        val localIndex = tracks.indexOf(selected)
        if (localIndex >= 0) {
            startQueue(tracks, localIndex)
            return
        }
        if (!extensionSources.isExtensionTrack(selected)) {
            playerEngine.setQueue(listOf(selected), 0)
            return
        }
        activityScope.launch {
            extensionSources.preparePlayback(selected, enabledSourceEntries()).fold(
                onSuccess = { prepared -> playerEngine.setQueue(queueableTracks(listOf(prepared)) ?: listOf(prepared), 0) },
                onFailure = { error ->
                    messenger.info(error.message ?: "Could not start this track.", longLength = true)
                },
            )
        }
    }

    private fun cancelRemoteDownload(track: Track) {
        if (SongDownloads.queue.cancel(track)) messenger.info("Download cancelled.")
    }

    private fun downloadRemoteTrack(track: Track) {
        val rootUri = relaySettings.storageRootUri?.toUri()
        if (rootUri == null) {
            messenger.info("Choose a Relay storage folder before downloading music.", longLength = true)
            return
        }
        val added = SongDownloads.queue.add(track) { progress ->
            val download = extensionSources.prepareDownload(track, enabledSourceEntries()).getOrThrow()
            when (val result = remoteTrackDownloadClient.download(track, download.url, rootUri, download.headers, progress)) {
                is RemoteTrackDownloadResult.Failure -> error(result.message)
                // The file is complete; from here on it is kept.
                is RemoteTrackDownloadResult.Success -> withContext(NonCancellable) {
                    downloadsController.save(track, result)
                    val limitGb = relaySettings.downloadStorageLimitGb
                    if (relaySettings.downloadAutoCleanup && limitGb > 0) downloadsController.enforceStorageLimit(limitGb)
                }
            }
        }
        if (added) SongDownloads.keepGoing(applicationContext)
    }

    private fun downloadEnded(end: DownloadEnd) {
        if (end.error == null) refreshLibrary()
        val what = if (end.error == null) "Saved ${end.title}." else "${end.title} was not downloaded: ${end.error}"
        messenger.info(if (end.left > 0) "$what ${end.left} waiting." else what, longLength = true)
    }

    private fun loadSourceSettingSchema(extensionId: String) {
        val installed = relaySettings.installedExtensions.firstOrNull { it.extensionId == extensionId }
        val entry = installed?.resolvedCatalogEntry(repositoryCatalogs[installed.repositoryId].orEmpty())
        if (entry == null) {
            // Without a trusted entry there is nothing to load; an empty schema lets the detail
            // screen leave its "LOADING SOURCE…" state instead of never enabling BROWSE MUSIC.
            sourceSettingSchemas = sourceSettingSchemas + (extensionId to emptyList())
            sourceAccountSpecs = sourceAccountSpecs - extensionId
            sourceAccounts = sourceAccounts - extensionId
            deviceSignInJobs.remove(extensionId)?.cancel()
            return
        }
        activityScope.launch {
            extensionSources.sourceSetup(entry).onSuccess { setup ->
                sourceSettingSchemas = sourceSettingSchemas + (extensionId to setup.settings)
                val spec = setup.accountSpec
                if (spec == null) {
                    sourceAccountSpecs = sourceAccountSpecs - extensionId
                    sourceAccounts = sourceAccounts - extensionId
                    deviceSignInJobs.remove(extensionId)?.cancel()
                    extensionAccounts.cancelDeviceSignIn(extensionId)
                } else {
                    sourceAccountSpecs = sourceAccountSpecs + (extensionId to spec)
                    val connected = extensionAccounts.hasTokens(extensionId, spec)
                    val pendingPrompt = if (!connected && spec.isDeviceCode) {
                        extensionAccounts.deviceSignInPrompt(extensionId)
                    } else null
                    val current = sourceAccounts[extensionId]
                    val status = when {
                        connected -> SourceAccountStatus.CONNECTED
                        pendingPrompt != null -> SourceAccountStatus.PENDING
                        current?.status == SourceAccountStatus.ERROR -> SourceAccountStatus.ERROR
                        else -> SourceAccountStatus.SIGNED_OUT
                    }
                    val message = when {
                        pendingPrompt != null -> deviceWaitingMessage(pendingPrompt)
                        status == SourceAccountStatus.ERROR -> current?.message
                        else -> null
                    }
                    sourceAccounts = sourceAccounts + (extensionId to SourceAccountUi(
                        providerName = spec.providerName,
                        status = status,
                        message = message,
                    ))
                    if (pendingPrompt != null) resumeDeviceSignIn(extensionId)
                }
            }.onFailure {
                sourceSettingSchemas = sourceSettingSchemas + (extensionId to emptyList())
            }
        }
    }

    private fun handleSourceAccountAction(extensionId: String) {
        val current = sourceAccounts[extensionId] ?: return
        if (current.status == SourceAccountStatus.CONNECTED) {
            deviceSignInJobs.remove(extensionId)?.cancel()
            activityScope.launch {
                extensionAccounts.signOut(extensionId)
                sourceAccounts = sourceAccounts + (extensionId to current.copy(
                    status = SourceAccountStatus.SIGNED_OUT,
                    message = null,
                ))
                extensionSources.forget(extensionId)
                ExtensionStreamResolver.clearCache()
            }
            return
        }
        val spec = sourceAccountSpecs[extensionId] ?: return
        if (current.status == SourceAccountStatus.PENDING) {
            activityScope.launch {
                val prompt = extensionAccounts.deviceSignInPrompt(extensionId)
                if (prompt == null) {
                    sourceAccounts = sourceAccounts + (extensionId to SourceAccountUi(
                        providerName = spec.providerName,
                        status = SourceAccountStatus.ERROR,
                        message = "${spec.providerName} sign-in expired. Try again.",
                    ))
                    return@launch
                }
                val opened = openSignInInBrowser(prompt.verificationUrl)
                sourceAccounts = sourceAccounts + (extensionId to current.copy(
                    message = if (opened) {
                        deviceWaitingMessage(prompt)
                    } else {
                        "Could not open the browser. Tap OPEN ${spec.providerName.uppercase()} AGAIN to retry."
                    },
                ))
                resumeDeviceSignIn(extensionId)
            }
            return
        }
        sourceAccounts = sourceAccounts + (extensionId to current.copy(
            status = SourceAccountStatus.SIGNED_OUT,
            message = null,
        ))
        if (spec.isDeviceCode) {
            launchDeviceSignIn(extensionId, spec)
            return
        }
        activityScope.launch {
            extensionAccounts.beginSignIn(extensionId, spec).fold(
                onSuccess = { url ->
                    val opened = runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                    }.isSuccess
                    if (!opened) {
                        extensionAccounts.cancelSignIn(extensionId)
                        sourceAccounts = sourceAccounts + (extensionId to SourceAccountUi(
                            providerName = spec.providerName,
                            status = SourceAccountStatus.ERROR,
                            message = "Could not open a browser for ${spec.providerName} sign-in.",
                        ))
                    }
                },
                onFailure = { error ->
                    sourceAccounts = sourceAccounts + (extensionId to SourceAccountUi(
                        providerName = spec.providerName,
                        status = SourceAccountStatus.ERROR,
                        message = error.message ?: "Could not start ${spec.providerName} sign-in.",
                    ))
                },
            )
        }
    }

    private fun launchDeviceSignIn(extensionId: String, spec: RelaySourceAccountSpec) {
        if (deviceSignInJobs[extensionId]?.isActive == true) return
        deviceSignInJobs[extensionId] = activityScope.launch {
            val started = extensionAccounts.beginDeviceSignIn(extensionId, spec)
            val prompt = started.getOrNull()
            if (prompt == null) {
                sourceAccounts = sourceAccounts + (extensionId to SourceAccountUi(
                    providerName = spec.providerName,
                    status = SourceAccountStatus.ERROR,
                    message = started.exceptionOrNull()?.message ?: "Could not start ${spec.providerName} sign-in.",
                ))
                return@launch
            }
            val opened = openSignInInBrowser(prompt.verificationUrl)
            sourceAccounts = sourceAccounts + (extensionId to SourceAccountUi(
                providerName = prompt.providerName,
                status = SourceAccountStatus.PENDING,
                message = if (opened) {
                    deviceWaitingMessage(prompt)
                } else {
                    "Could not open the browser. Tap OPEN ${spec.providerName.uppercase()} AGAIN to retry."
                },
            ))
            finishDeviceSignIn(extensionId)
        }
    }

    private fun resumeDeviceSignIn(extensionId: String) {
        if (deviceSignInJobs[extensionId]?.isActive == true) return
        deviceSignInJobs[extensionId] = activityScope.launch { finishDeviceSignIn(extensionId) }
    }

    private suspend fun finishDeviceSignIn(extensionId: String) {
        val outcome = try {
            extensionAccounts.awaitDeviceSignIn(extensionId)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            runCatching { extensionAccounts.cancelDeviceSignIn(extensionId) }
            val provider = sourceAccounts[extensionId]?.providerName
                ?: sourceAccountSpecs[extensionId]?.providerName
            if (provider != null) {
                sourceAccounts = sourceAccounts + (extensionId to SourceAccountUi(
                    providerName = provider,
                    status = SourceAccountStatus.ERROR,
                    message = error.message ?: "Sign-in failed.",
                ))
            }
            return
        }
        when (outcome) {
            is AccountSignInOutcome.Success -> {
                sourceAccounts = sourceAccounts + (outcome.extensionId to SourceAccountUi(
                    providerName = outcome.providerName,
                    status = SourceAccountStatus.CONNECTED,
                ))
                extensionSources.forget(outcome.extensionId)
                ExtensionStreamResolver.clearCache()
                messenger.info("Signed in to ${outcome.providerName}.", longLength = true)
            }
            is AccountSignInOutcome.Failure -> {
                val provider = outcome.providerName ?: sourceAccounts[extensionId]?.providerName
                    ?: sourceAccountSpecs[extensionId]?.providerName
                if (provider != null) {
                    sourceAccounts = sourceAccounts + (extensionId to SourceAccountUi(
                        providerName = provider,
                        status = SourceAccountStatus.ERROR,
                        message = outcome.message,
                    ))
                }
                messenger.info(outcome.message, longLength = true)
            }
        }
    }

    private fun deviceWaitingMessage(prompt: DeviceSignInPrompt): String {
        val urlHasCode = prompt.verificationUrl.contains(prompt.userCode, ignoreCase = true)
        return if (urlHasCode) {
            "Waiting for approval in your browser. This screen updates when you're done."
        } else {
            "Enter code ${prompt.userCode} in your browser. This screen updates when you're done."
        }
    }

    private fun openSignInInBrowser(url: String): Boolean =
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }.isSuccess

    private fun handleSourceAccountCancel(extensionId: String) {
        val current = sourceAccounts[extensionId] ?: return
        deviceSignInJobs.remove(extensionId)?.cancel()
        activityScope.launch {
            extensionAccounts.cancelDeviceSignIn(extensionId)
            sourceAccounts = sourceAccounts + (extensionId to current.copy(
                status = SourceAccountStatus.SIGNED_OUT,
                message = null,
            ))
        }
    }

    /** `relay://oauth/callback` completes a host-managed source sign-in; state is checked there. */
    private fun handleSourceAccountLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "relay" || data.host != "oauth") return
        activityScope.launch {
            // A browser callback can be the cold-start intent, before the settings collector has
            // loaded installed extensions. Read them before deciding whether the source still exists.
            settingsStore.load()
            val installedSourceIds = settingsStore.settings.value.installedExtensions
                .asSequence()
                .filter { it.kind == ExtensionKind.SOURCE }
                .map { it.extensionId }
                .toSet()
            when (val outcome = extensionAccounts.completeSignIn(data) { it in installedSourceIds }) {
                is AccountSignInOutcome.Success -> {
                    sourceAccounts = sourceAccounts + (outcome.extensionId to SourceAccountUi(
                        providerName = outcome.providerName,
                        status = SourceAccountStatus.CONNECTED,
                    ))
                    extensionSources.forget(outcome.extensionId)
                    ExtensionStreamResolver.clearCache()
                    messenger.info("Signed in to ${outcome.providerName}.", longLength = true)
                }
                is AccountSignInOutcome.Failure -> {
                    outcome.extensionId?.let { extensionId ->
                        val provider = outcome.providerName ?: sourceAccounts[extensionId]?.providerName
                        if (provider != null) {
                            sourceAccounts = sourceAccounts + (extensionId to SourceAccountUi(
                                providerName = provider,
                                status = SourceAccountStatus.ERROR,
                                message = outcome.message,
                            ))
                        }
                    }
                    messenger.info(outcome.message, longLength = true)
                }
            }
        }
    }

    private fun saveSourceSettings(extensionId: String, values: Map<String, String>) {
        activityScope.launch {
            settingsStore.save(
                relaySettings.copy(sourceSettings = relaySettings.sourceSettings + (extensionId to values)),
            )
        }
    }

    private fun enabledSourceEntries(extensionId: String? = null) = relaySettings.installedExtensions
        .asSequence()
        .filter { it.enabled && it.kind == dev.relay.music.extension.ExtensionKind.SOURCE }
        .filter { extensionId == null || it.extensionId == extensionId }
        .mapNotNull { installed ->
            installed.resolvedCatalogEntry(repositoryCatalogs[installed.repositoryId].orEmpty())
                ?.let { entry -> installed to entry }
        }
        .toList()

    private fun exportBackup() {
        chooseBackupSections("Create backup", RelayBackupSection.all) { sections ->
            exportBackup(sections)
        }
    }

    private fun exportBackup(sections: Set<RelayBackupSection>) {
        val rootUri = relaySettings.storageRootUri?.toUri()
        if (rootUri == null) {
            pendingBackupSections = sections
            backupExportLauncher.launch("relay-${System.currentTimeMillis()}.relaybackup")
            return
        }
        backupRestore.exportToStorage(rootUri, sections)
    }

    private fun chooseBackupSections(
        title: String,
        available: Set<RelayBackupSection>,
        text: String = "Choose what goes in.",
        yes: String = "CONTINUE",
        no: String = "CANCEL",
        onSelected: (Set<RelayBackupSection>) -> Unit,
    ) {
        val ordered = RelayBackupSection.entries.filter(available::contains)
        relayMessages.ask(
            RelayQuestion(title, text, yes = yes, no = no, choices = ordered.map { it.displayName }) { ticked ->
                onSelected(ticked.mapTo(mutableSetOf(), ordered::get))
            },
        )
    }

    private fun chooseRestoreSections(
        contents: RelayBackupContents,
        title: String = "Restore backup",
        text: String = "Choose what to bring back.",
        yes: String = "CONTINUE",
        no: String = "CANCEL",
    ) {
        chooseBackupSections(title, contents.sections, text, yes, no) { selected ->
            activityScope.launch {
                backupRestore.buildRestorePlan(contents, selected, ::isPackageInstalled)
                    .fold(
                        onSuccess = ::showRestorePlan,
                        onFailure = { messenger.info("Backup restore plan is invalid.", longLength = true) },
                    )
            }
        }
    }

    private fun showRestorePlan(plan: RelayRestorePlan) {
        val report = buildList {
            add("Selected: ${plan.selectedSections.sortedBy { it.ordinal }.joinToString { it.displayName }}")
            if (plan.missingRepositories.isNotEmpty()) {
                add("Missing repositories: ${plan.missingRepositories.joinToString()}")
            }
            if (plan.missingPlugins.isNotEmpty()) add("Packages to reinstall: ${plan.missingPlugins.joinToString()}")
            if (plan.trackersRequiringReconnect.isNotEmpty()) {
                add("Reconnect after restore: ${plan.trackersRequiringReconnect.joinToString()}")
                add("The current Last.fm session will be cleared.")
            }
            addAll(plan.warnings)
            add("Existing data in the selected sections will be replaced after a safety backup is created.")
        }.joinToString("\n\n")
        relayMessages.ask(RelayQuestion("Review restore", report, yes = "RESTORE") { performRestore(plan) })
    }

    private fun performRestore(plan: RelayRestorePlan) {
        backupRestore.performRestore(plan)
    }

    @Suppress("DEPRECATION")
    private fun isPackageInstalled(packageName: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            packageManager.getPackageInfo(packageName, 0)
        }
    }.isSuccess

    private fun exportSync() {
        val rootUri = relaySettings.storageRootUri?.toUri()
        if (rootUri == null) {
            syncExportLauncher.launch("relay-${System.currentTimeMillis()}.relaysync")
            return
        }
        backupRestore.exportSyncToStorage(rootUri)
    }

    private fun dismissSyncConflict(id: String) {
        activityScope.launch(Dispatchers.IO) { userLibraryDao.deleteSyncConflict(id) }
    }

    private fun useReceivedSyncConflict(id: String) {
        activityScope.launch {
            val applied = withContext(Dispatchers.IO) { userLibraryDao.resolveSyncConflict(id, useReceived = true) }
            messenger.info(if (applied) "Received value applied." else "Could not apply the received value.", longLength = true)
        }
    }

    private fun hostLanSync() {
        if (lanSync.active) return
        if (relaySettings.storageRootUri == null) {
            lanSync = LanSyncUiState(message = "Choose a Relay storage folder before starting LAN sync.")
            return
        }
        activityScope.launch {
            val server = withContext(Dispatchers.IO) { ServerSocket(0) }
            lanSyncServer = server
            lanSync = LanSyncUiState(message = "Waiting for a device…", hostAddress = "${localLanAddress()}:${server.localPort}", active = true, preparedMusicBytes = lanMusicArchive?.length(), warning = lanSessionWarning())
            val link = LanPairingLink(LanPairingLink.Mode.SYNC, localLanAddress(), server.localPort)
            lanAdvertiser.register(link.mode, server.localPort, "Relay ${android.os.Build.MODEL}".trim())
            lanPairingQr = generateLanQr(link.encode())
            runLanSync { identity, archive, incoming ->
                LanSyncTransport.hostOnce(
                    server, identity, identity.peers(), ::awaitLanConfirmation, archive, incoming,
                    lanMusicArchive, cacheDir, { file -> importLanMusic(file) },
                    onConnected = { lanSyncConnection = it },
                )
            }
            lanAdvertiser.unregister()
            lanPairingQr = null
        }
    }

    private fun joinLanSync(value: String) {
        val host = value.substringBeforeLast(':').trim()
        val port = value.substringAfterLast(':', "").toIntOrNull()?.takeIf { it in 1..65535 }
            ?: run { lanSync = LanSyncUiState(message = "Enter HOST:PORT, for example 192.168.1.12:38400."); return }
        if (host.isBlank()) { lanSync = LanSyncUiState(message = "Enter HOST:PORT, for example 192.168.1.12:38400."); return }
        if (relaySettings.storageRootUri == null) {
            lanSync = LanSyncUiState(message = "Choose a Relay storage folder before starting LAN sync.")
            return
        }
        activityScope.launch {
            lanSync = LanSyncUiState(message = "Connecting…", active = true, preparedMusicBytes = lanMusicArchive?.length(), warning = lanSessionWarning())
            runLanSync { identity, archive, incoming ->
                LanSyncTransport.clientOnce(
                    host, port, identity, identity.peers(), ::awaitLanConfirmation, archive, incoming,
                    lanMusicArchive, cacheDir, { file -> importLanMusic(file) },
                    onConnected = { lanSyncConnection = it },
                )
            }
        }
    }

    private suspend fun runLanSync(call: (LanSyncIdentityStore, ByteArray, (ByteArray) -> Unit) -> dev.relay.music.library.LanSyncPeer) {
        val result = runCatching {
            withContext(Dispatchers.IO) {
                val identity = LanSyncIdentityStore(this@MainActivity)
                val archive = ByteArrayOutputStream().use { RelaySyncArchive.write(it, userLibraryDao); it.toByteArray() }
                call(identity, archive) { data -> runBlocking { userLibraryDao.mergeSync(RelaySyncArchive.read(ByteArrayInputStream(data))) } }
                    .also(identity::savePeer)
            }
        }
        lanSync = LanSyncUiState(message = if (result.isSuccess) "LAN data sync complete." else "LAN sync failed or was cancelled.")
        lanSyncServer?.close()
        lanSyncServer = null
        lanSyncConnection = null
        if (result.isSuccess) refreshLibrary()
        if (result.isSuccess) refreshPairedDevices()
        lanMusicArchive?.delete()
        lanMusicArchive = null
    }

    private fun awaitLanConfirmation(peer: dev.relay.music.library.LanSyncPeer, code: String): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        runBlocking(Dispatchers.Main) { pendingLanConfirmation = deferred; lanSync = LanSyncUiState(pairingCode = code, peerFingerprint = peer.id, awaitingConfirmation = true, active = true) }
        return runBlocking { deferred.await() }
    }

    private fun confirmLanSync(accepted: Boolean) {
        pendingLanConfirmation?.complete(accepted)
        pendingLanConfirmation = null
        if (!accepted) cancelLanSync() else lanSync = LanSyncUiState(message = "Pairing confirmed. Syncing…", active = true)
    }

    private fun cancelLanSync() {
        pendingLanConfirmation?.complete(false)
        pendingLanConfirmation = null
        lanSyncConnection?.close()
        lanSyncConnection = null
        lanSyncServer?.close()
        lanSyncServer = null
        lanAdvertiser.unregister()
        lanPairingQr = null
        lanSync = LanSyncUiState(message = "LAN sync cancelled.")
    }

    private fun toggleLanDiscovery(mode: LanPairingLink.Mode) {
        if (discoveringLanMode == mode) {
            discoveringLanMode = null
            discoveredLanHosts = emptyList()
            lanBrowser.stop()
        } else {
            discoveringLanMode = mode
            discoveredLanHosts = emptyList()
            lanBrowser.start(mode)
        }
    }

    private fun joinDiscovered(host: DiscoveredLanHost) {
        val active = discoveringLanMode
        if (active != null) toggleLanDiscovery(active)
        val link = host.toLink()
        when (link.mode) {
            LanPairingLink.Mode.SYNC -> joinLanSync(link.address())
            LanPairingLink.Mode.PLAY -> joinPlayTogether(link.address())
        }
    }

    private fun scanPairingLink() {
        pairingScanLauncher.launch(
            ScanOptions().apply {
                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                setPrompt("Point at the other device's Relay pairing code")
                setBeepEnabled(false)
                setOrientationLocked(false)
            },
        )
    }

    private fun refreshPairedDevices() {
        pairedDevices = LanSyncIdentityStore(this).peers().map { PairedDeviceUi(it.id, it.name) }
    }

    private fun unpairDevice(id: String) {
        LanSyncIdentityStore(this).removePeer(id)
        refreshPairedDevices()
    }

    private fun hostPlayTogether() {
        if (playTogetherRunning) return
        if (!playerEngine.state.value.isPlaying || playerEngine.state.value.currentTrack == null) {
            playTogether = PlayTogetherUiState(message = "Start playback before hosting Play Together.")
            return
        }
        playTogetherRunning = true
        activityScope.launch {
            val server = withContext(Dispatchers.IO) { ServerSocket(0) }
            playTogetherServer = server
            playTogether = PlayTogetherUiState(message = "Waiting for a device…", hostAddress = "${localLanAddress()}:${server.localPort}", active = true)
            val link = LanPairingLink(LanPairingLink.Mode.PLAY, localLanAddress(), server.localPort)
            lanAdvertiser.register(link.mode, server.localPort, "Relay ${android.os.Build.MODEL}".trim())
            lanPairingQr = generateLanQr(link.encode())
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val identity = LanSyncIdentityStore(this@MainActivity)
                    LanPlayTogetherTransport.host(
                        server, identity, identity.peers(), ::awaitPlayTogetherConfirmation,
                        active = { playTogetherRunning }, command = ::currentPlayTogetherCommand,
                        onConnected = { playTogetherConnection = it },
                    ).also(identity::savePeer)
                }
            }
            playTogetherConnection = null
            playTogetherServer = null
            playTogetherRunning = false
            if (result.isSuccess) refreshPairedDevices()
            playTogether = PlayTogetherUiState(message = if (result.isSuccess) "Play Together ended." else "Play Together ended or could not connect.")
        }
    }

    private fun joinPlayTogether(value: String) {
        if (playTogetherRunning) return
        val host = value.substringBeforeLast(':').trim()
        val port = value.substringAfterLast(':', "").toIntOrNull()?.takeIf { it in 1..65535 }
            ?: run { playTogether = PlayTogetherUiState(message = "Enter HOST:PORT, for example 192.168.1.12:38400."); return }
        if (host.isBlank()) { playTogether = PlayTogetherUiState(message = "Enter HOST:PORT, for example 192.168.1.12:38400."); return }
        playTogetherRunning = true
        activityScope.launch {
            playTogether = PlayTogetherUiState(message = "Connecting…", active = true)
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val identity = LanSyncIdentityStore(this@MainActivity)
                    LanPlayTogetherTransport.client(
                        host, port, identity, identity.peers(), ::awaitPlayTogetherConfirmation,
                        active = { playTogetherRunning },
                        onCommand = { command, leaderMinusLocal ->
                            val resolved = resolvePlayTogetherTrack(command)
                            val applied = runBlocking(Dispatchers.Main) {
                                playTogetherCoordinator.apply(command, leaderMinusLocal, resolved)
                            }
                            runBlocking(Dispatchers.Main) {
                                playTogether = when (applied) {
                                    PlayTogetherApplyResult.Unavailable -> PlayTogetherUiState(message = "The leader's track is unavailable on this device.", active = true)
                                    is PlayTogetherApplyResult.Applied -> PlayTogetherUiState(
                                        message = if (applied.needsVisibleResync) "Resynced to leader." else "Playing with leader.",
                                        active = true,
                                        driftMs = applied.driftMs,
                                    )
                                    is PlayTogetherApplyResult.ResyncRequired -> {
                                        pendingPlayTogetherResync = PendingPlayTogetherResync(command, leaderMinusLocal, resolved)
                                        PlayTogetherUiState(
                                            message = "Leader is ${applied.driftMs}ms away. Resync when ready.",
                                            active = true,
                                            driftMs = applied.driftMs,
                                            resyncRequired = true,
                                        )
                                    }
                                }
                            }
                        },
                        onConnected = { playTogetherConnection = it },
                    ).also(identity::savePeer)
                }
            }
            playTogetherCoordinator.leave()
            playTogetherConnection = null
            playTogetherRunning = false
            if (result.isSuccess) refreshPairedDevices()
            playTogether = PlayTogetherUiState(message = if (result.isSuccess) "Play Together ended." else "Play Together ended or could not connect.")
        }
    }

    private fun currentPlayTogetherCommand(): PlayTogetherCommand? {
        val state = playerEngine.state.value
        val track = state.currentTrack ?: return null
        return PlayTogetherCommand(
            sourceId = track.sourceId,
            trackId = track.id,
            contentDigest = runCatching { trackContentDigests.digest(track) }.getOrNull(),
            queueIndex = state.currentIndex,
            leaderPositionMs = state.positionMs,
            targetLeaderElapsedMs = SystemClock.elapsedRealtime() + 2_000,
            playing = state.isPlaying,
        )
    }

    private fun resolvePlayTogetherTrack(command: PlayTogetherCommand): Track? =
        tracks.firstOrNull { it.sourceId == command.sourceId && it.id == command.trackId }
            ?: command.contentDigest?.let { trackContentDigests.find(tracks, it) }

    private fun awaitPlayTogetherConfirmation(peer: dev.relay.music.library.LanSyncPeer, code: String): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        runBlocking(Dispatchers.Main) {
            pendingPlayTogetherConfirmation = deferred
            playTogether = PlayTogetherUiState(pairingCode = code, peerFingerprint = peer.id, awaitingConfirmation = true, active = true)
        }
        return runBlocking { deferred.await() }
    }

    private fun confirmPlayTogether(accepted: Boolean) {
        pendingPlayTogetherConfirmation?.complete(accepted)
        pendingPlayTogetherConfirmation = null
        playTogether = PlayTogetherUiState(message = if (accepted) "Pairing confirmed. Connecting…" else "Play Together pairing cancelled.", active = accepted)
    }

    private fun leavePlayTogether() {
        playTogetherRunning = false
        playTogetherConnection?.close()
        playTogetherConnection = null
        playTogetherServer?.close()
        playTogetherServer = null
        lanAdvertiser.unregister()
        lanPairingQr = null
        playTogetherCoordinator.leave()
        pendingPlayTogetherResync = null
        playTogether = PlayTogetherUiState(message = "Play Together ended.")
    }

    private fun resyncPlayTogether() {
        val pending = pendingPlayTogetherResync ?: return
        val applied = playTogetherCoordinator.apply(pending.command, pending.leaderMinusLocalMs, pending.track, forceResync = true)
        pendingPlayTogetherResync = null
        playTogether = when (applied) {
            PlayTogetherApplyResult.Unavailable -> PlayTogetherUiState(message = "The leader's track is unavailable on this device.", active = true)
            is PlayTogetherApplyResult.Applied -> PlayTogetherUiState(message = "Resynced to leader.", active = true, driftMs = applied.driftMs)
            is PlayTogetherApplyResult.ResyncRequired -> PlayTogetherUiState(message = "Could not resync yet.", active = true, driftMs = applied.driftMs, resyncRequired = true)
        }
    }

    private fun startParty() {
        if (partyServer != null) return
        val address = partyAddress()
        if (address == null) {
            party = party.copy(message = "Connect to Wi-Fi or turn on your hotspot, then start the party.")
            return
        }
        val server = PartyServer(
            address,
            file = { name -> runCatching { assets.open(if (name == PartyServer.FONT) PARTY_FONT else name).use { it.readBytes() } }.getOrNull() },
            cover = { smallCover(this, it.artworkUri) },
            onQueueChanged = { runOnUiThread(::arrangeParty) },
            onSkip = { runOnUiThread { if (partyServer != null) playerEngine.skipNext() } },
        )
        partyServer = server
        party = party.copy(message = null)
        partyJob = activityScope.launch {
            val started = withContext(Dispatchers.IO) { runCatching { server.start() }.isSuccess }
            if (!started) {
                endParty()
                party = party.copy(message = "Could not start the party on this network.")
                return@launch
            }
            server.setRules(party.rules)
            party = party.copy(link = server.link, qr = generateLanQr("http://${server.link}"))
            launch { playerEngine.state.collect { server.follow(it) } }
            launch { snapshotFlow { tracks }.collect { server.setLibrary(it) } }
            while (true) {
                val guests = server.guestsHere()
                if (guests != party.guests) party = party.copy(guests = guests)
                delay(PARTY_LOOK_MS)
            }
        }
    }

    private fun endParty() {
        partyJob?.cancel()
        partyServer?.close()
        partyServer = null
        party = PartyUiState(rules = party.rules)
    }

    private fun changePartyRules(rules: PartyRules) {
        party = party.copy(rules = rules)
        partyServer?.setRules(rules)
        arrangeParty()
    }

    /** Puts what the guests added and voted for into the queue. The song that is playing goes on. */
    private fun arrangeParty() {
        val state = playerEngine.state.value
        val edit = partyServer?.arranged(state, ::playable) ?: return
        applyQueueEdit(edit, state.isPlaying || state.queue.isEmpty(), state.positionMs, keepPosition = true)
    }

    private fun localLanAddress(): String = Collections.list(NetworkInterface.getNetworkInterfaces())
        .flatMap { Collections.list(it.inetAddresses) }
        .firstOrNull { it.isSiteLocalAddress && !it.isLoopbackAddress }?.hostAddress ?: "LOCAL-IP"

    private fun lanSessionWarning(): String? = buildList {
        if (getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) add("Battery Saver can interrupt a large transfer.")
        if (getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true) add("The active network is marked metered.")
    }.takeIf { it.isNotEmpty() }?.joinToString(" ")

    private fun importLanMusic(file: File) {
        try {
            val root = relaySettings.storageRootUri?.toUri() ?: error("Relay storage folder is unavailable.")
            file.inputStream().use { RelayMusicTransferArchive.read(this, it, root) }
        } finally {
            file.delete()
        }
    }

    private fun createPlaylist(name: String) {
        val cleanName = name.trim().take(100)
        if (cleanName.isEmpty()) return
        activityScope.launch(Dispatchers.IO) {
            userLibraryDao.createPlaylist(
                dev.relay.music.library.PlaylistEntity(
                    name = cleanName,
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    private fun addToPlaylist(playlistId: Long, songs: List<Track>) {
        activityScope.launch {
            val added = withContext(Dispatchers.IO) { songs.count { userLibraryDao.appendToPlaylist(playlistId, it) } }
            if (playlistTracks.containsKey(playlistId)) reloadPlaylistTracks(playlistId)
            val playlistName = playlists.firstOrNull { it.id == playlistId }?.name ?: "playlist"
            messenger.info(
                when {
                    added == 0 -> "Already in $playlistName."
                    songs.size == 1 -> "Added to $playlistName."
                    added < songs.size -> "Added $added tracks to $playlistName. The others were already there."
                    else -> "Added $added tracks to $playlistName."
                },
            )
        }
    }

    private fun saveQueueAsPlaylist(name: String) {
        val cleanName = name.trim().take(100)
        val queue = playerEngine.state.value.queue
        if (cleanName.isEmpty() || queue.isEmpty()) return
        activityScope.launch {
            withContext(Dispatchers.IO) {
                val id = userLibraryDao.createPlaylist(
                    dev.relay.music.library.PlaylistEntity(name = cleanName, createdAtEpochMs = System.currentTimeMillis()),
                )
                userLibraryDao.replacePlaylistEntries(id, queue.distinctBy { it.key() })
            }
            messenger.info("Saved the queue as \"$cleanName\".", longLength = false)
        }
    }

    private fun createAndAddToPlaylist(name: String, songs: List<Track>) {
        val cleanName = name.trim().take(100)
        if (cleanName.isEmpty()) return
        activityScope.launch {
            val playlistId = withContext(Dispatchers.IO) {
                val id = userLibraryDao.createPlaylist(
                    dev.relay.music.library.PlaylistEntity(name = cleanName, createdAtEpochMs = System.currentTimeMillis()),
                )
                songs.forEach { userLibraryDao.appendToPlaylist(id, it) }
                id
            }
            if (playlistTracks.containsKey(playlistId)) reloadPlaylistTracks(playlistId)
            messenger.info("Created \"$cleanName\" and added ${if (songs.size == 1) "the track" else "${songs.size} tracks"}.", longLength = false)
        }
    }

    private fun openPlaylist(playlistId: Long) {
        activityScope.launch { reloadPlaylistTracks(playlistId) }
    }

    private suspend fun reloadPlaylistTracks(playlistId: Long) {
        val entries = withContext(Dispatchers.IO) { userLibraryDao.playlistEntries(playlistId) }
        val libraryByKey = tracks.associateBy { it.key() }
        playlistTracks = playlistTracks + (playlistId to entries.map { entry ->
            libraryByKey[entry.key()] ?: Track(
                id = entry.trackId,
                sourceId = entry.sourceId,
                // Extension tracks carry a placeholder the playback service resolves just in time;
                // a local file that is gone stays blank and is reported as unavailable.
                playbackUri = "",
                title = entry.title ?: entry.trackId,
                artist = entry.artist ?: "Unknown artist",
                album = entry.album,
                durationMs = entry.durationMs,
                artworkUri = entry.artworkUri,
            ).let { track ->
                track.copy(
                    playbackUri = offlineDownloadUris[track.key()] ?: track.extensionStreamPlaceholder().orEmpty(),
                )
            }
        })
    }

    private fun playPlaylist(playlistId: Long, startIndex: Int) {
        activityScope.launch {
            if (playlistTracks[playlistId] == null) reloadPlaylistTracks(playlistId)
            val entries = playlistTracks[playlistId].orEmpty()
            val playable = mutableListOf<Track>()
            var startAt = 0
            entries.forEachIndexed { index, track ->
                if (track.playbackUri.isNotBlank()) {
                    if (index <= startIndex) startAt = playable.size
                    playable += track
                }
            }
            if (playable.isEmpty()) {
                messenger.info("None of this playlist's tracks are available.", longLength = true)
                return@launch
            }
            if (playable.size < entries.size) {
                messenger.info("${entries.size - playable.size} tracks are missing from storage and were skipped.", longLength = true)
            }
            startQueue(playable, startAt)
        }
    }

    private fun removeQueueIndex(index: Int) {
        val state = playerEngine.state.value
        val edit = removeFromQueue(state.queue, state.currentIndex, index) ?: return
        applyQueueEdit(edit, state.isPlaying, state.positionMs, keepPosition = index != state.currentIndex)
    }

    private fun moveQueueIndex(from: Int, to: Int) {
        val state = playerEngine.state.value
        val edit = moveInQueue(state.queue, state.currentIndex, from, to) ?: return
        applyQueueEdit(edit, state.isPlaying, state.positionMs, keepPosition = true)
    }

    private fun insertInQueue(songs: List<Track>, at: Int) {
        val state = playerEngine.state.value
        applyQueueEdit(insertInQueue(state.queue, state.currentIndex, at, songs), state.isPlaying, state.positionMs, keepPosition = true)
    }

    /** Puts back a queue that was cleared. Songs added since then come after it. */
    private fun restoreQueue(songs: List<Track>, index: Int, positionMs: Long, playing: Boolean) =
        playerEngine.setQueue(songs + playerEngine.state.value.queue, index.coerceAtLeast(0), playWhenReady = playing, startPositionMs = positionMs)

    private fun playNext(songs: List<Track>) {
        val queueable = queueableTracks(songs) ?: return
        val state = playerEngine.state.value
        val edit = playNextInQueue(state.queue, state.currentIndex, queueable)
        applyQueueEdit(edit, state.isPlaying || state.queue.isEmpty(), state.positionMs, keepPosition = true)
        messenger.info("Playing next.", longLength = false)
    }

    private fun enqueue(songs: List<Track>) {
        val queueable = queueableTracks(songs) ?: return
        val state = playerEngine.state.value
        val edit = appendToQueue(state.queue, state.currentIndex, queueable)
        applyQueueEdit(edit, state.isPlaying || state.queue.isEmpty(), state.positionMs, keepPosition = true)
        messenger.info("Added to queue.", longLength = false)
    }

    private fun playable(track: Track): Track? =
        (offlineDownloadUris[track.key()] ?: track.playbackUri.ifBlank { track.extensionStreamPlaceholder() })?.let { track.copy(playbackUri = it) }

    /** Extension tracks without an eager stream URL queue as a placeholder the service resolves. */
    private fun queueableTracks(songs: List<Track>): List<Track>? {
        val playable = songs.mapNotNull(::playable)
        if (playable.isEmpty()) messenger.info("This track has no playable source.", longLength = true)
        return playable.ifEmpty { null }
    }

    // ponytail: queue edits rebuild the whole queue; Media3 moveMediaItem/removeMediaItem is the
    // upgrade path if the brief re-prepare on edit becomes noticeable.
    private fun applyQueueEdit(edit: QueueEdit, playWhenReady: Boolean, positionMs: Long, keepPosition: Boolean) {
        if (edit.restartsPlayback) {
            playerEngine.setQueue(emptyList(), 0)
            return
        }
        playerEngine.setQueue(
            edit.queue,
            edit.currentIndex,
            playWhenReady = playWhenReady,
            startPositionMs = if (keepPosition) positionMs else 0,
        )
    }

    /** Starts a list the person chose. Every such start goes through here so shuffle always applies. */
    private fun startQueue(list: List<Track>, index: Int) {
        startedOrder = list
        val start = queueToStart(list, index, playerEngine.state.value.shuffleEnabled, relaySettings.activeShuffleProfile())
        playerEngine.setQueue(start.queue, start.currentIndex)
    }

    private fun setShuffleEnabled(enabled: Boolean) {
        val state = playerEngine.state.value
        if (state.shuffleEnabled == enabled) return
        playerEngine.setShuffleEnabled(enabled)
        if (state.queue.size < 2) return
        if (enabled) {
            startedOrder = state.queue
            shuffleQueue()
        } else {
            applyQueueEdit(
                unshuffledQueue(state.queue, state.currentIndex, startedOrder),
                state.isPlaying,
                state.positionMs,
                keepPosition = true,
            )
        }
    }

    private fun shuffleQueue() {
        val state = playerEngine.state.value
        val fromLibrary = state.queue.isEmpty()
        val queue = if (fromLibrary) tracks else state.queue
        if (queue.size < 2) return
        val currentIndex = if (fromLibrary) -1 else state.currentIndex
        val shuffled = shuffledQueue(queue, currentIndex, relaySettings.activeShuffleProfile())
        if (fromLibrary || !state.shuffleEnabled) startedOrder = queue
        playerEngine.setShuffleEnabled(true)
        playerEngine.setQueue(
            shuffled,
            startIndex = 0,
            playWhenReady = fromLibrary || state.isPlaying,
            startPositionMs = if (currentIndex >= 0) state.positionMs else 0,
        )
    }

    private fun applyThemePackId(themePackId: String?) {
        activityScope.launch { settingsStore.save(relaySettings.copy(activeThemePackId = themePackId)) }
    }

    private fun removeThemePack(themePackId: String) {
        if (dev.relay.music.extension.isBuiltInThemePack(themePackId)) return
        activityScope.launch {
            themeAssets.removeAll(themePackId)
            settingsStore.save(
                relaySettings.withoutThemePack(themePackId),
            )
        }
    }

    private fun launchDiagnosticsExport() {
        diagnosticsExportLauncher.launch("relay-diagnostics-${'$'}{System.currentTimeMillis()}.txt")
    }

    private fun launchThemeBackgroundImport(packId: String) {
        if (dev.relay.music.extension.isBuiltInThemePack(packId)) return
        pendingBackgroundPackId = packId
        themeAssetLauncher.launch(arrayOf("image/jpeg", "image/png", "image/webp"))
    }

    private fun pickShuffleSeed(profileId: String?) {
        pendingShuffleProfileId = profileId
        shuffleSeedLauncher.launch(arrayOf("image/*"))
    }

    private fun java.io.InputStream.readBounded(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) return output.toByteArray()
            require(output.size() + count <= limit) { "Image is larger than Relay's seed limit." }
            output.write(buffer, 0, count)
        }
    }

    private fun updatePlaylistEntries(playlistId: Long, transform: (MutableList<Track>) -> Unit) {
        val current = playlistTracks[playlistId]?.toMutableList() ?: return
        runCatching { transform(current) }.getOrElse { return }
        playlistTracks = playlistTracks + (playlistId to current.toList())
        activityScope.launch(Dispatchers.IO) { userLibraryDao.replacePlaylistEntries(playlistId, current) }
    }

    private fun movePlaylistEntry(playlistId: Long, from: Int, to: Int) {
        updatePlaylistEntries(playlistId) { entries ->
            require(from in entries.indices && to in entries.indices)
            entries.add(to, entries.removeAt(from))
        }
    }

    private fun renamePlaylist(playlistId: Long, name: String) {
        val cleanName = name.trim().take(100)
        if (cleanName.isEmpty()) return
        activityScope.launch(Dispatchers.IO) { userLibraryDao.renamePlaylist(playlistId, cleanName) }
    }

    private fun deletePlaylist(playlistId: Long) {
        playlistTracks = playlistTracks - playlistId
        activityScope.launch(Dispatchers.IO) { userLibraryDao.deletePlaylist(playlistId) }
    }

    private fun PlaylistEntryEntity.key(): String = "$sourceId\u0000$trackId"

    private fun saveMetadataOverride(track: Track, edits: MetadataOverride) =
        changeDetails(listOf(track), "Changed the details of ${track.title}") {
            metadataRepair.saveOverride(track, savedDetails(track).withEdits(edits)).artworkError
        }

    private fun applyDetails(choices: List<DetailChoice>) {
        val byKey = choices.associateBy { it.track.key() }
        val what = choices.singleOrNull()?.track?.title ?: "${choices.size} songs"
        changeDetails(choices.map { it.track }, "Changed the details of $what") { track ->
            val choice = byKey.getValue(track.key())
            val edits = savedDetails(track).withMatch(choice.match, choice.fields)
            metadataRepair.saveOverride(track, edits).artworkError.also {
                metadataFinds[track.key()]?.let { find -> metadataFinds = metadataFinds + (track.key() to find.copy(saved = true)) }
            }
        }
    }

    private suspend fun savedDetails(track: Track): MetadataOverride =
        metadataRepair.saved(track)?.asOverride() ?: MetadataOverride()

    private class DetailsUndo(val text: String, val before: List<Pair<Track, MetadataOverrideEntity?>>)

    /** Every change of details goes through here, so each one can be taken back. */
    private fun changeDetails(songs: List<Track>, text: String, change: suspend (Track) -> Throwable?) {
        activityScope.launch {
            val before = songs.map { it to metadataRepair.saved(it) }
            // Set first, because it also keeps the old covers from being cleaned up.
            val undo = DetailsUndo(text, before)
            detailsUndo = undo
            val coverErrors = songs.mapNotNull { change(it) }
            metadataIgnoredTrackKeys = metadataIgnoredTrackKeys - songs.mapTo(hashSetOf()) { it.key() }
            refreshLibrary()
            if (coverErrors.isNotEmpty()) {
                val covers = if (songs.size == 1) "the cover" else "${coverErrors.size} covers"
                messenger.info("Saved, but $covers couldn't be fetched.", longLength = true)
            }
            delay(UNDO_SHOWN_MS)
            if (detailsUndo === undo) detailsUndo = null
        }
    }

    private fun undoDetails() {
        val undo = detailsUndo ?: return
        detailsUndo = null
        activityScope.launch {
            undo.before.forEach { (track, entry) -> metadataRepair.restore(track, entry) }
            refreshLibrary()
        }
    }

    /** Collects what the files of [songs] lack: first what Relay knows, then the source, then MusicBrainz. */
    private fun findSongFixes(songs: List<Track>) = findEach(songs) { song ->
        val known = tracks.firstOrNull { it.key() == song.key() } ?: song
        var match = known.copy(title = known.title.takeUnless { it == song.title } ?: song.title.takeUnless { it == fileNameOf(song.id) } ?: titleInFileName(song.id)).asKnownMatch()
        if (!match.isWhole) {
            val download = withContext(Dispatchers.IO) { DownloadDetails(userLibraryDao.offlineDownloadList()).downloadOf(song) }
            download?.let { downloadsController.askSourceAgain(it) }?.asKnownMatch()?.let { match = match.filledFrom(it) }
        }
        if (match.isWhole) {
            metadataFinds = metadataFinds + (song.key() to MetadataFind(matches = listOf(match), sure = true))
            return@findEach null
        }
        val problem = findDetails(song, match.title, match.artist, refresh = false)
        // What is known already is worth writing, even when nothing else turns up.
        if (metadataFinds[song.key()]?.matches.isNullOrEmpty() && song.changesFrom(match).isNotEmpty()) {
            metadataFinds = metadataFinds + (song.key() to MetadataFind(matches = listOf(match), sure = true))
        }
        problem
    }

    /** Writes the chosen details into the song files. Relay keeps them too, for files that can't hold any. */
    private fun fixSongs(choices: List<DetailChoice>) {
        if (songFixProgress != null || choices.isEmpty()) return
        songFixProgress = "WRITING"
        activityScope.launch {
            val reasons = mutableListOf<String>()
            var fixed = 0
            try {
                choices.forEachIndexed { index, choice ->
                    songFixProgress = "WRITING ${index + 1} OF ${choices.size}"
                    val song = choice.track
                    // The player holds the file of this song and the next one open.
                    val player = playerEngine.state.value
                    if ((player.currentIndex..player.currentIndex + 1).any { player.queue.getOrNull(it)?.playbackUri == song.playbackUri }) {
                        reasons += "it is playing now or next. Fix it again later"
                        return@forEachIndexed
                    }
                    metadataRepair.saveOverride(song, savedDetails(song).withMatch(choice.match, choice.fields))
                    val details = song.withMetadataOverride(savedDetails(song))
                        .let { it.copy(releaseDate = it.releaseDate ?: choice.match.releaseDate) }
                    when (val result = SongFiles.write(this@MainActivity, song.id, details)) {
                        is RewriteResult.Written -> fixed++
                        is RewriteResult.Unchanged -> {
                            reasons += result.reason
                            unfixableSongs += song.id
                        }
                    }
                }
                messenger.info(songFixSummary(fixed, reasons), longLength = true)
            } finally {
                songFixProgress = null
                refreshLibrary()
            }
        }
    }

    private fun findDetails(songs: List<Track>) = findEach(songs) { findDetails(it, it.title, it.artist, refresh = false) }

    private fun findEach(songs: List<Track>, find: suspend (Track) -> String?) {
        metadataFinds = metadataFinds + songs.associate { it.key() to MetadataFind(searching = true) }
        findJobs += activityScope.launch {
            var failuresInARow = 0
            songs.forEachIndexed { index, track ->
                val problem = find(track)
                failuresInARow = if (problem == null) 0 else failuresInARow + 1
                // Three in a row means the service or the connection is down, not the song.
                if (failuresInARow == 3) {
                    metadataFinds = metadataFinds + songs.drop(index + 1).associate { it.key() to MetadataFind(problem = problem) }
                    return@launch
                }
            }
        }
    }

    /** Looks one song up and answers why it couldn't, or null when the search went through. */
    private suspend fun findDetails(track: Track, title: String, artist: String, refresh: Boolean): String? {
        metadataFinds = metadataFinds + (track.key() to MetadataFind(searching = true))
        val edited = originalTracks[track.key()]?.let { savedDetails(track).editedFields(it) }.orEmpty()
        val find = when (val outcome = metadataRepair.search(track, title, artist, refresh) {
            metadataFinds = metadataFinds + (track.key() to MetadataFind(searching = true, busy = true))
        }) {
            is MetadataRepairCoordinator.SearchOutcome.Candidates ->
                MetadataFind(matches = outcome.candidates, sure = outcome.songIsSure, edited = edited)
            is MetadataRepairCoordinator.SearchOutcome.Failure -> MetadataFind(problem = outcome.message, edited = edited)
        }
        metadataFinds = metadataFinds + (track.key() to find)
        return find.problem
    }

    private fun stopFindingDetails() {
        findJobs.forEach(Job::cancel)
        findJobs.clear()
        metadataFinds = emptyMap()
    }

    /** Starts the bulk metadata run, or stops it when it is already running. */
    private fun fillMetadata() {
        if (metadataFillJob?.isActive == true) {
            metadataFillJob?.cancel()
            return
        }
        metadataFillJob = activityScope.launch {
            try {
                val incomplete = tracks.filter {
                    it.metadataHealth() == MetadataHealth.NEEDS_REVIEW && it.key() !in metadataIgnoredTrackKeys
                }
                val result = metadataRepair.fillGaps(incomplete, tracks) { metadataFillProgress = it }
                messenger.info(result.summary(), longLength = true)
            } finally {
                metadataFillProgress = null
                refreshLibrary()
            }
        }
    }

    private fun findArtistPicture(key: String) {
        if (key in artistPictures) return
        activityScope.launch {
            withContext(Dispatchers.IO) { artistPictureFinder.find(key) }?.let { artistPictures = artistPictures + (key to it) }
        }
    }

    /** What the song's own file says comes first; MusicBrainz is asked for the rest once it is known which song it is. */
    private fun findSongInfo(track: Track) {
        val known = songInfo[track.id]
        val recording = track.musicBrainzId
        if (known != null && (known.looking || known.lookedUp || recording == null)) return
        activityScope.launch {
            val inFile = known ?: withContext(Dispatchers.IO) {
                val uri = Uri.parse(track.playbackUri)
                if (uri.scheme != "content" && uri.scheme != "file") return@withContext SongInfo()
                runCatching { contentResolver.openInputStream(uri)?.source()?.buffer()?.use(::songFileInfo) }.getOrNull() ?: SongInfo()
            }
            songInfo = songInfo + (track.id to inFile.copy(looking = recording != null))
            if (recording == null) return@launch
            val found = try {
                withContext(Dispatchers.IO) { musicBrainzApi.credits(recording) }.orEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Offline or refused: the next time the page is opened asks again.
                emptyList()
            }
            songInfo = songInfo + (track.id to inFile.with(found))
        }
    }

    private fun ignoreMetadataReview(track: Track) {
        activityScope.launch {
            metadataRepair.suppressReview(track)
            metadataIgnoredTrackKeys = metadataIgnoredTrackKeys + track.key()
        }
    }

    private fun saveProfileName(name: String) {
        val displayName = name.trim().take(64)
        if (displayName.isBlank()) return
        activityScope.launch(Dispatchers.IO) {
            userLibraryDao.ensureLocalProfile("Relay", System.currentTimeMillis())
            userLibraryDao.localProfile()?.let { userLibraryDao.saveLocalProfile(it.copy(displayName = displayName)) }
        }
    }

    private fun importLyricsFrom(uri: Uri) {
        val track = playerEngine.state.value.currentTrack ?: run {
            messenger.info("Play a track before importing lyrics.", longLength = false)
            return
        }
        activityScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use {
                        it.readBounded(THEME_PACK_MAX_BYTES).toString(Charsets.UTF_8)
                    } ?: error("Could not read the selected lyrics file.")
                }
            }
            result.fold(
                onSuccess = { content ->
                    lyricsController.save(track, content.trim())
                    messenger.info("Lyrics imported for ${track.title}.", longLength = false)
                },
                onFailure = {
                    messenger.info("Could not import the lyrics file.", longLength = true)
                },
            )
        }
    }

    private fun launchLyricsExport() {
        val track = playerEngine.state.value.currentTrack
        if (track == null || lyricsController.text.isNullOrBlank()) {
            messenger.info("No lyrics to export.", longLength = false)
            return
        }
        val base = "${track.artist}-${track.title}"
            .map { c -> if (c.isLetterOrDigit() || c in " -_") c else '_' }
            .joinToString("")
            .trim()
            .ifEmpty { "lyrics" }
        lyricsExportLauncher.launch(base.take(96) + ".lrc")
    }

    private fun exportLyricsTo(uri: Uri) {
        val content = lyricsController.text ?: return
        activityScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                        ?: error("Could not open the selected file.")
                }
            }
            messenger.info(if (result.isSuccess) "Lyrics exported." else "Could not export lyrics.", longLength = true)
        }
    }

    private fun removeAlbumChart(id: String) {
        activityScope.launch(Dispatchers.IO) { userLibraryDao.deleteAlbumChartSpec(id) }
    }

    /** Opens Android's share menu with a picture, which stays in Relay's cache for the app that gets it. */
    private fun sharePicture(name: String, jpeg: ByteArray) {
        activityScope.launch {
            runCatching {
                val uri = withContext(Dispatchers.IO) {
                    val file = File(File(cacheDir, "chart-exports").also { it.mkdirs() }, name)
                    file.writeBytes(jpeg)
                    FileProvider.getUriForFile(this@MainActivity, "$packageName.fileprovider", file)
                }
                val share = Intent(Intent.ACTION_SEND)
                    .setType("image/jpeg")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                // The clip lets the share menu itself show the picture.
                share.clipData = android.content.ClipData.newRawUri(null, uri)
                startActivity(Intent.createChooser(share, null))
            }.onFailure { messenger.info("The picture couldn't be shared.", longLength = true) }
        }
    }

    private fun debugScrobble() {
        startService(Intent(this, PlaybackService::class.java).setAction(PlaybackService.ACTION_DEBUG_SCROBBLE))
        messenger.info("Debug scrobble requested.", longLength = false)
    }

    private fun FavoriteTrackEntity.key(): String = "$sourceId\u0000$trackId"
    private fun TrackFlagsEntity.key(): String = "$sourceId\u0000$trackId"

    private fun Track.key(): String = "${sourceId}\u0000$id"

    companion object {
        private const val LONGEST_HOLD_MS = 1_000L
        /** Set by the widget: opens now playing. */
        internal const val EXTRA_OPEN_PLAYER = "dev.relay.music.extra.OPEN_PLAYER"
        private const val ACTION_EXTENSION_INSTALL_STATUS = "dev.relay.music.EXTENSION_INSTALL_STATUS"
        private const val UNDO_SHOWN_MS = 10_000L
        private const val QUEUE_SAVE_INTERVAL_MS = 15_000L
        private const val PARTY_LOOK_MS = 2_000L
        private const val PARTY_FONT = "composeResources/relay.composeapp.generated.resources/font/inter_variable.ttf"
        }
}

internal fun RelaySettings.withRepositoryThemePack(
    repositoryId: String,
    entry: ExtensionCatalogEntry,
    pack: dev.relay.music.extension.ThemePack,
): RelaySettings {
    require(entry.kind == ExtensionKind.THEME_PACK && entry.id == pack.id && entry.validate() == null) {
        "Theme pack does not match its catalog entry."
    }
    require(installedExtensions.none {
        it.kind == ExtensionKind.THEME_PACK && it.extensionId == entry.id && it.repositoryId != repositoryId
    }) { "A theme pack with this ID is installed from another repository." }
    return copy(
        installedExtensions = installedExtensions.filterNot {
            it.repositoryId == repositoryId && it.extensionId == entry.id
        } + entry.asInstalled(repositoryId),
        themePacks = dev.relay.music.extension.mergedThemePacks(themePacks.filterNot { it.id == pack.id } + pack),
        activeThemePackId = pack.id,
    )
}

internal fun RelaySettings.withoutThemePack(themePackId: String): RelaySettings = copy(
    themePacks = themePacks.filterNot { it.id == themePackId },
    installedExtensions = installedExtensions.filterNot {
        it.kind == ExtensionKind.THEME_PACK && it.extensionId == themePackId
    },
    activeThemePackId = activeThemePackId.takeUnless { it == themePackId },
)
