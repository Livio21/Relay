package dev.relay.music.metadata

import dev.relay.music.model.MetadataCandidate
import dev.relay.music.model.MetadataOverride
import dev.relay.music.model.Track
import dev.relay.music.model.gapsFilledFrom
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class MusicBrainzApiTest {
    @Test
    fun normalizedMetadataDurationAndOrdinalsRankDeterministically() {
        val target = target(title = "Beyoncé – Halo", artist = "Beyoncé", album = "I Am… Sasha Fierce")
        val exact = candidate(
            title = "Beyonce Halo",
            artist = "BEYONCE",
            album = "I Am Sasha Fierce",
            recordingId = "exact",
            durationMs = 261_000,
            trackNumber = 2,
            discNumber = 1,
        )
        val wrong = candidate(
            title = "Halo (Live)",
            artist = "Another Artist",
            album = "Live",
            recordingId = "wrong",
            durationMs = 320_000,
            trackNumber = 8,
            discNumber = 2,
        )

        val ranking = rankMetadataCandidates(target, listOf(wrong, exact))

        assertEquals("exact", ranking.candidates.first().recordingId)
        assertFalse(ranking.reviewRequired)
    }

    @Test
    fun existingRecordingAndReleaseIdentityOutrankTextOnlyMatch() {
        val target = target(recordingId = "recording-match", releaseId = "release-match")
        val identityMatch = candidate(
            title = "Track (album mix)",
            recordingId = "recording-match",
            releaseId = "release-match",
        )
        val textOnly = candidate(recordingId = "other-recording", releaseId = "other-release")

        assertEquals(
            "recording-match",
            rankMetadataCandidates(target, listOf(textOnly, identityMatch)).candidates.first().recordingId,
        )
    }

    @Test
    fun tiedProviderResultsRemainReviewOnlyWithStableOrdering() {
        val firstInput = candidate(recordingId = "z", releaseId = "release-z").copy(album = "One")
        val secondInput = candidate(recordingId = "a", releaseId = "release-a").copy(album = "Two")
        val withoutAlbum = target().copy(album = null)

        val ranking = rankMetadataCandidates(withoutAlbum, listOf(firstInput, secondInput))

        assertTrue(ranking.reviewRequired)
        assertTrue(ranking.songIsSure)
        assertEquals(listOf("z", "a"), ranking.candidates.map { it.recordingId })
        // Two pressings of the same album say the same, so there is nothing to choose.
        assertFalse(rankMetadataCandidates(target(), listOf(candidate(recordingId = "z", releaseId = "release-z"), candidate(recordingId = "a", releaseId = "release-a"))).reviewRequired)
    }

    @Test
    fun retryAfterSupportsSecondsAndHttpDatesWithinBound() {
        assertEquals(3_000L, parseRetryAfterMillis("3", nowEpochMs = 0))
        assertEquals(MAX_PROVIDER_RETRY_DELAY_MS, parseRetryAfterMillis("999", nowEpochMs = 0))
        assertEquals(null, parseRetryAfterMillis("not-a-date", nowEpochMs = 0))

        val date = "Sun, 06 Nov 1994 08:49:37 GMT"
        val epoch = ZonedDateTime.parse(date, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        assertEquals(5_000L, parseRetryAfterMillis(date, nowEpochMs = epoch - 5_000))
    }

    @Test
    fun cacheKeysNormalizeTextAndUrlsButRetainMatchRelevantInputs() {
        val normalized = target(title = "Beyoncé - Halo", artist = "BEYONCÉ")
        val equivalent = target(title = "beyonce halo", artist = "beyonce")
        assertEquals(metadataSearchCacheKey(normalized), metadataSearchCacheKey(equivalent))
        assertNotEquals(
            metadataSearchCacheKey(normalized),
            metadataSearchCacheKey(normalized.copy(durationMs = normalized.durationMs?.plus(1))),
        )
        assertEquals(
            artworkCacheKey("https://EXAMPLE.com:443/art/../cover.jpg#preview"),
            artworkCacheKey("https://example.com/cover.jpg"),
        )
        assertNotEquals(
            artworkCacheKey("https://example.com/cover.jpg?size=250"),
            artworkCacheKey("https://example.com/cover.jpg?size=500"),
        )
    }

    @Test
    fun concurrentArtworkRequestsShareOneLoaderWithoutNetwork() {
        val deduplicator = ArtworkRequestDeduplicator()
        val calls = AtomicInteger()
        val firstEntered = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val secondThread = AtomicReference<Thread>()
        val executor = Executors.newFixedThreadPool(2)
        try {
            val first = executor.submit<String> {
                deduplicator.run("cover") {
                    calls.incrementAndGet()
                    firstEntered.countDown()
                    assertTrue(releaseFirst.await(2, TimeUnit.SECONDS))
                    "cached-artwork"
                }
            }
            assertTrue(firstEntered.await(2, TimeUnit.SECONDS))
            val second = executor.submit<String> {
                secondThread.set(Thread.currentThread())
                deduplicator.run("cover") {
                    calls.incrementAndGet()
                    "unexpected-second-load"
                }
            }
            assertTrue(waitUntilWaiting(secondThread, 2_000))
            releaseFirst.countDown()

            assertEquals("cached-artwork", first.get(2, TimeUnit.SECONDS))
            assertEquals("cached-artwork", second.get(2, TimeUnit.SECONDS))
            assertEquals(1, calls.get())
        } finally {
            releaseFirst.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun twoCreditedArtistsKeepTheWordsBetweenThem() {
        val result = Json.parseToJsonElement(
            """{"recordings":[{"id":"r","title":"Telephone","artist-credit":[
                {"name":"Lady Gaga","joinphrase":" feat. ","artist":{"id":"gaga","name":"Lady Gaga"}},
                {"name":"Beyoncé","artist":{"id":"bey","name":"Beyoncé"}}]}]}""",
        ).jsonObject.musicBrainzCandidates().single()

        assertEquals("Lady Gaga feat. Beyoncé", result.artist)
        assertEquals("gaga", result.artistId)
    }

    @Test
    fun appleCoverNeedsTheSameTitleAndArtist() {
        val results = Json.parseToJsonElement(
            """{"results":[
                {"trackName":"Halo (Karaoke)","artistName":"Party Band","artworkUrl100":"https://a.test/wrong/100x100bb.jpg"},
                {"trackName":"HALO","artistName":"Beyonce","artworkUrl100":"https://a.test/right/100x100bb.jpg"}]}""",
        ).jsonObject

        assertEquals("https://a.test/right/100x100bb.jpg", results.appleArtwork("Halo", "Beyoncé"))
        assertEquals(null, results.appleArtwork("Halo", "Depeche Mode"))
    }

    @Test
    fun aMissingLargeCoverFallsBackToTheNextSize() {
        val sizes = coverSizes("https://coverartarchive.org/release/1234-abcd/front-250")
        val asked = mutableListOf<String>()

        val found = firstAvailable(sizes) { url ->
            asked += url
            check(!url.endsWith("-1200")) { "HTTP 404" }
            url
        }

        assertEquals("https://coverartarchive.org/release/1234-abcd/front", found)
        assertEquals(sizes.take(2), asked)
        assertEquals(
            listOf("https://a.test/1200x1200bb.jpg", "https://a.test/600x600bb.jpg"),
            coverSizes("https://a.test/100x100bb.jpg"),
        )
        assertFailsWith<java.io.IOException> { firstAvailable(sizes) { throw java.io.IOException("offline") } }
    }

    @Test
    fun fillingGapsLeavesWhatIsAlreadyThere() {
        val track = Track(
            id = "1", sourceId = "local", playbackUri = "", title = "Halo", artist = "Unknown artist", trackNumber = 7,
        )
        val match = candidate(title = "Other title", artist = "Beyoncé", album = "I Am", recordingId = "r")

        val edits = track.gapsFilledFrom(match, MetadataOverride(album = "My album"))

        assertEquals(null, edits.title)
        assertEquals("Beyoncé", edits.artist)
        assertEquals("My album", edits.album)
        assertEquals(null, edits.trackNumber)
        assertEquals(1, edits.discNumber)
    }

    private fun target(
        title: String = "Track",
        artist: String = "Artist",
        album: String? = "Album",
        recordingId: String? = null,
        releaseId: String? = null,
    ) = MetadataSearchTarget(
        title = title,
        artist = artist,
        album = album,
        durationMs = 260_000,
        trackNumber = 2,
        discNumber = 1,
        recordingId = recordingId,
        releaseId = releaseId,
    )

    private fun candidate(
        title: String = "Track",
        artist: String = "Artist",
        album: String? = "Album",
        recordingId: String,
        releaseId: String? = null,
        durationMs: Long? = 260_000,
        trackNumber: Int? = 2,
        discNumber: Int? = 1,
    ) = MetadataCandidate(
        title = title,
        artist = artist,
        album = album,
        albumArtist = artist,
        recordingId = recordingId,
        releaseId = releaseId,
        durationMs = durationMs,
        trackNumber = trackNumber,
        discNumber = discNumber,
    )

    private fun waitUntilWaiting(thread: AtomicReference<Thread>, timeoutMs: Long): Boolean {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (System.nanoTime() < deadline) {
            when (thread.get()?.state) {
                Thread.State.WAITING, Thread.State.TIMED_WAITING -> return true
                else -> Thread.yield()
            }
        }
        return false
    }
}
