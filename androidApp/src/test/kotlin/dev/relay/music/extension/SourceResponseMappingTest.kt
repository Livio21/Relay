package dev.relay.music.extension

import dev.relay.music.source.api.RelaySourceTrack
import dev.relay.music.source.api.RelaySourcePage
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SourceResponseMappingTest {
    @Test
    fun tracksWithoutStreamUrlMapToUnresolvedPlayback() {
        val track = RelaySourceTrack("t1", null, "Signal Test", "Relay Demo", null, 3_000, null)
            .toTrack("example.extension", "demo")

        assertEquals("", track?.playbackUri)
        assertEquals("demo:t1", track?.id)
        assertEquals("extension:example.extension:demo", track?.sourceId)
    }

    @Test
    fun extendedSourceMetadataMapsWithoutBreakingOlderConstructors() {
        val track = RelaySourceTrack(
            "t2", null, "Signal Test", "Relay Demo", "Collection", "Relay Demo", "2024-05-01", 3_000, null,
        ).toTrack("example.extension", "demo")

        assertEquals("Relay Demo", track?.albumArtist)
        assertEquals("2024-05-01", track?.releaseDate)
    }

    @Test
    fun insecureOrOversizedStreamUrlsAreRejected() {
        assertNull(
            RelaySourceTrack("t1", "http://example.invalid/a.mp3", "Title", "Artist", null, null, null)
                .toTrack("example.extension", "demo"),
        )
        assertNull(
            RelaySourceTrack("t1", "https://example.invalid/${"a".repeat(8_192)}", "Title", "Artist", null, null, null)
                .toTrack("example.extension", "demo"),
        )
        assertNull(
            RelaySourceTrack("t1", "https://example.invalid/a.mp3", " ", "Artist", null, null, null)
                .toTrack("example.extension", "demo"),
        )
    }

    @Test
    fun mediaHeadersKeepOnlyTheAllowListWithoutInjection() {
        val headers = sanitizeMediaHeaders(
            mapOf(
                "Referer" to "https://example.invalid/",
                "User-Agent" to " CustomAgent/1.0 ",
                "Cookie" to "session=abc",
                "X-Forwarded-For" to "1.2.3.4",
                "Host" to "evil.invalid",
                "Accept" to "bad\r\nInjected: value",
                "Authorization" to "",
            ),
        )

        assertEquals(
            mapOf(
                "Referer" to "https://example.invalid/",
                "User-Agent" to "CustomAgent/1.0",
                "Cookie" to "session=abc",
            ),
            headers,
        )
    }

    @Test
    fun sourcePagesRejectMalformedOrDuplicateTracksAsOneBoundary() {
        val valid = RelaySourceTrack("t1", "https://example.invalid/a.mp3", "Title", "Artist", null, null, null)
        val malformed = RelaySourceTrack("t2", "http://example.invalid/b.mp3", "Title", "Artist", null, null, null)

        assertFailsWith<ExtensionContractViolation> {
            RelaySourcePage(listOf(valid, malformed)).toResults("example.extension", "demo", "Demo", 1)
        }
        assertFailsWith<ExtensionContractViolation> {
            RelaySourcePage(listOf(valid, valid)).toResults("example.extension", "demo", "Demo", 1)
        }
    }

    @Test
    fun sourcePagesEnforceTheHostPageLimit() {
        val tracks = (0..100).map { index ->
            RelaySourceTrack("t$index", "https://example.invalid/$index.mp3", "Title $index", "Artist", null, null, null)
        }

        assertFailsWith<ExtensionContractViolation> {
            RelaySourcePage(tracks).toResults("example.extension", "demo", "Demo", 1)
        }
    }

    @Test
    fun contractViolationIsAlsoAnIllegalArgumentException() {
        // Older call sites and tests classify host-response rejections as IllegalArgumentException.
        val violation = ExtensionContractViolation("bad response")
        assertFailsWith<IllegalArgumentException> { throw violation }
    }

    private fun sourceFailure(message: String, contractViolation: Boolean) = SourceQueryFailure(
        installed = InstalledExtension(
            repositoryId = "example",
            extensionId = "fma",
            version = "1.0.0",
            kind = ExtensionKind.SOURCE,
            enabled = true,
            permissions = emptySet(),
        ),
        extensionName = "Free Music Archive",
        error = if (contractViolation) ExtensionContractViolation(message) else ExtensionTimeoutException(message),
        contractViolation = contractViolation,
    )

    @Test
    fun searchFailuresSayWhetherTheSourceWasDisabled() {
        val transient = sourceFailure("The source took too long to answer.", contractViolation = false)
        val rejected = sourceFailure("Extension returned duplicate track IDs.", contractViolation = true)

        assertEquals("Free Music Archive: The source took too long to answer.", sourceSearchMessage(listOf(transient), 3))
        assertEquals(
            "Free Music Archive was disabled: Extension returned duplicate track IDs.",
            sourceSearchMessage(listOf(rejected), 0),
        )
        assertEquals("No source results found.", sourceSearchMessage(emptyList(), 0))
        assertNull(sourceSearchMessage(emptyList(), 2))
        assertNotNull(sourceSearchMessage(listOf(transient), 2))
    }

    @Test
    fun sourceCallTurnsItsDeadlineIntoATransientFailure() = runBlocking {
        assertFailsWith<ExtensionTimeoutException> {
            sourceCall(20, "slow source") {
                delay(5_000)
                "late"
            }
        }
        assertEquals("ok", sourceCall(1_000, "slow source") { "ok" })
        // A source may legitimately return null; only the deadline is a timeout.
        assertNull(sourceCall(1_000, "slow source") { null })
    }
}
