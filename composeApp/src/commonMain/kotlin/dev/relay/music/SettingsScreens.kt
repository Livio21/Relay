package dev.relay.music

import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import dev.relay.music.model.OfflineDownload
import dev.relay.music.model.Track
import dev.relay.music.extension.RepositoryDescriptor
import dev.relay.music.extension.ExtensionCatalogEntry
import dev.relay.music.extension.ThemeBackground
import dev.relay.music.extension.repositoryDescriptorUrl
import dev.relay.music.extension.validate
import dev.relay.music.lastfm.LastFmConnectionState
import dev.relay.music.playback.ShuffleGrouping
import dev.relay.music.playback.MissingShuffleValue
import dev.relay.music.playback.ShuffleProfile
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayTextField
import dev.relay.music.ui.RelayType
import dev.relay.music.playback.newShuffleProfile
import dev.relay.music.haptics.HapticIntensity
import dev.relay.music.settings.RelaySettings
import dev.relay.music.sync.DiscoveredLanHost
import dev.relay.music.sync.LanPairingLink
import dev.relay.music.wallpaper.WallpaperArtworkFit
import dev.relay.music.wallpaper.ArtworkFilter
import dev.relay.music.wallpaper.WallpaperAnchor
import dev.relay.music.wallpaper.WallpaperCanvasBackground
import dev.relay.music.wallpaper.WallpaperFont
import dev.relay.music.wallpaper.WallpaperMoment
import dev.relay.music.wallpaper.WallpaperPageOffset
import dev.relay.music.wallpaper.WallpaperPicture
import dev.relay.music.wallpaper.WallpaperPreset
import dev.relay.music.wallpaper.WallpaperTextAlignment
import dev.relay.music.wallpaper.WallpaperVisibility
import dev.relay.music.wallpaper.WallpaperVisualizer
import dev.relay.music.wallpaper.activeVisualizer
import dev.relay.music.wallpaper.defaultWallpaperElement
import dev.relay.music.wallpaper.label
import dev.relay.music.wallpaper.withLayout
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
    wallpaperProblem: String? = null,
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
                    SettingsSubmenu.METADATA -> HostFeature.EDIT_DETAILS in features
                    SettingsSubmenu.BACKUP -> HostFeature.BACKUP in features
                    SettingsSubmenu.ADVANCED -> onExportDiagnostics != null
                    SettingsSubmenu.SYNC -> onSyncExport != null && onSyncImport != null
                    SettingsSubmenu.WALLPAPER -> onOpenAlbumWallpaperPicker != null
                    // Opens from appearance.
                    SettingsSubmenu.COVER -> false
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
                TrackingSettings(connectionState, errorMessage, onDebugScrobble, onLastFmAction)
            }
            SettingsSubmenu.METADATA -> {
                MetadataSettings(incompleteTrackCount, metadataFillProgress, onFillMetadata, onReviewIncomplete)
            }
            SettingsSubmenu.STORAGE -> {
                StorageSettings(settings, settings.storageRootUri != null, onChooseStorageRoot, offlineDownloads, onDeleteDownload, onDeleteAllDownloads, onDownloadLimitChange, onDownloadAutoCleanupChange, onEvictExceededDownloads, songsToFixCount, songFixProgress, onFixSongDetails, HostFeature.DOWNLOADS in features)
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
                WallpaperSettings(settings, wallpaperMoment, wallpaperProblem, onWallpaperSettingsChange, onOpenAlbumWallpaperPicker, onEditComposition)
            }
            // Has a screen of its own, with a preview that stays in view.
            SettingsSubmenu.APPEARANCE, SettingsSubmenu.COVER -> Unit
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
    COVER("cover"),
    THEME_PACKS("theme packs"),
    WALLPAPER("wallpaper"),
    ADVANCED("advanced"),
}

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
    var picker by remember { mutableStateOf<PlaybackPicker?>(null) }
    var editingShuffleProfile by remember { mutableStateOf(false) }
    val profile = settings.activeShuffleProfile()
    Column {
        SettingsValueRow(
            label = "restore queue",
            value = if (settings.resumeQueue) "on" else "off",
            description = "Restore queue ${if (settings.resumeQueue) "on" else "off"}",
            onClick = { onResumeQueueChange(!settings.resumeQueue) },
        )
        onAudioSettingsChange?.let { onChange ->
            SettingsChoice(
                "SPEED",
                "${settings.playbackSpeed}×",
                "Choose playback speed",
            ) {
                picker = PlaybackPicker.SPEED
            }
            if (fades) {
                SettingsChoice(
                    "FADE IN",
                    fadeLabel(settings.fadeInMs),
                    "Choose track fade in duration",
                ) {
                    picker = PlaybackPicker.FADE_IN
                }
                SettingsChoice(
                    "FADE OUT",
                    fadeLabel(settings.fadeOutMs),
                    "Choose track fade out duration",
                ) {
                    picker = PlaybackPicker.FADE_OUT
                }
                SettingsChoice(
                    "CROSSFADE",
                    fadeLabel(settings.crossfadeMs),
                    "Choose overlap duration between compatible tracks",
                ) {
                    picker = PlaybackPicker.CROSSFADE
                }
                if (settings.crossfadeMs > 0) {
                    BasicText(
                        "Crossfade replaces fade-out when it can overlap tracks. Effects use sequential fades; a failed preload returns to a normal transition.",
                        style = RelayType.Metadata,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                } else if (settings.fadeInMs > 0 || settings.fadeOutMs > 0) {
                    BasicText(
                        "Fades apply when tracks change. They do not overlap tracks.",
                        style = RelayType.Metadata,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            SettingsChoice(
                "SHUFFLE PROFILE",
                profile.name,
                "Choose a saved shuffle profile",
            ) {
                picker = PlaybackPicker.SHUFFLE_PROFILE
            }
            SettingsChoice(
                "EDIT SHUFFLE PROFILE",
                if (profile.rules.isEmpty()) "NORMAL" else profile.rules.joinToString(" → "),
                "Edit shuffle rules and seed for ${profile.name}",
            ) {
                editingShuffleProfile = true
            }
        }
        when (picker) {
            PlaybackPicker.SPEED -> ValuePickerDialog(
                title = "PLAYBACK SPEED",
                choices = PLAYBACK_SPEEDS.map { "${it}×" },
                selectedIndex = PLAYBACK_SPEEDS.indexOf(settings.playbackSpeed),
                onSelect = { index -> onAudioSettingsChange?.invoke(settings.copy(playbackSpeed = PLAYBACK_SPEEDS[index])); picker = null },
                onDismiss = { picker = null },
            )
            PlaybackPicker.FADE_IN, PlaybackPicker.FADE_OUT, PlaybackPicker.CROSSFADE -> ValuePickerDialog(
                title = when (picker) {
                    PlaybackPicker.FADE_IN -> "FADE IN"
                    PlaybackPicker.FADE_OUT -> "FADE OUT"
                    PlaybackPicker.CROSSFADE -> "CROSSFADE"
                    else -> error("Unexpected playback picker")
                },
                choices = FADE_DURATIONS.map(::fadeLabel),
                selectedIndex = FADE_DURATIONS.indexOf(
                    when (picker) {
                        PlaybackPicker.FADE_IN -> settings.fadeInMs
                        PlaybackPicker.FADE_OUT -> settings.fadeOutMs
                        PlaybackPicker.CROSSFADE -> settings.crossfadeMs
                        else -> 0
                    },
                ),
                onSelect = { index ->
                    onAudioSettingsChange?.invoke(
                        when (picker) {
                            PlaybackPicker.FADE_IN -> settings.copy(fadeInMs = FADE_DURATIONS[index])
                            PlaybackPicker.FADE_OUT -> settings.copy(fadeOutMs = FADE_DURATIONS[index])
                            PlaybackPicker.CROSSFADE -> settings.copy(crossfadeMs = FADE_DURATIONS[index])
                            else -> settings
                        },
                    )
                    picker = null
                },
                onDismiss = { picker = null },
            )
            PlaybackPicker.SHUFFLE_PROFILE -> ValuePickerDialog(
                title = "SHUFFLE PROFILE",
                choices = settings.shuffleProfiles.map { it.name } + "NEW PROFILE",
                selectedIndex = settings.shuffleProfiles.indexOfFirst { it.id == profile.id },
                onSelect = { index ->
                    if (index == settings.shuffleProfiles.size) {
                        onAudioSettingsChange?.invoke(settings.withActiveShuffleProfile(newShuffleProfile(settings.shuffleProfiles)))
                    } else {
                        onAudioSettingsChange?.invoke(settings.withActiveShuffleProfileId(settings.shuffleProfiles[index].id))
                    }
                    picker = null
                },
                onDismiss = { picker = null },
            )
            null -> Unit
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
    var picker by remember { mutableStateOf<AudioPicker?>(null) }
    var draftBands by remember(settings.equalizerBandLevels) {
        mutableStateOf(normalizedEqualizerBands(settings.equalizerBandLevels))
    }
    Column {
        BasicText("Relay applies these effects to its own playback session.", style = RelayType.Metadata)
        onAudioSettingsChange?.let { onChange ->
            if (supportsAudioQuality) {
                SettingsChoice(
                    "QUALITY",
                    settings.audioQuality.name,
                    "Choose streaming and download quality",
                ) {
                    picker = AudioPicker.QUALITY
                }
            }
            SettingsChoice(
                "HAPTICS",
                settings.hapticIntensity.name,
                "Set the strength of interaction feedback",
            ) {
                val values = HapticIntensity.entries
                val next = values[(values.indexOf(settings.hapticIntensity) + 1) % values.size]
                onChange(settings.copy(hapticIntensity = next))
            }
            SettingsChoice(
                "EQUALIZER",
                if (settings.equalizerEnabled) "ON" else "OFF",
                "Toggle equalizer",
            ) { onChange(settings.copy(equalizerEnabled = !settings.equalizerEnabled)) }
            if (settings.equalizerEnabled) {
                SettingsChoice(
                    "PRESET",
                    settings.equalizerPreset.name,
                    "Choose equalizer preset",
                ) {
                    picker = AudioPicker.PRESET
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
            SettingsChoice(
                "BASS BOOST",
                "${settings.bassBoostStrength / 10}%",
                "Choose bass boost strength",
            ) { picker = AudioPicker.BASS_BOOST }
        }
        when (picker) {
            AudioPicker.QUALITY -> ValuePickerDialog(
                title = "QUALITY",
                choices = AUDIO_QUALITY_CHOICES,
                selectedIndex = AUDIO_QUALITY_CHOICES.indexOf(settings.audioQuality.name),
                onSelect = { index ->
                    onAudioSettingsChange?.invoke(settings.copy(audioQuality = AudioQuality.entries[index]))
                    picker = null
                },
                onDismiss = { picker = null },
            )
            AudioPicker.PRESET -> ValuePickerDialog(
                title = "EQUALIZER PRESET",
                choices = EQUALIZER_PRESETS.map { it.name },
                selectedIndex = EQUALIZER_PRESETS.indexOf(settings.equalizerPreset),
                onSelect = { index ->
                    val preset = EQUALIZER_PRESETS[index]
                    onAudioSettingsChange?.invoke(settings.copy(equalizerPreset = preset, equalizerBandLevels = equalizerPresetLevels(preset)))
                    picker = null
                },
                onDismiss = { picker = null },
            )
            AudioPicker.BASS_BOOST -> ValuePickerDialog(
                title = "BASS BOOST",
                choices = BASS_BOOST_STRENGTHS.map { "${it / 10}%" },
                selectedIndex = BASS_BOOST_STRENGTHS.indexOf(settings.bassBoostStrength),
                onSelect = { index ->
                    onAudioSettingsChange?.invoke(settings.copy(bassBoostStrength = BASS_BOOST_STRENGTHS[index]))
                    picker = null
                },
                onDismiss = { picker = null },
            )
            null -> Unit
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
                    detectDragGestures(
                        onDragStart = { offset -> if (heightPx > 0) update(offset.y) },
                        onDrag = { change, _ ->
                            if (heightPx > 0) {
                                change.consume()
                                update(change.position.y)
                            }
                        },
                        onDragEnd = { currentOnValueChangeFinished() },
                        onDragCancel = {},
                    )
                }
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
                    .absoluteOffset { IntOffset(0, -((heightPx - 12) * progress).roundToInt()) }
                    .size(12.dp)
                    .background(RelayColors.Paper),
            )
        }
        BasicText(levelLabel(levelMb), style = RelayType.Utility, modifier = Modifier.padding(top = 8.dp))
    }
}

/**
 * The one sheet shell: an ink scrim over the page, then a panel that slides up from the bottom.
 * The title is printed once in the header next to its close control; back and a tap outside both
 * dismiss. Pages own the top of the screen, so the hub stays the hub.
 */
@Composable
private fun RelaySheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(RelayColors.Ink.copy(alpha = 0.62f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInVertically { height -> height } + fadeIn(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RelayColors.Panel)
                        // Swallow taps on the panel: only the scrim outside dismisses.
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .navigationBarsPadding(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(title.lowercase(), style = RelayType.Kicker.copy(color = RelayColors.Signal))
                        Spacer(Modifier.weight(1f))
                        RelayIconButton(
                            icon = RelayIcons.Close,
                            description = "Close ${title.lowercase()} sheet",
                            onClick = onDismiss,
                            tint = RelayColors.Paper,
                            modifier = Modifier.background(
                                RelayColors.Line.copy(alpha = 0.55f),
                                androidx.compose.foundation.shape.CircleShape,
                            ),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 16.dp),
                        content = content,
                    )
                }
            }
        }
    }
}

@Composable
private fun ValuePickerDialog(
    title: String,
    choices: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    RelaySheet(title = title, onDismiss = onDismiss) {
        choices.forEachIndexed { index, choice ->
            val selected = index == selectedIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .semantics {
                        contentDescription = if (selected) "$choice, selected" else "Select $choice"
                    }
                    .clickable(role = Role.RadioButton) { onSelect(index) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = choice.lowercase(),
                    style = RelayType.HeroArtist.copy(
                        fontSize = 20.sp,
                        lineHeight = 24.sp,
                        color = if (selected) RelayColors.Signal else RelayColors.Paper,
                    ),
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    RelayIcon(RelayIcons.Check, description = null, tint = RelayColors.Signal, size = 20.dp)
                }
            }
        }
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
    var confirmDelete by remember(profile) { mutableStateOf(false) }
    RelaySheet(title = "SHUFFLE PROFILE", onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            MetadataField("PROFILE NAME", draft.name) { draft = draft.copy(name = it.take(32)) }
            SettingsHeading("ORDERED RULES", top = 16.dp)
            if (draft.rules.isEmpty()) {
                BasicText("No rules: unbiased normal shuffle.", style = RelayType.Metadata)
            }
            draft.rules.forEachIndexed { index, rule ->
                SettingsChoice(
                "RULE ${index + 1}",
                rule.name,
                "Change shuffle rule ${index + 1}",
            ) {
                    val choices = ShuffleGrouping.entries.filter { it == rule || it !in draft.rules }
                    val next = choices[(choices.indexOf(rule) + 1) % choices.size]
                    draft = draft.copy(rules = draft.rules.toMutableList().apply { this[index] = next })
                }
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
            SettingsChoice(
                "MISSING METADATA",
                draft.missingValue.name,
                "Choose where tracks with missing metadata appear",
            ) {
                draft = draft.copy(
                    missingValue = if (draft.missingValue == MissingShuffleValue.LAST) MissingShuffleValue.FIRST else MissingShuffleValue.LAST,
                )
            }
            SettingsHeading("IMAGE SEED", top = 16.dp)
            MetadataField("OPTIONAL SALT", draft.seedSalt) { draft = draft.copy(seedSalt = it.take(64)) }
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
            TransportAction("SAVE", "Save shuffle profile", true, { onSave(draft) }, Modifier.fillMaxWidth().padding(top = 16.dp))
            if (canDelete) {
                TransportAction(
                    if (confirmDelete) "CONFIRM DELETE PROFILE" else "DELETE PROFILE",
                    "Delete ${profile.name}",
                    true,
                    { if (confirmDelete) onDelete() else confirmDelete = true },
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
internal fun SettingsChoice(label: String, value: String, description: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics { contentDescription = description }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label.lowercase(),
            style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp),
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        BasicText(value, style = RelayType.Metadata.copy(color = RelayColors.Signal))
        RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
    }
    Rule()
}

@Composable
private fun WallpaperSettings(
    settings: RelaySettings,
    moment: WallpaperMoment,
    problem: String?,
    onSettingsChange: ((RelaySettings) -> Unit)?,
    onOpenPicker: () -> Unit,
    onEditComposition: (() -> Unit)? = null,
) {
    var selectedFilterLabel by remember { mutableStateOf(settings.wallpaperPreset.filters.firstOrNull()?.label ?: "GRAYSCALE") }
    var picker by remember { mutableStateOf<WallpaperPickerRequest?>(null) }
    val preset = settings.wallpaperPreset
    val selectedFilter = preset.filters.firstOrNull { it.label == selectedFilterLabel }
    fun save(updated: WallpaperPreset) = onSettingsChange?.invoke(settings.copy(wallpaperPreset = updated))
    fun choose(title: String, values: List<String>, selected: Int, onSelect: (Int) -> Unit) {
        picker = WallpaperPickerRequest(title, values, selected) { index -> onSelect(index); picker = null }
    }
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
            preset.activeVisualizer != WallpaperVisualizer.OFF -> problem
            else -> null
        }
        notice?.let { BasicText(it, style = RelayType.Metadata.copy(color = RelayColors.Signal), modifier = Modifier.padding(top = 8.dp)) }
        preset.warnings.forEach { warning ->
            BasicText(warning, style = RelayType.Metadata.copy(color = RelayColors.Signal), modifier = Modifier.padding(top = 8.dp))
        }
        onSettingsChange?.let { onChange ->
            SettingsChoice(
                "CANVAS",
                preset.canvas.background.name.replace('_', ' '),
                "Choose a solid or artwork-derived canvas",
            ) {
                val values = WallpaperCanvasBackground.entries
                val next = values[(values.indexOf(preset.canvas.background) + 1) % values.size]
                save(preset.copy(canvas = preset.canvas.copy(background = next)))
            }
            if (preset.canvas.background == WallpaperCanvasBackground.SOLID) {
                SettingsChoice(
                    "SOLID COLOR",
                    if (preset.canvas.solidColorArgb == 0xFFF3F0E8L) "PAPER" else "INK",
                    "Choose the solid wallpaper canvas color",
                ) {
                    val next = if (preset.canvas.solidColorArgb == 0xFFF3F0E8L) 0xFF101010 else 0xFFF3F0E8
                    save(preset.copy(canvas = preset.canvas.copy(solidColorArgb = next)))
                }
            }
            SettingsChoice(
                "ARTWORK CROP",
                preset.canvas.artworkFit.name,
                "Choose whether artwork fills or fits the wallpaper",
            ) {
                val next = if (preset.canvas.artworkFit == WallpaperArtworkFit.FILL) WallpaperArtworkFit.FIT else WallpaperArtworkFit.FILL
                save(preset.copy(canvas = preset.canvas.copy(artworkFit = next)))
            }
            SettingsChoice(
                "PAGE OFFSET",
                preset.canvas.pageOffset.name,
                "Choose whether home-screen pages shift artwork",
            ) {
                val next = if (preset.canvas.pageOffset == WallpaperPageOffset.FIXED) WallpaperPageOffset.FOLLOW else WallpaperPageOffset.FIXED
                save(preset.copy(canvas = preset.canvas.copy(pageOffset = next)))
            }
            SettingsChoice(
                "WALLPAPER METADATA",
                if (preset.showMetadata) "SHOW" else "HIDE",
                "Show or hide title, artist, and album wallpaper elements",
            ) {
                save(preset.withMetadataShown(!preset.showMetadata))
            }
            SettingsChoice(
                "LOCK SCREEN INFO",
                if (settings.showLockscreenMetadata) "SHOW" else "HIDE",
                "Show or hide title and artist in lock-screen widgets",
            ) {
                onChange(settings.copy(showLockscreenMetadata = !settings.showLockscreenMetadata))
            }
            SettingsChoice(
                "BATTERY SAVER",
                if (preset.batterySaver) "ON" else "OFF",
                "Disable audio animation and continuous progress redraws",
            ) {
                save(preset.copy(batterySaver = !preset.batterySaver))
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
                SettingsChoice("FILTER", selectedFilter?.label ?: preset.filters.first().label, "Choose an artwork filter to edit") {
                    choose("ARTWORK FILTER", preset.filters.map(ArtworkFilter::label), preset.filters.indexOf(selectedFilter).coerceAtLeast(0)) {
                        selectedFilterLabel = preset.filters[it].label
                    }
                }
            }
            selectedFilter?.let { filter ->
                when (filter) {
                    is ArtworkFilter.Grayscale -> FilterAmountChoice(filter.amount) {
                        choose("FILTER AMOUNT", NORMALIZED_STEPS.map { "$it%" }, NORMALIZED_STEPS.indexOf((filter.amount * 100).roundToInt()).coerceAtLeast(0)) { replaceSelectedFilter(filter.copy(amount = NORMALIZED_STEPS[it] / 100f)) }
                    }
                    is ArtworkFilter.Blur -> SettingsChoice("RADIUS", "${filter.radius.roundToInt()}", "Set blur radius") {
                        choose("BLUR RADIUS", FILTER_STEPS.map(Int::toString), FILTER_STEPS.indexOf(filter.radius.roundToInt()).coerceAtLeast(0)) { replaceSelectedFilter(filter.copy(radius = FILTER_STEPS[it].toFloat())) }
                    }
                    is ArtworkFilter.Duotone -> {
                        FilterAmountChoice(filter.amount) {
                            choose("FILTER AMOUNT", NORMALIZED_STEPS.map { "$it%" }, NORMALIZED_STEPS.indexOf((filter.amount * 100).roundToInt()).coerceAtLeast(0)) { replaceSelectedFilter(filter.copy(amount = NORMALIZED_STEPS[it] / 100f)) }
                        }
                        SettingsChoice("COLORS", if (filter.shadowColorArgb == 0xFF112244L) "BLUE / ORANGE" else "INK / PAPER", "Choose duotone colors") {
                            replaceSelectedFilter(if (filter.shadowColorArgb == 0xFF112244L) filter.copy(shadowColorArgb = 0xFF101010, highlightColorArgb = 0xFFF3F0E8) else filter.copy(shadowColorArgb = 0xFF112244, highlightColorArgb = 0xFFFFAA55))
                        }
                    }
                    is ArtworkFilter.BrightnessContrast -> {
                        SettingsChoice("BRIGHTNESS", "${(filter.brightness * 100).roundToInt()}%", "Set brightness") {
                            choose("BRIGHTNESS", SIGNED_STEPS.map { "$it%" }, SIGNED_STEPS.indexOf((filter.brightness * 100).roundToInt()).coerceAtLeast(0)) { replaceSelectedFilter(filter.copy(brightness = SIGNED_STEPS[it] / 100f)) }
                        }
                        SettingsChoice("CONTRAST", "${(filter.contrast * 100).roundToInt()}%", "Set contrast") {
                            choose("CONTRAST", CONTRAST_STEPS.map { "$it%" }, CONTRAST_STEPS.indexOf((filter.contrast * 100).roundToInt()).coerceAtLeast(0)) { replaceSelectedFilter(filter.copy(contrast = CONTRAST_STEPS[it] / 100f)) }
                        }
                    }
                    is ArtworkFilter.Vignette -> FilterAmountChoice(filter.strength) {
                        choose("FILTER AMOUNT", NORMALIZED_STEPS.map { "$it%" }, NORMALIZED_STEPS.indexOf((filter.strength * 100).roundToInt()).coerceAtLeast(0)) { replaceSelectedFilter(filter.copy(strength = NORMALIZED_STEPS[it] / 100f)) }
                    }
                    is ArtworkFilter.Grain -> FilterAmountChoice(filter.strength) {
                        choose("FILTER AMOUNT", NORMALIZED_STEPS.map { "$it%" }, NORMALIZED_STEPS.indexOf((filter.strength * 100).roundToInt()).coerceAtLeast(0)) { replaceSelectedFilter(filter.copy(strength = NORMALIZED_STEPS[it] / 100f)) }
                    }
                }
                TransportAction("REMOVE FILTER", "Remove ${filter.label}", true, {
                    val remaining = preset.filters.filterNot { it.label == filter.label }
                    selectedFilterLabel = remaining.firstOrNull()?.label ?: "GRAYSCALE"
                    save(preset.copy(filters = remaining))
                }, Modifier.fillMaxWidth().padding(top = 4.dp))
            }
            val missingFilters = WALLPAPER_FILTER_LABELS.filter { label -> preset.filters.none { it.label == label } }
            TransportAction("ADD FILTER", "Add a cached static artwork filter", missingFilters.isNotEmpty(), {
                choose("ADD FILTER", missingFilters, -1) { index ->
                    selectedFilterLabel = missingFilters[index]
                    save(preset.copy(filters = preset.filters + defaultArtworkFilter(missingFilters[index])))
                }
            }, Modifier.fillMaxWidth().padding(top = 8.dp))

            SettingsChoice(
                "VISUALIZER",
                preset.visualizer.name,
                "Choose the wallpaper visualizer",
            ) {
                val values = WallpaperVisualizer.entries
                choose("VISUALIZER", values.map(WallpaperVisualizer::name), values.indexOf(preset.visualizer)) {
                    save(preset.withVisualizer(values[it]))
                }
            }
            SettingsChoice(
                "SOUND REACTIVE",
                if (preset.soundReactive) "ON" else "OFF",
                "Allow the wallpaper to react to Relay playback; Android will request microphone permission",
            ) {
                save(preset.withSoundReactive(!preset.soundReactive))
            }
            TransportAction("RESET PRESET", "Reset wallpaper composition and filters", true, {
                selectedFilterLabel = "GRAYSCALE"
                save(WallpaperPreset())
            }, Modifier.fillMaxWidth().padding(top = 12.dp))
        }
        TransportAction(
            "OPEN SYSTEM PICKER",
            "Preview and enable Relay album art wallpaper",
            true,
            onOpenPicker,
            Modifier.fillMaxWidth().padding(top = 16.dp),
        )
    }
    picker?.let { request ->
        ValuePickerDialog(request.title, request.choices, request.selectedIndex, request.onSelect) { picker = null }
    }
}

@Composable
private fun FilterAmountChoice(value: Float, onClick: () -> Unit) {
    SettingsChoice("AMOUNT", "${(value * 100).roundToInt()}%", "Set filter amount") {
        onClick()
    }
}

private data class WallpaperPickerRequest(
    val title: String,
    val choices: List<String>,
    val selectedIndex: Int,
    val onSelect: (Int) -> Unit,
)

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

private fun <T> List<T>.swap(first: Int, second: Int): List<T> = toMutableList().apply {
    val item = this[first]
    this[first] = this[second]
    this[second] = item
}

private val WALLPAPER_ELEMENT_LABELS = listOf("ARTWORK", "TITLE", "ARTIST", "ALBUM", "CLOCK", "PROGRESS")
private val WALLPAPER_FILTER_LABELS = listOf("GRAYSCALE", "BLUR", "DUOTONE", "BRIGHTNESS / CONTRAST", "VIGNETTE", "GRAIN")
private val NORMALIZED_STEPS = (0..100 step 10).toList()
private val SIZE_STEPS = listOf(1, 10, 25, 50, 75, 100)
private val HEIGHT_STEPS = listOf(1, 5, 10, 25, 50, 75, 100)
private val FILTER_STEPS = listOf(0, 5, 10, 15, 20, 25)
private val SIGNED_STEPS = listOf(-100, -50, -25, 0, 25, 50, 100)
private val CONTRAST_STEPS = listOf(25, 50, 75, 100, 125, 150, 200)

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
            RelayTextField(
                value = address,
                onValueChange = { address = it.take(128) },
                textStyle = RelayType.Metadata.copy(color = RelayColors.Paper),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).border(1.dp, RelayColors.Line).padding(12.dp)
                    .semantics { contentDescription = "LAN sync host address and port" },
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
                TransportAction("CONFIRM", "Confirm this LAN sync pairing code", true, { onConfirmLanSync(true) }, Modifier.weight(1f))
                TransportAction("CANCEL", "Cancel LAN sync pairing", true, { onConfirmLanSync(false) }, Modifier.weight(1f))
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
                    TransportAction("UNPAIR", "Remove ${device.name} from trusted Relay devices", true, { onUnpairDevice(device.id) }, Modifier.weight(1f))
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
            RelayTextField(
                value = playTogetherAddress,
                onValueChange = { playTogetherAddress = it.take(128) },
                textStyle = RelayType.Metadata.copy(color = RelayColors.Paper),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).border(1.dp, RelayColors.Line).padding(12.dp)
                    .semantics { contentDescription = "Play Together host address and port" },
            )
            TransportAction("JOIN PLAY TOGETHER", "Join a foreground synchronized-playback host", playTogetherAddress.isNotBlank(), { onJoinPlayTogether(playTogetherAddress) }, Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        if (playTogether.awaitingConfirmation) {
            BasicText("VERIFY CODE · ${playTogether.pairingCode}", style = RelayType.Title, modifier = Modifier.padding(top = 12.dp))
            BasicText("Peer ${playTogether.peerFingerprint}. Confirm only if both devices show this code.", style = RelayType.Metadata, modifier = Modifier.padding(top = 4.dp))
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransportAction("CONFIRM", "Confirm this Play Together pairing code", true, { onConfirmPlayTogether(true) }, Modifier.weight(1f))
                TransportAction("CANCEL", "Cancel Play Together pairing", true, { onConfirmPlayTogether(false) }, Modifier.weight(1f))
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
                SettingsChoice(conflict.description, "KEEP LOCAL", "Dismiss sync conflict ${conflict.description}") {
                    onDismissConflict(conflict.id)
                }
                if (conflict.canUseReceived) {
                    TransportAction(
                        "USE RECEIVED VALUE",
                        "Replace local value for ${conflict.description}",
                        true,
                        { onUseReceived(conflict.id) },
                        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                    )
                }
            }
        }
    }
}

