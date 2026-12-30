package dev.relay.music.playback

import dev.relay.music.model.Track
import dev.relay.music.searchText
import kotlin.random.Random
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import okio.HashingSink
import okio.Source
import okio.blackholeSink
import okio.buffer
import okio.use

enum class ShuffleGrouping {
    ARTIST,
    ALBUM,
    TITLE,
    ALBUM_ARTIST,
    RELEASE_DATE,
    RAINBOW,
}

enum class MissingShuffleValue { LAST, FIRST }

/** A persisted, deterministic queue recipe. Empty rules means normal shuffle. */
data class ShuffleProfile(
    val id: String = "default",
    val name: String = "DEFAULT",
    val rules: List<ShuffleGrouping> = emptyList(),
    val missingValue: MissingShuffleValue = MissingShuffleValue.LAST,
    val seed: Long? = null,
    val seedLabel: String? = null,
    val seedSalt: String = "",
)

fun newShuffleProfile(existing: List<ShuffleProfile>): ShuffleProfile {
    val number = generateSequence(2) { it + 1 }
        .first { candidate -> existing.none { it.id == "profile-$candidate" } }
    return ShuffleProfile(id = "profile-$number", name = "PROFILE $number")
}

/** The ways of shuffling that are always there to choose, besides what the listener made. */
val builtInShuffles = listOf(
    ShuffleProfile(id = "by-artist", name = "BY ARTIST", rules = listOf(ShuffleGrouping.ARTIST)),
    ShuffleProfile(id = "by-album", name = "BY ALBUM", rules = listOf(ShuffleGrouping.ALBUM)),
    ShuffleProfile(id = "by-year", name = "BY YEAR", rules = listOf(ShuffleGrouping.RELEASE_DATE)),
    ShuffleProfile(id = "by-colour", name = "BY COLOUR", rules = listOf(ShuffleGrouping.RAINBOW)),
)

/** [saved] and the built-in ones that aren't among them yet. */
fun offeredShuffles(saved: List<ShuffleProfile>): List<ShuffleProfile> =
    (saved + builtInShuffles.filter { built -> saved.none { it.id == built.id || it.rules == built.rules } }).let {
        if (saved.size < MAX_PROFILES) it else saved
    }

/** Whether a queue shuffled with this has another order than one shuffled with [other]. A new name has not. */
fun ShuffleProfile.ordersLike(other: ShuffleProfile): Boolean =
    rules == other.rules && playedSeed == other.playedSeed && (rules.isEmpty() || missingValue == other.missingValue)

/** The seed the order comes from: the picture's own, or the picture's together with the extra word. */
private val ShuffleProfile.playedSeed: Long?
    get() = seed?.let { if (seedSalt.isBlank()) it else "$it\u0000${seedSalt.trim()}".encodeUtf8().sha256().asSeed() }

/** With a picture and no rules the order is one fixed round of the songs, so shuffling again changes nothing. */
val ShuffleProfile.isFixed: Boolean get() = seed != null

/**
 * A Fisher-Yates permutation driven by Relay's specified PRNG. The current track stays at the head.
 *
 * With rules, songs that belong together play together, in shuffled order among themselves:
 * - by artist, album or album artist, the artists or albums follow each other in random order;
 * - by title, year or colour, the letters, years or colours follow each other in their own order.
 *
 * The queue goes on from the current track's group, and an ordered one comes round again at its end.
 *
 * With a saved seed and no rules, the songs always follow each other in the same round. The queue
 * only starts it at the current track, so the same picture and songs give the same order every time.
 */
fun shuffledQueue(
    queue: List<Track>,
    currentIndex: Int,
    profile: ShuffleProfile,
): List<Track> {
    if (queue.size < 2) return queue
    val seed = profile.playedSeed
    val random = RelayShuffleRandom(seed ?: Random.nextLong())
    val current = queue.getOrNull(currentIndex)
    val rules = profile.rules.distinct()
    if (seed != null && rules.isEmpty()) {
        val places = queue.indices.sortedWith(compareBy({ queue[it].sourceId }, { queue[it].id })).toMutableList()
        places.fisherYates(random)
        val start = places.indexOf(currentIndex).coerceAtLeast(0)
        return (places.drop(start) + places.take(start)).map(queue::get)
    }
    val others = if (current == null) queue else queue.filterIndexed { index, _ -> index != currentIndex }
    // A saved seed gives one order for the same songs, whatever order they stand in now.
    val remaining = if (seed == null) others else others.sortedWith(compareBy({ it.sourceId }, { it.id }))
    return listOfNotNull(current) + remaining.grouped(rules, profile.missingValue, current, random)
}

private fun List<Track>.grouped(
    rules: List<ShuffleGrouping>,
    missing: MissingShuffleValue,
    current: Track?,
    random: RelayShuffleRandom,
): List<Track> {
    val rule = rules.firstOrNull() ?: return toMutableList().also { it.fisherYates(random) }
    val groups = groupBy { it.groupOf(rule) }
    val here = current?.groupOf(rule)
    val known = groups.keys.filterNotNull()
    val sorted = known.sorted()
    val order = if (rule.isOrdered) {
        if (here == null) sorted else sorted.filter { it >= here } + sorted.filter { it < here }
    } else {
        val mixed = known.toMutableList().also { it.fisherYates(random) }
        if (here != null && here in groups) listOf(here) + (mixed - here) else mixed
    }
    val unknownAt = when {
        null !in groups -> null
        current != null && here == null -> 0
        missing == MissingShuffleValue.LAST -> order.size
        else -> if (here != null && here in groups) 1 else 0
    }
    val all = if (unknownAt == null) order else order.take(unknownAt) + null + order.drop(unknownAt)
    return all.flatMap { group ->
        groups.getValue(group).grouped(rules.drop(1), missing, current?.takeIf { group == here }, random)
    }
}

