package dev.relay.music.party

import dev.relay.music.Search
import dev.relay.music.model.Track
import dev.relay.music.playback.QueueEdit
import dev.relay.music.trackKey

/** What the host lets guests do. */
data class PartyRules(val guestsAdd: Boolean = true, val votes: Boolean = true)

/** One song as guests see it. [id] stands for the song at this party only, so nothing about the file leaves the phone. */
data class PartySong(val id: Int, val track: Track, val by: String? = null, val votes: Int = 0, val mine: Boolean = false)

data class SkipVote(val votes: Int, val needed: Int, val mine: Boolean)

/**
 * The guests of a party, what they added and what they voted for. The queue itself stays the player's:
 * [follow] tells the party about it, and [arranged] gives the order the votes ask for. Not safe to use from
 * several threads at once.
 */
class Party(private val guestLimit: Int = 50, private val songsPerGuest: Int = 10) {
    private class Guest(val name: String, var seenMs: Long)

    private class Wish(val track: Track, val by: String?, val guest: String?) {
        val voters = mutableSetOf<String>()

        /** Once it is in the player's queue, a song that is missing there was taken out by the host. */
        var placed = by == null
    }

    private val guests = LinkedHashMap<String, Guest>()
    private val wishes = LinkedHashMap<String, Wish>()
    private val skips = mutableSetOf<String>()
    private val ids = HashMap<String, Int>()
    private val songs = ArrayList<Track>()
    private var queue = emptyList<Track>()
    private var currentIndex = -1

    var rules = PartyRules()
    var library = emptyList<Track>()
    val current: Track? get() = queue.getOrNull(currentIndex)

    /** Lets a guest in under [token]. Null when the name is empty or the party is full. */
    fun join(token: String, name: String, nowMs: Long): String? {
        val clean = name.filterNot { it.isISOControl() }.trim().take(NAME_LENGTH).trim()
        if (clean.isEmpty()) return null
        if (guests.size >= guestLimit) {
            val gone = guests.entries.firstOrNull { !it.value.isHere(nowMs) }?.key ?: return null
            guests -= gone
        }
        val taken = guests.values.mapTo(mutableSetOf()) { it.name.lowercase() }
        val free = generateSequence(1) { it + 1 }.map { if (it == 1) clean else "$clean $it" }.first { it.lowercase() !in taken }
        guests[token] = Guest(free, nowMs)
        return free
    }

    /** Marks a guest as here and gives the name, or null for someone who has not joined. */
    fun seen(token: String, nowMs: Long): String? = guests[token]?.also { it.seenMs = nowMs }?.name

    fun guestsHere(nowMs: Long): List<String> = guests.values.filter { it.isHere(nowMs) }.map { it.name }

    /** Takes over what the player has now. Votes for a song end when it starts to play. */
    fun follow(queue: List<Track>, currentIndex: Int) {
        val before = current?.let(::trackKey)
        this.queue = queue
        this.currentIndex = currentIndex
        val now = current?.let(::trackKey)
        if (now != before) {
            skips.clear()
            if (now != null) wishes -= now
        }
        val waiting = rest().mapTo(mutableSetOf(), ::trackKey)
        wishes.entries.filter { it.value.placed && it.key !in waiting }.forEach { wishes -= it.key }
    }

    /** The songs after the one that is playing, in the order of the votes. */
    fun upNext(guest: String?): List<PartySong> = ordered().take(SHOWN).map { track ->
        val wish = wishes[trackKey(track)]
        PartySong(idOf(track), track, wish?.by, wish?.voters?.size ?: 0, guest in wish?.voters.orEmpty())
    }

    fun find(words: String): List<PartySong> {
        val search = Search(words)
        return library.asSequence().filter { search.matches(it.title, it.artist, it.album) }.take(SHOWN).map { PartySong(idOf(it), it) }.toList()
    }

