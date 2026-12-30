package dev.relay.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import dev.relay.music.model.Playlist
import dev.relay.music.model.SleepTimer
import dev.relay.music.model.SongFact
import dev.relay.music.model.SongInfo
import dev.relay.music.model.Track
import dev.relay.music.model.knownFacts
import dev.relay.music.playback.RepeatMode
import dev.relay.music.playback.PICTURE_SHUFFLE
import dev.relay.music.playback.ShuffleProfile
import dev.relay.music.player.PressPoint
import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayType

/** What the submenus behind a held control can change, besides the player's own functions. */
internal class HeldOptions(
    val shuffleProfiles: List<ShuffleProfile> = emptyList(),
    val shuffleProfileId: String? = null,
    val onShuffleProfile: (String) -> Unit = {},
    /** Null where no picture can be chosen. */
    val onShuffleFromPicture: (() -> Unit)? = null,
    val playlists: List<Playlist> = emptyList(),
    val onAddToPlaylist: (Long, List<Track>) -> Unit = { _, _ -> },
    val onCreateAndAddToPlaylist: (String, List<Track>) -> Unit = { _, _ -> },
    val onSaveQueue: ((String) -> Unit)? = null,
    val onClearQueue: () -> Unit = {},
    /** Null where the visualiser can't run. */
    val onVisualizer: ((VisualizerChoice) -> Unit)? = null,
    val visualizer: VisualizerChoice = VisualizerChoice.OFF,
    val onOpenVisualizer: (() -> Unit)? = null,
    val onVisualizerFills: (Boolean) -> Unit = {},
    val visualizerFills: Boolean = false,
    /** What this album has instead of the material for every album. */
    val albumMaterial: CoverMaterial? = null,
    /** Null where the song has no album. */
    val onAlbumMaterial: ((CoverMaterial?) -> Unit)? = null,
    /** Whether what stands in front on this cover moves more. */
    val albumDepth: Boolean = false,
    val onAlbumDepth: ((Boolean) -> Unit)? = null,
    val speed: Float = 1f,
    val onSpeed: ((Float) -> Unit)? = null,
    val equalizer: String = "off",
    val onNextEqualizer: (() -> Unit)? = null,
    val onOpenSound: (() -> Unit)? = null,
    val onOpenAlbum: (() -> Unit)? = null,
    val onOpenArtist: (() -> Unit)? = null,
    val onEditDetails: (() -> Unit)? = null,
    /** What is known about the song; null until it was asked for. */
    val songInfo: SongInfo? = null,
    val onFindSongInfo: () -> Unit = {},
    /** What can be done with a song in the queue. */
    val songs: SongActions? = null,
    val onRemoveFromQueue: (Int) -> Unit = {},
)

@Composable
private fun SheetRows(rows: @Composable ColumnScope.() -> Unit) = CompositionLocalProvider(LocalInSheet provides true) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 8.dp), content = rows)
}

internal fun materialName(own: CoverMaterial?): String = own?.label ?: "Same as the others"

