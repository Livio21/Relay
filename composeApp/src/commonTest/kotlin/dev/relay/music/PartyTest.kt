package dev.relay.music

import dev.relay.music.model.Track
import dev.relay.music.party.Party
import dev.relay.music.party.PartyRules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PartyTest {
    private val songs = (0..6).map { Track("$it", "local", "file:///$it", "Song $it", "Artist") }
    private val party = Party(songsPerGuest = 2).apply {
        library = songs
        join("a", "Ana", 0)
        join("b", "Ben", 0)
        join("c", "Kim", 0)
        follow(songs.take(4), 0)
    }

    private fun next() = party.upNext(null).map { it.track.id }
    private fun id(song: Int) = party.idOf(songs[song])
    private fun apply() = party.arranged { it }?.also { party.follow(it.queue, it.currentIndex) }

    @Test
    fun votesMoveSongsUpAndTheFirstVoteWinsATie() {
        party.vote("a", id(3), true)
        party.vote("b", id(2), true)
        assertEquals(listOf("3", "2", "1"), next())
        party.vote("c", id(2), true)
        party.vote("c", id(2), true)
        assertEquals(listOf("2", "3", "1"), next())
        assertEquals(listOf("0", "2", "3", "1"), apply()?.queue?.map { it.id })
        assertNull(apply())
    }

    @Test
    fun anAddedSongKeepsItsPlaceUntilItPlaysOrTheHostTakesItOut() {
        assertNull(party.add("a", id(5)))
        assertEquals(listOf("5", "1", "2", "3"), next())
        assertEquals("Ana", party.upNext("a").first().by)
        val edit = assertNotNull(apply())
        party.follow(edit.queue.filter { it.id != "5" }, 0)
        assertEquals(listOf("1", "2", "3"), next())
        assertNull(apply())
        party.add("a", id(5))
        apply()
        party.follow(songs.take(1) + songs[5] + songs.subList(1, 4), 1)
        assertEquals("That song is playing now.", party.add("b", id(5)))
        assertEquals(listOf("1", "2", "3"), next())
    }

    @Test
    fun guestsKeepToTheRules() {
        assertNull(party.add("a", id(4)))
        assertNull(party.add("a", id(5)))
        assertNotNull(party.add("a", id(6)))
        assertNotNull(party.add("stranger", id(6)))
        assertNotNull(party.add("b", 999))
        party.rules = PartyRules(guestsAdd = false, votes = false)
        assertNotNull(party.add("b", id(6)))
        assertFalse(party.vote("b", id(1), true))
        assertEquals(listOf("4", "5", "1", "2", "3"), next())
    }

    @Test
    fun aSongThatCannotPlayIsLeftOut() {
        party.add("a", id(5))
        assertNull(party.arranged { null })
        assertEquals(listOf("1", "2", "3"), next())
    }

    @Test
    fun anAddedSongStartsAnEmptyQueue() {
        party.follow(emptyList(), -1)
        party.add("a", id(5))
        val edit = assertNotNull(apply())
        assertEquals(listOf("5"), edit.queue.map { it.id })
        assertEquals(0, edit.currentIndex)
    }

    @Test
    fun skippingNeedsMoreThanHalfOfThoseWhoAreHere() {
        assertFalse(party.skip("a", true, 1_000))
        assertTrue(party.skip("b", true, 1_000))
        assertEquals(0, party.skipVote("a", 1_000).votes)
        party.seen("a", 40_000)
        assertTrue(party.skip("a", true, 40_000))
        party.skip("a", true, 1_000)
        party.follow(songs.take(4), 1)
        assertFalse(party.skipVote("a", 1_000).mine)
    }

    @Test
    fun namesAreCleanedAndToldApart() {
        assertEquals("Ana 2", party.join("d", "  ana\n ", 0)?.replaceFirstChar { it.uppercase() })
        assertNull(party.join("e", " \t", 0))
        assertEquals(20, party.join("f", "x".repeat(90), 0)?.length)
        val small = Party(guestLimit = 1)
        small.join("a", "Ana", 0)
        assertNull(small.join("b", "Ben", 1_000))
        assertEquals("Ben", small.join("b", "Ben", 60_000))
    }
}
