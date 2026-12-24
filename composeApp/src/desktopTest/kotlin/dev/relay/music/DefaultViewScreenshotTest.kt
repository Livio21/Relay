package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import java.io.File
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.renderComposeScene
import androidx.compose.ui.unit.Density
import dev.relay.music.lastfm.LastFmConnectionState
import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
import dev.relay.music.playback.PlaybackState
import dev.relay.music.settings.RelaySettings
import kotlin.test.Test
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

/**
 * Renders the default shell offscreen so layout regressions in the Metro hub and player are
 * visible in CI artifacts without a device or window server. Not a pixel comparison.
 */
class DefaultViewScreenshotTest {
    private val tracks = listOf(
        Track("1", "local", "file:///one.wav", "The Long Way Home (Live at the Harbor)", "Harbor Lights", "Low Tide", durationMs = 222_000),
        Track("2", "local", "file:///two.wav", "Slow Return", "Harbor Lights", "Low Tide", durationMs = 258_000),
        Track("3", "local", "file:///three.wav", "Field Notes", "North Signal", "Field Notes", durationMs = 201_000),
    )

    private fun sampleState() = RelayAppState(
            tracks = tracks,
            playback = PlaybackState(queue = tracks, currentIndex = 0, isPlaying = true, positionMs = 72_000, durationMs = 222_000),
            library = LibraryUiState.Ready,
            favoriteTrackKeys = emptySet(),
            trackFlags = emptyMap(),
            settings = RelaySettings(),
            playlists = emptyList(),
            metadataCandidates = emptyList(),
            metadataSearchMessage = null,
            metadataCandidateTrackKey = null,
            metadataIgnoredTrackKeys = emptySet(),
            lyricsText = null,
            lyricsTrackKey = null,
            lyricsMessage = null,
            lastFmConnectionState = LastFmConnectionState.SETUP_REQUIRED,
            lastFmErrorMessage = null,
            repositoryCatalogs = emptyMap(),
            repositoryMessages = emptyMap(),
            listeningEvents = listOf(
                ListeningEvent("local", "2", 3_000),
                ListeningEvent("local", "1", 2_000),
                ListeningEvent("local", "3", 1_000),
            ),
            nowEpochMs = 10_000,
        )

