package dev.relay.music.settings

import dev.relay.music.extension.RepositoryDescriptor
import dev.relay.music.extension.ThemePack
import dev.relay.music.extension.builtInThemePacks
import dev.relay.music.haptics.HapticIntensity
import dev.relay.music.playback.ShuffleProfile
import dev.relay.music.playback.offeredShuffles
import dev.relay.music.wallpaper.WallpaperPreset
import dev.relay.music.extension.InstalledExtension
import kotlinx.coroutines.flow.StateFlow

enum class BackupSchedule { OFF, WEEKLY, DAILY }

/** Host-wide preference passed to source extensions. Extensions map it to their own tiers. */
enum class AudioQuality(val sourceValue: String) {
    HIGH("high"),
    MEDIUM("medium"),
    LOW("low"),
}

enum class EqualizerPreset {
    FLAT,
    BASS,
    TREBLE,
    VOCAL,
    CUSTOM,
}

const val EQUALIZER_BAND_COUNT = 5
const val EQUALIZER_MIN_LEVEL_MB = -1_200
const val EQUALIZER_MAX_LEVEL_MB = 1_200
const val RELAY_SETTINGS_SCHEMA_VERSION = 14

fun equalizerPresetLevels(preset: EqualizerPreset): List<Int> = when (preset) {
    EqualizerPreset.FLAT, EqualizerPreset.CUSTOM -> List(EQUALIZER_BAND_COUNT) { 0 }
    EqualizerPreset.BASS -> listOf(600, 400, 100, 0, -100)
    EqualizerPreset.TREBLE -> listOf(-100, 0, 100, 400, 600)
    EqualizerPreset.VOCAL -> listOf(-200, 100, 500, 200, -100)
}

fun normalizedEqualizerBands(levels: List<Int>): List<Int> = List(EQUALIZER_BAND_COUNT) { index ->
    levels.getOrNull(index)?.coerceIn(EQUALIZER_MIN_LEVEL_MB, EQUALIZER_MAX_LEVEL_MB) ?: 0
}

data class RelaySettings(
    val schemaVersion: Int = RELAY_SETTINGS_SCHEMA_VERSION,
    val resumeQueue: Boolean = true,
    val playbackSpeed: Float = 1f,
    val fadeInMs: Int = 0,
    val fadeOutMs: Int = 0,
    val crossfadeMs: Int = 0,
    val equalizerEnabled: Boolean = false,
    val equalizerPreset: EqualizerPreset = EqualizerPreset.FLAT,
    val equalizerBandLevels: List<Int> = List(EQUALIZER_BAND_COUNT) { 0 },
    val bassBoostStrength: Int = 0,
    val loudnessNormalization: Boolean = false,
    /** Shared by streaming and downloads; source extensions choose the nearest tier they have. */
    val audioQuality: AudioQuality = AudioQuality.HIGH,
    val shuffleProfiles: List<ShuffleProfile> = listOf(ShuffleProfile()),
    val activeShuffleProfileId: String = "default",
    val storageRootUri: String? = null,
    val backupSchedule: BackupSchedule = BackupSchedule.OFF,
    val autoBackupExpiryDays: Int = 30,
    val downloadStorageLimitGb: Int = 0,
    val downloadAutoCleanup: Boolean = false,
    val trustedRepositories: List<RepositoryDescriptor> = emptyList(),
    val installedExtensions: List<InstalledExtension> = emptyList(),
    /** Non-secret source preference values, keyed by extension ID then setting ID. */
    val sourceSettings: Map<String, Map<String, String>> = emptyMap(),
    /** Imported data-only theme packs and the one currently applied. */
    val themePacks: List<ThemePack> = builtInThemePacks,
    val activeThemePackId: String? = null,
    /** Lock-screen widgets hide title/artist unless the user opts in. */
    val showLockscreenMetadata: Boolean = false,
    /** Static system-wallpaper choices. No artwork, URLs, or playback data is persisted here. */
    val wallpaperPreset: WallpaperPreset = WallpaperPreset(),
    /** Global strength of interaction haptics; themes may remap patterns per action. */
    val hapticIntensity: HapticIntensity = HapticIntensity.MEDIUM,
    /** The user's own look, on top of the active theme. */
    val appearance: Appearance = Appearance(),
    /** More folders whose songs are in the library. Downloads, backups and sync stay in the main one. */
    val extraFolderUris: List<String> = emptyList(),
    /** Whether the first setup was finished or skipped on this device. */
    val setupSeen: Boolean = false,
)

fun RelaySettings.activeShuffleProfile(): ShuffleProfile =
    shuffleProfiles.firstOrNull { it.id == activeShuffleProfileId }
        ?: shuffleProfiles.firstOrNull()
        ?: ShuffleProfile()

fun RelaySettings.withActiveShuffleProfile(profile: ShuffleProfile): RelaySettings {
    val normalized = profile.copy(
        name = profile.name.trim().take(32).ifBlank { "PROFILE" },
        rules = profile.rules.distinct().take(6),
        seedSalt = profile.seedSalt.trim().take(64),
    )
    val profiles = shuffleProfiles.filterNot { it.id == normalized.id } + normalized
    return copy(shuffleProfiles = profiles, activeShuffleProfileId = normalized.id)
}

/** A built-in way of shuffling is kept with the listener's own once it is chosen. */
fun RelaySettings.withActiveShuffleProfileId(profileId: String): RelaySettings {
    val chosen = offeredShuffles(shuffleProfiles).firstOrNull { it.id == profileId } ?: activeShuffleProfile()
    return copy(
        shuffleProfiles = if (chosen in shuffleProfiles) shuffleProfiles else shuffleProfiles + chosen,
        activeShuffleProfileId = chosen.id,
    )
}

interface SettingsStore {
    val settings: StateFlow<RelaySettings>
    suspend fun save(settings: RelaySettings)
}

/** The equaliser in one word, "off" while it is switched off. */
val RelaySettings.equalizerName: String get() = if (equalizerEnabled) equalizerPreset.name.lowercase() else "off"

/**
 * Off, then each preset in turn. Bands the listener set themselves are only switched on and off,
 * because choosing a preset writes over them.
 */
fun RelaySettings.withNextEqualizer(): RelaySettings {
    if (equalizerPreset == EqualizerPreset.CUSTOM) return copy(equalizerEnabled = !equalizerEnabled)
    val steps = listOf(EqualizerPreset.BASS, EqualizerPreset.TREBLE, EqualizerPreset.VOCAL)
    val next = steps.getOrNull(if (equalizerEnabled) steps.indexOf(equalizerPreset) + 1 else 0)
        ?: return copy(equalizerEnabled = false)
    return copy(equalizerEnabled = true, equalizerPreset = next, equalizerBandLevels = equalizerPresetLevels(next))
}
