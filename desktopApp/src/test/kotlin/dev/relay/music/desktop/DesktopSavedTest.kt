package dev.relay.music.desktop

import dev.relay.music.host.LocalLibrary
import dev.relay.music.host.RelayStore
import dev.relay.music.host.SavedPlaylist
import dev.relay.music.host.inserting
import dev.relay.music.host.mainHue
import dev.relay.music.host.moving
import dev.relay.music.host.relaySettings
import dev.relay.music.host.removingAt
import dev.relay.music.host.toSaved
import dev.relay.music.host.withDetails
import dev.relay.music.host.withLiked
import dev.relay.music.host.withPlaylist
import dev.relay.music.host.without
import dev.relay.music.model.MetadataOverride
import dev.relay.music.model.Track
import dev.relay.music.settings.RelaySettings
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toOkioPath

class DesktopSavedTest {
    private val folder = kotlin.io.path.createTempDirectory("relay-saved").toFile()

    @AfterTest
    fun clean() { folder.deleteRecursively() }

    @Test
    fun whatIsSavedComesBack() {
        val store = RelayStore(FileSystem.SYSTEM, folder.toOkioPath())
        store.update { withLiked(listOf("a", "b"), true).withLiked(listOf("a"), false).withPlaylist("Evening", listOf("a", "b", "a")) }
        val settings = RelaySettings(playbackSpeed = 1.5f, resumeQueue = false)
        store.update { copy(musicRoot = "/music", settings = settings.toSaved()) }
        store.write()

        val again = RelayStore(FileSystem.SYSTEM, folder.toOkioPath()).data
        assertEquals(setOf("b"), again.liked)
        assertEquals(listOf("a", "b"), again.playlists.single().songs)
        assertEquals(1.5f, again.relaySettings().playbackSpeed)
        assertEquals(false, again.relaySettings().resumeQueue)
    }

    @Test
    fun aDamagedFileIsKeptBesideAFreshStart() {
        File(folder, "relay.json").writeText("{ half")
        val store = RelayStore(FileSystem.SYSTEM, folder.toOkioPath())
        assertEquals(emptySet(), store.data.liked)
        store.write()
        assertTrue(folder.listFiles().orEmpty().any { it.readText() == "{ half" })
    }

    /** Rows on screen leave out songs whose file is gone, and those keep their place. */
    @Test
    fun aPlaylistIsChangedByItsVisibleRows() {
        val here = { key: String -> key != "gone" }
        val list = SavedPlaylist(1, "x", listOf("a", "gone", "b", "c"))
        assertEquals(listOf("a", "gone", "c"), list.removingAt(1, here).songs)
        assertEquals(listOf("b", "c", "a"), list.moving(0, 2, here).songs.filter(here))
        assertTrue("gone" in list.moving(0, 2, here).songs)
    }

    @Test
    fun aSongTakenOutGoesBackToItsPlace() {
        val here = { key: String -> key != "gone" }
        val list = SavedPlaylist(1, "x", listOf("a", "gone", "b", "c"))
        assertEquals(list, list.removingAt(1, here).inserting(1, "b", here))
        assertEquals(list, list.removingAt(2, here).inserting(2, "c", here))
    }

    @Test
    fun changedDetailsAreKeptAndLeaveWithTheSong() {
        val store = RelayStore(FileSystem.SYSTEM, folder.toOkioPath())
        store.update { withLiked(listOf("a", "b"), true).withPlaylist("Evening", listOf("a", "b")) }
        store.update { withDetails("a", MetadataOverride(title = "Better", trackNumber = 4)) }
        store.write()
        val again = RelayStore(FileSystem.SYSTEM, folder.toOkioPath()).data
        assertEquals("Better", again.details.getValue("a").title)
        assertEquals(4, again.details.getValue("a").trackNumber)
        val left = again.without(setOf("a"))
        assertEquals(setOf("b"), left.liked)
        assertEquals(listOf("b"), left.playlists.single().songs)
        assertTrue(left.details.isEmpty())
    }

    @Test
    fun theFolderIsReadWithItsSubfoldersAndNothingElse() = runBlocking {
        val music = File(folder, "music").apply { mkdirs() }
        File(music, "b.mp3").writeText("no tags")
        File(music, "inside").mkdirs()
        File(music, "inside/A song.FLAC").writeText("no tags")
        File(music, "cover.jpg").writeText("x")
        File(music, ".hidden").mkdirs()
        File(music, ".hidden/c.mp3").writeText("x")
        val found = LocalLibrary(File(folder, "saved").toOkioPath(), ComputerDevice).tracks(music.toOkioPath())
        assertEquals(listOf("A song", "b"), found.map(Track::title))
        assertEquals(found, LocalLibrary(File(folder, "saved").toOkioPath(), ComputerDevice).tracks(music.toOkioPath()))
    }

    /** A song's address on this computer is what its likes and playlists are saved under, so it may never change. */
    @Test
    fun aSongKeepsTheAddressItWasSavedUnder() {
        val file = File(folder, "një këngë #1.mp3")
        val path = file.toOkioPath()
        assertEquals(file.absoluteFile.toURI().toString(), ComputerDevice.songId(path))
        assertEquals(path, ComputerDevice.path(ComputerDevice.uri(path)))
    }

    @Test
    fun theMainColourIsTheStrongestOne() {
        val red = 0xFFD02010.toInt()
        val grey = 0xFF808080.toInt()
        assertEquals(5, mainHue(intArrayOf(red, grey, grey, grey)))
        assertEquals(null, mainHue(intArrayOf(grey, 0xFF000000.toInt())))
    }
}