    private fun sampleActions() = RelayAppActions(
            onTrackSelected = {},
            onPlayPause = {},
            onPrevious = {},
            onNext = {},
            onSeekTo = {},
            onRetry = {},
            onFavoriteToggle = {},
            onTrackFlagsChange = { _, _ -> },
            onResumeQueueChange = {},
            onChooseStorageRoot = {},
            onBackupExport = {},
            onBackupImport = {},
            onBackupScheduleChange = {},
            onAutoBackupExpiryChange = {},
            onCreatePlaylist = {},
            onAddToPlaylist = { _, _ -> },
            onSaveMetadataOverride = { _, _ -> },
            onSearchMetadata = { _, _, _, _ -> },
            onMetadataReviewIgnored = {},
            onLoadLyrics = {},
            onSaveLyrics = { _, _ -> },
            onFetchLyrics = {},
            onSelectSleepTimer = {},
            onImportLyricsFile = {},
            onExportLyricsFile = {},
            onLastFmAction = {},
            onBackActionChanged = {},
        )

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
                onClose = {},
            )
        }
        write(image, "relay-sections-menu.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun sectionsMenuClosesFromArtArea() {
        var closed = false
        val scene = ImageComposeScene(width = 780, height = 1688, density = Density(2f)) {
            MetroSectionMenu(
                sections = METRO_SECTIONS,
                currentIndex = 1,
                artworkUri = null,
                signature = "Filan Fisteku",
                onSelect = {},
                onClose = { closed = true },
            )
        }
        scene.render()
        scene.sendPointerEvent(PointerEventType.Press, Offset(390f, 220f))
        scene.sendPointerEvent(PointerEventType.Release, Offset(390f, 220f))
        assertTrue(closed)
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
        val scene = ImageComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(
                state = sampleState(),
                actions = sampleActions(),
                initialDestination = RelayDestination(NOW_PLAYING_VIEW, playerSheet = PlayerSheet.OPTIONS),
            )
        }
        var now = 0L
        repeat(50) {
            now += 16_000_000L
            scene.render(now)
        }
        write(scene.render(now), "relay-player-sheet.png")
        scene.close()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersQueueSheet() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(
                state = sampleState(),
                actions = sampleActions(),
                initialDestination = RelayDestination(NOW_PLAYING_VIEW, playerSheet = PlayerSheet.QUEUE),
            )
        }
        write(image, "relay-queue-sheet.png")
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
        val album = albumGroups(libraryView(tracks, emptyMap())).first()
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

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun dragDownFromTitleRevealsSections() {
        val scene = ImageComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(state = sampleState(), actions = sampleActions())
        }
        var now = 0L
        scene.render(now)
        scene.sendPointerEvent(PointerEventType.Press, Offset(150f, 60f), timeMillis = now, type = PointerType.Touch)
        var y = 60f
        repeat(5) {
            now += 16_000_000L
            y += 40f
            scene.sendPointerEvent(PointerEventType.Move, Offset(150f, y), timeMillis = now, type = PointerType.Touch)
            scene.render(now)
        }
        write(scene.render(now), "relay-menu-pull.png")
        scene.sendPointerEvent(PointerEventType.Release, Offset(150f, y), timeMillis = now, type = PointerType.Touch)
        repeat(20) {
            now += 16_000_000L
            scene.render(now)
        }
        write(scene.render(now), "relay-menu-open.png")
        scene.close()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersLiveFrostHeader() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            androidx.compose.foundation.layout.Box(
                androidx.compose.ui.Modifier
                    .fillMaxSize()
                    .background(androidx.compose.ui.graphics.Color(0xFF0B0B0B)),
            ) {
                RelayPageScaffold(
                    showHeader = true,
                    showRule = true,
                    header = { PageHubOverlay(title = "library", onBack = {}) },
                ) {
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier
                            .fillMaxSize()
                            .graphicsLayer { translationY = -130f }
                            .background(androidx.compose.ui.graphics.Color(0xFFE8E0C0)),
                    ) {
                        androidx.compose.foundation.layout.Box(
                            androidx.compose.ui.Modifier
                                .padding(start = 200.dp, top = 30.dp)
                                .size(220.dp)
                                .background(androidx.compose.ui.graphics.Color(0xFFC4412F)),
                        )
                    }
                }
            }
        }
        write(image, "relay-live-frost.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersTitleBandStandalone() {
        val image = renderComposeScene(width = 780, height = 300, density = Density(2f)) {
            val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = 0) { 6 }
            androidx.compose.foundation.layout.Box(
                androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
            ) {
                PanoramaTitles(
                    pagerState = pager,
                    titles = listOf("LIBRARY", "PLAYING", "PLAYLISTS", "INSIGHTS", "SOURCES", "SETTINGS"),
                    activeIndex = 0,
                    onOpenSections = {},
                    onSelectSection = {},
                    onPullDown = {},
                    onPullEnd = {},
                )
            }
        }
        write(image, "relay-title-band.png")
    }

    private fun playlistState() = sampleState().copy(
        favoriteTrackKeys = setOf(trackKey(tracks[0]), trackKey(tracks[1])),
        playlists = listOf(Playlist(1L, "road trip")),
        playlistTracks = mapOf(1L to listOf(tracks[1], tracks[0], tracks[2])),
    )

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersPlaylistsShell() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(
                state = playlistState(),
                actions = sampleActions(),
                initialDestination = RelayDestination(PLAYLISTS_VIEW),
            )
        }
        write(image, "relay-playlists.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersLikedPlaylistPage() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(
                state = playlistState(),
                actions = sampleActions(),
                initialDestination = RelayDestination(PLAYLISTS_VIEW, likedOpen = true),
            )
        }
        write(image, "relay-liked-page.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersLyricsSheet() {
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(
                state = sampleState(),
                actions = sampleActions(),
                initialDestination = RelayDestination(NOW_PLAYING_VIEW, playerSheet = PlayerSheet.LYRICS),
            )
        }
        write(image, "relay-lyrics-sheet.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun rendersFullScreenLyrics() {
        val state = sampleState().copy(
            lyricsText = "[00:00.00]The first line\n[00:05.00]The second line\n[00:10.00]The third line",
            lyricsTrackKey = trackKey(tracks[0]),
        )
        val image = renderComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(
                state = state,
                actions = sampleActions(),
                initialDestination = RelayDestination(NOW_PLAYING_VIEW, lyricsScreenOpen = true),
            )
        }
        write(image, "relay-lyrics-full-screen.png")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun swipesToRepositoriesTabOnSources() {
        val scene = ImageComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(state = sampleState(), actions = sampleActions(), initialView = EXTENSIONS_VIEW)
        }
        var now = 0L
        scene.render(now)
        // the second tab in the sources tab strip
        scene.sendPointerEvent(PointerEventType.Press, Offset(400f, 190f), timeMillis = now, type = PointerType.Touch)
        scene.sendPointerEvent(PointerEventType.Release, Offset(400f, 190f), timeMillis = now + 50_000_000L, type = PointerType.Touch)
        repeat(20) { now += 16_000_000L; scene.render(now) }
        write(scene.render(now), "relay-sources-repositories-tab.png")
        scene.close()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun opensTrackOptionsAccordionInline() {
        val scene = ImageComposeScene(width = 780, height = 1688, density = Density(2f)) {
            RelayAppContent(state = sampleState(), actions = sampleActions(), initialView = LIBRARY_VIEW)
        }
        var now = 0L
        scene.render(now)
        // switch Library to tracks
        scene.sendPointerEvent(PointerEventType.Press, Offset(55f, 180f), timeMillis = now, type = PointerType.Touch)
        scene.sendPointerEvent(PointerEventType.Release, Offset(55f, 180f), timeMillis = now + 40_000_000L, type = PointerType.Touch)
        repeat(20) { now += 16_000_000L; scene.render(now) }
        write(scene.render(now), "relay-library-tracks.png")
        // the first row's three-dot menu
        scene.sendPointerEvent(PointerEventType.Press, Offset(748f, 380f), timeMillis = now, type = PointerType.Touch)
        scene.sendPointerEvent(PointerEventType.Release, Offset(748f, 380f), timeMillis = now + 40_000_000L, type = PointerType.Touch)
        repeat(20) { now += 16_000_000L; scene.render(now) }
        write(scene.render(now), "relay-track-options-accordion.png")
        scene.close()
    }

    private fun write(image: org.jetbrains.skia.Image, name: String) {
        val data = image.encodeToData(EncodedImageFormat.PNG)
        assertTrue(data != null && data.bytes.isNotEmpty())
        val output = File("build/screenshots/$name")
        output.parentFile.mkdirs()
        output.writeBytes(data.bytes)
    }
}
