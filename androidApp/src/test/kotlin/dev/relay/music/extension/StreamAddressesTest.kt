package dev.relay.music.extension

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamAddressesTest {
    private var now = 0L
    private val addresses = StreamAddresses { now }
    private val address = ExtensionStreamResolver.Resolved("https://example.com/song", emptyMap())

    @Test
    fun anAddressIsUsedAgainOnlyWhileItIsFresh() {
        addresses["song"] = address
        now = 19 * 60_000L
        assertSame(address, addresses["song"])
        now = 20 * 60_000L
        assertNull(addresses["song"])
    }

    @Test
    fun onlyAnOldAddressIsWorthAskingForAgain() {
        addresses["song"] = address
        now = 59_000
        assertFalse(addresses.forget("song"))
        assertNull(addresses["song"])
        addresses["song"] = address
        now += 60_000
        assertTrue(addresses.forget("song"))
        assertFalse(addresses.forget("song"))
    }
}
