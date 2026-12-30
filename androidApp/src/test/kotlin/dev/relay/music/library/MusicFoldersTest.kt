package dev.relay.music.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MusicFoldersTest {
    @Test
    fun aFolderCoversItselfAndWhatIsInside() {
        assertTrue(RelayStorage.idCovers("primary:Music", "primary:Music"))
        assertTrue(RelayStorage.idCovers("primary:Music", "primary:Music/Live"))
        assertTrue(RelayStorage.idCovers("primary:", "primary:Music"))
        assertFalse(RelayStorage.idCovers("primary:Music", "primary:Music old"))
        assertFalse(RelayStorage.idCovers("primary:Music/Live", "primary:Music"))
        assertFalse(RelayStorage.idCovers("primary:Music", "1A2B-3C4D:Music"))
    }

    @Test
    fun aFolderIsNamedByItsPlace() {
        assertEquals("Music/Live", RelayStorage.idName("primary:Music/Live"))
        assertEquals("Phone storage", RelayStorage.idName("primary:"))
        assertEquals("Music on the SD card", RelayStorage.idName("1A2B-3C4D:Music"))
        assertEquals("SD card", RelayStorage.idName("1A2B-3C4D:"))
        assertEquals("42", RelayStorage.idName("42"))
    }
}
