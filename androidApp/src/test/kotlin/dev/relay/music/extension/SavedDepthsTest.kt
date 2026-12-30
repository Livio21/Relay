package dev.relay.music.extension

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class SavedDepthsTest {
    private val folder = createTempDirectory("depths").toFile()

    @Test
    fun answersAreKeptAlsoFlatOnesAndTheOldestGo() {
        val saved = SavedDepths(folder, most = 2)
        val depths = ByteArray(256 * 256) { it.toByte() }
        saved["a"] = depths
        saved["flat"] = ByteArray(0)
        assertContentEquals(depths, saved["a"])
        assertContentEquals(ByteArray(0), saved["flat"])
        File(folder, "a").setLastModified(1_000)
        saved["c"] = depths
        assertNull(saved["a"])
        File(folder, "c").writeText("broken")
        assertNull(saved["c"])
        saved.clear()
        assertNull(saved["flat"])
    }

    @Test
    fun aChangedCoverOrANewerAddOnIsWorkedOutAgain() {
        val name = savedDepthName(intArrayOf(1, 2, 3, 4), 2, 1)
        assertNotEquals(name, savedDepthName(intArrayOf(1, 2, 3, 5), 2, 1))
        assertNotEquals(name, savedDepthName(intArrayOf(1, 2, 3, 4), 2, 2))
    }
}
