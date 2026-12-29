package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.music.host.localDay
import dev.relay.music.model.InsightEntry
import dev.relay.music.model.Insights
import dev.relay.music.model.InsightsRange
import dev.relay.music.model.ListeningDay
import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.LocalProfile
import dev.relay.music.model.PlayBar
import dev.relay.music.model.Track
import dev.relay.music.model.UNKNOWN_INSIGHT_LABEL
import dev.relay.music.model.insightsFor
import dev.relay.music.model.playBars
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.ReactionGround
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayReaction
import dev.relay.music.ui.RelayType

/** Pages below insights. */
internal enum class InsightsPage(val title: String) {
    COLLAGE("collage"),
    YEAR("your year"),
    PROFILE("profile"),
}

/** What was played, and the library it is looked up in. */
internal class PlayedLibrary(
    val events: List<ListeningEvent>,
    val music: PlayedMusic,
    val nowEpochMs: Long,
)

/** Where things on the insights page lead. */
internal class InsightsLinks(
    val onPage: (InsightsPage) -> Unit,
    val onAlbum: (AlbumGroup) -> Unit,
    val onArtist: (ArtistGroup) -> Unit,
    /** Plays these songs from the one at the index. */
    val onPlay: (List<Track>, Int) -> Unit,
)

@Composable
internal fun InsightsScreen(
    played: PlayedLibrary,
    range: InsightsRange,
    onRange: (InsightsRange) -> Unit,
    links: InsightsLinks,
) {
    val today = localDay(played.nowEpochMs)
    val music = played.music
    val insights = remember(played.events, music, range, today) { played.insights(range, SHOWN + 1) }
    StripPage(tabs = rangeTabs(range, onRange)) { controls -> Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = LocalStripRoom.current),
    ) {
        controls()
        if (insights.plays == 0) {
            BasicText(
                "No plays recorded in this period. Relay counts a play when a track starts.",
                style = RelayType.Metadata,
                modifier = Modifier.padding(top = 16.dp),
            )
        } else {
            val albums = insights.topAlbums.known(SHOWN)
            val songs = insights.topTracks.known(SHOWN)
            val artists = insights.topArtists.known(SHOWN)
            Sides(
                left = {
                    albums.firstOrNull()?.let { MostPlayedAlbum(it, music.album(it.play), links.onAlbum) }
                    if (albums.size > 1) {
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            albums.drop(1).forEach { entry ->
                                val album = music.album(entry.play)
                                AlbumSquare(
                                    entry.label,
                                    album?.artworkUri,
                                    Modifier.weight(1f).aspectRatio(1f).opens("Open album ${entry.label}, ${playCount(entry.plays)}", album, links.onAlbum),
                                )
                            }
                            // A cover keeps its size when there are fewer than four.
                            repeat(SHOWN - albums.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Totals(insights)
                    PlayBars(playBars(insights.listeningDays, range, today))
                },
                right = {
                    val inLibrary = songs.mapNotNull { music.song(it.play) }
                    Heading("songs", songs.isNotEmpty())
                    songs.forEach { entry ->
                        val song = music.song(entry.play)
                        SongLine(entry, song, song?.let { { links.onPlay(inLibrary, inLibrary.indexOf(it)) } })
                    }
                    Heading("artists", artists.isNotEmpty())
                    artists.forEachIndexed { index, entry -> ArtistLine(entry, index, music.artist(entry.play), links.onArtist) }
                },
            )
        }
        Spacer(Modifier.height(18.dp))
        if (insights.plays > 0) {
            LinkRow("cover collage", "Make a collage of the album covers") { links.onPage(InsightsPage.COLLAGE) }
            if (range == InsightsRange.YEAR) {
                val year = summaryYear(today)
                LinkRow("share your $year", "Share your $year as a picture", main = true) { links.onPage(InsightsPage.YEAR) }
            }
        }
        LinkRow("profile and last.fm", "Open profile, Last.fm history and listening calendar") { links.onPage(InsightsPage.PROFILE) }
    } }
}

/** How many albums, songs and artists the page shows. */
private const val SHOWN = 5

