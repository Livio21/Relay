package dev.relay.music

import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import dev.relay.music.model.OfflineDownload
import dev.relay.music.model.Track
import dev.relay.music.extension.RepositoryDescriptor
import dev.relay.music.extension.ExtensionCatalogEntry
import dev.relay.music.extension.ThemeBackground
import dev.relay.music.extension.repositoryDescriptorUrl
import dev.relay.music.extension.validate
import dev.relay.music.lastfm.LastFmConnectionState
import dev.relay.music.tracking.ListenBrainzState
import androidx.compose.ui.platform.LocalUriHandler
import dev.relay.music.playback.ShuffleGrouping
import dev.relay.music.playback.MissingShuffleValue
import dev.relay.music.playback.ShuffleProfile
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayType
import dev.relay.music.playback.newShuffleProfile
import dev.relay.music.haptics.HapticIntensity
import dev.relay.music.settings.RelaySettings
import dev.relay.music.sync.DiscoveredLanHost
import dev.relay.music.sync.LanPairingLink
import dev.relay.music.wallpaper.WallpaperArtworkFit
import dev.relay.music.wallpaper.ArtworkFilter
import dev.relay.music.wallpaper.WallpaperCanvasBackground
import dev.relay.music.wallpaper.WallpaperMoment
import dev.relay.music.wallpaper.WallpaperPageOffset
import dev.relay.music.wallpaper.WallpaperPicture
import dev.relay.music.wallpaper.WallpaperPreset
import dev.relay.music.wallpaper.WallpaperVisualizer
import dev.relay.music.wallpaper.activeVisualizer
import dev.relay.music.wallpaper.label
import dev.relay.music.wallpaper.withMetadataShown
import dev.relay.music.wallpaper.withSoundReactive
import dev.relay.music.wallpaper.withVisualizer
import dev.relay.music.settings.activeShuffleProfile
import dev.relay.music.settings.withActiveShuffleProfile
import dev.relay.music.settings.withActiveShuffleProfileId
import dev.relay.music.settings.BackupSchedule
import dev.relay.music.settings.AudioQuality
import dev.relay.music.settings.EqualizerPreset
import dev.relay.music.settings.equalizerPresetLevels
import dev.relay.music.settings.normalizedEqualizerBands
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.asThemeColor
import kotlinx.coroutines.launch

