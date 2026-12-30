package dev.relay.music

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.relay.music.extension.ExtensionSourceResults
import dev.relay.music.extension.FoundSong
import dev.relay.music.extension.RemoteTrackDownloadProgress
import dev.relay.music.extension.SourceAnswer
import dev.relay.music.extension.SourceBrowseRequest
import dev.relay.music.extension.SourceListing
import dev.relay.music.extension.SourceSearchField
import dev.relay.music.extension.SourceState
import dev.relay.music.extension.foundSongs
import dev.relay.music.model.Track
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIconButton
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayType

/** What was on screen, so that songs from a slower source go below the ones someone is reading. */
private class ShownSongs {
    var keys = emptyList<String>()
}

/**
 * One search over every source, answered as one list. The tabs say how each source is doing and show it alone.
 * Sources are asked only when someone presses search, picks a field for a search that is on screen, or wants more.
 */
@Composable
internal fun SourceSearchScreen(
    results: List<ExtensionSourceResults>,
    answers: List<SourceAnswer>,
    message: String?,
    extensionId: String?,
    onSearch: (SourceBrowseRequest) -> Unit,
    onOpenSource: (String) -> Unit,
    onTrackSelected: (Track) -> Unit,
    remoteTrackDownloads: List<RemoteTrackDownloadProgress>,
    downloadedRemoteTrackKeys: Set<String>,
    onDownloadTrack: (Track) -> Unit,
    onCancelDownload: (Track) -> Unit,
    songs: SongActions,
) {
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    // Kept while a source's own page is open on top, for signing in.
    var query by rememberSaveable { mutableStateOf("") }
    var field by rememberSaveable { mutableStateOf(SourceSearchField.ALL) }
    // What was last searched for, as typed at that time. Empty looks around in the sources, null is the start.
    var asked by rememberSaveable { mutableStateOf(extensionId?.let { "" }) }
    var only by rememberSaveable { mutableStateOf<String?>(null) }
    // Selected browse listing: the extension that owns it plus the listing itself.
    var listing by remember { mutableStateOf<Pair<String, SourceListing>?>(null) }
    val list = rememberLazyListState()
    val request = asked?.let { SourceBrowseRequest(it, field, listing?.first ?: extensionId, listing?.second?.id) }
    val shown = remember(request, only) { ShownSongs() }
    LaunchedEffect(request) {
        list.scrollToItem(0)
        request?.let(onSearch)
    }
    val source = only?.takeIf { id -> answers.any { it.extensionId == id } }
    val found = remember(results, request, source) {
        val scrolled = list.firstVisibleItemIndex > 0
        if (request == null) emptyList() else foundSongs(results, request.query, field, source, if (scrolled) shown.keys else emptyList())
    }
    SideEffect { shown.keys = found.map { trackKey(it.track) } }
    val searching = answers.any { it.state == SourceState.SEARCHING }
    val search = {
        if (request != null && request.query == query && listing == null) {
            // The same again: the sources whose answers were kept aren't asked.
            if (!searching) onSearch(request)
        } else {
            asked = query
            listing = null
        }
    }
    val troubled = if (request == null) emptyList() else answers.filter { it.message != null && it.state != SourceState.SEARCHING && (source == null || it.extensionId == source) }
    val listings = results.filter { source == null || it.extensionId == source }
        .takeIf { request?.query?.isBlank() == true }.orEmpty().flatMap { result -> result.listings.map { result to it } }
    val more = request != null && results.any { it.hasNextPage && it.tracks.isNotEmpty() && (source == null || it.extensionId == source) }

    Box(Modifier.fillMaxSize()) {
        StripPage(
            tabs = if (request == null || answers.size < 2) null else StripTabs(
                labels = listOf("all") + answers.map { answer ->
                    "${answer.name.lowercase()} ${answer.shortState(results.filter { it.extensionId == answer.extensionId }.sumOf { it.tracks.size })}"
                },
                selected = answers.indexOfFirst { it.extensionId == source } + 1,
                scrolls = true,
            ) { only = answers.getOrNull(it - 1)?.extensionId },
            search = StripSearch("search music", query, always = true, onSearch = search) {
                query = it
                // An emptied field goes back to where the page began.
                if (it.isEmpty()) {
                    asked = extensionId?.let { "" }
                    listing = null
                }
            },
            inset = 16.dp,
        ) { controls ->
            LazyColumn(state = list, modifier = Modifier.fillMaxSize().underTitle(), contentPadding = pageRoom()) {
                item(key = "top") {
                    Column(Modifier.padding(top = 16.dp)) {
                        PageTitle("search", Modifier.padding(horizontal = 16.dp))
                        controls()
                        ChipRow {
                            SourceSearchField.entries.forEach { candidate ->
                                val name = if (candidate == SourceSearchField.ALL) "everything" else candidate.name.lowercase()
                                Chip(name, field == candidate, "Search in $name") {
                                    field = candidate
                                    if (!asked.isNullOrBlank() && query.isNotBlank()) asked = query
                                }
                            }
                        }
                        if (listings.isNotEmpty()) {
                            ChipRow {
                                listings.forEach { (result, candidate) ->
                                    val selected = listing?.first == result.extensionId && listing?.second?.id == candidate.id
                                    Chip(candidate.name, selected, if (selected) "Close ${candidate.name}" else "Show ${candidate.name} of ${result.extensionName}") {
                                        listing = if (selected) null else result.extensionId to candidate
                                    }
                                }
                            }
                        }
                        val note = message.takeIf { request != null } ?: when {
                            request == null -> "Type a song, an artist or an album, then press search."
                            found.isNotEmpty() -> null
                            searching || answers.isEmpty() -> "searching…"
                            troubled.size == answers.size -> null
                            request.query.isBlank() -> "Type a song, an artist or an album."
                            else -> "Nothing found for \"${request.query}\"."
                        }
                        note?.let { BasicText(it, style = RelayType.Metadata, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
                        if (request == null) {
                            TransportAction("BROWSE SOURCES", "Show what the sources offer without a search", true, { asked = "" }, Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
                items(troubled, key = { "trouble:${it.extensionId}" }) { answer ->
                    SourceTrouble(answer, onOpen = { onOpenSource(answer.extensionId) }, onRetry = { request?.let(onSearch) })
                }
                items(found, key = { trackKey(it.track) }) { song ->
                    val track = song.track
                    SourceSongRow(
                        song = song,
                        downloaded = song.offers.any { trackKey(it.track) in downloadedRemoteTrackKeys },
                        download = remoteTrackDownloads.firstOrNull { it.sourceId == track.sourceId && it.trackId == track.id },
                        onPlay = { onTrackSelected(track) },
                        onHold = { menuTrack = track },
                        onDownload = { onDownloadTrack(track) },
                        onCancel = { onCancelDownload(track) },
                    )
                }
                if (more) item(key = "more") {
                    TransportAction(
                        if (searching) "LOADING" else "LOAD MORE",
                        "Load more songs",
                        !searching,
                        { request?.let { onSearch(it.copy(extensionId = source ?: it.extensionId, page = 2)) } },
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
        menuTrack?.let { track ->
            SongOptionsPanel(heldSong(track), songs) { menuTrack = null }
        }
    }
}

private fun SourceAnswer.shortState(count: Int): String = when (state) {
    SourceState.SEARCHING -> "…"
    SourceState.DONE -> "$count"
    SourceState.FAILED -> "no answer"
    SourceState.SIGN_IN -> "sign in"
}

@Composable
private fun ChipRow(chips: @Composable () -> Unit) = Row(
    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) { chips() }

@Composable
private fun Chip(name: String, selected: Boolean, description: String, onClick: () -> Unit) =
    TransportAction(name.uppercase(), description, true, onClick, kind = if (selected) ActionKind.MAIN else ActionKind.NORMAL)

/** A source that couldn't answer: why, and the one thing to do about it. */
@Composable
private fun SourceTrouble(answer: SourceAnswer, onOpen: () -> Unit, onRetry: () -> Unit) {
    val signIn = answer.state == SourceState.SIGN_IN
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            BasicText(answer.name, style = RelayType.Track, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(answer.message.orEmpty(), style = RelayType.Metadata)
        }
        if (signIn) {
            TransportAction("SIGN IN", "Open ${answer.name} to sign in", true, onOpen)
        } else {
            TransportAction("TRY AGAIN", "Search ${answer.name} again", true, onRetry)
        }
    }
}

/** A song that was found: tap plays it, hold opens its options, and the end of the row downloads it or stops that. */
@Composable
private fun SourceSongRow(
    song: FoundSong,
    downloaded: Boolean,
    download: RemoteTrackDownloadProgress?,
    onPlay: () -> Unit,
    onHold: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
) {
    val track = song.track
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .tapAndHold("${track.title}, ${track.artist}", onPlay, onHold = onHold)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackCover(track, Modifier.padding(end = 12.dp).size(56.dp))
        Column(Modifier.weight(1f)) {
            BasicText(track.title, style = RelayType.Track, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(
                listOfNotNull(track.artist, track.album).joinToString(" · "),
                style = RelayType.Metadata,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                listOfNotNull(track.durationMs?.let(::formatDuration), song.offers.map { it.sourceName }.distinct().joinToString(", ")).joinToString(" · "),
                style = RelayType.Metadata.copy(color = RelayColors.Muted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (download != null) BasicText(
            when {
                download.waiting -> "waiting"
                download.totalBytes > 0 -> "${(download.fraction * 100).toInt()}%"
                else -> "starting"
            },
            style = RelayType.Metadata.copy(color = RelayColors.Signal),
            modifier = Modifier.padding(start = 8.dp),
        )
        when {
            downloaded -> RelayIconButton(RelayIcons.Check, "${track.title} is downloaded", onPlay, tint = RelayColors.Signal, size = 20.dp)
            download != null -> RelayIconButton(RelayIcons.Close, "Cancel the download of ${track.title}", onCancel, size = 20.dp)
            else -> RelayIconButton(RelayIcons.Download, "Download ${track.title}", onDownload, tint = RelayColors.Muted, size = 20.dp)
        }
    }
}
