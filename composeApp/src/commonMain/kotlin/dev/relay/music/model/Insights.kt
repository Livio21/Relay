package dev.relay.music.model

import dev.relay.music.host.localDay
import kotlin.math.abs

/** The time an insights page covers, in whole days or months of the listener's own calendar. */
enum class InsightsRange {
    WEEK,
    MONTH,

    /** This month and the eleven before it. */
    YEAR,
    ALL,
    ;

    /** The first day that counts when today is [today], or null when every play does. */
    internal fun firstDay(today: Long): Long? = when (this) {
        WEEK -> today - 6
        MONTH -> today - 29
        YEAR -> dateOf(today).let { if (it.month == 12) epochDayOf(it.year, 1) else epochDayOf(it.year - 1, it.month + 1) }
        ALL -> null
    }
}

enum class AlbumChartMetric { PLAYS }

/** A saved, reproducible chart request. Generated images are deliberately not canonical data. */
data class AlbumChartSpec(
    val id: String,
    val range: InsightsRange,
    val metric: AlbumChartMetric = AlbumChartMetric.PLAYS,
    val limit: Int = 9,
    val createdAtEpochMs: Long,
)

fun AlbumChartSpec.validate(): String? = when {
    !id.matches(Regex("[a-zA-Z0-9_-]{1,64}")) -> "Chart ID is invalid."
    limit !in 1..16 -> "Chart size is invalid."
    createdAtEpochMs < 0 -> "Chart creation time is invalid."
    else -> null
}

/** Provenance stays local: imported or manual events are never candidates for re-scrobbling. */
enum class ListeningOrigin { LOCAL, LASTFM_IMPORT, MANUAL }

/** One profile exists per installation; a tracker association is only a non-secret username. */
data class LocalProfile(
    val displayName: String,
    val createdAtEpochMs: Long,
    val lastFmUsername: String? = null,
)

/**
 * One recorded play. The snapshot fields let a remote track still be attributed after its
 * extension is uninstalled; rows recorded before snapshots existed simply have none.
 */
data class ListeningEvent(
    val sourceId: String,
    val trackId: String,
    val playedAtEpochMs: Long,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMs: Long? = null,
    val origin: ListeningOrigin = ListeningOrigin.LOCAL,
    /** Reviewed title/artist/album fingerprint when no stable source track ID exists. */
    val identityFingerprint: String? = null,
)

const val LISTENING_EVENT_DEDUP_WINDOW_MS = 60_000L

/**
 * Keeps only import candidates that are not already represented by the same effective recording
 * around the same timestamp. The returned events preserve their original provenance.
 */
fun newListeningEventsForImport(
    existing: List<ListeningEvent>,
    candidates: List<ListeningEvent>,
    timestampWindowMs: Long = LISTENING_EVENT_DEDUP_WINDOW_MS,
): List<ListeningEvent> {
    require(timestampWindowMs >= 0) { "Timestamp window cannot be negative." }
    val accepted = existing.toMutableList()
    return candidates.filter { candidate ->
        accepted.none { recorded -> recorded.matchesForDeduplication(candidate, timestampWindowMs) }
            .also { if (it) accepted += candidate }
    }
}

fun ListeningEvent.effectiveFingerprint(): String {
    identityFingerprint?.normalized()?.takeIf(String::isNotEmpty)?.let { return it }
    val metadata = listOf(title, artist, album).mapNotNull { it.normalized().takeIf(String::isNotEmpty) }
    return metadata.takeIf { it.isNotEmpty() }?.joinToString("\u0000")
        ?: "${sourceId.normalized()}\u0000${trackId.normalized()}"
}

private fun ListeningEvent.matchesForDeduplication(other: ListeningEvent, windowMs: Long): Boolean =
    effectiveFingerprint() == other.effectiveFingerprint() && abs(playedAtEpochMs - other.playedAtEpochMs) <= windowMs

private fun String?.normalized(): String =
    this.orEmpty().trim().lowercase().replace(Regex("\\s+"), " ")

data class InsightEntry(
    val label: String,
    val plays: Int,
    val estimatedMs: Long,
    /** One of the plays, to find the song, album or artist in the library by. */
    val play: ListeningEvent,
)

/** One day on the listener's own calendar, counted from January 1, 1970. */
data class ListeningDay(
    val epochDay: Long,
    val plays: Int,
)

data class Insights(
    val plays: Int,
    val estimatedMs: Long,
    /** Plays whose track length was known; the rest cannot contribute to a time estimate. */
    val timedPlays: Int,
    val topTracks: List<InsightEntry>,
    val topArtists: List<InsightEntry>,
    val topAlbums: List<InsightEntry>,
    val listeningDays: List<ListeningDay>,
) {
    val untimedPlays: Int get() = plays - timedPlays
}

const val UNKNOWN_INSIGHT_LABEL = "Unknown"

