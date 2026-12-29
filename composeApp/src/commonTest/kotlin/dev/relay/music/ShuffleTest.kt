package dev.relay.music

import dev.relay.music.settings.withActiveShuffleProfileId
import dev.relay.music.settings.activeShuffleProfile
import dev.relay.music.settings.RelaySettings
import dev.relay.music.playback.ordersLike
import dev.relay.music.playback.offeredShuffles
import dev.relay.music.model.Track
import dev.relay.music.playback.ShuffleGrouping
import dev.relay.music.playback.MissingShuffleValue
import dev.relay.music.playback.ShuffleProfile
import dev.relay.music.playback.PLAY_ALL
import dev.relay.music.playback.queueToStart
import dev.relay.music.playback.shuffleSeedFromBytes
import dev.relay.music.playback.shuffledQueue
import dev.relay.music.playback.unshuffledQueue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ShuffleTest {
    private fun track(
        id: Int,
        artist: String = "Artist",
        album: String? = "Album",
        artworkHue: Int? = null,
    ) = Track(
        id = "t$id",
        sourceId = "local",
        playbackUri = "content://media/$id",
        title = "Track $id",
        artist = artist,
        album = album,
        artworkHue = artworkHue,
    )

    private val queue = List(20) { track(it, artist = "Artist ${it % 4}") }

    @Test
    fun shuffleIsAPermutationThatKeepsTheCurrentTrackFirst() {
        val shuffled = shuffledQueue(queue, currentIndex = 7, profile = ShuffleProfile(seed = 42))

        assertEquals(queue[7], shuffled.first())
        assertEquals(queue.toSet(), shuffled.toSet())
        assertEquals(queue.size, shuffled.size)
    }

    @Test
    fun fixedSeedReproducesTheSameOrderAndDifferentSeedsDiverge() {
        val first = shuffledQueue(queue, 0, ShuffleProfile(seed = 42))
        val second = shuffledQueue(queue, 0, ShuffleProfile(seed = 42))
        val other = shuffledQueue(queue, 0, ShuffleProfile(seed = 43))

        assertEquals(first, second)
        assertNotEquals(first, other)
    }

    private fun shuffle(songs: List<Track>, vararg rules: ShuffleGrouping, current: Int = -1, seed: Long? = 7) =
        shuffledQueue(songs, current, ShuffleProfile(rules = rules.toList(), seed = seed))

    /** The values in the order they come up, each named once per run of songs. */
    private fun <T> List<T>.runs() = filterIndexed { index, value -> index == 0 || value != this[index - 1] }

    @Test
    fun artistsStayTogetherAndFollowEachOtherInRandomOrder() {
        val orders = (1L..40L).map { seed -> shuffle(queue, ShuffleGrouping.ARTIST, seed = seed).map { it.artist }.runs() }

        assertTrue(orders.all { it.size == 4 && it.toSet().size == 4 })
        assertTrue(orders.map { it.first() }.toSet().size > 1)
        assertTrue(orders.any { it != it.sorted() })
    }

    @Test
    fun theSongThatPlaysIsFollowedByItsOwnGroup() {
        (1L..20L).forEach { seed ->
            val shuffled = shuffle(queue, ShuffleGrouping.ARTIST, current = 6, seed = seed)
            assertEquals(queue[6], shuffled.first())
            assertEquals(List(5) { "Artist 2" }, shuffled.take(5).map { it.artist })
        }
    }

    @Test
    fun albumsOfTheSameNameByTwoArtistsAreTwoAlbums() {
        val hits = List(12) { track(it, artist = if (it % 2 == 0) "A" else "B", album = "Greatest hits") }
        assertEquals(2, shuffle(hits, ShuffleGrouping.ALBUM).map { it.artist }.runs().size)
    }

    @Test
    fun albumArtistFallsBackToTheArtist() {
        val songs = List(12) { track(it, artist = "Artist ${it % 3}") }
        assertEquals(3, shuffle(songs, ShuffleGrouping.ALBUM_ARTIST).map { it.artist }.runs().size)
    }

    @Test
    fun titlesGoByLetterAndNotOneByOne() {
        val songs = listOf("Apple", "Ant", "Arrow", "Axe", "Çelësi", "Cat", "Cow", "7 days").mapIndexed { id, title -> track(id).copy(title = title) }
        val orders = (1L..20L).map { seed -> shuffle(songs, ShuffleGrouping.TITLE, seed = seed).map { it.title } }

        assertTrue(orders.all { order -> order.map { if (it[0] == 'Ç') 'C' else it[0] }.runs() == listOf('7', 'A', 'C') })
        assertTrue(orders.toSet().size > 5)
    }

    @Test
    fun yearsGoOnFromTheSongThatPlaysAndComeRoundAgain() {
        val songs = listOf("1999", "2001-03-12", "2001", "2010", "1985").mapIndexed { id, date -> track(id).copy(releaseDate = date) }
        fun years(current: Int) = shuffle(songs, ShuffleGrouping.RELEASE_DATE, current = current).map { it.releaseDate!!.take(4) }

        assertEquals(listOf("1985", "1999", "2001", "2001", "2010"), years(-1))
        assertEquals(listOf("2001", "2001", "2010", "1985", "1999"), years(1))
    }

    @Test
    fun coloursAreShuffledInBands() {
        val reds = List(10) { track(it, artworkHue = (350 + it) % 360) }
        val greens = List(10) { track(20 + it, artworkHue = 115 + it) }
        val orders = (1L..10L).map { seed -> shuffle(greens + reds, ShuffleGrouping.RAINBOW, seed = seed) }

        assertTrue(orders.all { it.take(10).toSet() == reds.toSet() })
        assertTrue(orders.toSet().size > 5)
    }

    @Test
    fun aSavedSeedGivesTheSameOrderAgainFromAQueueAlreadyShuffled() {
        val once = shuffle(queue, current = 3)
        assertEquals(once, shuffle(once, current = 0))
    }

    @Test
    fun builtInWaysAreOfferedUntilTheListenerHasTheSame() {
        val own = ShuffleProfile(id = "mine", name = "MINE", rules = listOf(ShuffleGrouping.ALBUM))
        val offered = offeredShuffles(listOf(ShuffleProfile(), own))
        assertEquals(listOf("default", "mine", "by-artist", "by-year", "by-colour"), offered.map { it.id })

        val chosen = RelaySettings().withActiveShuffleProfileId("by-year")
        assertEquals(listOf(ShuffleGrouping.RELEASE_DATE), chosen.activeShuffleProfile().rules)
        assertEquals(2, chosen.shuffleProfiles.size)
        assertEquals(chosen, chosen.withActiveShuffleProfileId("by-year"))
    }

    @Test
    fun aNewNameIsNoNewOrder() {
        val normal = ShuffleProfile()
        assertTrue(normal.ordersLike(normal.copy(id = "x", name = "X", missingValue = MissingShuffleValue.FIRST)))
        assertTrue(!normal.ordersLike(normal.copy(rules = listOf(ShuffleGrouping.ARTIST))))
        assertTrue(!normal.ordersLike(normal.copy(seed = 4)))
    }

    @Test
    fun seedFromImageBytesIsDeterministicWithAShortFingerprint() {
        val bytes = ByteArray(1_024) { (it % 251).toByte() }
        val first = shuffleSeedFromBytes(bytes)
        val second = shuffleSeedFromBytes(bytes)

        assertEquals(first.seed, second.seed)
        assertEquals(first.seedLabel, second.seedLabel)
        assertEquals(8, first.seedLabel?.length)
        assertNotEquals(first.seed, shuffleSeedFromBytes(bytes + 1).seed)
        assertTrue(first.seed != null)
    }

    @Test
    fun imageSaltChangesTheSeedAndRulesRespectTheirDeclaredOrder() {
        val image = ByteArray(32) { it.toByte() }
        assertNotEquals(shuffleSeedFromBytes(image, "one").seed, shuffleSeedFromBytes(image, "two").seed)
        val mixed = listOf(
            track(1, artist = "B", album = "A"),
            track(2, artist = "A", album = "Z"),
            track(3, artist = "A", album = "A"),
        )
        val shuffled = shuffledQueue(
            mixed,
            -1,
            ShuffleProfile(rules = listOf(ShuffleGrouping.ARTIST, ShuffleGrouping.ALBUM), seed = 3),
        )
        assertEquals(2, shuffled.map { it.artist }.runs().size)
    }

    @Test
    fun missingMetadataPolicyPlacesUnknownGroupsFirstOrLast() {
        val mixed = listOf(track(1, artist = ""), track(2, artist = "Alpha"))
        val first = shuffledQueue(mixed, -1, ShuffleProfile(
            rules = listOf(ShuffleGrouping.ARTIST),
            missingValue = MissingShuffleValue.FIRST,
            seed = 1,
        ))
        val last = shuffledQueue(mixed, -1, ShuffleProfile(
            rules = listOf(ShuffleGrouping.ARTIST),
            missingValue = MissingShuffleValue.LAST,
            seed = 1,
        ))
        assertEquals("", first.first().artist)
        assertEquals("Alpha", last.first().artist)
    }

    @Test
    fun rainbowOrdersCachedArtworkHueAndLeavesMissingArtworkLast() {
        val mixed = listOf(
            track(1, artworkHue = 240),
            track(2, artworkHue = null),
            track(3, artworkHue = 20),
        )
        val shuffled = shuffledQueue(
            mixed,
            -1,
            ShuffleProfile(rules = listOf(ShuffleGrouping.RAINBOW), seed = 1),
        )
        assertEquals(listOf(20, 240, null), shuffled.map { it.artworkHue })
    }

    @Test
    fun tinyQueuesAndMissingCurrentAreSafe() {
        assertEquals(emptyList(), shuffledQueue(emptyList(), -1, ShuffleProfile()))
        val single = listOf(track(1))
        assertEquals(single, shuffledQueue(single, 0, ShuffleProfile()))
        val noCurrent = shuffledQueue(queue, currentIndex = -1, profile = ShuffleProfile(seed = 1))
        assertEquals(queue.toSet(), noCurrent.toSet())
    }

    @Test
    fun aListStartedWithShuffleOnPlaysTheChosenSongAndThenAMix() {
        val start = queueToStart(queue, startIndex = 5, shuffled = true, profile = ShuffleProfile(seed = 42))

        assertEquals(queue[5], start.queue[start.currentIndex])
        assertEquals(queue.toSet(), start.queue.toSet())
        assertNotEquals(queue, start.queue)
        assertNotEquals(queue - queue[5], start.queue.drop(1))
    }

    @Test
    fun aListStartedWithShuffleOffKeepsItsOrder() {
        val start = queueToStart(queue, startIndex = 5, shuffled = false, profile = ShuffleProfile(seed = 42))

        assertEquals(queue, start.queue)
        assertEquals(5, start.currentIndex)
        assertEquals(0, queueToStart(queue, PLAY_ALL, false, ShuffleProfile()).currentIndex)
    }

    @Test
    fun playAllWithShuffleOnCanStartOnAnySong() {
        val firsts = (1L..20L).map { queueToStart(queue, PLAY_ALL, true, ShuffleProfile(seed = it)).queue.first() }

        assertTrue(firsts.toSet().size > 1)
    }

    @Test
    fun turningShuffleOffReturnsToTheStartedOrderAndKeepsWhatWasAdded() {
        val added = track(99)
        val shuffled = shuffledQueue(queue, 7, ShuffleProfile(seed = 42)) - queue[3] + added
        val restored = unshuffledQueue(shuffled, currentIndex = 0, startedOrder = queue)

        assertEquals(queue - queue[3] + added, restored.queue)
        assertEquals(queue[7], restored.queue[restored.currentIndex])
    }
}
