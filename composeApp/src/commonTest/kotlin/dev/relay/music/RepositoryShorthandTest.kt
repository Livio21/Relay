package dev.relay.music

import dev.relay.music.extension.RepositoryDescriptor
import dev.relay.music.extension.keyFingerprint
import dev.relay.music.extension.repositoryDescriptorUrl
import dev.relay.music.extension.repositoryDescriptorUrls
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RepositoryShorthandTest {
    private val expected = "https://raw.githubusercontent.com/Livio21/relay-extensions/main/repository.json"

    @Test
    fun ownerSlashRepoBecomesTheRawDescriptorUrl() {
        assertEquals(expected, repositoryDescriptorUrl("Livio21/relay-extensions"))
        assertEquals(expected, repositoryDescriptorUrl("  Livio21/relay-extensions  "))
    }

    @Test
    fun githubPageUrlsAreAccepted() {
        assertEquals(expected, repositoryDescriptorUrl("https://github.com/Livio21/relay-extensions"))
        assertEquals(expected, repositoryDescriptorUrl("https://github.com/Livio21/relay-extensions/"))
        assertEquals(expected, repositoryDescriptorUrl("https://github.com/Livio21/relay-extensions.git"))
        assertEquals(
            "https://raw.githubusercontent.com/Livio21/relay-extensions/dev/repository.json",
            repositoryDescriptorUrl("https://github.com/Livio21/relay-extensions/tree/dev"),
        )
    }

    @Test
    fun directHttpsLinksPassThroughUnchanged() {
        assertEquals(expected, repositoryDescriptorUrl(expected))
        assertEquals(
            "https://example.invalid/repository.json",
            repositoryDescriptorUrl("https://example.invalid/repository.json"),
        )
    }

    @Test
    fun anythingElseIsRejectedRatherThanGuessed() {
        assertNull(repositoryDescriptorUrl(""))
        assertNull(repositoryDescriptorUrl("   "))
        assertNull(repositoryDescriptorUrl("relay-extensions"))
        // Insecure and malformed input must never be silently upgraded to a trusted fetch.
        assertNull(repositoryDescriptorUrl("http://example.invalid/repository.json"))
        assertNull(repositoryDescriptorUrl("https://example.invalid/repo json"))
    }

    @Test
    fun triesTheUsualBranchesAndPlaces() {
        fun raw(branch: String) = "https://raw.githubusercontent.com/Livio21/relay-extensions/$branch/repository.json"
        assertEquals(listOf(raw("main"), raw("master")), repositoryDescriptorUrls("github.com/Livio21/relay-extensions"))
        assertEquals(listOf(raw("dev")), repositoryDescriptorUrls("https://github.com/Livio21/relay-extensions/blob/dev/repository.json"))
        assertEquals(
            listOf("https://example.invalid/music/", "https://example.invalid/music/repository.json"),
            repositoryDescriptorUrls("https://example.invalid/music/"),
        )
        assertEquals(listOf("https://example.invalid/a?b=c"), repositoryDescriptorUrls("https://example.invalid/a?b=c"))
        assertEquals(emptyList(), repositoryDescriptorUrls("http://example.invalid/a"))
    }

    @Test
    fun shortensAKeyForComparing() {
        val repository = RepositoryDescriptor("a", "A", "https://example.invalid/index.json", "aGVsbG8=")
        // The start of the SHA-256 of "hello".
        assertEquals("2cf2 4dba 5fb0 a30e", repository.keyFingerprint())
        assertNull(repository.copy(signingPublicKey = "not base64!").keyFingerprint())
    }
}
