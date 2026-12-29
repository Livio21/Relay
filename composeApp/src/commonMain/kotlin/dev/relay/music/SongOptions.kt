package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
import dev.relay.music.model.TrackFlags
import dev.relay.music.model.resolveEffectiveMetadata
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayType

/**
 * Everything that can be done with songs. One song, an album and a selection all use it, so a choice
 * added here shows in every list. A choice left null is not offered.
 */
internal class SongActions(
    val playlists: List<Playlist> = emptyList(),
    val favourites: Set<String> = emptySet(),
    val flags: Map<String, TrackFlags> = emptyMap(),
    val onPlayNext: (List<Track>) -> Unit = {},
    val onEnqueue: (List<Track>) -> Unit = {},
    val onAddToPlaylist: (Long, List<Track>) -> Unit = { _, _ -> },
    val onCreateAndAddToPlaylist: (String, List<Track>) -> Unit = { _, _ -> },
    val onLike: ((List<Track>, Boolean) -> Unit)? = null,
    val onFlagsChange: ((List<Track>, (TrackFlags) -> TrackFlags) -> Unit)? = null,
    /** Opens the page of a song's album or artist; null where the song has none. */
    val albumOf: (Track) -> (() -> Unit)? = { null },
    val artistOf: (Track) -> (() -> Unit)? = { null },
    /** Opens the details of songs, to look them up or, when true, to type them. */
    val onEditDetails: ((List<Track>, Boolean) -> Unit)? = null,
    /** Details can be looked up here, not only typed. */
    val findsDetails: Boolean = true,
    /** Removes the files from the phone. Null where the songs aren't files Relay can remove. */
    val onDelete: ((List<Track>) -> Unit)? = null,
    /** On a computer the files go to the Trash and can come back; on a phone they are gone. */
    val toTrash: Boolean = false,
) {
    /** Several songs can only be looked up; one can also be typed. */
    fun editsDetailsOf(songs: List<Track>): Boolean = onEditDetails != null && (findsDetails || songs.size == 1)
    val deleteLabel: String get() = if (toTrash) "move to the Trash" else "delete from the phone"
}

/** Takes songs out of the list they are shown in, for a menu opened there: "remove from the queue". */
internal class RemoveFrom(val label: String, val onRemove: () -> Unit)

internal enum class SongStep { CHOICES, PLAYLISTS, DELETE }

private val SONG_TABS = listOf("play", "organize", "metadata")

