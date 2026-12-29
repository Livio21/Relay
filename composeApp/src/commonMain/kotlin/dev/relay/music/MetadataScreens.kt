package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.relay.music.model.DetailChange
import dev.relay.music.model.DetailChoice
import dev.relay.music.model.DetailField
import dev.relay.music.model.MetadataCandidate
import dev.relay.music.model.MetadataFind
import dev.relay.music.model.MetadataOverride
import dev.relay.music.model.Track
import dev.relay.music.model.changesFrom
import dev.relay.music.model.isMeaningfulMetadata
import dev.relay.music.model.matchesTogether
import dev.relay.music.model.suggestedFields
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayTextField
import dev.relay.music.ui.RelayType

/** What was found for one song beside what it has now. Nothing changes before APPLY. */
@Composable
internal fun SongDetails(
    track: Track,
    find: MetadataFind,
    onSearch: (title: String, artist: String) -> Unit,
    onApply: (DetailChoice) -> Unit,
    onEditByHand: () -> Unit,
    /** The ticked details go into the music file itself. */
    inFile: Boolean = false,
) {
    var picked by remember(find.matches) { mutableStateOf(0) }
    val match = find.matches.getOrNull(picked)
    val changes = remember(track, match) { match?.let(track::changesFrom).orEmpty() }
    var ticked by remember(match, find.edited) {
        mutableStateOf(match?.let { track.suggestedFields(it, find.edited) }.orEmpty())
    }
    var otherWords by remember(track.id) { mutableStateOf(false) }
    val nothing = !find.searching && find.problem == null && match == null
    DetailsPage(
        action = match?.takeIf { changes.isNotEmpty() }?.let {
            {
                TransportAction(
                    label = when (ticked.size) {
                        0 -> "NOTHING TICKED"
                        1 -> if (inFile) "WRITE 1 CHANGE" else "APPLY 1 CHANGE"
                        else -> if (inFile) "WRITE ${ticked.size} CHANGES" else "APPLY ${ticked.size} CHANGES"
                    },
                    description = if (inFile) "Write the ticked details into the file of ${track.title}" else "Save the ticked details for ${track.title}",
                    enabled = ticked.isNotEmpty(),
                    onClick = { onApply(DetailChoice(track, match, ticked)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) {
        PageTitle(if (inFile) "fix song details" else "find details")
        when {
            find.busy -> DetailsNote("MusicBrainz is busy right now. Relay keeps asking for up to a minute.")
            find.searching && inFile -> DetailsNote("Looking up ${track.title}…")
            find.searching -> DetailsNote("Searching MusicBrainz for ${track.title}…")
            find.problem != null -> {
                DetailsNote(find.problem)
                TransportAction("TRY AGAIN", "Search for ${track.title} again", true, { onSearch(track.title, track.artist) }, Modifier.fillMaxWidth().padding(top = 12.dp))
            }
            nothing -> DetailsNote("MusicBrainz has nothing that fits these words. Change them and search again${if (inFile) "" else ", or edit the details by hand"}.")
            changes.isEmpty() -> DetailsNote("The song already has the details of this match.")
            !find.sure && picked == 0 -> DetailsNote("This may be another song. Check it before you apply it.")
            inFile -> DetailsNote(IN_FILE_NOTE)
            else -> DetailsNote("Tick what you want to take. The music file itself stays as it is.")
        }
        if (match != null) {
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CoverBeside("now", track.artworkUri, Modifier.weight(1f))
                CoverBeside("found", match.artworkUri, Modifier.weight(1f))
            }
            Column(Modifier.padding(top = 12.dp)) {
                changes.forEach { change ->
                    ChangeRow(change, change.field in ticked, change.field in find.edited) {
                        ticked = if (change.field in ticked) ticked - change.field else ticked + change.field
                    }
                }
            }
        }
        if (find.matches.size > 1) {
            BasicText("other matches", style = RelayType.Kicker, modifier = Modifier.padding(top = 24.dp, bottom = 4.dp))
            find.matches.forEachIndexed { index, other -> if (index != picked) MatchRow(other) { picked = index } }
        }
        if (nothing || otherWords) SearchWordsForm(track, onSearch = { title, artist -> otherWords = false; onSearch(title, artist) })
        Column(Modifier.padding(top = 16.dp)) {
            if (!nothing && !otherWords && !find.searching) DetailsLink("search with other words", "Change the words to search for") { otherWords = true }
            if (!inFile) DetailsLink("edit by hand", "Type the details of ${track.title} yourself", onEditByHand)
        }
    }
}

/** The matches for an album or a selection. The sure ones are ticked, and one press applies them all. */
@Composable
internal fun SongsDetails(
    tracks: List<Track>,
    finds: List<MetadataFind>,
    onOpen: (Track) -> Unit,
    onApply: (List<DetailChoice>) -> Unit,
    inFile: Boolean = false,
) {
    val oneAlbum = tracks.all { it.album == tracks.first().album } && tracks.first().album.isMeaningfulMetadata()
    val matches = remember(finds, oneAlbum) { matchesTogether(finds, oneAlbum) }
    // Only what was pressed is kept, so songs still being searched get their own tick later.
    var pressed by remember { mutableStateOf(emptyMap<String, Boolean>()) }
    val choices = tracks.indices.map { index ->
        val track = tracks[index]
        matches[index]?.takeIf { !finds[index].saved }
            ?.let { DetailChoice(track, it, track.suggestedFields(it, finds[index].edited)) }
            ?.takeIf { it.fields.isNotEmpty() }
    }
    val ticked = tracks.indices.filter { choices[it] != null && pressed[trackKey(tracks[it])] ?: finds[it].sure }
    val left = finds.count { it.searching }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                    PageTitle(if (inFile) "fix song details" else "find details")
                    DetailsNote(
                        if (left > 0) "Searched ${tracks.size - left} of ${tracks.size} songs."
                        else if (inFile) "Sure matches are ticked. $IN_FILE_NOTE"
                        else "Sure matches are ticked. Covers you have and details you changed before stay, unless you open a song and tick them.",
                    )
                }
            }
            itemsIndexed(tracks, key = { _, track -> trackKey(track) }) { index, track ->
                val key = trackKey(track)
                val choice = choices[index]
                Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(56.dp)
                            .then(
                                if (choice == null) Modifier else Modifier
                                    .semantics {
                                        contentDescription = "Take the match for ${track.title}"
                                        toggleableState = ToggleableState(index in ticked)
                                    }
                                    .clickable(role = Role.Checkbox) { pressed = pressed + (key to (index !in ticked)) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) { if (choice != null) SelectBox(index in ticked) }
                    Column(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .semantics(mergeDescendants = true) { contentDescription = "Compare the details of ${track.title}" }
                            .clickable(role = Role.Button) { onOpen(track) }
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        TwoLines(track.title, matchState(finds[index], matches[index], choice))
                    }
                    RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
                }
            }
        }
        TransportAction(
            label = (if (inFile) "WRITE INTO " else "APPLY TO ") + if (ticked.size == 1) "1 SONG" else "${ticked.size} SONGS",
            description = "Save the matches of the ticked songs",
            enabled = ticked.isNotEmpty(),
            onClick = { onApply(ticked.mapNotNull { choices[it] }) },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
    }
}

private const val IN_FILE_NOTE = "This changes the music file, so the details stay with the song and other players show them too. The sound stays the same."

private fun matchState(find: MetadataFind, match: MetadataCandidate?, choice: DetailChoice?): String = when {
    find.saved -> "Saved"
    find.busy -> "MusicBrainz is busy. Asking again…"
    find.searching -> "Searching…"
    find.problem != null -> find.problem
    match == null -> "Nothing found. Open it to change the words."
    choice == null -> "Nothing to change"
    else -> listOfNotNull("Check this one:".takeUnless { find.sure }, listOfNotNull(match.title, match.artist, match.album).filter(String::isNotBlank).joinToString(" · ")).joinToString(" ")
}

/** Every detail as a field. Only what is typed over is saved. */
@Composable
internal fun EditDetails(
    track: Track,
    onFind: () -> Unit,
    onSave: (MetadataOverride) -> Unit,
    onReset: () -> Unit,
    onIgnore: () -> Unit,
) {
    val fields = listOf(
        DetailField.TITLE to track.title,
        DetailField.ARTIST to track.artist,
        DetailField.ALBUM to track.album.orEmpty(),
        DetailField.ALBUM_ARTIST to track.albumArtist.orEmpty(),
        DetailField.TRACK_NUMBER to track.trackNumber?.toString().orEmpty(),
        DetailField.DISC_NUMBER to track.discNumber?.toString().orEmpty(),
        DetailField.COVER to track.artworkUri.orEmpty(),
    ).toMap()
    var typed by remember(track.sourceId, track.id) { mutableStateOf(emptyMap<DetailField, String>()) }
    val changed = typed.filter { (field, text) -> text.trim() != fields[field] }
    DetailsPage(
        action = {
            TransportAction(
                label = "SAVE",
                description = "Save the details you changed",
                enabled = changed.isNotEmpty(),
                onClick = {
                    onSave(
                        MetadataOverride(
                            title = changed[DetailField.TITLE],
                            artist = changed[DetailField.ARTIST],
                            album = changed[DetailField.ALBUM],
                            albumArtist = changed[DetailField.ALBUM_ARTIST],
                            artworkUri = changed[DetailField.COVER],
                            trackNumber = changed[DetailField.TRACK_NUMBER]?.let { it.toIntOrNull() ?: 0 },
                            discNumber = changed[DetailField.DISC_NUMBER]?.let { it.toIntOrNull() ?: 0 },
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        PageTitle("edit details")
        DetailsNote("Relay keeps these for itself, and the music file stays as it is. Empty a field to get the file's own value back.")
        DetailsLink("find details", "Search MusicBrainz for the details of ${track.title}", onFind)
        fields.forEach { (field, value) ->
            val number = field == DetailField.TRACK_NUMBER || field == DetailField.DISC_NUMBER
            MetadataField(if (field == DetailField.COVER) "COVER ADDRESS" else field.label, typed[field] ?: value, { text ->
                typed = typed + (field to if (number) text.filter(Char::isDigit).take(3) else text)
            })
        }
        Column(Modifier.padding(top = 16.dp)) {
            DetailsLink("use the file's own details", "Take back every change made to ${track.title}", onReset)
            DetailsLink("don't count it as missing details", "Leave ${track.title} out when missing details are filled", onIgnore)
        }
    }
}

/** A page that scrolls, with its one button always in view. */
@Composable
private fun DetailsPage(action: (@Composable () -> Unit)?, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp), content = content)
        action?.let { Box(Modifier.padding(16.dp)) { it() } }
    }

@Composable
private fun DetailsNote(text: String) = BasicText(text, style = RelayType.Metadata)

/** [OptionRow] in line with the page's text. */
@Composable
private fun DetailsLink(label: String, description: String, onClick: () -> Unit) =
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = RelayType.Track, modifier = Modifier.weight(1f))
        RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
    }

@Composable
private fun CoverBeside(label: String, uri: String?, modifier: Modifier) = Column(modifier) {
    BasicText(label, style = RelayType.Kicker, modifier = Modifier.padding(bottom = 4.dp))
    RelayCover(uri, Modifier.fillMaxWidth().aspectRatio(1f), description = "Cover $label", emptyLabel = "NO COVER")
}

@Composable
private fun ChangeRow(change: DetailChange, ticked: Boolean, edited: Boolean, onToggle: () -> Unit) = Row(
    Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .semantics(mergeDescendants = true) {
            contentDescription = "Take the ${change.field.label}" +
                if (change.field == DetailField.COVER) "" else ", ${change.found} instead of ${change.now ?: "nothing"}"
            toggleableState = ToggleableState(ticked)
        }
        .clickable(role = Role.Checkbox, onClick = onToggle)
        .padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        BasicText(change.field.label + if (edited) ", changed by you before" else "", style = RelayType.Kicker)
        if (change.field == DetailField.COVER) {
            BasicText(if (change.now == null) "Take the found cover" else "Replace your cover with the found one", style = RelayType.Track)
        } else {
            BasicText(change.found, style = RelayType.Track)
            BasicText("now: ${change.now ?: "nothing"}", style = RelayType.Metadata)
        }
    }
    SelectBox(ticked)
}

/** The square that shows whether something is picked. What holds it answers the press. */
@Composable
internal fun SelectBox(selected: Boolean, modifier: Modifier = Modifier) = Box(
    modifier
        .size(24.dp)
        .border(1.dp, if (selected) RelayColors.Signal else RelayColors.Muted)
        .padding(5.dp)
        .background(if (selected) RelayColors.Signal else RelayColors.Ink),
)

@Composable
private fun MatchRow(match: MetadataCandidate, onPick: () -> Unit) = Row(
    Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .semantics(mergeDescendants = true) {
            contentDescription = "Compare with ${match.title} by ${match.artist}, from ${match.album ?: "an unknown album"}"
        }
        .clickable(role = Role.Button, onClick = onPick)
        .padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        TwoLines(
            match.title,
            listOfNotNull(match.artist, match.album, match.releaseDate?.take(4), match.durationMs?.let(::formatDuration)).filter(String::isNotBlank).joinToString(" · "),
        )
    }
    RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
}

