package dev.relay.music

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import dev.relay.music.model.Track
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.LandscapeChoice
import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.ui.applyThemePack
import kotlin.test.AfterTest
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Draws the whole app on one page, with the theme and choices from its settings. */
@OptIn(ExperimentalComposeUiApi::class)
abstract class AppScreens {
    @AfterTest
    fun reset() {
        applyThemePack(null)
        showPlainly(Appearance())
    }

    internal val playing = RelayDestination(LIBRARY_VIEW, playerFrom = PlayerEntry.SMALL_PLAYER)

    internal fun state(theme: String? = null, tracks: List<Track> = coveredTracks(), appearance: Appearance = Appearance()) = sampleState(tracks).let {
        it.copy(volume = 40, settings = it.settings.copy(activeThemePackId = theme, appearance = appearance))
    }

    private fun draw(name: String, state: RelayAppState, page: RelayDestination, width: Int, height: Int, interact: ImageComposeScene.() -> Unit = {}) {
        // RelayApp does these two before it draws.
        applyThemePack(state.settings.themePacks.firstOrNull { it.id == state.settings.activeThemePackId })
        showPlainly(state.settings.appearance)
        screenshot("$name.png", width, height, interact) { RelayAppContent(state, sampleActions(), initialDestination = page) }
    }

    internal fun upright(name: String, state: RelayAppState, page: RelayDestination = playing, height: Int = 1688, interact: ImageComposeScene.() -> Unit = {}) =
        draw(name, state, page, 780, height, interact)

    internal fun sideways(name: String, state: RelayAppState, page: RelayDestination = playing, interact: ImageComposeScene.() -> Unit = {}) =
        draw(name, state, page, 1600, 720, interact)
}

/** The three layouts of the playing screen, upright and sideways. */
class PlayerScreensTest : AppScreens() {
    private fun bothWays(name: String, choice: PlayerLayoutChoice) = state(appearance = Appearance(playerLayout = choice)).let {
        upright("layout-$name-upright", it)
        sideways("layout-$name-sideways", it)
    }

    @Test
    fun standard() = bothWays("standard", PlayerLayoutChoice.STANDARD)

    @Test
    fun wheel() = bothWays("wheel", PlayerLayoutChoice.WHEEL)

    @Test
    fun cassette() = bothWays("cassette", PlayerLayoutChoice.CASSETTE)

    @Test
    fun lagoon() {
        bothWays("lagoon", PlayerLayoutChoice.LAGOON)
        val look = Appearance(playerLayout = PlayerLayoutChoice.LAGOON, visualizer = VisualizerChoice.FLOW)
        upright("lagoon-flow", state(appearance = look))
        sideways("lagoon-flow-sideways", state(appearance = look))
        val themed = state(theme = "relay.theme.lagoon", appearance = Appearance(visualizer = VisualizerChoice.FLOW))
        upright("lagoon-theme", themed)
        sideways("lagoon-theme-sideways", themed)
        upright("lagoon-theme-library", themed, RelayDestination(LIBRARY_VIEW))
    }

    @Test
    fun pocket() {
        bothWays("pocket", PlayerLayoutChoice.POCKET)
        val state = state(appearance = Appearance(playerLayout = PlayerLayoutChoice.POCKET))
        upright("pocket-now", state) { tap(390f, 1_138f) }
        sideways("pocket-now-sideways", state) { tap(1_220f, 360f) }
    }

    @Test
    fun theirOwnThemes() {
        upright("theme-ipod", state("relay.theme.ipod-classic"))
        upright("theme-cassette", state("relay.theme.cassette"))
        sideways("theme-cassette-sideways", state("relay.theme.cassette"))
    }

    @Test
    fun shortPhones() {
        PlayerLayoutChoice.entries.drop(1).forEach { upright("layout-${it.name.lowercase()}-short", state(appearance = Appearance(playerLayout = it)), height = 1240) }
    }
}