internal fun PlayedLibrary.insights(range: InsightsRange, limit: Int): Insights =
    insightsFor(events, range, nowEpochMs, limit, songOf = music::songId, albumOf = music::albumId)

/** The first [limit] that have a name. One more has to be asked for, since the nameless ones count together as one. */
internal fun List<InsightEntry>.known(limit: Int): List<InsightEntry> = filter { it.label != UNKNOWN_INSIGHT_LABEL }.take(limit)

internal fun rangeTabs(range: InsightsRange, onRange: (InsightsRange) -> Unit) =
    StripTabs(InsightsRange.entries.map { it.name.lowercase() }, range.ordinal, { "Show $it insights" }) { onRange(InsightsRange.entries[it]) }

/** Two halves of a page: below each other, or side by side when the screen lies sideways. */
@Composable
internal fun Sides(left: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit) {
    if (LocalLandscape.current) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f), content = left)
            Column(Modifier.weight(1f), content = right)
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            left()
            right()
        }
    }
}

/** Opens [place] when it is tapped. What isn't in the library any more leads nowhere. */
@Composable
private fun <T : Any> Modifier.opens(description: String, place: T?, onOpen: (T) -> Unit): Modifier =
    if (place == null) this else tapAndHold(description, { onOpen(place) })

@Composable
private fun MostPlayedAlbum(entry: InsightEntry, album: AlbumGroup?, onAlbum: (AlbumGroup) -> Unit) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).opens("Open album ${entry.label}, most played, ${playCount(entry.plays)}", album, onAlbum),
        contentAlignment = Alignment.BottomStart,
    ) {
        AlbumSquare(null, album?.artworkUri, Modifier.fillMaxSize(), entry.label)
        // White on a dark edge, so the words can be read on every cover.
        Column(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                .padding(start = 14.dp, end = 14.dp, top = 56.dp, bottom = 14.dp),
        ) {
            BasicText("most played album", style = RelayType.Metadata.copy(color = Color.White, fontSize = 14.sp))
            BasicText(
                entry.label,
                style = RelayType.HeroTitle.copy(color = Color.White, fontSize = 30.sp, lineHeight = 33.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                listOfNotNull(album?.artist ?: entry.play.artist, playCount(entry.plays)).joinToString(", "),
                style = RelayType.Track.copy(color = Color.White, fontWeight = FontWeight.Normal),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Totals(insights: Insights) {
    BasicText(
        grouped(insights.plays),
        style = RelayType.SectionTitle.copy(fontSize = 72.sp, lineHeight = 66.sp),
        modifier = Modifier.padding(top = 22.dp),
    )
    BasicText(
        (if (insights.plays == 1) "play" else "plays") +
            if (insights.timedPlays > 0) ", about ${roughTime(insights.estimatedMs)} of music" else "",
        style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp),
    )
    if (insights.untimedPlays > 0 && insights.timedPlays > 0) {
        BasicText(
            "${grouped(insights.untimedPlays)} of them have no known length, so the time leaves them out.",
            style = RelayType.Metadata,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun PlayBars(bars: List<PlayBar>) {
    val most = bars.maxByOrNull { it.plays }?.takeIf { it.plays > 0 } ?: return
    Row(
        Modifier.fillMaxWidth().padding(top = 18.dp).height(90.dp).semantics {
            contentDescription = "Plays over time, most in ${most.label}: ${most.plays}"
        },
        horizontalArrangement = Arrangement.spacedBy(if (bars.size > 12) 2.dp else 4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        bars.forEach { bar ->
            Spacer(
                Modifier
                    .weight(1f)
                    // A day without plays keeps a thin line, so the days can still be counted.
                    .height(if (bar.plays == 0) 1.dp else (90.dp * (bar.plays.toFloat() / most.plays)).coerceAtLeast(3.dp))
                    .background(if (bar.plays == 0) RelayColors.Line else RelayColors.Signal),
            )
        }
    }
    if (bars.size > 1) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText(bars.first().label, style = RelayType.Metadata)
            BasicText(bars.last().label, style = RelayType.Metadata)
        }
    }
}

@Composable
internal fun Heading(title: String, shown: Boolean = true) {
    if (shown) BasicText(
        title,
        style = RelayType.SectionTitle.copy(fontSize = 28.sp, lineHeight = 30.sp),
        modifier = Modifier.padding(top = 24.dp, bottom = 4.dp),
    )
}

@Composable
private fun SongLine(entry: InsightEntry, song: Track?, onPlay: (() -> Unit)?) {
    val title = song?.title ?: entry.play.title.orEmpty()
    val artist = song?.artist ?: entry.play.artist
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 68.dp)
            .then(if (onPlay == null) Modifier else Modifier.tapAndHold("Play $title, ${playCount(entry.plays)}", onPlay))
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumSquare(song?.album ?: title, song?.artworkUri, Modifier.size(60.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            BasicText(title, style = RelayType.Track, maxLines = 1, overflow = TextOverflow.Ellipsis)
            artist?.let { BasicText(it, style = RelayType.Metadata, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        BasicText(grouped(entry.plays), style = RelayType.Track.copy(color = RelayColors.Muted))
    }
}

/** The most played artist is the largest, and each one after it a little smaller. */
@Composable
private fun ArtistLine(entry: InsightEntry, index: Int, artist: ArtistGroup?, onArtist: (ArtistGroup) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).opens("Open artist ${entry.label}, ${playCount(entry.plays)}", artist, onArtist),
    verticalAlignment = Alignment.CenterVertically,
) {
    val size = (44 - 6 * index).coerceAtLeast(20)
    BasicText(
        artist?.name ?: entry.label,
        style = RelayType.SectionTitle.copy(fontSize = size.sp, lineHeight = (size + 4).sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(end = 12.dp),
    )
    BasicText(grouped(entry.plays), style = RelayType.Track.copy(color = RelayColors.Muted, fontSize = 18.sp, fontWeight = FontWeight.Light))
}

/** A whole row that leads somewhere. The [main] one of a page is filled with the accent colour. */
@Composable
internal fun LinkRow(label: String, description: String, main: Boolean = false, onClick: () -> Unit) {
    val color = if (main) RelayColors.Ink else RelayColors.Paper
    val style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp, color = color, fontWeight = if (main) FontWeight.Medium else FontWeight.Light)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .tapAndHold(description, onClick, reaction = RelayReaction(if (main) ReactionGround.ACCENT else ReactionGround.PAGE))
            .then(if (main) Modifier.background(RelayColors.Signal).padding(horizontal = 14.dp) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = style, modifier = Modifier.weight(1f))
        BasicText("›", style = style)
    }
}

internal fun playCount(plays: Int): String = if (plays == 1) "1 play" else "${grouped(plays)} plays"

/** 14892 as 14,892. */
internal fun grouped(number: Int): String = number.toString().reversed().chunked(3).joinToString(",").reversed()

/** Hours, with minutes only while there are few of them; the time is an estimate. */
internal fun roughTime(totalMs: Long): String {
    val minutes = totalMs.coerceAtLeast(0) / 60_000
    val hours = minutes / 60
    return when {
        hours >= 10 -> "${grouped(((minutes + 30) / 60).toInt())} h"
        hours > 0 -> if (minutes % 60 == 0L) "$hours h" else "$hours h ${minutes % 60} min"
        else -> "$minutes min"
    }
}

/** Who is listening, the history from Last.fm, and which days had music. */
@Composable
internal fun InsightsProfilePage(
    played: PlayedLibrary,
    profile: LocalProfile?,
    onProfileNameChange: (String) -> Unit,
    onUnlinkLastFmHistory: (Boolean) -> Unit,
    onImportLastFmHistory: (() -> Unit)?,
    importMessage: String?,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        PageTitle(InsightsPage.PROFILE.title)
        profile?.let { LocalProfilePanel(it, onProfileNameChange, onUnlinkLastFmHistory) }
        onImportLastFmHistory?.let { import ->
            TransportAction(
                label = "IMPORT LAST.FM HISTORY",
                description = "Import the latest 1000 Last.fm scrobbles into this device's local history",
                enabled = true,
                onClick = import,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
        importMessage?.let { message ->
            BasicText(message, style = RelayType.Metadata.copy(color = RelayColors.Muted), modifier = Modifier.padding(top = 8.dp))
        }
        val days = remember(played.events, localDay(played.nowEpochMs)) { played.insights(InsightsRange.MONTH, 1).listeningDays }
        ListeningCalendar(days, played.nowEpochMs)
    }
}

@Composable
private fun LocalProfilePanel(
    profile: LocalProfile,
    onProfileNameChange: (String) -> Unit,
    onUnlinkLastFmHistory: (Boolean) -> Unit,
) {
    var editing by remember(profile.displayName) { mutableStateOf(false) }
    var draft by remember(profile.displayName) { mutableStateOf(profile.displayName) }
    var confirmingImportedRemoval by remember(profile.lastFmUsername) { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth().border(1.dp, RelayColors.Line).padding(12.dp),
    ) {
        BasicText("LOCAL PROFILE", style = RelayType.Utility.copy(color = RelayColors.Muted))
        if (editing) {
            RelayField("PROFILE NAME", draft, { draft = it.take(64) })
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TransportAction("SAVE", "Save local profile name", draft.trim().isNotEmpty(), {
                    onProfileNameChange(draft)
                    editing = false
                }, Modifier.weight(1f), kind = ActionKind.MAIN)
                TransportAction("CANCEL", "Cancel profile name edit", true, { editing = false }, Modifier.weight(1f), kind = ActionKind.QUIET)
            }
        } else {
            BasicText(profile.displayName, style = RelayType.Track, modifier = Modifier.padding(top = 4.dp))
            profile.lastFmUsername?.let { username ->
                BasicText("LAST.FM · $username", style = RelayType.Metadata, modifier = Modifier.padding(top = 4.dp))
            }
            TransportAction(
                label = "EDIT PROFILE",
                description = "Edit local profile name",
                enabled = true,
                onClick = { editing = true },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            if (profile.lastFmUsername != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TransportAction(
                        "UNLINK LAST.FM",
                        "Remove the Last.fm association and keep imported listening history",
                        true,
                        { onUnlinkLastFmHistory(false) },
                        Modifier.weight(1f),
                    )
                    TransportAction(
                        "REMOVE IMPORTED",
                        "Remove the Last.fm association and its imported listening history",
                        true,
                        { confirmingImportedRemoval = true },
                        Modifier.weight(1f),
                        kind = ActionKind.DELETE,
                    )
                }
            }
            if (confirmingImportedRemoval) {
                BasicText(
                    "Remove imported Last.fm history from this device? Local plays stay untouched.",
                    style = RelayType.Metadata.copy(color = RelayColors.Muted),
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TransportAction(
                        "REMOVE",
                        "Confirm removal of imported Last.fm history",
                        true,
                        {
                            onUnlinkLastFmHistory(true)
                            confirmingImportedRemoval = false
                        },
                        Modifier.weight(1f),
                        kind = ActionKind.DELETE,
                    )
                    TransportAction(
                        "CANCEL",
                        "Keep imported Last.fm history",
                        true,
                        { confirmingImportedRemoval = false },
                        Modifier.weight(1f),
                        kind = ActionKind.QUIET,
                    )
                }
            }
        }
    }
}

/** The last four weeks; detailed daily counts remain available to TalkBack. */
@Composable
private fun ListeningCalendar(days: List<ListeningDay>, nowEpochMs: Long) {
    val playsByDay = remember(days) { days.associate { it.epochDay to it.plays } }
    val today = localDay(nowEpochMs)
    val start = today - 27
    val peak = playsByDay.values.maxOrNull()?.coerceAtLeast(1) ?: 1
    BasicText("listening calendar", style = RelayType.SectionTitle.copy(fontSize = 28.sp, lineHeight = 30.sp), modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        (0 until 28).chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                week.forEach { offset ->
                    val day = start + offset
                    val plays = playsByDay[day] ?: 0
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 28.dp)
                            .background(if (plays == 0) RelayColors.Panel else RelayColors.Signal.copy(alpha = 0.25f + 0.75f * plays / peak))
                            .semantics { contentDescription = if (plays == 0) "No plays" else "$plays plays" },
                    )
                }
            }
        }
    }
}