    fun song(id: Int): Track? = songs.getOrNull(id)
    fun idOf(track: Track): Int = ids.getOrPut(trackKey(track)) { songs += track; songs.lastIndex }

    /** Adds a song for a guest, with the guest's own vote. Answers why not when it can't. */
    fun add(guest: String, id: Int): String? {
        val name = guests[guest]?.name ?: return "Join the party first."
        if (!rules.guestsAdd) return "Only the host can add songs at this party."
        val track = song(id) ?: return "That song is not here any more."
        val key = trackKey(track)
        if (current?.let(::trackKey) == key) return "That song is playing now."
        if (ordered().any { trackKey(it) == key }) {
            if (!rules.votes) return "That song is already coming up."
            vote(guest, id, true)
            return null
        }
        if (library.none { trackKey(it) == key }) return "That song is not here any more."
        if (wishes.values.count { it.guest == guest } >= songsPerGuest) return "You have $songsPerGuest songs waiting. Add more when one has played."
        wishes[key] = Wish(track, name, guest).also { it.voters += guest }
        return null
    }

    /** True when the vote counted. */
    fun vote(guest: String, id: Int, on: Boolean): Boolean {
        if (guest !in guests || !rules.votes) return false
        val track = song(id) ?: return false
        val key = trackKey(track)
        if (!on) {
            val wish = wishes[key] ?: return false
            wish.voters -= guest
            if (wish.by == null && wish.voters.isEmpty()) wishes -= key
            return true
        }
        val waiting = ordered().firstOrNull { trackKey(it) == key } ?: return false
        wishes.getOrPut(key) { Wish(waiting, null, null) }.voters += guest
        return true
    }

    fun skipVote(guest: String?, nowMs: Long): SkipVote {
        val here = guests.filterValues { it.isHere(nowMs) }.keys
        return SkipVote(skips.count { it in here }, here.size / 2 + 1, guest in skips)
    }

    /** True when more than half of the guests who are here want the next song, which starts the count again. */
    fun skip(guest: String, on: Boolean, nowMs: Long): Boolean {
        if (guest !in guests || !rules.votes || current == null) return false
        if (on) skips += guest else skips -= guest
        val count = skipVote(guest, nowMs)
        if (count.votes < count.needed) return false
        skips.clear()
        return true
    }

    /**
     * The player's queue with added songs in it and in the order of the votes, or null when it is like that
     * already. [playable] gives an added song as the player needs it, or null when it can't be played.
     */
    fun arranged(playable: (Track) -> Track?): QueueEdit? {
        val ready = HashMap<String, Track>()
        wishes.entries.filter { !it.value.placed }.forEach { (key, wish) ->
            val track = playable(wish.track)
            if (track == null) wishes -= key else ready[key] = track
        }
        val order = ordered().map { ready[trackKey(it)] ?: it }
        if (order == rest()) return null
        ready.keys.forEach { wishes[it]?.placed = true }
        return if (currentIndex in queue.indices) QueueEdit(queue.take(currentIndex + 1) + order, currentIndex) else QueueEdit(order, 0)
    }

    private fun rest(): List<Track> = if (currentIndex in queue.indices) queue.drop(currentIndex + 1) else queue

    private fun ordered(): List<Track> {
        val rest = rest().toMutableList()
        val first = wishes.entries.filter { rules.votes || it.value.by != null }
            .sortedByDescending { if (rules.votes) it.value.voters.size else 1 }
            .mapNotNull { (key, wish) ->
                val at = rest.indexOfFirst { trackKey(it) == key }
                if (at >= 0) rest.removeAt(at) else wish.track.takeIf { !wish.placed }
            }
        return first + rest
    }

    private fun Guest.isHere(nowMs: Long) = nowMs - seenMs < HERE_MS

    private companion object {
        const val NAME_LENGTH = 20
        const val SHOWN = 60
        const val HERE_MS = 30_000L
    }
}
