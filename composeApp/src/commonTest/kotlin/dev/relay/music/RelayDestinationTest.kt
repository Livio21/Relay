package dev.relay.music

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RelayDestinationTest {
    @Test
    fun plainPagesAreNotSubScreens() {
        assertFalse(RelayDestination(LIBRARY_VIEW).hasSubState)
        assertFalse(RelayDestination(PLAYLISTS_VIEW).hasSubState)
        // A playlist selected while another page is showing is leftover state, not a sub-screen.
        assertFalse(RelayDestination(LIBRARY_VIEW, selectedPlaylistId = 5).hasSubState)
    }

    @Test
    fun pagesHaveTheirOwnBackArrowWhileDisclosuresAndSheetsDoNot() {
        assertTrue(RelayDestination(PLAYLISTS_VIEW, selectedPlaylistId = 5).pageOpen)
        assertTrue(RelayDestination(EXTENSIONS_VIEW, extensionsSubmenu = ExtensionsSubmenu.SOURCE_SEARCH).pageOpen)
        assertTrue(
            RelayDestination(
                EXTENSIONS_VIEW,
                extensionsSubmenu = ExtensionsSubmenu.BROWSE_REPOSITORY,
                browsedRepositoryId = "repo",
            ).pageOpen,
        )
        assertTrue(RelayDestination(LIBRARY_VIEW, albumKey = "artist\u0000album").pageOpen)
        assertTrue(RelayDestination(LIBRARY_VIEW, artistKey = "artist").pageOpen)
        assertTrue(RelayDestination(NOW_PLAYING_VIEW, lyricsEditorOpen = true).pageOpen)
        assertTrue(RelayDestination(NOW_PLAYING_VIEW, lyricsScreenOpen = true).pageOpen)
        assertTrue(RelayDestination(PLAYLISTS_VIEW, likedOpen = true).pageOpen)

        // Settings categories are inline disclosures, not pages: the hub keeps its section type.
        val disclosure = RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.PLAYBACK)
        assertFalse(disclosure.pageOpen)
        assertTrue(disclosure.hasTransientLayer)
        assertTrue(disclosure.hasSubState)

        val sheet = RelayDestination(NOW_PLAYING_VIEW, playerSheet = PlayerSheet.LYRICS)
        assertFalse(sheet.pageOpen)
        assertTrue(sheet.hasTransientLayer)
        assertTrue(sheet.hasSubState)
    }

    @Test
    fun movingToAPageClosesEverySubScreenIncludingAnOpenPlaylist() {
        val deep = RelayDestination(
            view = PLAYLISTS_VIEW,
            selectedPlaylistId = 5,
            settingsSubmenu = SettingsSubmenu.PLAYBACK,
            extensionsSubmenu = ExtensionsSubmenu.BROWSE_REPOSITORY,
            browsedRepositoryId = "org.relay.repo",
            browsedExtensionId = "org.relay.extensions.fma",
            playerSheet = PlayerSheet.OPTIONS,
            lyricsEditorOpen = true,
            lyricsScreenOpen = true,
            likedOpen = true,
            albumKey = "artist\u0000album",
            artistKey = "artist",
        )

        val moved = deep.forView(LIBRARY_VIEW)

        assertEquals(RelayDestination(LIBRARY_VIEW), moved)
        assertFalse(moved.hasSubState)
    }

    @Test
    fun pivotSwitchReplacesAndPagePushPops() {
        var navigation = RelayNavigationState()

        navigation = navigation.replace(RelayDestination(LIBRARY_VIEW))
        assertEquals(RelayDestination(LIBRARY_VIEW), navigation.destination)
        assertTrue(navigation.backStack.isEmpty())
        assertFalse(navigation.canGoBack)

        val album = RelayDestination(LIBRARY_VIEW, albumKey = "artist\u0000album")
        navigation = navigation.pushPage(album)
        assertEquals(album, navigation.destination)
        assertEquals(listOf(RelayDestination(LIBRARY_VIEW)), navigation.backStack)
        assertTrue(navigation.canGoBack)

        navigation = navigation.back()!!
        assertEquals(RelayDestination(LIBRARY_VIEW), navigation.destination)
        assertFalse(navigation.canGoBack)

        // Changing section is lateral: the page stack is dropped rather than walked back through.
        navigation = navigation.pushPage(album)
        navigation = navigation.replace(RelayDestination(SETTINGS_VIEW))
        assertTrue(navigation.backStack.isEmpty())
        assertNull(navigation.back())
    }

    @Test
    fun updateDoesNotAddHistoryAndSheetsOwnBack() {
        var navigation = RelayNavigationState(destination = RelayDestination(SETTINGS_VIEW))
        navigation = navigation.update(
            navigation.destination.copy(settingsSubmenu = SettingsSubmenu.PLAYBACK),
        )
        assertTrue(navigation.backStack.isEmpty())
        assertTrue(navigation.canGoBack)

        var sheet = RelayNavigationState(
            destination = RelayDestination(NOW_PLAYING_VIEW, playerSheet = PlayerSheet.OPTIONS),
        )
        assertTrue(sheet.canGoBack)
        sheet = sheet.update(sheet.destination.copy(playerSheet = PlayerSheet.LYRICS))
        assertEquals(PlayerSheet.LYRICS, sheet.destination.playerSheet)
        sheet = sheet.update(sheet.destination.copy(playerSheet = null))
        assertFalse(sheet.canGoBack)
    }

    @Test
    fun pushingAPageFromASheetDoesNotReopenTheSheetOnBack() {
        val withSheet = RelayDestination(NOW_PLAYING_VIEW, playerSheet = PlayerSheet.OPTIONS)
        val editorPage = RelayDestination(NOW_PLAYING_VIEW, lyricsEditorOpen = true)

        val pushed = RelayNavigationState(destination = withSheet).pushPage(editorPage)

        assertEquals(editorPage, pushed.destination)
        assertEquals(RelayDestination(NOW_PLAYING_VIEW), pushed.backStack.last())
        assertEquals(RelayDestination(NOW_PLAYING_VIEW), pushed.back()!!.destination)
    }

    @Test
    fun backClosesSheetThenDisclosureThenLeavesTheRoot() {
        val sheet = RelayDestination(NOW_PLAYING_VIEW, playerSheet = PlayerSheet.LYRICS)
        val closedSheet = RelayNavigationState(destination = sheet).backOneLayer()!!
        assertEquals(RelayDestination(NOW_PLAYING_VIEW), closedSheet.destination)
        assertNull(closedSheet.backOneLayer())

        val disclosure = RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.PLAYBACK)
        val closedDisclosure = RelayNavigationState(destination = disclosure).backOneLayer()!!
        assertEquals(RelayDestination(SETTINGS_VIEW), closedDisclosure.destination)
        assertNull(closedDisclosure.backOneLayer())
    }

    @Test
    fun aPushedPageOwnsBackBeforeADisclosureUnderneathIt() {
        val settings = RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.WALLPAPER)
        val editor = settings.copy(wallpaperEditorOpen = true)
        val navigation = RelayNavigationState(destination = settings).pushPage(editor)

        val afterBack = navigation.backOneLayer()!!
        assertEquals(settings, afterBack.destination)
        assertEquals(RelayDestination(SETTINGS_VIEW), afterBack.backOneLayer()?.destination)
    }

    @Test
    fun sectionRootsNeverOfferBackHistory() {
        assertFalse(RelayNavigationState().canGoBack)
        assertFalse(RelayNavigationState(destination = RelayDestination(LIBRARY_VIEW)).canGoBack)
        assertFalse(RelayNavigationState(destination = RelayDestination(SETTINGS_VIEW)).canGoBack)
    }

    @Test
    fun historyIsBounded() {
        var navigation = RelayNavigationState(destination = RelayDestination(LIBRARY_VIEW))
        repeat(100) { index ->
            navigation = navigation.pushPage(
                RelayDestination(LIBRARY_VIEW, albumKey = "album-$index"),
            )
        }
        assertEquals(64, navigation.backStack.size)
    }
}
