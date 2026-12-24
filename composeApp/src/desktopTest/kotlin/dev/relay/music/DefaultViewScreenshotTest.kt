package dev.relay.music

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.renderComposeScene
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Renders the default shell offscreen so layout regressions in the Metro hub and player are
 * visible in CI artifacts without a device or window server. Not a pixel comparison.
 */
class DefaultViewScreenshotTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersDefaultShell() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayApp(state = sampleState(), actions = sampleActions())
        }
        write(image, "relay-default.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersInsightsShell() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(state = sampleState(), actions = sampleActions(), initialView = INSIGHTS_VIEW)
        }
        write(image, "relay-insights.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersSourcesShell() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(state = sampleState(), actions = sampleActions(), initialView = EXTENSIONS_VIEW)
        }
        write(image, "relay-sources.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersSettingsShell() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(
                state = sampleState(),
                actions = sampleActions(),
                initialView = SETTINGS_VIEW,
            )
        }
        write(image, "relay-settings.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersSectionsMenu() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            MetroSectionMenu(
                sections = METRO_SECTIONS,
                currentIndex = 1,
                artworkUri = null,
                signature = "Filan Fisteku",
                onSelect = {},
                pull = rememberPull(open = true),
            )
        }
        write(image, "relay-sections-menu.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun sectionsMenuClosesFromArtArea() {
        var menu: Pull? = null
        val scene = ImageComposeScene(width = 780, height = 1688, density = Density(2f)) {
            MetroSectionMenu(
                sections = METRO_SECTIONS,
                currentIndex = 1,
                artworkUri = null,
                signature = "Filan Fisteku",
                onSelect = {},
                pull = rememberPull(open = true).also { menu = it },
            )
        }
        scene.render()
        scene.sendPointerEvent(PointerEventType.Press, Offset(390f, 220f))
        scene.sendPointerEvent(PointerEventType.Release, Offset(390f, 220f))
        assertTrue(menu?.open == false)
        scene.close()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersLibraryShell() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(state = sampleState(), actions = sampleActions(), initialView = LIBRARY_VIEW)
        }
        write(image, "relay-library.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersPlayerOptionsSheet() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(
                state = sampleState(),
                actions = sampleActions(),
                initialDestination = RelayDestination(NOW_PLAYING_VIEW, playerSheet = PlayerSheet.OPTIONS),
            )
        }
        write(image, "relay-player-sheet.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersQueuePage() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(
                state = sampleState(),
                actions = sampleActions(),
                initialDestination = RelayDestination(NOW_PLAYING_VIEW, queueOpen = true),
            )
        }
        write(image, "relay-queue-page.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersSettingsDisclosure() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(
                state = sampleState(),
                actions = sampleActions(),
                initialDestination = RelayDestination(
                    view = SETTINGS_VIEW,
                    settingsSubmenu = SettingsSubmenu.PLAYBACK,
                ),
            )
        }
        write(image, "relay-settings-disclosure.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersAlbumPageWithLibraryHub() {
        val album = albumGroups(libraryView(sampleTracks, emptyMap())).first()
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(
                state = sampleState(),
                actions = sampleActions(),
                initialDestination = RelayDestination(view = LIBRARY_VIEW, albumKey = album.key),
            )
        }
        write(image, "relay-album-page.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersPivotMidSwipe() {
        val scene = ImageComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(state = sampleState(), actions = sampleActions())
        }
        scene.render()
        scene.sendPointerEvent(PointerEventType.Press, Offset(600f, 800f), type = PointerType.Touch)
        repeat(6) { step ->
            scene.sendPointerEvent(
                PointerEventType.Move,
                Offset(600f - 60f * (step + 1), 800f),
                type = PointerType.Touch,
            )
            scene.render()
        }
        write(scene.render(), "relay-pivot-mid-swipe.png")
        scene.sendPointerEvent(PointerEventType.Release, Offset(240f, 800f), type = PointerType.Touch)
        scene.close()
    }
}
