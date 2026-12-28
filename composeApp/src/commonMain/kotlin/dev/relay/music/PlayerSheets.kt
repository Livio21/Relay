package dev.relay.music

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.relay.music.model.Playlist
import dev.relay.music.model.SleepTimer
import dev.relay.music.model.Track
import dev.relay.music.playback.RepeatMode
import dev.relay.music.playback.ShuffleProfile
import dev.relay.music.player.PressPoint
import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.ui.RelayType

/** What the submenus behind a held control can change, besides the player's own functions. */
internal class HeldOptions(
    val shuffleProfiles: List<ShuffleProfile> = emptyList(),
    val shuffleProfileId: String? = null,
    val onShuffleProfile: (String) -> Unit = {},
    val playlists: List<Playlist> = emptyList(),
    val onAddToPlaylist: (Long, List<Track>) -> Unit = { _, _ -> },
    val onCreateAndAddToPlaylist: (String, List<Track>) -> Unit = { _, _ -> },
    val onSaveQueue: ((String) -> Unit)? = null,
    val onClearQueue: () -> Unit = {},
    /** Null where the visualiser can't run. */
    val onVisualizer: ((VisualizerChoice) -> Unit)? = null,
    val visualizer: VisualizerChoice = VisualizerChoice.OFF,
    val onVisualizerFills: (Boolean) -> Unit = {},
    val visualizerFills: Boolean = false,
    /** What this album has instead of the material for every album. */
    val albumMaterial: CoverMaterial? = null,
    /** Null where the song has no album. */
    val onAlbumMaterial: ((CoverMaterial?) -> Unit)? = null,
    val speed: Float = 1f,
    val onSpeed: ((Float) -> Unit)? = null,
    val equalizer: String = "off",
    val onNextEqualizer: (() -> Unit)? = null,
    val onOpenSound: (() -> Unit)? = null,
    val onOpenAlbum: (() -> Unit)? = null,
    val onOpenArtist: (() -> Unit)? = null,
    val onEditDetails: (() -> Unit)? = null,
)

@Composable
private fun SheetRows(rows: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 8.dp), content = rows)

internal fun materialName(own: CoverMaterial?): String = own?.label ?: "Same as the others"

/** One of several choices, with the one in use marked. */
@Composable
private fun ChoiceRow(label: String, description: String, chosen: Boolean, onChoose: () -> Unit) =
    OptionRow(label, description, onChoose, value = if (chosen) "on" else "")