@Composable
internal fun HeldSheet(player: PlayerFunctions, sheet: PlayerSheet) {
    val held = player.held
    val close = { player.onSheet(null) }
    when (sheet) {
        PlayerSheet.QUEUE, PlayerSheet.OPTIONS -> Unit
        PlayerSheet.COVER -> CoverRows(player)
        PlayerSheet.SONG -> SongRows(player)
        PlayerSheet.COVER_MATERIAL -> SheetRows {
            (listOf(null) + CoverMaterial.entries).forEach { material ->
                val name = materialName(material).lowercase()
                TickRow(name, material == held.albumMaterial, "Material for ${player.album}: $name") {
                    held.onAlbumMaterial?.invoke(material)
                    close()
                }
            }
        }
        PlayerSheet.SHUFFLE -> SheetRows {
            val on = player.playback.shuffleEnabled
            player.options.onShuffleEnabledChange?.let {
                SwitchRow("shuffle", on, "Playback shuffle", onChange = it)
            }
            player.options.onReshuffle?.let {
                OptionRow("shuffle again", "Put the queue in a new order", it, value = "", enabled = player.playback.queue.size > 1)
            }
            held.shuffleProfiles.forEach { profile ->
                val name = profile.name.lowercase()
                TickRow(name, profile.id == held.shuffleProfileId, "Shuffle with $name") { held.onShuffleProfile(profile.id) }
            }
            held.onShuffleFromPicture?.let {
                val another = held.shuffleProfiles.any { profile -> profile.id == PICTURE_SHUFFLE }
                OptionRow(if (another) "choose another picture" else "shuffle from a picture", "The same picture always gives the same order", { it(); close() })
            }
            player.options.onOpenShuffleSettings?.let { OptionRow("shuffle settings", "Change how each way of shuffling works", it) }
        }
        PlayerSheet.REPEAT -> SheetRows {
            RepeatMode.entries.forEach { mode ->
                TickRow(repeatName(mode), mode == player.playback.repeatMode) {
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
                TickRow(
                    timer.label.lowercase() + left?.let { " · $it" }.orEmpty(),
                    chosen,
                    if (timer == SleepTimer.OFF) "Turn the sleep timer off" else "Pause after ${timer.label.lowercase()}",
                ) { player.options.onSelectSleepTimer?.invoke(timer); close() }
            }
        }
    }
}

/** The song's cover: how it moves with the music, how the music sounds, and where the song belongs. */
@Composable
private fun CoverRows(player: PlayerFunctions) = SheetRows {
    val held = player.held
    held.onVisualizer?.let { choose ->
        PickerRow("visualiser", listOf(VisualizerChoice.OFF) + shownVisualizers, held.visualizer, "Change the visualiser", name = { it.label }, onSelect = choose)
        if (held.visualizer != VisualizerChoice.OFF) SwitchRow(
            "fill the screen",
            held.visualizerFills,
            "Show the visualiser behind the whole player",
            onChange = held.onVisualizerFills,
        )
        held.onOpenVisualizer?.let { OptionRow("visualiser on the whole screen", "Open the visualiser, its options and packs", it) }
    }
    if (held.onAlbumMaterial != null) OptionRow(
        "material for this album",
        "Choose the material for ${player.album}",
        { player.onSheet(PlayerSheet.COVER_MATERIAL) },
        value = materialName(held.albumMaterial).lowercase(),
    )
    held.onAlbumDepth?.let { SwitchRow("depth for this album", held.albumDepth, "What stands in front on the cover of ${player.album} moves more", onChange = it) }
    held.onSpeed?.let { change ->
        PickerRow("speed", PLAYBACK_SPEEDS, PLAYBACK_SPEEDS.minBy { kotlin.math.abs(it - held.speed) }, "Change the playback speed", name = { "$it×" }, onSelect = change)
    }
    held.onNextEqualizer?.let { OptionRow("equaliser", "Change the equaliser preset", it, value = held.equalizer) }
    held.onOpenSound?.let { OptionRow("sound settings", "Open the sound settings", it) }
    if (player.track != null) OptionRow("about this song", "Show the credits of ${player.title}", { player.onSheet(PlayerSheet.SONG) })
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

/** Everything that is known about the song, and nothing about what isn't. */
@Composable
private fun SongRows(player: PlayerFunctions) = SheetRows {
    val track = player.track ?: return@SheetRows
    val held = player.held
    LaunchedEffect(track.id, track.musicBrainzId) { held.onFindSongInfo() }
    Fact(SongFact("song", player.title))
    val artist = SongFact("artist", player.artist)
    held.onOpenArtist?.let { FactRow(artist, "Open ${player.artist}", it) } ?: Fact(artist)
    if (!track.album.isNullOrBlank()) SongFact("album", player.album).let { album ->
        held.onOpenAlbum?.let { FactRow(album, "Open ${player.album}", it) } ?: Fact(album)
    }
    track.knownFacts().forEach { Fact(it) }
    val info = held.songInfo
    if (info != null) {
        info.credits.forEach { Fact(it) }
        info.about.forEach { Fact(it) }
        val note = when {
            info.looking -> "Looking up the credits…"
            info.lookedUp -> "Some of these credits come from MusicBrainz."
            info.credits.isEmpty() -> "No credits are known for this song."
            else -> null
        }
        if (note != null) BasicText(note, style = RelayType.Metadata, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
    }
    held.onEditDetails?.let { OptionRow("edit details and cover", "Edit the details of ${player.title}", it) }
}

@Composable
private fun Fact(fact: SongFact, modifier: Modifier = Modifier, valueStyle: TextStyle = RelayType.Track) = Row(
    modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 8.dp).semantics(mergeDescendants = true) { },
) {
    BasicText(fact.label, style = RelayType.Metadata, modifier = Modifier.width(112.dp).alignByBaseline())
    BasicText(fact.value, style = valueStyle, modifier = Modifier.weight(1f).alignByBaseline())
}

/** A fact that leads to a page. */
@Composable
private fun FactRow(fact: SongFact, label: String, onClick: () -> Unit) = Fact(
    fact,
    Modifier.clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
    RelayType.Track.copy(color = RelayColors.Signal),
)

@Composable
private fun QueueRows(player: PlayerFunctions, close: () -> Unit) {
    val held = player.held
    val count = player.playback.queue.size
    var name by remember { mutableStateOf("") }
    SheetRows {
        OptionRow("edit the queue", "Reorder or remove queued tracks", player.onEditQueue)
        OptionRow(
            "clear the queue",
            "Clear ${trackCountLabel(count)} from the queue",
            { held.onClearQueue(); close() },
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

/** "12 min left", and seconds in the last minute. */
internal fun sleepLeft(ms: Long): String = if (ms > 60_000) "${(ms + 59_999) / 60_000} min left" else "${(ms.coerceAtLeast(0) + 999) / 1_000} s left"