private val ShuffleGrouping.isOrdered
    get() = this == ShuffleGrouping.TITLE || this == ShuffleGrouping.RELEASE_DATE || this == ShuffleGrouping.RAINBOW

/** The group of this track under [rule], in a form that sorts in the group's own order. Null when it isn't known. */
private fun Track.groupOf(rule: ShuffleGrouping): String? = when (rule) {
    ShuffleGrouping.ARTIST -> artist.asGroup()
    ShuffleGrouping.ALBUM_ARTIST -> albumArtist.asGroup() ?: artist.asGroup()
    // Two artists can have an album of the same name.
    ShuffleGrouping.ALBUM -> album.asGroup()?.let { it + "\u0001" + (albumArtist.asGroup() ?: artist.asGroup().orEmpty()) }
    ShuffleGrouping.TITLE -> title.asGroup()?.first()?.let { if (it.isLetter()) it.toString() else "#" }
    ShuffleGrouping.RELEASE_DATE -> releaseDate?.let { YEAR.find(it)?.value }
    ShuffleGrouping.RAINBOW -> artworkHue?.takeIf { it in 0..359 }
        ?.let { ((it + COLOUR_BAND / 2) % 360 / COLOUR_BAND).toString().padStart(2, '0') }
}

private fun String?.asGroup(): String? = this?.trim()?.let(::searchText)?.ifEmpty { null }

private const val MAX_PROFILES = 32
private const val COLOUR_BAND = 30
private val YEAR = Regex("(19|20)\\d{2}")

/** The start index of "play all": no track was chosen, so with shuffle on any of them may be first. */
const val PLAY_ALL = -1

/**
 * The queue a newly started list plays as. With shuffle on, the chosen track starts and the rest
 * follows in shuffled order, so the queue on screen is always the order that plays.
 */
fun queueToStart(tracks: List<Track>, startIndex: Int, shuffled: Boolean, profile: ShuffleProfile): QueueEdit =
    if (shuffled && tracks.isNotEmpty()) QueueEdit(shuffledQueue(tracks, startIndex, profile), 0)
    else QueueEdit(tracks, if (startIndex == PLAY_ALL) 0 else startIndex)

/**
 * The queue after shuffle is turned off: tracks go back to the order they were started in, and
 * tracks that were added since stay at the end in the order they had.
 */
fun unshuffledQueue(queue: List<Track>, currentIndex: Int, startedOrder: List<Track>): QueueEdit {
    val waiting = queue.withIndex().groupByTo(mutableMapOf()) { it.value.sourceId to it.value.id }
    val restored = startedOrder.mapNotNull { waiting[it.sourceId to it.id]?.removeFirstOrNull() }
    val added = waiting.values.flatten().sortedBy { it.index }
    val order = restored + added
    return QueueEdit(order.map { it.value }, order.indexOfFirst { it.index == currentIndex })
}

/** What a picture gives to shuffle with. The picture itself is only read, never kept. */
class PictureSeed internal constructor(internal val seed: Long, internal val label: String)

/** Reads a picture of any size and kind; the same file always gives the same seed. */
fun pictureSeed(picture: Source): PictureSeed {
    val hash = HashingSink.sha256(blackholeSink())
    val size = hash.buffer().use { out -> out.writeAll(picture).also { out.writeByte(0) } }
    require(size > 0) { "The picture is empty." }
    val digest = hash.hash
    return PictureSeed(digest.asSeed(), digest.hex().take(8).uppercase())
}

private fun ByteString.asSeed(): Long = (0 until 8).fold(0L) { seed, index -> (seed shl 8) or (this[index].toLong() and 0xFF) }

/** The profile that shuffling from a picture makes when it wasn't started from one. */
const val PICTURE_SHUFFLE = "from-a-picture"

/** This profile, or one of its own for pictures, in the order that [picture] gives. */
fun List<ShuffleProfile>.fromPicture(picture: PictureSeed, profileId: String?): ShuffleProfile {
    val profile = firstOrNull { it.id == profileId } ?: firstOrNull { it.id == PICTURE_SHUFFLE }
        ?: ShuffleProfile(id = PICTURE_SHUFFLE, name = "FROM A PICTURE")
    return profile.copy(seed = picture.seed, seedLabel = picture.label)
}

private fun <T> MutableList<T>.fisherYates(random: RelayShuffleRandom) {
    for (index in lastIndex downTo 1) {
        val swap = random.nextInt(index + 1)
        set(index, set(swap, get(index)))
    }
}

/** XorShift64* is deliberately specified here so a fixed seed gives the same queue on every target. */
private class RelayShuffleRandom(seed: Long) {
    private var state = if (seed == 0L) FALLBACK_SEED else seed

    fun nextInt(bound: Int): Int {
        require(bound > 0)
        val unsignedBound = bound.toULong()
        val limit = ULong.MAX_VALUE - ULong.MAX_VALUE % unsignedBound
        var value: ULong
        do value = nextLong().toULong() while (value >= limit)
        return (value % unsignedBound).toInt()
    }

    private fun nextLong(): Long {
        var value = state
        value = value xor (value ushr 12)
        value = value xor (value shl 25)
        value = value xor (value ushr 27)
        state = value
        return value * 2_685_821_657_736_338_717L
    }

    private companion object {
        const val FALLBACK_SEED = -7_046_029_254_386_353_131L
    }
}