@Composable
internal fun HeldSheet(player: PlayerFunctions, sheet: PlayerSheet) {
    val held = player.held
    val close = { player.onSheet(null) }
    when (sheet) {
        PlayerSheet.QUEUE, PlayerSheet.OPTIONS -> Unit
        PlayerSheet.COVER -> CoverRows(player)
        PlayerSheet.COVER_MATERIAL -> SheetRows {
            (listOf(null) + CoverMaterial.entries).forEach { material ->
                val name = materialName(material).lowercase()
                ChoiceRow(name, "Material for ${player.album}: $name", material == held.albumMaterial) {
                    held.onAlbumMaterial?.invoke(material)
                    close()
                }
            }
        }
        PlayerSheet.SHUFFLE -> SheetRows {
            val on = player.playback.shuffleEnabled
            player.options.onShuffleEnabledChange?.let {
                OptionRow("shuffle", "Turn playback shuffle ${if (on) "off" else "on"}", { it(!on) }, value = if (on) "on" else "off")
            }
            player.options.onReshuffle?.let {
                OptionRow("shuffle again", "Put the queue in a new order", it, value = "", enabled = player.playback.queue.size > 1)
            }
            held.shuffleProfiles.forEach { profile ->
                val name = profile.name.lowercase()
                ChoiceRow(name, "Shuffle with $name", profile.id == held.shuffleProfileId) { held.onShuffleProfile(profile.id) }
            }
            player.options.onOpenShuffleSettings?.let { OptionRow("shuffle settings", "Change how each way of shuffling works", it) }
        }
        PlayerSheet.REPEAT -> SheetRows {
            RepeatMode.entries.forEach { mode ->
                ChoiceRow(repeatName(mode), repeatName(mode), mode == player.playback.repeatMode) {
                    player.options.onRepeatModeChange?.invoke(mode)
                    close()
                }
            }
        }
        PlayerSheet.PLAYLISTS -> player.track?.let { track ->
            SheetRows {
                OptionRow(
                    "liked songs",
                    player.label(PressPoint.FAVOURITE),
                    { player.press(PressPoint.FAVOURITE) },
                    value = if (player.favourite) "added" else "",
                )
                PlaylistChoices(
                    what = track.title,
                    playlists = held.playlists,
                    onPick = { held.onAddToPlaylist(it, listOf(track)); close() },
                    onCreateAndAdd = { held.onCreateAndAddToPlaylist(it, listOf(track)); close() },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        PlayerSheet.QUEUE_OPTIONS -> QueueRows(player, close)
        PlayerSheet.SLEEP -> SheetRows {
            SleepTimer.entries.forEach { timer ->
                val chosen = timer == player.options.sleepTimer
                val left = player.options.sleepLeftMs().takeIf { chosen }?.let(::sleepLeft)
                OptionRow(
                    timer.label.lowercase(),
                    if (timer == SleepTimer.OFF) "Turn the sleep timer off" else "Pause after ${timer.label.lowercase()}",
                    { player.options.onSelectSleepTimer?.invoke(timer); close() },
                    value = left ?: if (chosen) "on" else "",
                )
            }
        }
    }
}

/** The song's cover: how it moves with the music, how the music sounds, and where the song belongs. */
@Composable
private fun CoverRows(player: PlayerFunctions) = SheetRows {
    val held = player.held
    held.onVisualizer?.let { choose ->
        OptionRow("visualiser", "Change the visualiser", { choose(held.visualizer.next()) }, value = held.visualizer.label)
        if (held.visualizer != VisualizerChoice.OFF) OptionRow(
            "fill the screen",
            if (held.visualizerFills) "Show the visualiser on the cover" else "Show the visualiser behind the whole player",
            { held.onVisualizerFills(!held.visualizerFills) },
            value = if (held.visualizerFills) "on" else "off",
        )
    }
    if (held.onAlbumMaterial != null) OptionRow(
        "material for this album",
        "Choose the material for ${player.album}",
        { player.onSheet(PlayerSheet.COVER_MATERIAL) },
        value = materialName(held.albumMaterial).lowercase(),
    )
    held.onSpeed?.let { change ->
        OptionRow("speed", "Change the playback speed", { change(nextSpeed(held.speed)) }, value = "${held.speed}×")
    }
    held.onNextEqualizer?.let { OptionRow("equaliser", "Change the equaliser preset", it, value = held.equalizer) }
    held.onOpenSound?.let { OptionRow("sound settings", "Open the sound settings", it) }
    held.onOpenAlbum?.let { OptionRow("go to album", "Open ${player.album}", it) }
    held.onOpenArtist?.let { OptionRow("go to artist", "Open ${player.artist}", it) }
    held.onEditDetails?.let { OptionRow("edit details and cover", "Edit the details of ${player.title}", it) }
    if (player.options.onSelectSleepTimer != null) OptionRow(
        "sleep timer",
        "Choose when playback should pause",
        { player.onSheet(PlayerSheet.SLEEP) },
        value = player.options.sleepValue,
    )
}

@Composable
private fun QueueRows(player: PlayerFunctions, close: () -> Unit) {
    val held = player.held
    val count = player.playback.queue.size
    var name by remember { mutableStateOf("") }
    var sure by remember { mutableStateOf(false) }
    SheetRows {
        OptionRow("edit the queue", "Reorder or remove queued tracks", player.onEditQueue)
        OptionRow(
            if (sure) "tap again to clear ${trackCountLabel(count)}" else "clear the queue",
            if (sure) "Clear ${trackCountLabel(count)} from the queue" else "Clear the queue",
            { if (sure) { held.onClearQueue(); close() } else sure = true },
            value = "",
            enabled = count > 0,
        )
        held.onSaveQueue?.let { save ->
            BasicText(
                "Save these ${trackCountLabel(count)} as a playlist",
                style = RelayType.Metadata,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp),
            )
            NewPlaylistField(name, { name = it }, "SAVE", "Save the queue as a playlist", { save(name); close() }, Modifier.padding(horizontal = 16.dp))
        }
    }
}

private fun repeatName(mode: RepeatMode) = when (mode) {
    RepeatMode.OFF -> "don't repeat"
    RepeatMode.ALL -> "repeat the queue"
    RepeatMode.ONE -> "repeat this track"
}

internal val PLAYBACK_SPEEDS = listOf(0.75f, 0.9f, 1f, 1.1f, 1.25f, 1.5f, 2f)

internal fun nextSpeed(speed: Float): Float = PLAYBACK_SPEEDS.firstOrNull { it > speed + 0.001f } ?: PLAYBACK_SPEEDS.first()

private fun VisualizerChoice.next() = VisualizerChoice.entries[(ordinal + 1) % VisualizerChoice.entries.size]

/** "12 min left", and seconds in the last minute. */
internal fun sleepLeft(ms: Long): String = if (ms > 60_000) "${(ms + 59_999) / 60_000} min left" else "${(ms.coerceAtLeast(0) + 999) / 1_000} s left"