/** The other pages on a phone held sideways. */
@OptIn(ExperimentalComposeUiApi::class)
class SidewaysScreensTest : AppScreens() {
    @Test
    fun coversSideways() {
        val many = List(4) { round -> coveredTracks().map { it.copy(id = "${it.id}-$round") } }.flatten()
        val covers = state(tracks = many, appearance = Appearance(landscape = LandscapeChoice.COVER_FLOW))
        sideways("side-covers", covers.copy(playback = covers.playback.copy(currentIndex = 5)))
    }

    @Test
    fun lyricsSideways() = sideways(
        "side-lyrics",
        state().copy(lyricsTrackKey = trackKey(sampleTracks[0]), lyricsText = (0..20).joinToString("\n") { "[0${it / 6}:${it % 6}0.00] A line of the sample song number $it" }),
    ) { tap(842f, 620f) }

    @Test
    fun otherPagesSideways() {
        sideways("side-library", state(), RelayDestination(LIBRARY_VIEW))
        sideways("side-settings", state(), RelayDestination(SETTINGS_VIEW))
        sideways("side-menu", state(), RelayDestination(LIBRARY_VIEW)) { tap(200f, 40f) }
        sideways("side-album", state(), RelayDestination(LIBRARY_VIEW)) { tap(400f, 420f) }
        sideways("side-queue", state(), playing.copy(queueOpen = true))
    }

    @Test
    fun everyButtonWorksSideways() {
        val done = mutableListOf<String>()
        val base = state(tracks = coveredTracks())
        val actions = sampleActions().copy(
            onPlayPause = { done += "play" }, onPrevious = { done += "previous" }, onNext = { done += "next" },
            onSeekTo = { done += "seek" }, onPlayQueueIndex = { done += "song $it" }, onVolumeStep = { done += "volume $it" },
        )
        fun on(choice: PlayerLayoutChoice, page: RelayDestination = playing, taps: ImageComposeScene.() -> Unit): List<String> {
            done.clear()
            showPlainly(Appearance(playerLayout = choice))
            screenshot("side-taps-${choice.name.lowercase()}.png", 1600, 720, taps) { RelayAppContent(base, actions, initialDestination = page) }
            return done.toList()
        }
        assertEquals(
            listOf("previous", "play", "next", "seek", "song 1"),
            on(PlayerLayoutChoice.STANDARD) {
                tap(1008f, 620f); tap(1176f, 620f); tap(1344f, 620f); tap(1200f, 471f)
                // The covers open, a side cover comes to the middle, and the middle one plays.
                tap(1510f, 620f); settle()
                tap(1120f, 220f); settle()
                assertTrue(done.none { it.startsWith("song") })
                tap(800f, 220f); settle()
            },
        )
        assertEquals(listOf("previous", "play", "next"), on(PlayerLayoutChoice.WHEEL) { tap(1018f, 360f); tap(1236f, 360f); tap(1454f, 360f); tap(1546f, 60f) })
        assertEquals(listOf("previous", "play", "next"), on(PlayerLayoutChoice.CASSETTE) { tap(232f, 590f); tap(988f, 590f); tap(1366f, 590f); tap(1536f, 64f) })
        assertEquals(listOf("previous", "play", "next"), on(PlayerLayoutChoice.POCKET) { tap(1013f, 360f); tap(1219f, 573f); tap(1425f, 360f); tap(1519f, 660f) })
        assertEquals(
            listOf("previous", "play", "next", "song 1", "seek", "volume -40"),
            on(PlayerLayoutChoice.LAGOON) { tap(252f, 632f); tap(106f, 632f); tap(368f, 632f); tap(1200f, 256f); tap(1200f, 522f); tap(1104f, 632f) },
        )
    }

    @Test
    fun turningThePhoneKeepsThePlace() {
        showPlainly(Appearance())
        val scene = ImageComposeScene(1688, 1688, Density(2f)) { RelayAppContent(state(), sampleActions(), initialDestination = RelayDestination(LIBRARY_VIEW)) }
        fun turn(width: Int, height: Int, name: String) {
            scene.constraints = Constraints.fixed(width, height)
            write(scene.settle(), "turn-$name.png")
        }
        try {
            turn(780, 1688, "1-library")
            scene.tap(390f, 600f)
            turn(1688, 780, "2-album")
            turn(780, 1688, "3-album")
        } finally {
            scene.close()
        }
    }
}
