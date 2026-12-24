package dev.relay.music

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RelayDestinationTest {
    private val library = RelayDestination(LIBRARY_VIEW)
    private val album = RelayDestination(LIBRARY_VIEW, albumKey = "artist\u0000album")

    @Test
    fun aSectionRootIsNotAPage() {
        assertFalse(library.pageOpen)
        assertFalse(RelayDestination(NOW_PLAYING_VIEW).pageOpen)
        // A playlist id only counts in its own section.
        assertFalse(RelayDestination(LIBRARY_VIEW, selectedPlaylistId = 5).pageOpen)
        assertFalse(RelayDestination(NOW_PLAYING_VIEW, playerSheet = PlayerSheet.OPTIONS).pageOpen)
    }

    @Test
    fun everythingBelowASectionIsAPage() {
        listOf(
            RelayDestination(PLAYLISTS_VIEW, selectedPlaylistId = 5),
            RelayDestination(NOW_PLAYING_VIEW, queueOpen = true),
            RelayDestination(NOW_PLAYING_VIEW, lyricsOpen = true),
            RelayDestination(NOW_PLAYING_VIEW, lyricsEditorOpen = true),
            RelayDestination(EXTENSIONS_VIEW, extensionsSubmenu = ExtensionsSubmenu.REPOSITORIES),
            RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.PLAYBACK),
            RelayDestination(LIBRARY_VIEW, artistKey = "artist"),
            album,
            library.copy(playerFrom = PlayerEntry.SMALL_PLAYER),
        ).forEach { assertTrue(it.pageOpen, it.name) }
    }

    @Test
    fun pagesGoOnTopAndBackLeavesOneAtATime() {
        var navigation = RelayNavigationState(library).open(album)
        navigation = navigation.open(album.copy(playerFrom = PlayerEntry.SONG))
        navigation = navigation.open(navigation.destination.copy(lyricsOpen = true))
        assertEquals(4, navigation.pages.size)
        assertEquals(library, navigation.root)
        navigation = navigation.back()!!
        assertTrue(navigation.destination.showsPlayer)
        navigation = navigation.back()!!
        assertEquals(album, navigation.destination)
        navigation = navigation.back()!!
        assertEquals(RelayNavigationState(library), navigation)
        assertNull(navigation.back())
    }

    @Test
    fun anotherSectionStartsFromItsRoot() {
        val navigation = RelayNavigationState(library).open(album).open(RelayDestination(SETTINGS_VIEW))
        assertEquals(listOf(RelayDestination(SETTINGS_VIEW)), navigation.pages)
        assertFalse(navigation.canGoBack)
    }

    @Test
    fun aPageThatIsAlreadyOpenIsReturnedTo() {
        val playing = library.copy(playerFrom = PlayerEntry.SMALL_PLAYER)
        val queue = RelayNavigationState(library).open(playing).open(playing.copy(queueOpen = true))
        assertEquals(listOf(library, playing), queue.open(playing).pages)
        // The now playing section and an opened now playing page are the same screen.
        val fromSection = RelayNavigationState().open(RelayDestination(NOW_PLAYING_VIEW, queueOpen = true))
        assertEquals(1, fromSection.open(RelayDestination(NOW_PLAYING_VIEW, playerFrom = PlayerEntry.SMALL_PLAYER)).pages.size)
    }

    @Test
    fun theOptionsSheetClosesBeforeItsPage() {
        val playing = RelayDestination(NOW_PLAYING_VIEW)
        val sheet = RelayNavigationState(playing).open(playing.copy(playerSheet = PlayerSheet.OPTIONS))
        assertEquals(1, sheet.pages.size)
        assertTrue(sheet.canGoBack)
        assertEquals(playing, sheet.back()!!.destination)
        // Opening a page from the sheet closes the sheet underneath it.
        val lyrics = sheet.open(sheet.destination.copy(lyricsOpen = true))
        assertEquals(listOf(playing, playing.copy(lyricsOpen = true)), lyrics.pages)
    }

    @Test
    fun editingTheQueueGoesBackToTheQueueUnderThePlayer() {
        val queue = RelayDestination(NOW_PLAYING_VIEW, playerSheet = PlayerSheet.QUEUE)
        val editing = RelayNavigationState(queue).open(queue.copy(queueOpen = true))
        assertNull(editing.destination.playerSheet)
        assertEquals(queue, editing.back()!!.destination)
    }

    @Test
    fun aSubmenuOpenedFromTheLyricsOpensUnderThePlayer() {
        val playing = library.copy(playerFrom = PlayerEntry.SMALL_PLAYER)
        val lyrics = RelayNavigationState(library).open(playing).open(playing.copy(lyricsOpen = true))
        assertEquals(listOf(library, playing.copy(playerSheet = PlayerSheet.QUEUE)), lyrics.open(playing.copy(playerSheet = PlayerSheet.QUEUE)).pages)
    }

    @Test
    fun aDestinationDeepInTheAppStillHasItsSectionBelow() {
        val settings = RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.PLAYBACK)
        assertEquals(RelayDestination(SETTINGS_VIEW), RelayNavigationState(settings).back()!!.destination)
    }

    @Test
    fun theStackIsBoundedAndKeepsItsRoot() {
        var navigation = RelayNavigationState(library)
        repeat(200) { navigation = navigation.open(RelayDestination(LIBRARY_VIEW, albumKey = "album-$it")) }
        assertEquals(65, navigation.pages.size)
        assertEquals(library, navigation.root)
        assertEquals("album-198", navigation.back()!!.destination.albumKey)
    }
}