/** The choices for [songs], opened inside a list's own row or in a panel. Each choice closes them. */
@Composable
internal fun SongOptions(
    songs: List<Track>,
    /** What the choices say they act on: a song's title, an album's, or how many songs. */
    name: String,
    actions: SongActions,
    onClose: () -> Unit,
    first: SongStep = SongStep.CHOICES,
    /** Closed without a choice. */
    onDismiss: () -> Unit = onClose,
    onSelect: (() -> Unit)? = null,
    remove: RemoveFrom? = null,
    modifier: Modifier = Modifier,
) {
    var tab by remember { mutableStateOf(0) }
    var step by remember(first) { mutableStateOf(first) }
    CloseOnBack { if (step == first) onDismiss() else step = first }
    val choose: (() -> Unit) -> () -> Unit = { action -> { action(); onClose() } }
    val keys = songs.map(::trackKey)
    val several = songs.size > 1
    Column(modifier.fillMaxWidth().background(RelayColors.Panel).padding(bottom = 4.dp)) {
        when (step) {
            SongStep.PLAYLISTS -> Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                if (first == SongStep.CHOICES) BackToOptions { step = first }
                BasicText("Add $name to a playlist", style = RelayType.Metadata)
                PlaylistChoices(
                    what = name,
                    playlists = actions.playlists,
                    onPick = { id -> actions.onAddToPlaylist(id, songs); onClose() },
                    onCreateAndAdd = { list -> actions.onCreateAndAddToPlaylist(list, songs); onClose() },
                    listHeight = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                )
            }
            SongStep.DELETE -> DeleteQuestion(songs, name, actions.toTrash, onKeep = { step = first }, onDelete = choose { actions.onDelete?.invoke(songs) })
            SongStep.CHOICES -> {
                val tabs = SONG_TABS.take(if (actions.editsDetailsOf(songs)) 3 else 2)
                RelayTabs(tabs, tab, { tab = it }, small = true) { "Show $it options for $name" }
                when (tab) {
                    0 -> {
                        OptionRow("play next", "Play $name after the current track", choose { actions.onPlayNext(songs) }, value = "")
                        OptionRow("add to queue", "Add $name to the end of the queue", choose { actions.onEnqueue(songs) }, value = "")
                        remove?.let { OptionRow(it.label, "${it.label.replaceFirstChar(Char::uppercase)}: $name", choose(it.onRemove), value = "") }
                        // A selection can hold songs of many albums, so only a song or an album leads somewhere.
                        songs.first().takeIf { song -> songs.all { it.album == song.album } }?.let { song ->
                            if (!several) actions.albumOf(song)?.let { OptionRow("go to album", "Open the album of $name", choose(it)) }
                            actions.artistOf(song)?.let { OptionRow("go to artist", "Open the artist of $name", choose(it)) }
                        }
                    }
                    1 -> {
                        onSelect?.let { OptionRow("select more", "Select several tracks, starting with $name", choose(it), value = "") }
                        OptionRow("add to playlist", "Add $name to a playlist", { step = SongStep.PLAYLISTS })
                        actions.onLike?.takeIf { several }?.let { like ->
                            val all = keys.all { it in actions.favourites }
                            OptionRow(
                                if (all) "remove from liked" else "like all",
                                if (all) "Remove $name from liked" else "Add $name to liked",
                                choose { like(songs, !all) },
                                value = "",
                            )
                        }
                        actions.onFlagsChange?.let { change ->
                            val flags = keys.map { actions.flags[it] ?: TrackFlags() }
                            FlagRow("pin", "unpin", "to the top", name, flags.all { it.pinned }) { on -> choose { change(songs) { it.copy(pinned = on) } } }
                            FlagRow("hide", "unhide", "from the library", name, flags.all { it.hidden }) { on -> choose { change(songs) { it.copy(hidden = on) } } }
                            FlagRow("archive", "unarchive", "out of the library", name, flags.all { it.archived }) { on -> choose { change(songs) { it.copy(archived = on) } } }
                        }
                        actions.onDelete?.let {
                            OptionRow(actions.deleteLabel, "${actions.deleteLabel.replaceFirstChar(Char::uppercase)}: $name", { step = SongStep.DELETE })
                        }
                    }
                    else -> actions.onEditDetails?.let { edit ->
                        if (actions.findsDetails) OptionRow("find details", "Look up the title, artist, album and cover of $name", choose { edit(songs, false) })
                        if (!several) OptionRow("edit by hand", "Type the title, artist, album or cover of $name", choose { edit(songs, true) })
                    }
                }
            }
        }
    }
}

@Composable
private fun FlagRow(on: String, off: String, where: String, name: String, set: Boolean, change: (Boolean) -> () -> Unit) =
    OptionRow(if (set) off else on, if (set) "Undo $on for $name" else "${on.replaceFirstChar(Char::uppercase)} $name $where", change(!set), value = "")

/** Goes from the playlists back to the other choices, for hands that are not on the back button. */
@Composable
private fun BackToOptions(onBack: () -> Unit) = Row(
    Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Back to the options" }.clickable(role = Role.Button, onClick = onBack).padding(end = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    RelayIcon(RelayIcons.Back, null, tint = RelayColors.Signal, size = 18.dp)
    BasicText("options", style = RelayType.Track.copy(color = RelayColors.Signal), modifier = Modifier.padding(start = 8.dp))
}

/** What a question before deleting files says. The song menus and the desktop's own share it. */
internal fun deleteQuestion(songs: List<Track>, name: String, toTrash: Boolean, onYes: () -> Unit = {}): RelayQuestion {
    val one = songs.size == 1
    val files = if (one) "1 file" else "${songs.size} files"
    return RelayQuestion(
        title = if (toTrash) "Move $name to the Trash?" else "Delete $name from the phone?",
        what = (if (toTrash) "This moves $files to the Trash. " else "This removes $files for good. ") +
            (if (one) "The song also leaves" else "The songs also leave") + " the queue, your playlists and your liked songs.",
        yes = if (toTrash) "MOVE TO TRASH" else "DELETE ${files.uppercase()}",
        no = "KEEP",
        danger = true,
        onYes = { onYes() },
    )
}