private enum class PlaybackPicker { SPEED, FADE_IN, FADE_OUT, CROSSFADE, SHUFFLE_PROFILE }
private enum class AudioPicker { QUALITY, PRESET, BASS_BOOST }

private val AUDIO_QUALITY_CHOICES = AudioQuality.entries.map { it.name }

private val FADE_DURATIONS = listOf(0, 250, 500, 1_000, 2_000, 4_000)
private val EQUALIZER_PRESETS = listOf(EqualizerPreset.FLAT, EqualizerPreset.BASS, EqualizerPreset.TREBLE, EqualizerPreset.VOCAL)
private val BASS_BOOST_STRENGTHS = listOf(0, 250, 500, 750, 1_000)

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
) {
    var confirmDeleteAll by remember { mutableStateOf(false) }
    val totalDownloadBytes = downloads.sumOf { it.sizeBytes }
    val limitGb = settings.downloadStorageLimitGb
    val limitBytes = limitGb * 1024L * 1024L * 1024L
    val isExceeded = limitGb > 0 && totalDownloadBytes > limitBytes
    val nextLimitGb = when (limitGb) {
        0 -> 1
        1 -> 2
        2 -> 5
        5 -> 10
        10 -> 20
        else -> 0
    }

    Column {
        BasicText(
            if (!downloadsMusic) "Relay lists and plays the music in this folder and the folders inside it."
            else if (hasStorageRoot) "Relay indexes music and downloads here. Sync and backups remain separate." else "Choose a Relay folder for music, downloads, sync, and backups.",
            style = RelayType.Metadata,
        )
        TransportAction(
            if (hasStorageRoot) "CHANGE FOLDER" else "CHOOSE FOLDER",
            "Choose Relay storage folder",
            true,
            onChooseStorageRoot,
            Modifier.fillMaxWidth().padding(top = 16.dp),
        )
        if (!downloadsMusic) return@Column

        SettingsValueRow(
            label = "storage limit",
            value = if (limitGb == 0) "unlimited" else "$limitGb gb",
            description = "Download storage limit ${if (limitGb == 0) "unlimited" else "$limitGb gigabytes"}",
            onClick = { onDownloadLimitChange(nextLimitGb) },
        )

        SettingsValueRow(
            label = "auto cleanup",
            value = if (settings.downloadAutoCleanup) "enabled" else "disabled",
            description = "Automatic download cleanup ${if (settings.downloadAutoCleanup) "enabled" else "disabled"}",
            onClick = { onDownloadAutoCleanupChange(!settings.downloadAutoCleanup) },
        )

        BasicText(
            if (settings.downloadAutoCleanup) "Automatically deletes oldest downloads when storage limit is exceeded." else "Manually clean up downloads when storage limit is exceeded.",
            style = RelayType.Metadata,
            modifier = Modifier.padding(top = 4.dp),
        )

        if (isExceeded) {
            val exceededBytes = totalDownloadBytes - limitBytes
            TransportAction(
                label = "EVICT EXCEEDED (${formatFileSize(exceededBytes)})",
                description = "Delete oldest downloads exceeding storage limit",
                enabled = true,
                onClick = onEvictExceededDownloads,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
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
            TransportAction(
                label = if (confirmDeleteAll) "CONFIRM DELETE ALL" else "DELETE ALL DOWNLOADS",
                description = "Delete every downloaded file",
                enabled = true,
                onClick = { if (confirmDeleteAll) { onDeleteAllDownloads(); confirmDeleteAll = false } else confirmDeleteAll = true },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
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
                    TransportAction(
                        label = "DELETE",
                        description = "Delete the download for ${download.title}",
                        enabled = true,
                        onClick = { onDeleteDownload(download.sourceId, download.trackId) },
                        modifier = Modifier.padding(start = 8.dp),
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
            SettingsValueRow(
                label = "auto backup",
                value = settings.backupSchedule.name.lowercase(),
                description = "Automatic backup ${settings.backupSchedule.name.lowercase()}",
                onClick = { onBackupScheduleChange(settings.backupSchedule.next()) },
            )
            if (settings.backupSchedule != BackupSchedule.OFF) {
                SettingsValueRow(
                    label = "delete auto after",
                    value = settings.autoBackupExpiryDays.label().lowercase(),
                    description = "Delete automatic backups after ${settings.autoBackupExpiryDays} days",
                    onClick = { onAutoBackupExpiryChange(settings.autoBackupExpiryDays.nextExpiryDays()) },
                )
            }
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
                    TransportAction("REMOVE", "Remove ${repository.name}", true, { onRemoveTrustedRepository(repository.id) }, Modifier.weight(1f))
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
        MetadataField("ADD REPOSITORY (OWNER/REPO OR URL)", descriptorUrl, { descriptorUrl = it; error = null })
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
        MetadataField("REPOSITORY ID", id, { id = it.lowercase(); error = null })
        MetadataField("NAME", name, { name = it; error = null })
        MetadataField("HTTPS INDEX URL", indexUrl, { indexUrl = it; error = null })
        MetadataField("P-256 PUBLIC KEY (BASE64)", signingKey, { signingKey = it; error = null })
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
        }, Modifier.fillMaxWidth().padding(top = 12.dp))
        error?.let { BasicText(it, style = RelayType.Metadata.copy(color = RelayColors.Danger), modifier = Modifier.padding(top = 8.dp)) }
    }
}

internal fun BackupSchedule.next(): BackupSchedule = when (this) {
    BackupSchedule.OFF -> BackupSchedule.WEEKLY
    BackupSchedule.WEEKLY -> BackupSchedule.DAILY
    BackupSchedule.DAILY -> BackupSchedule.OFF
}

internal fun Int.nextExpiryDays(): Int = when (this) {
    7 -> 30
    30 -> 90
    else -> 7
}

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
    onDebugScrobble: (() -> Unit)?,
    onLastFmAction: () -> Unit,
) {
    val action = when (connectionState) {
        LastFmConnectionState.SETUP_REQUIRED -> null
        LastFmConnectionState.DISCONNECTED -> "CONNECT LAST.FM"
        LastFmConnectionState.AUTHORIZING -> "FINISH CONNECTION"
        LastFmConnectionState.CONNECTED -> "DISCONNECT LAST.FM"
        LastFmConnectionState.ERROR -> "RETRY LAST.FM"
    }
    Column {
        BasicText("LAST.FM ${if (connectionState == LastFmConnectionState.CONNECTED) "CONNECTED" else "NOT CONNECTED"}", style = RelayType.Metadata)
        action?.let { TransportAction(it, it.lowercase(), true, onLastFmAction, Modifier.fillMaxWidth().padding(top = 16.dp)) }
        onDebugScrobble?.let { TransportAction("DEBUG SCROBBLE", "Send debug scrobble", true, it, Modifier.fillMaxWidth().padding(top = 8.dp)) }
        errorMessage?.let { BasicText(it, style = RelayType.Metadata.copy(color = RelayColors.Danger), modifier = Modifier.padding(top = 12.dp)) }
    }
}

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
                        TransportAction(
                            label = "REMOVE",
                            description = "Remove theme ${pack.name}",
                            enabled = true,
                            onClick = { onRemoveThemePack(pack.id) },
                            modifier = Modifier.weight(1f),
                        )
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


@Composable
private fun SettingsValueRow(
    label: String,
    value: String,
    description: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics { contentDescription = description }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            label,
            style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp),
            modifier = Modifier.weight(1f),
        )
        BasicText(value, style = RelayType.Metadata.copy(color = RelayColors.Signal))
        RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
    }
    Rule()
}