@Composable
internal fun SettingsScreen(
    settings: RelaySettings,
    onResumeQueueChange: (Boolean) -> Unit,
    onChooseStorageRoot: () -> Unit,
    onBackupExport: () -> Unit,
    onBackupImport: () -> Unit,
    onSyncExport: (() -> Unit)? = null,
    onSyncImport: (() -> Unit)? = null,
    syncConflicts: List<SyncConflictNotice> = emptyList(),
    onDismissSyncConflict: (String) -> Unit = {},
    onUseReceivedSyncConflict: (String) -> Unit = {},
    lanSync: LanSyncUiState = LanSyncUiState(),
    pairedDevices: List<PairedDeviceUi> = emptyList(),
    playTogether: PlayTogetherUiState = PlayTogetherUiState(),
    onStartLanSyncHost: () -> Unit = {},
    onJoinLanSync: (String) -> Unit = {},
    onConfirmLanSync: (Boolean) -> Unit = {},
    onCancelLanSync: () -> Unit = {},
    onUnpairDevice: (String) -> Unit = {},
    onSelectMusicTransfer: () -> Unit = {},
    onImportMusicTransfer: () -> Unit = {},
    onPrepareLanMusicTransfer: () -> Unit = {},
    onStartPlayTogetherHost: () -> Unit = {},
    onJoinPlayTogether: (String) -> Unit = {},
    onConfirmPlayTogether: (Boolean) -> Unit = {},
    onLeavePlayTogether: () -> Unit = {},
    onResyncPlayTogether: () -> Unit = {},
    onBackupScheduleChange: (BackupSchedule) -> Unit,
    onAutoBackupExpiryChange: (Int) -> Unit,
    connectionState: LastFmConnectionState,
    errorMessage: String?,
    onDebugScrobble: (() -> Unit)?,
    onLastFmAction: () -> Unit,
    listenBrainz: ListenBrainzState,
    onConnectListenBrainz: (String) -> Unit,
    onDisconnectListenBrainz: () -> Unit,
    onAddTrustedRepository: (RepositoryDescriptor) -> Unit,
    onImportRepository: (String) -> Unit,
    onRemoveTrustedRepository: (String) -> Unit,
    repositoryCatalogs: Map<String, List<ExtensionCatalogEntry>>,
    repositoryMessages: Map<String, String>,
    importedRepository: RepositoryDescriptor?,
    repositoryImportMessage: String?,
    repositoryImportVersion: Long,
    onRefreshRepository: (RepositoryDescriptor) -> Unit,
    onAudioSettingsChange: ((RelaySettings) -> Unit)?,
    onWallpaperSettingsChange: ((RelaySettings) -> Unit)? = null,
    offlineDownloads: List<OfflineDownload> = emptyList(),
    songsToFixCount: Int = 0,
    songFixProgress: String? = null,
    onFixSongDetails: () -> Unit = {},
    incompleteTrackCount: Int = 0,
    onReviewIncomplete: () -> Unit = {},
    metadataFillProgress: String? = null,
    onFillMetadata: (() -> Unit)? = null,
    onDeleteDownload: (String, String) -> Unit = { _, _ -> },
    onDeleteAllDownloads: () -> Unit = {},
    onDownloadLimitChange: (Int) -> Unit = {},
    onDownloadAutoCleanupChange: (Boolean) -> Unit = {},
    onEvictExceededDownloads: () -> Unit = {},
    onPickShuffleSeed: ((String) -> Unit)? = null,
    onImportThemePack: (() -> Unit)? = null,
    onApplyThemePack: (String?) -> Unit = {},
    onRemoveThemePack: (String) -> Unit = {},
    onImportThemeBackground: ((String) -> Unit)? = null,
    onExportDiagnostics: (() -> Unit)? = null,
    onEditComposition: (() -> Unit)? = null,
    wallpaperMoment: WallpaperMoment = WallpaperMoment(null, "", { 0f }),
    qrImage: ImageBitmap? = null,
    discoveredHosts: List<DiscoveredLanHost> = emptyList(),
    discoveringMode: LanPairingLink.Mode? = null,
    onScanNetwork: (LanPairingLink.Mode) -> Unit = {},
    onJoinDiscovered: (DiscoveredLanHost) -> Unit = {},
    onScanPairingLink: (() -> Unit)? = null,
    submenu: SettingsSubmenu?,
    onOpenSubmenu: (SettingsSubmenu) -> Unit,
    onOpenAlbumWallpaperPicker: (() -> Unit)? = null,
    supportsAudioQuality: Boolean = false,
    features: Set<HostFeature> = HostFeature.entries.toSet(),
) {
    if (submenu == null) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 16.dp)) {
            SettingsSubmenu.entries.forEach { item ->
                val offered = when (item) {
                    SettingsSubmenu.AUDIO -> onAudioSettingsChange != null && HostFeature.SOUND_EFFECTS in features
                    SettingsSubmenu.TRACKING -> HostFeature.TRACKING in features
                    SettingsSubmenu.METADATA -> HostFeature.FIND_DETAILS in features
                    SettingsSubmenu.BACKUP -> HostFeature.BACKUP in features
                    SettingsSubmenu.ADVANCED -> onExportDiagnostics != null
                    SettingsSubmenu.SYNC -> onSyncExport != null && onSyncImport != null
                    SettingsSubmenu.WALLPAPER -> onOpenAlbumWallpaperPicker != null
                    // Opens from appearance.
                    in APPEARANCE_PAGES -> false
                    else -> true
                }
                if (offered) SettingsMenuItem(item.title) { onOpenSubmenu(item) }
            }
        }
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        PageTitle(submenu.title)
        when (submenu) {
            SettingsSubmenu.PLAYBACK -> {
                PlaybackSettings(settings, onResumeQueueChange, onAudioSettingsChange, onPickShuffleSeed, HostFeature.SOUND_EFFECTS in features)
            }
            SettingsSubmenu.AUDIO -> {
                AudioSettings(settings, onAudioSettingsChange, supportsAudioQuality)
            }
            SettingsSubmenu.TRACKING -> {
                TrackingSettings(
                    connectionState, errorMessage, listenBrainz, onDebugScrobble,
                    onLastFmAction, onConnectListenBrainz, onDisconnectListenBrainz,
                )
            }
            SettingsSubmenu.METADATA -> {
                MetadataSettings(incompleteTrackCount, metadataFillProgress, onFillMetadata, onReviewIncomplete)
            }
            SettingsSubmenu.STORAGE -> {
                StorageSettings(settings, settings.storageRootUri != null, onChooseStorageRoot, offlineDownloads, onDeleteDownload, onDeleteAllDownloads, onDownloadLimitChange, onDownloadAutoCleanupChange, onEvictExceededDownloads, songsToFixCount, songFixProgress, onFixSongDetails, HostFeature.DOWNLOADS in features, HostFeature.MUSIC_FOLDER in features)
            }
            SettingsSubmenu.BACKUP -> {
                BackupSettings(settings, onBackupExport, onBackupImport, onBackupScheduleChange, onAutoBackupExpiryChange)
            }
            SettingsSubmenu.SYNC -> if (onSyncExport != null && onSyncImport != null) {
                SyncSettings(
                    onSyncExport, onSyncImport, syncConflicts, onDismissSyncConflict, onUseReceivedSyncConflict,
                    lanSync, pairedDevices,
                    onStartLanSyncHost, onJoinLanSync, onConfirmLanSync, onCancelLanSync, onUnpairDevice,
                    onSelectMusicTransfer, onImportMusicTransfer, onPrepareLanMusicTransfer,
                    playTogether, onStartPlayTogetherHost, onJoinPlayTogether, onConfirmPlayTogether, onLeavePlayTogether, onResyncPlayTogether,
                    qrImage = qrImage,
                    discoveredHosts = discoveredHosts,
                    discoveringMode = discoveringMode,
                    onScanNetwork = onScanNetwork,
                    onJoinDiscovered = onJoinDiscovered,
                    onScanPairingLink = onScanPairingLink,
                )
            }
            SettingsSubmenu.THEME_PACKS -> {
                ThemePackSettings(settings, onImportThemePack, onApplyThemePack, onRemoveThemePack, onImportThemeBackground)
            }
            SettingsSubmenu.WALLPAPER -> if (onOpenAlbumWallpaperPicker != null) {
                WallpaperSettings(settings, wallpaperMoment, onWallpaperSettingsChange, onOpenAlbumWallpaperPicker, onEditComposition)
            }
            // Has a screen of its own, with a preview that stays in view.
            SettingsSubmenu.APPEARANCE, SettingsSubmenu.COLOURS, SettingsSubmenu.PLAYER, SettingsSubmenu.COVER, SettingsSubmenu.LIGHT, SettingsSubmenu.PAGES -> Unit
            SettingsSubmenu.ADVANCED -> {
                onExportDiagnostics?.let { export ->
                    TransportAction(
                        label = "EXPORT DIAGNOSTICS",
                        description = "Save a local log of recent notices and errors; nothing is sent anywhere",
                        enabled = true,
                        onClick = export,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** The settings pages, in the order the settings list shows them. */
internal enum class SettingsSubmenu(val title: String) {
    PLAYBACK("playback"),
    AUDIO("audio"),
    TRACKING("tracking"),
    METADATA("metadata"),
    STORAGE("storage"),
    BACKUP("backup and restore"),
    SYNC("device sync"),
    APPEARANCE("appearance"),
    COLOURS("colours"),
    PLAYER("player"),
    COVER("cover"),
    LIGHT("light and beat"),
    PAGES("pages and text"),
    THEME_PACKS("theme packs"),
    WALLPAPER("wallpaper"),
    ADVANCED("advanced"),
}

/** The pages that open from the appearance page, in its order. */
internal val APPEARANCE_PAGES = listOf(SettingsSubmenu.COLOURS, SettingsSubmenu.PLAYER, SettingsSubmenu.COVER, SettingsSubmenu.LIGHT, SettingsSubmenu.PAGES)

/** Scan-network toggle plus the tappable list of discovered Relay sessions for one mode. */
@Composable
private fun LanDiscoveryControls(
    mode: LanPairingLink.Mode,
    discoveringMode: LanPairingLink.Mode?,
    discoveredHosts: List<DiscoveredLanHost>,
    canScanQr: Boolean,
    onScanNetwork: (LanPairingLink.Mode) -> Unit,
    onJoinDiscovered: (DiscoveredLanHost) -> Unit,
    onScanPairingLink: (() -> Unit)?,
) {
    val browsingHere = discoveringMode == mode
    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TransportAction(
            label = if (browsingHere) "STOP SCANNING" else "SCAN NETWORK",
            description = if (browsingHere) {
                "Stop looking for Relay sessions on this network"
            } else {
                "Look for Relay ${if (mode == LanPairingLink.Mode.SYNC) "sync" else "play-together"} sessions on this network"
            },
            enabled = true,
            onClick = { onScanNetwork(mode) },
            modifier = Modifier.weight(1f),
        )
        if (canScanQr) {
            TransportAction(
                label = "SCAN QR",
                description = "Scan the other device's pairing QR code",
                enabled = true,
                onClick = { onScanPairingLink?.invoke() },
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (discoveringMode != null && !browsingHere && discoveredHosts.isNotEmpty()) return
    if (browsingHere) {
        BasicText("LOOKING FOR DEVICES…", style = RelayType.Utility.copy(color = RelayColors.Muted), modifier = Modifier.padding(top = 6.dp))
        val visible = discoveredHosts.filter { it.mode == mode }
        if (visible.isEmpty()) return
        visible.forEach { host ->
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(host.name, style = RelayType.Track, maxLines = 1)
                    BasicText("${host.host}:${host.port}", style = RelayType.Utility.copy(color = RelayColors.Muted), maxLines = 1)
                }
                TransportAction(
                    label = "JOIN",
                    description = "Connect to ${host.name} at ${host.host}:${host.port}",
                    enabled = true,
                    onClick = { onJoinDiscovered(host) },
                    modifier = Modifier.width(96.dp),
                    kind = ActionKind.MAIN,
                )
            }
        }
    }
}

@Composable
internal fun SettingsMenuItem(label: String, onClick: () -> Unit) {
    val style = RelayType.HeroArtist.copy(fontSize = 26.sp, lineHeight = 28.sp, color = RelayColors.Paper)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics { contentDescription = "Open $label settings" }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MovingText(label, style, Modifier.weight(1f))
        RelayIcon(icon = RelayIcons.ChevronRight, description = null, tint = RelayColors.Muted, size = 20.dp)
    }
    Rule()
}

@Composable
internal fun PlaybackSettings(
    settings: RelaySettings,
    onResumeQueueChange: (Boolean) -> Unit,
    onAudioSettingsChange: ((RelaySettings) -> Unit)?,
    onPickShuffleSeed: ((String) -> Unit)? = null,
    fades: Boolean = true,
) {
    var editingShuffleProfile by remember { mutableStateOf(false) }
    val profile = settings.activeShuffleProfile()
    Column {
        SwitchRow("restore queue", settings.resumeQueue, onChange = onResumeQueueChange)
        onAudioSettingsChange?.let { onChange ->
            PickerRow("speed", PLAYBACK_SPEEDS, settings.playbackSpeed, "Choose playback speed", "playback speed", name = { "$it×" }) {
                onChange(settings.copy(playbackSpeed = it))
            }
            if (fades) {
                PickerRow("fade in", FADE_DURATIONS, settings.fadeInMs, "Choose track fade in duration", name = ::fadeLabel) {
                    onChange(settings.copy(fadeInMs = it))
                }
                PickerRow("fade out", FADE_DURATIONS, settings.fadeOutMs, "Choose track fade out duration", name = ::fadeLabel) {
                    onChange(settings.copy(fadeOutMs = it))
                }
                PickerRow("crossfade", FADE_DURATIONS, settings.crossfadeMs, "Choose overlap duration between compatible tracks", name = ::fadeLabel) {
                    onChange(settings.copy(crossfadeMs = it))
                }
                val about = when {
                    settings.crossfadeMs > 0 -> "Crossfade replaces fade-out when it can overlap tracks. Effects use sequential fades; a failed preload returns to a normal transition."
                    settings.fadeInMs > 0 || settings.fadeOutMs > 0 -> "Fades apply when tracks change. They do not overlap tracks."
                    else -> null
                }
                about?.let { BasicText(it, style = RelayType.Metadata, modifier = Modifier.padding(top = 8.dp)) }
            }
            // Null stands for a new profile, which is made and used at once.
            PickerRow(
                "shuffle profile",
                settings.shuffleProfiles.map { it.id } + null,
                profile.id as String?,
                "Choose a saved shuffle profile",
                name = { id -> settings.shuffleProfiles.firstOrNull { it.id == id }?.name ?: "new profile" },
            ) { id ->
                onChange(
                    if (id == null) settings.withActiveShuffleProfile(newShuffleProfile(settings.shuffleProfiles))
                    else settings.withActiveShuffleProfileId(id),
                )
            }
            SettingRow(
                "edit shuffle profile",
                if (profile.rules.isEmpty()) "normal" else profile.rules.joinToString(" → ") { it.name.lowercase() },
                "Edit shuffle rules and seed for ${profile.name}",
            ) { editingShuffleProfile = true }
        }
        if (editingShuffleProfile) {
            ShuffleProfileEditorDialog(
                profile = profile,
                canDelete = settings.shuffleProfiles.size > 1,
                onSave = { updated ->
                    onAudioSettingsChange?.invoke(settings.withActiveShuffleProfile(updated))
                    editingShuffleProfile = false
                },
                onDelete = {
                    val remaining = settings.shuffleProfiles.filterNot { it.id == profile.id }
                    onAudioSettingsChange?.invoke(
                        settings.copy(
                            shuffleProfiles = remaining,
                            activeShuffleProfileId = remaining.first().id,
                        ),
                    )
                    editingShuffleProfile = false
                },
                onPickSeed = onPickShuffleSeed?.let { pickSeed -> { updated: ShuffleProfile ->
                    onAudioSettingsChange?.invoke(settings.withActiveShuffleProfile(updated))
                    pickSeed(updated.seedSalt)
                } },
                onDismiss = { editingShuffleProfile = false },
            )
        }
    }
}

@Composable
internal fun AudioSettings(
    settings: RelaySettings,
    onAudioSettingsChange: ((RelaySettings) -> Unit)?,
    supportsAudioQuality: Boolean = false,
) {
    var draftBands by remember(settings.equalizerBandLevels) {
        mutableStateOf(normalizedEqualizerBands(settings.equalizerBandLevels))
    }
    Column {
        BasicText("Relay applies these effects to its own playback session.", style = RelayType.Metadata)
        onAudioSettingsChange?.let { onChange ->
            if (supportsAudioQuality) {
                PickerRow("quality", AudioQuality.entries, settings.audioQuality, "Choose streaming and download quality", name = { it.name }) {
                    onChange(settings.copy(audioQuality = it))
                }
            }
            PickerRow("haptics", HapticIntensity.entries, settings.hapticIntensity, "Set the strength of interaction feedback", name = { it.name }) {
                onChange(settings.copy(hapticIntensity = it))
            }
            SwitchRow("equalizer", settings.equalizerEnabled) { onChange(settings.copy(equalizerEnabled = it)) }
            if (settings.equalizerEnabled) {
                PickerRow("preset", EQUALIZER_PRESETS, settings.equalizerPreset, "Choose equalizer preset", "equalizer preset", name = { it.name }) {
                    onChange(settings.copy(equalizerPreset = it, equalizerBandLevels = equalizerPresetLevels(it)))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(232.dp).padding(top = 16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    draftBands.forEachIndexed { index, level ->
                        key(EQUALIZER_BAND_LABELS[index]) {
                            EqualizerBandSlider(
                                label = EQUALIZER_BAND_LABELS[index],
                                levelMb = level,
                                onValueChange = { updatedLevel ->
                                    draftBands = draftBands.toMutableList().apply { this[index] = updatedLevel }
                                },
                                onValueChangeFinished = {
                                    onChange(
                                        settings.copy(
                                            equalizerPreset = EqualizerPreset.CUSTOM,
                                            equalizerBandLevels = normalizedEqualizerBands(draftBands),
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
            }
            val bass = settings.bassBoostStrength / 10
            StepSlider("bass boost", if (bass == 0) "off" else "$bass%", bass, 0..100, 5) { onChange(settings.copy(bassBoostStrength = it * 10)) }
        }
    }
}

@Composable
internal fun EqualizerBandSlider(
    label: String,
    levelMb: Int,
    onValueChange: (Int) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    var heightPx by remember { mutableIntStateOf(0) }
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val progress = ((levelMb + 1_200).toFloat() / 2_400).coerceIn(0f, 1f)
    fun update(y: Float) {
        currentOnValueChange(
            (((1f - y / heightPx) * 2_400 - 1_200) / 100f)
                .roundToInt()
                .times(100)
                .coerceIn(-1_200, 1_200),
        )
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(label, style = RelayType.Utility, maxLines = 1)
        Box(
            modifier = Modifier
                .padding(top = 8.dp)
                .width(48.dp)
                .height(160.dp)
                .onSizeChanged { heightPx = it.height }
                .pointerInput(heightPx) {
                    detectTapGestures {
                        if (heightPx > 0) {
                            update(it.y)
                            currentOnValueChangeFinished()
                        }
                    }
                }
                .pointerInput(heightPx) {
                    detectDragGestures(
                        onDragStart = { offset -> if (heightPx > 0) update(offset.y) },
                        onDrag = { change, _ ->
                            if (heightPx > 0) {
                                change.consume()
                                update(change.position.y)
                            }
                        },
                        onDragEnd = { currentOnValueChangeFinished() },
                        // What was reached before the page took the finger away still counts.
                        onDragCancel = { currentOnValueChangeFinished() },
                    )
                }
                .stepKeys {
                    currentOnValueChange((levelMb + it * 100).coerceIn(-1_200, 1_200))
                    currentOnValueChangeFinished()
                }
                .focusable(interactionSource = source)
                .semantics {
                    contentDescription = "$label equalizer band"
                    progressBarRangeInfo = ProgressBarRangeInfo(levelMb.toFloat(), -1_200f..1_200f, 23)
                    setProgress { target ->
                        onValueChange(target.roundToInt().coerceIn(-1_200, 1_200))
                        onValueChangeFinished()
                        true
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(progress)
                    .background(RelayColors.Signal),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .absoluteOffset { IntOffset(0, -((heightPx - 16.dp.roundToPx()) * progress).roundToInt()) }
                    .size(16.dp)
                    .background(if (focused) RelayColors.Signal else RelayColors.Paper),
            )
        }
        BasicText(levelLabel(levelMb), style = RelayType.Utility, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun ShuffleProfileEditorDialog(
    profile: ShuffleProfile,
    canDelete: Boolean,
    onSave: (ShuffleProfile) -> Unit,
    onDelete: () -> Unit,
    onPickSeed: ((ShuffleProfile) -> Unit)?,
    onDismiss: () -> Unit,
) {
    var draft by remember(profile) { mutableStateOf(profile) }
    RelaySheet("shuffle profile", onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            RelayField("PROFILE NAME", draft.name, { draft = draft.copy(name = it.take(32)) })
            SettingsHeading("ORDERED RULES", top = 16.dp)
            if (draft.rules.isEmpty()) {
                BasicText("No rules: unbiased normal shuffle.", style = RelayType.Metadata)
            }
            draft.rules.forEachIndexed { index, rule ->
                PickerRow(
                    "rule ${index + 1}",
                    ShuffleGrouping.entries.filter { it == rule || it !in draft.rules },
                    rule,
                    "Change shuffle rule ${index + 1}",
                    name = { it.name.replace('_', ' ') },
                ) { next -> draft = draft.copy(rules = draft.rules.toMutableList().apply { this[index] = next }) }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TransportAction("UP", "Move rule ${index + 1} up", index > 0, {
                        draft = draft.copy(rules = draft.rules.toMutableList().apply {
                            val value = removeAt(index); add(index - 1, value)
                        })
                    }, Modifier.weight(1f))
                    TransportAction("DOWN", "Move rule ${index + 1} down", index < draft.rules.lastIndex, {
                        draft = draft.copy(rules = draft.rules.toMutableList().apply {
                            val value = removeAt(index); add(index + 1, value)
                        })
                    }, Modifier.weight(1f))
                    TransportAction("REMOVE", "Remove rule ${index + 1}", true, {
                        draft = draft.copy(rules = draft.rules.toMutableList().apply { removeAt(index) })
                    }, Modifier.weight(1f))
                }
            }
            TransportAction(
                "ADD RULE",
                "Add an ordered metadata shuffle rule",
                draft.rules.size < ShuffleGrouping.entries.size,
                {
                    ShuffleGrouping.entries.firstOrNull { it !in draft.rules }?.let { rule ->
                        draft = draft.copy(rules = draft.rules + rule)
                    }
                },
                Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            PickerRow(
                "songs without details",
                MissingShuffleValue.entries,
                draft.missingValue,
                "Choose where tracks with missing metadata appear",
                name = { it.name },
            ) { draft = draft.copy(missingValue = it) }
            SettingsHeading("IMAGE SEED", top = 16.dp)
            RelayField("EXTRA WORD, IF YOU WANT ONE", draft.seedSalt, { draft = draft.copy(seedSalt = it.take(64)) })
            BasicText(
                draft.seedLabel?.let { "SEED $it — image bytes stay on this device." }
                    ?: "No fixed seed — each reshuffle is random.",
                style = RelayType.Metadata,
            )
            TransportAction(
                if (draft.seed == null) "SELECT SEED IMAGE" else "REPLACE SEED IMAGE",
                "Choose an image to create a repeatable shuffle seed",
                onPickSeed != null,
                { onPickSeed?.invoke(draft) },
                Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            if (draft.seed != null) {
                TransportAction(
                    "CLEAR IMAGE SEED",
                    "Return this shuffle profile to random order",
                    true,
                    { draft = draft.copy(seed = null, seedLabel = null) },
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
            TransportAction("SAVE", "Save shuffle profile", true, { onSave(draft) }, Modifier.fillMaxWidth().padding(top = 16.dp), kind = ActionKind.MAIN)
            if (canDelete) {
                AskButton("DELETE PROFILE", "Delete ${profile.name}", "delete ${profile.name}?", "Its rules and image seed are lost.", "DELETE", Modifier.fillMaxWidth().padding(top = 4.dp), onYes = onDelete)
            }
        }
    }
}

@Composable
private fun WallpaperSettings(
    settings: RelaySettings,
    moment: WallpaperMoment,
    onSettingsChange: ((RelaySettings) -> Unit)?,
    onOpenPicker: () -> Unit,
    onEditComposition: (() -> Unit)? = null,
) {
    var selectedFilterLabel by remember { mutableStateOf(settings.wallpaperPreset.filters.firstOrNull()?.label ?: "GRAYSCALE") }
    var adding by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    val preset = settings.wallpaperPreset
    val selectedFilter = preset.filters.firstOrNull { it.label == selectedFilterLabel }
    fun save(updated: WallpaperPreset) = onSettingsChange?.invoke(settings.copy(wallpaperPreset = updated))
    fun replaceSelectedFilter(filter: ArtworkFilter) = save(preset.copy(filters = preset.filters.map {
        if (it.label == selectedFilterLabel) filter else it
    }))

    Column {
        BasicText("ALBUM ART WALLPAPER", style = RelayType.Track, modifier = Modifier.padding(bottom = 8.dp))
        BasicText("Shows the cover of the song that is playing. The preview uses the current song and changes as you edit.", style = RelayType.Metadata)
        WallpaperPicture(
            preset,
            moment,
            Modifier.padding(top = 12.dp).height(360.dp).aspectRatio(9f / 19f).align(Alignment.CenterHorizontally).border(1.dp, RelayColors.Line),
        )
        val notice = when {
            preset.batterySaver && preset.soundReactive && preset.visualizer != WallpaperVisualizer.OFF -> "Battery saver is on, so the visualizer is paused."
            else -> null
        }
        notice?.let { BasicText(it, style = RelayType.Metadata.copy(color = RelayColors.Signal), modifier = Modifier.padding(top = 8.dp)) }
        preset.warnings.forEach { warning ->
            BasicText(warning, style = RelayType.Metadata.copy(color = RelayColors.Signal), modifier = Modifier.padding(top = 8.dp))
        }
        onSettingsChange?.let { onChange ->
            PickerRow(
                "canvas",
                WallpaperCanvasBackground.entries,
                preset.canvas.background,
                "Choose a solid or artwork-derived canvas",
                name = { it.name.replace('_', ' ') },
            ) { save(preset.copy(canvas = preset.canvas.copy(background = it))) }
            if (preset.canvas.background == WallpaperCanvasBackground.SOLID) {
                PickerRow(
                    "solid colour",
                    listOf(INK_CANVAS, PAPER_CANVAS),
                    if (preset.canvas.solidColorArgb == PAPER_CANVAS) PAPER_CANVAS else INK_CANVAS,
                    "Choose the solid wallpaper canvas color",
                    name = { if (it == PAPER_CANVAS) "paper" else "ink" },
                ) { save(preset.copy(canvas = preset.canvas.copy(solidColorArgb = it))) }
            }
            PickerRow(
                "artwork crop",
                WallpaperArtworkFit.entries,
                preset.canvas.artworkFit,
                "Choose whether artwork fills or fits the wallpaper",
                name = { it.name },
            ) { save(preset.copy(canvas = preset.canvas.copy(artworkFit = it))) }
            SwitchRow("move with home screen pages", preset.canvas.pageOffset == WallpaperPageOffset.FOLLOW) {
                save(preset.copy(canvas = preset.canvas.copy(pageOffset = if (it) WallpaperPageOffset.FOLLOW else WallpaperPageOffset.FIXED)))
            }
            SwitchRow("title, artist and album", preset.showMetadata, "Show title, artist, and album on the wallpaper") { save(preset.withMetadataShown(it)) }
            SwitchRow("lock screen info", settings.showLockscreenMetadata, "Show title and artist in lock-screen widgets") {
                onChange(settings.copy(showLockscreenMetadata = it))
            }
            SwitchRow("battery saver", preset.batterySaver, "Battery saver: no audio animation or continuous progress") {
                save(preset.copy(batterySaver = it))
            }

            onEditComposition?.let { edit ->
                BasicText("ELEMENTS", style = RelayType.Track, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
                TransportAction(
                    label = "EDIT COMPOSITION",
                    description = "Open the wallpaper editor: drag elements to move and resize them",
                    enabled = true,
                    onClick = edit,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            BasicText("FILTERS", style = RelayType.Track, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
            if (preset.filters.isNotEmpty()) {
                PickerRow("filter", preset.filters.map { it.label }, selectedFilter?.label ?: preset.filters.first().label, "Choose an artwork filter to edit", "artwork filter", name = { it }) {
                    selectedFilterLabel = it
                }
            }
            selectedFilter?.let { filter ->
                when (filter) {
                    is ArtworkFilter.Grayscale -> PercentSlider("amount", filter.amount) { replaceSelectedFilter(filter.copy(amount = it)) }
                    is ArtworkFilter.Blur -> StepSlider("radius", "${filter.radius.roundToInt()}", filter.radius.roundToInt(), 0..25, 1) {
                        replaceSelectedFilter(filter.copy(radius = it.toFloat()))
                    }
                    is ArtworkFilter.Duotone -> {
                        PercentSlider("amount", filter.amount) { replaceSelectedFilter(filter.copy(amount = it)) }
                        PickerRow(
                            "colours",
                            listOf(true, false),
                            filter.shadowColorArgb == 0xFF112244L,
                            "Choose duotone colors",
                            name = { blue -> if (blue) "blue and orange" else "ink and paper" },
                        ) { blue ->
                            replaceSelectedFilter(
                                if (blue) filter.copy(shadowColorArgb = 0xFF112244, highlightColorArgb = 0xFFFFAA55)
                                else filter.copy(shadowColorArgb = INK_CANVAS, highlightColorArgb = PAPER_CANVAS),
                            )
                        }
                    }
                    is ArtworkFilter.BrightnessContrast -> {
                        PercentSlider("brightness", filter.brightness, -100..100) { replaceSelectedFilter(filter.copy(brightness = it)) }
                        PercentSlider("contrast", filter.contrast, 25..200) { replaceSelectedFilter(filter.copy(contrast = it)) }
                    }
                    is ArtworkFilter.Vignette -> PercentSlider("amount", filter.strength) { replaceSelectedFilter(filter.copy(strength = it)) }
                    is ArtworkFilter.Grain -> PercentSlider("amount", filter.strength) { replaceSelectedFilter(filter.copy(strength = it)) }
                }
                TransportAction("REMOVE FILTER", "Remove ${filter.label}", true, {
                    val remaining = preset.filters.filterNot { it.label == filter.label }
                    selectedFilterLabel = remaining.firstOrNull()?.label ?: "GRAYSCALE"
                    save(preset.copy(filters = remaining))
                }, Modifier.fillMaxWidth().padding(top = 4.dp))
            }
            val missingFilters = WALLPAPER_FILTER_LABELS.filter { label -> preset.filters.none { it.label == label } }
            TransportAction("ADD FILTER", "Add a cached static artwork filter", missingFilters.isNotEmpty(), { adding = true }, Modifier.fillMaxWidth().padding(top = 8.dp))
            if (adding) PickerSheet("add filter", missingFilters, null, { it }, { adding = false }) {
                selectedFilterLabel = it
                save(preset.copy(filters = preset.filters + defaultArtworkFilter(it)))
            }

            PickerRow("visualizer", WallpaperVisualizer.entries, preset.visualizer, "Choose the wallpaper visualizer", name = { it.name }) {
                save(preset.withVisualizer(it))
            }
            SwitchRow("sound reactive", preset.soundReactive, "Let the wallpaper move with the music that Relay plays") {
                save(preset.withSoundReactive(it))
            }
            TransportAction("RESET WALLPAPER", "Reset wallpaper composition and filters", true, { resetting = true }, Modifier.fillMaxWidth().padding(top = 12.dp), kind = ActionKind.DELETE)
            if (resetting) AskSheet(
                "reset the wallpaper?",
                "The elements you placed and the filters go back to how they were at first.",
                "RESET",
                {
                    selectedFilterLabel = "GRAYSCALE"
                    save(WallpaperPreset())
                },
                { resetting = false },
            )
        }
        TransportAction(
            "OPEN SYSTEM PICKER",
            "Preview and enable Relay album art wallpaper",
            true,
            onOpenPicker,
            Modifier.fillMaxWidth().padding(top = 16.dp),
        )
    }
}

@Composable
private fun PercentSlider(name: String, value: Float, range: IntRange = 0..100, onChange: (Float) -> Unit) {
    val percent = (value * 100).roundToInt()
    StepSlider(name, "$percent%", percent, range, 5) { onChange(it / 100f) }
}

private val ArtworkFilter.label: String
    get() = when (this) {
        is ArtworkFilter.Grayscale -> "GRAYSCALE"
        is ArtworkFilter.Blur -> "BLUR"
        is ArtworkFilter.Duotone -> "DUOTONE"
        is ArtworkFilter.BrightnessContrast -> "BRIGHTNESS / CONTRAST"
        is ArtworkFilter.Vignette -> "VIGNETTE"
        is ArtworkFilter.Grain -> "GRAIN"
    }

private fun defaultArtworkFilter(label: String): ArtworkFilter = when (label) {
    "BLUR" -> ArtworkFilter.Blur()
    "DUOTONE" -> ArtworkFilter.Duotone()
    "BRIGHTNESS / CONTRAST" -> ArtworkFilter.BrightnessContrast()
    "VIGNETTE" -> ArtworkFilter.Vignette()
    "GRAIN" -> ArtworkFilter.Grain()
    else -> ArtworkFilter.Grayscale()
}

private val WALLPAPER_FILTER_LABELS = listOf("GRAYSCALE", "BLUR", "DUOTONE", "BRIGHTNESS / CONTRAST", "VIGNETTE", "GRAIN")
private const val INK_CANVAS = 0xFF101010L
private const val PAPER_CANVAS = 0xFFF3F0E8L

@Composable
private fun SyncSettings(
    onExport: () -> Unit,
    onImport: () -> Unit,
    conflicts: List<SyncConflictNotice>,
    onDismissConflict: (String) -> Unit,
    onUseReceived: (String) -> Unit,
    lanSync: LanSyncUiState,
    pairedDevices: List<PairedDeviceUi>,
    onStartLanSyncHost: () -> Unit,
    onJoinLanSync: (String) -> Unit,
    onConfirmLanSync: (Boolean) -> Unit,
    onCancelLanSync: () -> Unit,
    onUnpairDevice: (String) -> Unit,
    onSelectMusicTransfer: () -> Unit,
    onImportMusicTransfer: () -> Unit,
    onPrepareLanMusicTransfer: () -> Unit,
    playTogether: PlayTogetherUiState,
    onStartPlayTogetherHost: () -> Unit,
    onJoinPlayTogether: (String) -> Unit,
    onConfirmPlayTogether: (Boolean) -> Unit,
    onLeavePlayTogether: () -> Unit,
    onResyncPlayTogether: () -> Unit,
    qrImage: ImageBitmap? = null,
    discoveredHosts: List<DiscoveredLanHost> = emptyList(),
    discoveringMode: LanPairingLink.Mode? = null,
    onScanNetwork: (LanPairingLink.Mode) -> Unit = {},
    onJoinDiscovered: (DiscoveredLanHost) -> Unit = {},
    onScanPairingLink: (() -> Unit)? = null,
) {
    var address by remember { mutableStateOf("") }
    var playTogetherAddress by remember { mutableStateOf("") }
    Column {
        BasicText("WIRED DATA SYNC", style = RelayType.Track, modifier = Modifier.padding(bottom = 8.dp))
        BasicText(
            "Transfer a .relaysync file with USB, removable storage, or a mounted folder. It merges library data; music files and credentials stay on this device.",
            style = RelayType.Metadata,
        )
        TransportAction("EXPORT SYNC FILE", "Create a data-only sync bundle", true, onExport, Modifier.fillMaxWidth().padding(top = 16.dp))
        TransportAction("IMPORT SYNC FILE", "Merge a data-only sync bundle", true, onImport, Modifier.fillMaxWidth().padding(top = 8.dp))
        BasicText("LAN DATA SYNC", style = RelayType.Track, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
        BasicText(
            "Both devices must confirm the same six-digit code. This transfers only Relay data; music and playback stay separate.",
            style = RelayType.Metadata,
        )
        lanSync.hostAddress?.let {
            BasicText("HOST AT $it", style = RelayType.Utility.copy(color = RelayColors.Signal), modifier = Modifier.padding(top = 8.dp))
            qrImage?.let { bitmap ->
                Image(
                    bitmap = bitmap,
                    contentDescription = "Pairing QR code; scan it with the other device's SCAN QR button",
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .size(220.dp)
                        .border(1.dp, RelayColors.Line)
                        .padding(4.dp),
                )
                BasicText("Or scan this code from the other device.", style = RelayType.Metadata, modifier = Modifier.padding(top = 4.dp))
            }
        }
        lanSync.message?.let { BasicText(it, style = RelayType.Metadata, modifier = Modifier.padding(top = 8.dp)) }
        lanSync.warning?.let { BasicText("NOTE · $it", style = RelayType.Metadata, modifier = Modifier.padding(top = 4.dp)) }
        if (!lanSync.active && !lanSync.awaitingConfirmation) {
            TransportAction("HOST LAN SYNC", "Host one encrypted local-network data sync session", true, onStartLanSyncHost, Modifier.fillMaxWidth().padding(top = 8.dp))
            RelayField(
                "ADDRESS OF THE OTHER DEVICE",
                address,
                { address = it.take(128) },
                hint = "192.168.1.20:4000",
                kind = FieldKind.ADDRESS,
                description = "LAN sync host address and port",
                onDone = { if (address.isNotBlank()) onJoinLanSync(address) },
            )
            TransportAction("JOIN LAN SYNC", "Join an encrypted LAN sync host", address.isNotBlank(), { onJoinLanSync(address) }, Modifier.fillMaxWidth().padding(top = 8.dp))
            LanDiscoveryControls(
                mode = LanPairingLink.Mode.SYNC,
                discoveringMode = discoveringMode,
                discoveredHosts = discoveredHosts,
                canScanQr = onScanPairingLink != null,
                onScanNetwork = onScanNetwork,
                onJoinDiscovered = onJoinDiscovered,
                onScanPairingLink = onScanPairingLink,
            )
        }
        if (lanSync.awaitingConfirmation) {
            BasicText("VERIFY CODE · ${lanSync.pairingCode}", style = RelayType.Title, modifier = Modifier.padding(top = 12.dp))
            BasicText("Peer ${lanSync.peerFingerprint}. Confirm only if both devices show this code.", style = RelayType.Metadata, modifier = Modifier.padding(top = 4.dp))
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransportAction("CONFIRM", "Confirm this LAN sync pairing code", true, { onConfirmLanSync(true) }, Modifier.weight(1f), kind = ActionKind.MAIN)
                TransportAction("CANCEL", "Cancel LAN sync pairing", true, { onConfirmLanSync(false) }, Modifier.weight(1f), kind = ActionKind.QUIET)
            }
        }
        if (lanSync.active && !lanSync.awaitingConfirmation) {
            TransportAction("CANCEL LAN SYNC", "Stop this local-network sync session", true, onCancelLanSync, Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        if (pairedDevices.isNotEmpty()) {
            SettingsHeading("PAIRED DEVICES", top = 16.dp)
            pairedDevices.forEach { device ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(device.name, style = RelayType.Metadata, modifier = Modifier.weight(1f).padding(top = 12.dp))
                    AskButton(
                        "UNPAIR",
                        "Remove ${device.name} from trusted Relay devices",
                        "unpair ${device.name}?",
                        "The two devices have to be paired again, with a code, before they can sync.",
                        "UNPAIR",
                        Modifier.weight(1f),
                    ) { onUnpairDevice(device.id) }
                }
            }
        }
        BasicText("SELECTED MUSIC TRANSFER", style = RelayType.Track, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
        BasicText("Choose local music files to export. Imports verify each file before indexing it in Relay/music.", style = RelayType.Metadata)
        lanSync.preparedMusicBytes?.let { bytes ->
            BasicText("READY FOR LAN · ${bytes / (1024 * 1024)} MB", style = RelayType.Utility, modifier = Modifier.padding(top = 4.dp))
        }
        TransportAction("EXPORT SELECTED MUSIC", "Choose local music files and create a verified transfer archive", true, onSelectMusicTransfer, Modifier.fillMaxWidth().padding(top = 8.dp))
        TransportAction("IMPORT MUSIC ARCHIVE", "Import a verified selected-music transfer archive", true, onImportMusicTransfer, Modifier.fillMaxWidth().padding(top = 8.dp))
        TransportAction("PREPARE MUSIC FOR LAN", "Choose music to include in the next encrypted LAN sync", true, onPrepareLanMusicTransfer, Modifier.fillMaxWidth().padding(top = 8.dp))
        BasicText("PLAY TOGETHER", style = RelayType.Track, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
        BasicText("Start the current track on a paired device. Each device plays its own matching local file; Relay never sends audio or stream links.", style = RelayType.Metadata)
        playTogether.hostAddress?.let { BasicText("HOST AT $it", style = RelayType.Utility.copy(color = RelayColors.Signal), modifier = Modifier.padding(top = 8.dp)) }
        playTogether.message?.let { BasicText(it, style = RelayType.Metadata, modifier = Modifier.padding(top = 8.dp)) }
        playTogether.driftMs?.let { BasicText("LAST DRIFT ${it}MS", style = RelayType.Utility, modifier = Modifier.padding(top = 4.dp)) }
        if (!playTogether.active && !playTogether.awaitingConfirmation) {
            TransportAction("HOST PLAY TOGETHER", "Host one foreground synchronized-playback session", true, onStartPlayTogetherHost, Modifier.fillMaxWidth().padding(top = 8.dp))
            LanDiscoveryControls(
                mode = LanPairingLink.Mode.PLAY,
                discoveringMode = discoveringMode,
                discoveredHosts = discoveredHosts,
                canScanQr = onScanPairingLink != null,
                onScanNetwork = onScanNetwork,
                onJoinDiscovered = onJoinDiscovered,
                onScanPairingLink = onScanPairingLink,
            )
            RelayField(
                "ADDRESS OF THE OTHER DEVICE",
                playTogetherAddress,
                { playTogetherAddress = it.take(128) },
                hint = "192.168.1.20:4000",
                kind = FieldKind.ADDRESS,
                description = "Play Together host address and port",
                onDone = { if (playTogetherAddress.isNotBlank()) onJoinPlayTogether(playTogetherAddress) },
            )
            TransportAction("JOIN PLAY TOGETHER", "Join a foreground synchronized-playback host", playTogetherAddress.isNotBlank(), { onJoinPlayTogether(playTogetherAddress) }, Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        if (playTogether.awaitingConfirmation) {
            BasicText("VERIFY CODE · ${playTogether.pairingCode}", style = RelayType.Title, modifier = Modifier.padding(top = 12.dp))
            BasicText("Peer ${playTogether.peerFingerprint}. Confirm only if both devices show this code.", style = RelayType.Metadata, modifier = Modifier.padding(top = 4.dp))
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransportAction("CONFIRM", "Confirm this Play Together pairing code", true, { onConfirmPlayTogether(true) }, Modifier.weight(1f), kind = ActionKind.MAIN)
                TransportAction("CANCEL", "Cancel Play Together pairing", true, { onConfirmPlayTogether(false) }, Modifier.weight(1f), kind = ActionKind.QUIET)
            }
        }
        if (playTogether.active) {
            if (playTogether.resyncRequired) {
                TransportAction("RESYNC", "Seek to the leader's current position", true, onResyncPlayTogether, Modifier.fillMaxWidth().padding(top = 8.dp))
            }
            TransportAction("LEAVE PLAY TOGETHER", "Stop this synchronized-playback session", true, onLeavePlayTogether, Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        if (conflicts.isNotEmpty()) {
            BasicText("CONFLICTS", style = RelayType.Track, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
            BasicText("Local values were preserved. Choose which version to keep for each item.", style = RelayType.Metadata)
            conflicts.forEach { conflict ->
                BasicText(conflict.description, style = RelayType.Track, modifier = Modifier.padding(top = 12.dp))
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransportAction("KEEP MINE", "Dismiss sync conflict ${conflict.description}", true, { onDismissConflict(conflict.id) }, Modifier.weight(1f))
                    if (conflict.canUseReceived) TransportAction(
                        "USE RECEIVED",
                        "Replace local value for ${conflict.description}",
                        true,
                        { onUseReceived(conflict.id) },
                        Modifier.weight(1f),
                    )
                }
            }
        }
    }
}


private val FADE_DURATIONS = listOf(0, 250, 500, 1_000, 2_000, 4_000)
private val EQUALIZER_PRESETS = listOf(EqualizerPreset.FLAT, EqualizerPreset.BASS, EqualizerPreset.TREBLE, EqualizerPreset.VOCAL)

internal fun fadeLabel(durationMs: Int): String = if (durationMs == 0) "OFF" else "${durationMs} MS"

internal fun levelLabel(levelMb: Int): String = "${if (levelMb > 0) "+" else ""}${levelMb / 100} DB"

internal val EQUALIZER_BAND_LABELS = listOf("LOW", "LOW MID", "MID", "HIGH MID", "HIGH")

@Composable
internal fun StorageSettings(
    settings: RelaySettings,
    hasStorageRoot: Boolean,
    onChooseStorageRoot: () -> Unit,
    downloads: List<OfflineDownload> = emptyList(),
    onDeleteDownload: (String, String) -> Unit = { _, _ -> },
    onDeleteAllDownloads: () -> Unit = {},
    onDownloadLimitChange: (Int) -> Unit = {},
    onDownloadAutoCleanupChange: (Boolean) -> Unit = {},
    onEvictExceededDownloads: () -> Unit = {},
    songsToFixCount: Int = 0,
    songFixProgress: String? = null,
    onFixSongDetails: () -> Unit = {},
    downloadsMusic: Boolean = true,
    choosesFolder: Boolean = true,
) {
    val totalDownloadBytes = downloads.sumOf { it.sizeBytes }
    val limitGb = settings.downloadStorageLimitGb
    val limitBytes = limitGb * 1024L * 1024L * 1024L
    val isExceeded = limitGb > 0 && totalDownloadBytes > limitBytes

    Column {
        BasicText(
            if (!choosesFolder) "Relay plays the songs in its own folder. In the Files app it is under On My iPhone, and songs you put there show up here."
            else if (!downloadsMusic) "Relay lists and plays the music in this folder and the folders inside it."
            else if (hasStorageRoot) "Relay indexes music and downloads here. Sync and backups remain separate." else "Choose a Relay folder for music, downloads, sync, and backups.",
            style = RelayType.Metadata,
        )
        TransportAction(
            if (!choosesFolder) "ADD SONGS" else if (hasStorageRoot) "CHANGE FOLDER" else "CHOOSE FOLDER",
            if (choosesFolder) "Choose Relay storage folder" else "Add songs to Relay",
            true,
            onChooseStorageRoot,
            Modifier.fillMaxWidth().padding(top = 16.dp),
        )
        if (!downloadsMusic) return@Column

        PickerRow(
            "storage limit",
            DOWNLOAD_LIMITS_GB,
            limitGb,
            "Choose how much space downloads may take",
            name = { if (it == 0) "no limit" else "$it GB" },
            onSelect = onDownloadLimitChange,
        )
        SwitchRow("auto cleanup", settings.downloadAutoCleanup, "Delete the oldest downloads when they pass the limit", limitGb > 0, onDownloadAutoCleanupChange)

        BasicText(
            when {
                limitGb == 0 -> "Choose a limit first to have old downloads cleaned up."
                settings.downloadAutoCleanup -> "The oldest downloads are deleted when they take more than $limitGb GB."
                else -> "Nothing is deleted by itself. When downloads pass the limit, a button here deletes the oldest."
            },
            style = RelayType.Metadata,
            modifier = Modifier.padding(top = 4.dp),
        )

        if (isExceeded) {
            val exceededBytes = totalDownloadBytes - limitBytes
            AskButton(
                "FREE ${formatFileSize(exceededBytes)}",
                "Delete the oldest downloads until they fit the limit",
                "free ${formatFileSize(exceededBytes)}?",
                "The oldest downloads are deleted until they fit in $limitGb GB. You can download them again from their source.",
                "DELETE THE OLDEST",
                Modifier.fillMaxWidth().padding(top = 8.dp),
                onYes = onEvictExceededDownloads,
            )
        }

        SettingsHeading("DOWNLOADS", top = 24.dp)
        BasicText(
            text = when {
                downloads.isEmpty() -> "No downloads yet. Use DOWNLOAD on a source track to keep it offline."
                limitGb > 0 -> "${downloads.size} FILES · ${formatFileSize(totalDownloadBytes)} / $limitGb GB"
                else -> "${downloads.size} FILES · ${formatFileSize(totalDownloadBytes)}"
            },
            style = RelayType.Metadata,
        )
        if (songsToFixCount > 0 || songFixProgress != null) {
            BasicText(
                if (songsToFixCount == 1) "1 downloaded song lacks a title, artist, album or cover inside the file."
                else "$songsToFixCount downloaded songs lack a title, artist, album or cover inside the file.",
                style = RelayType.Metadata,
                modifier = Modifier.padding(top = 4.dp),
            )
            TransportAction(
                label = songFixProgress ?: "FIX SONG DETAILS",
                description = "Find the missing details and see them before they are written into the songs",
                enabled = songFixProgress == null,
                onClick = onFixSongDetails,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
        if (downloads.isNotEmpty()) {
            BasicText(
                "Downloaded tracks play from storage instead of streaming.",
                style = RelayType.Metadata,
                modifier = Modifier.padding(top = 4.dp),
            )
            AskButton(
                "DELETE ALL DOWNLOADS",
                "Delete every downloaded file",
                "delete all downloads?",
                (if (downloads.size == 1) "1 file" else "${downloads.size} files") + ", ${formatFileSize(totalDownloadBytes)}. You can download them again from their source.",
                "DELETE ALL",
                Modifier.fillMaxWidth().padding(top = 8.dp),
                onYes = onDeleteAllDownloads,
            )
            downloads.forEach { download ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .border(1.dp, RelayColors.Line)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        BasicText(download.title, style = RelayType.Track)
                        BasicText(
                            formatFileSize(download.sizeBytes),
                            style = RelayType.Utility.copy(color = RelayColors.Muted),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    AskButton(
                        "DELETE",
                        "Delete the download for ${download.title}",
                        "delete this download?",
                        "${download.title}, ${formatFileSize(download.sizeBytes)}. You can download it again from its source.",
                        "DELETE",
                        Modifier.padding(start = 8.dp),
                        onYes = { onDeleteDownload(download.sourceId, download.trackId) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun BackupSettings(
    settings: RelaySettings,
    onBackupExport: () -> Unit,
    onBackupImport: () -> Unit,
    onBackupScheduleChange: (BackupSchedule) -> Unit,
    onAutoBackupExpiryChange: (Int) -> Unit,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction(
                label = "MANUAL EXPORT",
                description = "Create a manual Relay backup",
                enabled = true,
                onClick = onBackupExport,
                modifier = Modifier.weight(1f),
            )
            TransportAction(
                label = "RESTORE",
                description = "Restore Relay backup",
                enabled = true,
                onClick = onBackupImport,
                modifier = Modifier.weight(1f),
            )
        }
        BasicText(
            "Manual backups stay until you remove them.",
            style = RelayType.Metadata,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (settings.storageRootUri != null) {
            PickerRow("auto backup", BackupSchedule.entries, settings.backupSchedule, "Choose how often Relay backs up by itself", name = { it.name }, onSelect = onBackupScheduleChange)
            if (settings.backupSchedule != BackupSchedule.OFF) PickerRow(
                "delete auto after",
                BACKUP_EXPIRY_DAYS,
                settings.autoBackupExpiryDays,
                "Choose when automatic backups are deleted",
                name = Int::label,
                onSelect = onAutoBackupExpiryChange,
            )
        }
    }
}

@Composable
internal fun RepositorySettings(
    settings: RelaySettings,
    repositoryCatalogs: Map<String, List<ExtensionCatalogEntry>>,
    repositoryMessages: Map<String, String>,
    onAddTrustedRepository: (RepositoryDescriptor) -> Unit,
    onImportRepository: (String) -> Unit,
    onRemoveTrustedRepository: (String) -> Unit,
    importedRepository: RepositoryDescriptor?,
    repositoryImportMessage: String?,
    repositoryImportVersion: Long,
    onRefreshRepository: (RepositoryDescriptor) -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var descriptorUrl by remember { mutableStateOf("") }
    var id by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var indexUrl by remember { mutableStateOf("") }
    var signingKey by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(repositoryImportVersion) {
        importedRepository ?: return@LaunchedEffect
        id = importedRepository.id
        name = importedRepository.name
        indexUrl = importedRepository.indexUrl
        signingKey = importedRepository.signingPublicKey
        error = null
    }
    Column {
        BasicText("Trusted repositories can be restored, but never install or enable sources automatically.", style = RelayType.Metadata)
        settings.trustedRepositories.forEach { repository ->
            Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                BasicText(
                    repository.name,
                    style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp),
                )
                Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransportAction("REFRESH", "Refresh ${repository.name}", true, { onRefreshRepository(repository) }, Modifier.weight(1f))
                    AskButton(
                        "REMOVE",
                        "Remove ${repository.name}",
                        "remove ${repository.name}?",
                        "Relay stops trusting this repository. Its address and key have to be entered again to get it back.",
                        "REMOVE",
                        Modifier.weight(1f),
                    ) { onRemoveTrustedRepository(repository.id) }
                }
                repositoryMessages[repository.id]?.let { BasicText(it, style = RelayType.Metadata, modifier = Modifier.padding(top = 8.dp)) }
                repositoryCatalogs[repository.id].orEmpty().forEach { extension ->
                    BasicText(
                        "${extension.name} ${extension.version} · ${extension.kind.name.lowercase()}",
                        style = RelayType.Metadata,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            Rule()
        }
        RelayField("ADD REPOSITORY", descriptorUrl, { descriptorUrl = it; error = null }, hint = "owner/repo or an address", kind = FieldKind.ADDRESS)
        val resolvedUrl = repositoryDescriptorUrl(descriptorUrl)
        if (resolvedUrl != null && resolvedUrl != descriptorUrl.trim()) {
            BasicText("Reads $resolvedUrl", style = RelayType.Metadata, modifier = Modifier.padding(top = 8.dp))
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction("PASTE", "Paste a repository link from the clipboard", true, {
                scope.launch {
                    clipboard.readPlainText()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                        descriptorUrl = it
                        error = null
                    }
                }
            }, Modifier.weight(1f))
            TransportAction("IMPORT", "Read a repository.json descriptor for review", resolvedUrl != null, {
                resolvedUrl?.let(onImportRepository)
            }, Modifier.weight(1f))
        }
        repositoryImportMessage?.let {
            BasicText(it, style = RelayType.Metadata, modifier = Modifier.padding(top = 8.dp))
        }
        BasicText("Review imported details before trusting the repository.", style = RelayType.Metadata, modifier = Modifier.padding(top = 12.dp))
        RelayField("REPOSITORY ID", id, { id = it.lowercase(); error = null }, kind = FieldKind.ADDRESS)
        RelayField("NAME", name, { name = it; error = null })
        RelayField("HTTPS INDEX URL", indexUrl, { indexUrl = it; error = null }, kind = FieldKind.ADDRESS)
        RelayField("P-256 PUBLIC KEY (BASE64)", signingKey, { signingKey = it; error = null }, kind = FieldKind.ADDRESS)
        TransportAction("TRUST REPOSITORY", "Save this repository identity", true, {
            val repository = RepositoryDescriptor(id.trim(), name.trim(), indexUrl.trim(), signingKey.trim())
            error = repository.validate() ?: when {
                settings.trustedRepositories.any { it.id == repository.id } -> "A repository with this ID is already trusted."
                else -> null
            }
            if (error == null) {
                onAddTrustedRepository(repository)
                id = ""; name = ""; indexUrl = ""; signingKey = ""
            }
        }, Modifier.fillMaxWidth().padding(top = 12.dp), kind = ActionKind.MAIN)
        error?.let { BasicText(it, style = RelayType.Metadata.copy(color = RelayColors.Danger), modifier = Modifier.padding(top = 8.dp)) }
    }
}

private val BACKUP_EXPIRY_DAYS = listOf(7, 30, 90)
private val DOWNLOAD_LIMITS_GB = listOf(0, 1, 2, 5, 10, 20, 50)

internal fun Int.label(): String = when (this) {
    7 -> "1 WEEK"
    30 -> "1 MONTH"
    90 -> "3 MONTHS"
    else -> "$this DAYS"
}

@Composable
internal fun TrackingSettings(
    connectionState: LastFmConnectionState,
    errorMessage: String?,
    listenBrainz: ListenBrainzState,
    onDebugScrobble: (() -> Unit)?,
    onLastFmAction: () -> Unit,
    onConnectListenBrainz: (String) -> Unit,
    onDisconnectListenBrainz: () -> Unit,
) {
    val pages = LocalUriHandler.current
    val action = when (connectionState) {
        LastFmConnectionState.SETUP_REQUIRED -> null
        LastFmConnectionState.DISCONNECTED -> "CONNECT LAST.FM"
        LastFmConnectionState.AUTHORIZING -> "FINISH CONNECTION"
        LastFmConnectionState.CONNECTED -> "DISCONNECT LAST.FM"
        LastFmConnectionState.ERROR -> "RETRY LAST.FM"
    }
    Column {
        SettingsHeading("Last.fm")
        BasicText(
            when (connectionState) {
                LastFmConnectionState.SETUP_REQUIRED ->
                    "This copy of Relay was built without a Last.fm key, so it can't connect. ListenBrainz works without one."
                LastFmConnectionState.AUTHORIZING -> "Allow Relay on the Last.fm page that opened, then come back here and finish."
                LastFmConnectionState.CONNECTED -> "Connected. Songs you listen to are sent to Last.fm."
                else -> "Not connected."
            },
            style = RelayType.Metadata,
        )
        action?.let { TransportAction(it, it.lowercase(), true, onLastFmAction, Modifier.fillMaxWidth().padding(top = 16.dp)) }
        onDebugScrobble?.let { TransportAction("DEBUG SCROBBLE", "Send debug scrobble", true, it, Modifier.fillMaxWidth().padding(top = 8.dp)) }
        errorMessage?.let { TrackingProblem(it) }

        SettingsHeading("ListenBrainz", top = 32.dp)
        if (listenBrainz.username != null) {
            BasicText("Connected as ${listenBrainz.username}. Songs you listen to are sent to ListenBrainz.", style = RelayType.Metadata)
            TransportAction("DISCONNECT LISTENBRAINZ", "disconnect listenbrainz", true, onDisconnectListenBrainz, Modifier.fillMaxWidth().padding(top = 16.dp))
        } else {
            var token by remember { mutableStateOf("") }
            BasicText(
                "Free and open. Copy your user token from the settings page of your ListenBrainz account and paste it here.",
                style = RelayType.Metadata,
            )
            RelayField("user token", token, { token = it }, kind = FieldKind.ADDRESS)
            TransportAction(
                if (listenBrainz.checking) "CHECKING…" else "CONNECT LISTENBRAINZ",
                "connect listenbrainz",
                token.isNotBlank() && !listenBrainz.checking,
                { onConnectListenBrainz(token) },
                Modifier.fillMaxWidth().padding(top = 16.dp),
            )
            TransportAction(
                "OPEN LISTENBRAINZ SETTINGS",
                "open listenbrainz settings",
                true,
                { runCatching { pages.openUri("https://listenbrainz.org/settings/") } },
                Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
        listenBrainz.message?.let { TrackingProblem(it) }
    }
}

@Composable
private fun TrackingProblem(text: String) =
    BasicText(text, style = RelayType.Metadata.copy(color = RelayColors.Danger), modifier = Modifier.padding(top = 12.dp))

@Composable
internal fun MetadataSettings(incompleteTracks: Int, fillProgress: String?, onFill: (() -> Unit)?, onReview: () -> Unit) {
    Column {
        BasicText("MUSICBRAINZ · METADATA AND RELEASE IDS", style = RelayType.Metadata)
        BasicText("COVER ART ARCHIVE · ALBUM ART", style = RelayType.Metadata, modifier = Modifier.padding(top = 8.dp))
        BasicText("APPLE SEARCH · ARTWORK FALLBACK", style = RelayType.Metadata, modifier = Modifier.padding(top = 8.dp))
        onFill?.let { fill ->
            SettingsHeading("MISSING DETAILS", top = 24.dp)
            BasicText(
                "Fills empty fields from sure matches and replaces small covers with larger ones. " +
                    "Your own edits stay. Unsure matches wait for your review.",
                style = RelayType.Metadata,
            )
            BasicText(
                fillProgress ?: when (incompleteTracks) {
                    0 -> "No song has gaps."
                    1 -> "1 song has gaps."
                    else -> "$incompleteTracks songs have gaps."
                },
                style = RelayType.Metadata,
                modifier = Modifier.padding(top = 8.dp),
            )
            TransportAction(
                label = if (fillProgress == null) "FILL MISSING DETAILS" else "STOP",
                description = if (fillProgress == null) "Fill missing song details and improve covers" else "Stop filling song details",
                enabled = true,
                onClick = fill,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            if (fillProgress == null && incompleteTracks > 0) TransportAction(
                label = if (incompleteTracks > REVIEW_AT_ONCE) "REVIEW THE FIRST $REVIEW_AT_ONCE" else "REVIEW THEM",
                description = "Look up the songs with gaps and check each match",
                enabled = true,
                onClick = onReview,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}

@Composable
internal fun ThemePackSettings(
    settings: RelaySettings,
    onImportThemePack: (() -> Unit)?,
    onApplyThemePack: (String?) -> Unit,
    onRemoveThemePack: (String) -> Unit,
    onImportThemeBackground: ((String) -> Unit)? = null,
) {
    Column {
        BasicText("Theme Packs are data-only colors and assets. They cannot run code.", style = RelayType.Metadata)
        onImportThemePack?.let {
            TransportAction(
                label = "IMPORT THEME PACK",
                description = "Import a theme pack JSON file",
                enabled = true,
                onClick = it,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
        TransportAction(
            label = if (settings.activeThemePackId == null) "RELAY DEFAULT · ACTIVE" else "RESET TO RELAY DEFAULT",
            description = "Use Relay's built-in colors",
            enabled = settings.activeThemePackId != null,
            onClick = { onApplyThemePack(null) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        settings.themePacks.forEach { pack ->
            val active = pack.id == settings.activeThemePackId
            val builtIn = dev.relay.music.extension.isBuiltInThemePack(pack.id)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .border(1.dp, if (active) RelayColors.Signal else RelayColors.Line)
                    .padding(12.dp),
            ) {
                BasicText(
                    pack.name.uppercase() + if (active) " · ACTIVE" else "",
                    style = RelayType.Track.copy(color = if (active) RelayColors.Signal else RelayColors.Paper),
                )
                Row(modifier = Modifier.padding(top = 8.dp)) {
                    listOf(
                        pack.colors.ink, pack.colors.panel, pack.colors.line, pack.colors.paper,
                        pack.colors.muted, pack.colors.signal, pack.colors.danger,
                    ).forEach { hex ->
                        Box(
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .size(24.dp)
                                .background(hex.asThemeColor(RelayColors.Ink))
                                .border(1.dp, RelayColors.Line),
                        )
                    }
                }
                pack.presentation.effects.takeIf { it.isNotEmpty() }?.let { effects ->
                    BasicText(
                        "EFFECTS " + effects.joinToString(" · ") { "${it.kind.name} ${it.strength}" },
                        style = RelayType.Utility.copy(color = RelayColors.Muted),
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TransportAction(
                        label = "APPLY",
                        description = "Apply theme ${pack.name}",
                        enabled = !active,
                        onClick = { onApplyThemePack(pack.id) },
                        modifier = Modifier.weight(1f),
                    )
                    if (!builtIn && onImportThemeBackground != null) {
                        TransportAction(
                            label = if (pack.presentation.background == ThemeBackground.ASSET) "REPLACE IMAGE" else "BACKGROUND IMAGE",
                            description = "Choose a background image for theme ${pack.name}; it stays in Relay storage",
                            enabled = true,
                            onClick = { onImportThemeBackground(pack.id) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (!builtIn) {
                        AskButton(
                            "REMOVE",
                            "Remove theme ${pack.name}",
                            "remove ${pack.name}?",
                            "The theme and its background image are deleted from Relay.",
                            "REMOVE",
                            Modifier.weight(1f),
                        ) { onRemoveThemePack(pack.id) }
                    }
                }
            }
        }
    }
}


@Composable
private fun SettingsHeading(text: String, top: androidx.compose.ui.unit.Dp = 0.dp) {
    BasicText(
        text = text.lowercase(),
        style = RelayType.SectionTitle.copy(fontSize = 28.sp, lineHeight = 30.sp),
        modifier = Modifier.padding(top = top, bottom = 4.dp),
    )
}
