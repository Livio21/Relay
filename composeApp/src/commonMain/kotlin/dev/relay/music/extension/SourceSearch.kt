package dev.relay.music.extension

import dev.relay.music.model.Track
import dev.relay.music.searchText
import dev.relay.music.trackKey
import kotlin.math.abs

enum class SourceState { SEARCHING, DONE, FAILED, SIGN_IN }

/** How far one source is with the search that is on screen. */
data class SourceAnswer(
    val extensionId: String,
    val name: String,
    val state: SourceState,
    /** Why it couldn't answer, in words for the person searching. */
    val message: String? = null,
)

/** One way of asking a source. [filtered] means the host has to check the field itself. */
data class SourceAttempt(val query: String, val field: SourceSearchField, val filtered: Boolean = false)

/**
 * The ways to ask for [query], tried in order until a source finds something: as typed, without
 * accents, and as plain words for a source that doesn't know how to search in one field.
 */
fun sourceAttempts(query: String, field: SourceSearchField): List<SourceAttempt> {
    val typed = query.trim()
    if (typed.isEmpty()) return listOf(SourceAttempt("", field))
    val plain = searchText(typed)
    return buildList {
        add(SourceAttempt(typed, field))
        if (plain != typed.lowercase()) add(SourceAttempt(plain, field))
        if (field != SourceSearchField.ALL) add(SourceAttempt(typed, SourceSearchField.ALL, filtered = true))
    }
}

/** Whether every word of [query] is in the part of the song that [field] names. */
fun Track.fits(query: String, field: SourceSearchField): Boolean {
    val text = searchText(field.textOf(this))
    return words(query).all(text::contains)
}

/** A song that was found, with the same song from other sources folded into it. */
data class FoundSong(val offers: List<SongOffer>) {
    /** The one that plays: the best placed of the sources that have it. */
    val track: Track get() = offers.first().track
}

data class SongOffer(val track: Track, val extensionId: String, val sourceName: String)

/**
 * The answers of all sources as one list. Songs whose title or searched field is what was typed
 * come first, then those that start with it, then those with all its words, then the rest. Songs
 * that fit equally well keep their source's own order. Nothing a source returned is dropped.
 *
 * [shown] are the keys of songs already on screen: they keep their places, and what arrives
 * later goes below them, so the list doesn't move under a finger.
 */
fun foundSongs(
    results: List<ExtensionSourceResults>,
    query: String,
    field: SourceSearchField,
    extensionId: String? = null,
    shown: List<String> = emptyList(),
): List<FoundSong> {
    val wanted = searchText(query.trim())
    val offers = results.filter { extensionId == null || it.extensionId == extensionId }.flatMap { result ->
        result.tracks.mapIndexed { place, track -> Triple(fit(track, wanted, field), place, SongOffer(track, result.extensionId, result.extensionName)) }
    }.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }

    val songs = mutableListOf<MutableList<SongOffer>>()
    val byName = mutableMapOf<String, MutableList<MutableList<SongOffer>>>()
    offers.forEach { offer ->
        val alike = byName.getOrPut("${searchText(offer.track.title)}\n${searchText(offer.track.artist)}") { mutableListOf() }
        val same = alike.firstOrNull { song ->
            song.none { it.track.sourceId == offer.track.sourceId } && sameSong(song.first().track, offer.track)
        }
        if (same != null) same += offer else mutableListOf(offer).also { alike += it; songs += it }
    }
    val found = songs.map { FoundSong(it) }
    if (shown.isEmpty()) return found
    val places = shown.withIndex().associate { (place, key) -> key to place }
    return found.sortedBy { song -> song.offers.minOf { places[trackKey(it.track)] ?: Int.MAX_VALUE } }
}

/** Title and artist are alike already; two recordings of one song usually differ in length. */
private fun sameSong(one: Track, other: Track): Boolean {
    val a = one.durationMs
    val b = other.durationMs
    if (a != null && b != null) return abs(a - b) <= SAME_LENGTH_MS
    val album = one.album ?: return false
    return other.album?.let { searchText(it) == searchText(album) } == true
}

private fun fit(track: Track, wanted: String, field: SourceSearchField): Int {
    if (wanted.isEmpty()) return 0
    val name = searchText(if (field == SourceSearchField.ALL) track.title else field.textOf(track))
    return when {
        name == wanted -> 0
        name.startsWith(wanted) -> 1
        track.fits(wanted, field) -> 2
        else -> 3
    }
}

private fun SourceSearchField.textOf(track: Track): String = when (this) {
    SourceSearchField.ALL -> "${track.title} ${track.artist} ${track.album.orEmpty()}"
    SourceSearchField.TITLE -> track.title
    SourceSearchField.ARTIST -> track.artist
    SourceSearchField.ALBUM -> track.album.orEmpty()
}

private fun words(query: String) = searchText(query).split(' ').filter { it.isNotEmpty() }

private const val SAME_LENGTH_MS = 3_000L