/**
 * Aggregates the plays of a time. Listening time is an estimate: Relay records when a track
 * started, not how long it was heard, so a play counts its full length and only when that
 * length is known. Missing artists and albums group under [UNKNOWN_INSIGHT_LABEL] rather than
 * being dropped, so the totals always add up.
 *
 * [songOf] and [albumOf] say which plays belong to the same song and album.
 */
fun insightsFor(
    events: List<ListeningEvent>,
    range: InsightsRange,
    nowEpochMs: Long,
    limit: Int = 5,
    dayOf: (Long) -> Long = ::localDay,
    songOf: (ListeningEvent) -> String = ::songId,
    albumOf: (ListeningEvent) -> String? = { it.album?.trim()?.lowercase() },
): Insights {
    val today = dayOf(nowEpochMs)
    return insightsBetween(events.filter { it.playedAtEpochMs <= nowEpochMs }, (range.firstDay(today) ?: Long.MIN_VALUE)..today, limit, dayOf, songOf, albumOf)
}

/** [insightsFor] the days from the first of [days] to the last. */
fun insightsBetween(
    events: List<ListeningEvent>,
    days: LongRange,
    limit: Int = 5,
    dayOf: (Long) -> Long = ::localDay,
    songOf: (ListeningEvent) -> String = ::songId,
    albumOf: (ListeningEvent) -> String? = { it.album?.trim()?.lowercase() },
): Insights {
    val plays = events.map { it to dayOf(it.playedAtEpochMs) }.filter { (_, day) -> day in days }
    val inRange = plays.map { it.first }
    return Insights(
        plays = inRange.size,
        estimatedMs = inRange.sumOf { it.durationMs ?: 0L },
        timedPlays = inRange.count { (it.durationMs ?: 0L) > 0 },
        topTracks = inRange.topBy(limit, { it.trackLabel() }, songOf),
        topArtists = inRange.topBy(limit, { it.artist }) { it.artist?.trim()?.lowercase() },
        topAlbums = inRange.topBy(limit, { it.album }, albumOf),
        listeningDays = plays
            .groupingBy { (_, day) -> day }
            .eachCount()
            .map { (day, count) -> ListeningDay(day, count) }
            .sortedBy { it.epochDay },
    )
}

/** The plays of one day, month or year, as one bar of a chart. */
data class PlayBar(val label: String, val plays: Int)

/** Plays over time: days for a week or a month, months for a year, and for everything whichever of the three fits. */
fun playBars(days: List<ListeningDay>, range: InsightsRange, today: Long): List<PlayBar> {
    val first = range.firstDay(today) ?: days.firstOrNull()?.epochDay ?: return emptyList()
    val from = dateOf(first)
    val until = dateOf(today)
    val months = (until.year - from.year) * 12 + until.month - from.month + 1
    fun bars(count: Int, label: (Int) -> String, place: (Long) -> Int): List<PlayBar> {
        val sums = IntArray(count)
        days.forEach { day -> place(day.epochDay).let { if (it in sums.indices) sums[it] += day.plays } }
        return sums.mapIndexed { index, plays -> PlayBar(label(index), plays) }
    }
    return when {
        today - first < 31 -> bars((today - first).toInt() + 1, { index ->
            if (first + index == today) "today" else dateOf(first + index).let { "${it.monthName} ${it.day}" }
        }) { (it - first).toInt() }
        months <= 12 -> bars(months, { index -> CalendarDate(0, (from.month - 1 + index) % 12 + 1, 1).monthName }) { day ->
            dateOf(day).let { (it.year - from.year) * 12 + it.month - from.month }
        }
        else -> bars(until.year - from.year + 1, { "${from.year + it}" }) { dateOf(it).year - from.year }
    }
}

private fun songId(event: ListeningEvent): String = "${event.sourceId}\u0000${event.trackId}"

private fun ListeningEvent.trackLabel(): String {
    val trackTitle = title?.trim()?.takeIf(String::isNotEmpty) ?: UNKNOWN_INSIGHT_LABEL
    val trackArtist = artist?.trim()?.takeIf(String::isNotEmpty) ?: return trackTitle
    return "$trackTitle — $trackArtist"
}

/** Plays without [label] or [group] end up together under [UNKNOWN_INSIGHT_LABEL]. */
private fun List<ListeningEvent>.topBy(
    limit: Int,
    label: (ListeningEvent) -> String?,
    group: (ListeningEvent) -> String?,
): List<InsightEntry> =
    groupBy { group(it).orEmpty() }
        .map { (key, plays) ->
            val name = if (key.isEmpty()) null else plays.firstNotNullOfOrNull { label(it)?.trim()?.takeIf(String::isNotEmpty) }
            InsightEntry(name ?: UNKNOWN_INSIGHT_LABEL, plays.size, plays.sumOf { it.durationMs ?: 0L }, plays.last())
        }
        .ranked(limit)

/** Most played first; ties resolve alphabetically so the same data always renders the same way. */
private fun List<InsightEntry>.ranked(limit: Int) =
    sortedWith(compareByDescending<InsightEntry> { it.plays }.thenBy { it.label.lowercase() }).take(limit)
