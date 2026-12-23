package dev.relay.music.library

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RelayArtworkTest {
    private val root = createTempDirectory("relay-artwork").toFile()

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun coversMoveOutOfTheCacheAndNothingIsLostWhenBothFoldersExist() {
        val old = File(root, "cache/relay-artwork").apply { mkdirs() }
        val new = File(root, "no_backup/relay-artwork")
        File(old, "a").writeText("a")

        RelayArtwork.moveCovers(old, new)
        assertEquals("a", File(new, "a").readText())
        assertFalse(old.exists())

        old.mkdirs()
        File(old, "a").writeText("older")
        File(old, "b").writeText("b")
        RelayArtwork.moveCovers(old, new)
        assertEquals("a", File(new, "a").readText())
        assertEquals("b", File(new, "b").readText())
        assertFalse(old.exists())
    }

    @Test
    fun onlyAddressesOfSavedCoversAreRewritten() {
        val now = "file:/data/user/0/dev.relay.music/no_backup/relay-artwork/a"

        assertEquals(now, RelayArtwork.currentAddress("file:/data/user/0/dev.relay.music/cache/relay-artwork/a"))
        assertEquals(now, RelayArtwork.currentAddress(now))
        assertEquals("https://x.test/cache/relay-artwork/a", RelayArtwork.currentAddress("https://x.test/cache/relay-artwork/a"))
        assertEquals(null, RelayArtwork.currentAddress(null))
    }

    @Test
    fun onlyOldCoversThatNothingUsesAreDeleted() {
        val day = 24 * 60 * 60 * 1000L
        val now = 100 * day
        fun cover(name: String, ageDays: Int) = File(root, name).apply {
            writeText(name)
            setLastModified(now - ageDays * day)
        }
        val used = cover("used", 30)
        val unused = cover("unused", 30)
        val recent = cover("recent", 1)

        RelayArtwork.deleteUnused(root, setOf(used.toURI().toString()), now)

        assertTrue(used.exists())
        assertFalse(unused.exists())
        assertTrue(recent.exists())
    }
}