/** Asks before files go, says how many, and says it apart from taking a song out of a playlist. */
@Composable
private fun DeleteQuestion(songs: List<Track>, name: String, toTrash: Boolean, onKeep: () -> Unit, onDelete: () -> Unit) =
    Column(Modifier.padding(16.dp)) {
        val question = deleteQuestion(songs, name, toTrash)
        BasicText(question.title, style = RelayType.Track)
        BasicText(question.what, style = RelayType.Metadata, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction("KEEP", "Keep $name", true, onKeep, Modifier.weight(1f), kind = ActionKind.QUIET)
            TransportAction(question.yes, question.title.removeSuffix("?"), true, onDelete, Modifier.weight(1f), kind = ActionKind.DELETE)
        }
    }

/** Songs whose options are open in a sheet: a song, an album, an artist. */
internal class HeldSongs(val songs: List<Track>, val name: String, val detail: String, val remove: RemoveFrom? = null)

internal fun heldSong(track: Track, remove: RemoveFrom? = null): HeldSongs =
    track.resolveEffectiveMetadata().display.let { HeldSongs(listOf(track), it.title, it.artist, remove) }

/** On a computer the options are a menu under the mouse, which this opens. Null where they are a sheet. */
internal val LocalSongMenu = staticCompositionLocalOf<((HeldSongs) -> Unit)?> { null }

/** The options of a [WithSongOptions] further out, which cover more of the page than one inside it could. */
private val LocalSongSheet = staticCompositionLocalOf<((HeldSongs) -> Unit)?> { null }

/**
 * Shows [content], and over it the options for the songs it asks for. Inside another one it uses that one's
 * sheet: a list behind the tab strip has its page put the sheet over both.
 */
@Composable
internal fun WithSongOptions(actions: SongActions?, modifier: Modifier = Modifier, content: @Composable (((HeldSongs) -> Unit)?) -> Unit) {
    var held by remember { mutableStateOf<HeldSongs?>(null) }
    val elsewhere = LocalSongMenu.current ?: LocalSongSheet.current
    val hold = remember { { songs: HeldSongs -> held = songs } }
    Box(modifier) {
        if (actions == null) content(null)
        else CompositionLocalProvider(LocalSongSheet provides (elsewhere ?: hold)) { content(elsewhere ?: hold) }
        held?.let { songs -> if (actions != null) SongOptionsPanel(songs, actions) { held = null } }
    }
}

/** A sheet with the choices for one song, album or artist, headed by its name. */
@Composable
internal fun BoxScope.SongOptionsPanel(held: HeldSongs, actions: SongActions, onClose: () -> Unit) =
    SheetPanel(held.name, onClose, held.detail, closeLabel = "Close the options for ${held.name}") { close ->
        SongOptions(held.songs, held.name, actions, onClose = close, remove = held.remove)
    }

/** Songs picked in a list, to act on together. */
internal class SongSelection {
    var keys by mutableStateOf<Set<String>?>(null)
        private set
    val on: Boolean get() = keys != null

    fun start(track: Track) { keys = setOf(trackKey(track)) }
    fun toggle(track: Track) { keys = keys?.let { trackKey(track).let { key -> if (key in it) it - key else it + key } } }
    fun set(tracks: List<Track>) { keys = tracks.mapTo(mutableSetOf(), ::trackKey) }
    fun end() { keys = null }
    fun has(track: Track) = keys?.contains(trackKey(track)) == true
}

/** What is selected, and what can be done with it, along the bottom of the list. */
@Composable
internal fun SelectionBar(selection: SongSelection, tracks: List<Track>, actions: SongActions) {
    val chosen = tracks.filter(selection::has)
    var open by remember { mutableStateOf(false) }
    CloseOnBack(selection::end)
    Column(Modifier.fillMaxWidth().background(RelayColors.Panel).border(1.dp, RelayColors.Line)) {
        if (open && chosen.isNotEmpty()) {
            Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                SongOptions(chosen, songsNamed(chosen), actions, onClose = { open = false; selection.end() }, onDismiss = { open = false })
            }
        }
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("${chosen.size} selected", style = RelayType.Track, modifier = Modifier.weight(1f))
            val all = chosen.size == tracks.size
            TransportAction(if (all) "NONE" else "ALL", if (all) "Select no tracks" else "Select all tracks", true, { selection.set(if (all) emptyList() else tracks) }, Modifier.width(60.dp))
            TransportAction("OPTIONS", if (open) "Close the options" else "Options for the selected tracks", chosen.isNotEmpty(), { open = !open }, Modifier.width(80.dp))
            TransportAction("DONE", "Stop selecting", true, selection::end, Modifier.width(60.dp))
        }
    }
}

internal fun songsNamed(songs: List<Track>): String =
    songs.singleOrNull()?.resolveEffectiveMetadata()?.display?.title ?: "${songs.size} tracks"
