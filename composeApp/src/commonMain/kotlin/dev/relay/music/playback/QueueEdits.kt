package dev.relay.music.playback

import dev.relay.music.model.Track
import dev.relay.music.trackKey

/** A queue plus the position that should stay current after an edit. */
data class QueueEdit(
    val queue: List<Track>,
    val currentIndex: Int,
) {
    /** True when the edit removed or replaced the track that was playing. */
    val restartsPlayback: Boolean
        get() = currentIndex < 0 || queue.isEmpty()
}

fun removeFromQueue(queue: List<Track>, currentIndex: Int, index: Int): QueueEdit? {
    if (index !in queue.indices) return null
    val next = queue.toMutableList().apply { removeAt(index) }
    val nextIndex = when {
        next.isEmpty() -> -1
        index < currentIndex -> currentIndex - 1
        else -> currentIndex.coerceAtMost(next.lastIndex)
    }
    return QueueEdit(next, nextIndex)
}

fun moveInQueue(queue: List<Track>, currentIndex: Int, from: Int, to: Int): QueueEdit? {
    if (from !in queue.indices || to !in queue.indices || from == to) return null
    val next = queue.toMutableList().apply { add(to, removeAt(from)) }
    val nextIndex = when {
        currentIndex < 0 -> currentIndex
        currentIndex == from -> to
        from < currentIndex && to >= currentIndex -> currentIndex - 1
        from > currentIndex && to <= currentIndex -> currentIndex + 1
        else -> currentIndex
    }
    return QueueEdit(next, nextIndex)
}

/** Inserts directly after the playing track, so they are the next thing heard, in their own order. */
fun playNextInQueue(queue: List<Track>, currentIndex: Int, tracks: List<Track>): QueueEdit {
    if (queue.isEmpty() || currentIndex !in queue.indices) return QueueEdit(tracks, 0)
    val next = queue.toMutableList().apply { addAll(currentIndex + 1, tracks) }
    return QueueEdit(next, currentIndex)
}

fun appendToQueue(queue: List<Track>, currentIndex: Int, tracks: List<Track>): QueueEdit {
    if (queue.isEmpty() || currentIndex !in queue.indices) return QueueEdit(tracks, 0)
    return QueueEdit(queue + tracks, currentIndex)
}

/** Puts songs where they were dropped: before the one at [at], or at the end. */
fun insertInQueue(queue: List<Track>, currentIndex: Int, at: Int, tracks: List<Track>): QueueEdit {
    if (queue.isEmpty() || currentIndex !in queue.indices) return QueueEdit(tracks, 0)
    val place = at.coerceIn(0, queue.size)
    return QueueEdit(
        queue.toMutableList().apply { addAll(place, tracks) },
        if (place <= currentIndex) currentIndex + tracks.size else currentIndex,
    )
}

/** The queue without the songs in [keys], and with what plays next when the current one is among them. */
fun removeAllFromQueue(queue: List<Track>, currentIndex: Int, keys: Set<String>): QueueEdit? {
    val next = queue.filterNot { trackKey(it) in keys }
    if (next.size == queue.size) return null
    val before = queue.take(currentIndex.coerceAtLeast(0)).count { trackKey(it) !in keys }
    return QueueEdit(next, if (next.isEmpty()) -1 else before.coerceAtMost(next.lastIndex))
}

/** The same queue with newer details from the library. Where a song plays from never changes here. */
fun List<Track>.withDetailsFrom(library: List<Track>): List<Track> {
    val newer = library.associateBy { trackKey(it) }
    return map { track -> newer[trackKey(track)]?.copy(playbackUri = track.playbackUri) ?: track }
}

data class SavedPlace(val queue: List<Track>, val currentIndex: Int, val positionMs: Long)

/**
 * The queue as it was left, without songs that are gone. When the current song is one of those, the
 * next one that is left takes its place, from its start.
 */
fun <T> savedPlace(entries: List<T>, currentIndex: Int, positionMs: Long, track: (T) -> Track?): SavedPlace? {
    val found = entries.map(track)
    val queue = found.filterNotNull()
    if (queue.isEmpty()) return null
    val current = found.getOrNull(currentIndex)
    return SavedPlace(
        queue = queue,
        currentIndex = found.take(currentIndex.coerceAtLeast(0)).count { it != null }.coerceAtMost(queue.lastIndex),
        positionMs = if (current != null) positionMs.coerceAtLeast(0) else 0,
    )
}