@Composable
private fun TwoLines(title: String, detail: String) {
    BasicText(title, style = RelayType.Track, maxLines = 1, overflow = TextOverflow.Ellipsis)
    BasicText(detail, style = RelayType.Metadata, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun SearchWordsForm(track: Track, onSearch: (String, String) -> Unit) {
    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist.takeIf { it.isMeaningfulMetadata() }.orEmpty()) }
    Column(Modifier.padding(top = 12.dp)) {
        MetadataField("song title to search", title, { title = it })
        MetadataField("artist, if you know it", artist, { artist = it })
        TransportAction(
            label = "SEARCH",
            description = "Search MusicBrainz with these words",
            enabled = title.isNotBlank(),
            onClick = { onSearch(title, artist) },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        )
    }
}

/** Stays a moment after details were changed, for a change of mind. */
@Composable
internal fun UndoBar(text: String, onUndo: () -> Unit, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().background(RelayColors.Panel).border(1.dp, RelayColors.Line).padding(start = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    BasicText(text, style = RelayType.Metadata, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    TransportAction("UNDO", "Take back: $text", true, onUndo, Modifier.width(96.dp))
}

@Composable
internal fun MetadataField(label: String, value: String, onValueChange: (String) -> Unit) {
    Column(modifier = Modifier.padding(top = 12.dp)) {
        BasicText(label.lowercase(), style = RelayType.Kicker)
        RelayTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = RelayType.Track,
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawLine(
                        color = RelayColors.Line,
                        start = Offset(0f, size.height),
                        end = Offset(size.width, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
                .padding(vertical = 10.dp)
                .semantics { contentDescription = label.lowercase() },
        )
    }
}
