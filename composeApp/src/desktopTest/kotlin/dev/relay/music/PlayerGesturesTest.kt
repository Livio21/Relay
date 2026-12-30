package dev.relay.music

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.PlayerLayoutChoice
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Image

/** Slides and holds on the playing screen, compared with the screen each should end on. */
@OptIn(ExperimentalComposeUiApi::class)
class PlayerGesturesTest {
    @AfterTest
    fun reset() = showPlainly(Appearance())

    private val playing = RelayDestination(NOW_PLAYING_VIEW)

    private fun screen(
        name: String,
        layout: PlayerLayoutChoice,
        landscape: Boolean = false,
        destination: RelayDestination = playing,
        actions: RelayAppActions = sampleActions(),
        act: ImageComposeScene.() -> Unit = {},
    ): Image {
        lateinit var image: Image
        // Short names stand still, so two pictures of the same screen are the same.
        val state = sampleState(coveredTracks().map { it.copy(title = "Tide") }).run { copy(settings = settings.copy(appearance = Appearance(playerLayout = layout))) }
        showPlainly(state.settings.appearance)
        screenshot(
            "gestures/$layout-${if (landscape) "sideways-" else ""}$name.png",
            if (landscape) 1688 else 780,
            if (landscape) 780 else 1688,
            { act(); image = settle() },
        ) { RelayAppContent(state, actions, initialDestination = destination) }
        return image
    }

    private fun ImageComposeScene.hold(at: Offset, ms: Int) {
        sendPointerEvent(PointerEventType.Press, at, timeMillis = sceneTimeMs, type = PointerType.Touch)
        repeat(ms / 16) { frame() }
        sendPointerEvent(PointerEventType.Release, at, timeMillis = sceneTimeMs, type = PointerType.Touch)
    }

    @Test
    fun slidingUpOpensTheOptionsAndSlidingDownTheMenu() {
        for (layout in (PlayerLayoutChoice.entries - PlayerLayoutChoice.THEME)) for (sideways in listOf(false, true)) {
            // Beside the controls: under the card or on the cover when upright, on the left half when sideways.
            val from = if (sideways) Offset(600f, 480f) else Offset(390f, if (layout == PlayerLayoutChoice.POCKET) 500f else 700f)
            val rest = screen("rest", layout, sideways)
            val options = screen("options", layout, sideways, playing.copy(playerSheet = PlayerSheet.OPTIONS))
            assertTrue(difference(rest, options) > 3f, "$layout: the options can't be told apart")
            assertSameScreen(options, screen("slid-up", layout, sideways) { swipe(from, from - Offset(0f, 190f), 160) })
            assertSameScreen(rest, screen("slid-up-and-down", layout, sideways) {
                swipe(from, from - Offset(0f, 190f), 160)
                settle()
                swipe(Offset(from.x, 150f), Offset(from.x, 420f), 160)
            })
            val menu = screen("slid-down", layout, sideways) { swipe(from, from + Offset(0f, 260f), 160) }
            assertTrue(difference(rest, menu) > 3f, "$layout: the menu didn't open")
        }
    }

    /** Without this the other tests could pass three times over on the same layout. */
    @Test
    fun theLayoutsAreDifferentScreens() {
        val rests = (PlayerLayoutChoice.entries - PlayerLayoutChoice.THEME).map { screen("rest", it) }
        for (i in rests.indices) for (j in 0 until i) assertTrue(difference(rests[i], rests[j]) > 3f, "Layouts $j and $i look the same")
    }

    @Test
    fun aSidewaysSlideStillTurnsThePage() {
        val library = screen("section", PlayerLayoutChoice.STANDARD, destination = RelayDestination(LIBRARY_VIEW))
        val turned = screen("turned", PlayerLayoutChoice.STANDARD) { swipe(Offset(650f, 500f), Offset(100f, 560f), 160) }
        val other = screen("turned-back", PlayerLayoutChoice.STANDARD) { swipe(Offset(100f, 500f), Offset(650f, 560f), 160) }
        assertTrue(difference(library, turned) < 1.5f || difference(library, other) < 1.5f, "Neither side is the library")
    }

    @Test
    fun holdingTheCoverOpensItsOptionsAndATapDoesNot() {
        val covers = mapOf(PlayerLayoutChoice.STANDARD to Offset(390f, 520f), PlayerLayoutChoice.WHEEL to Offset(180f, 300f), PlayerLayoutChoice.CASSETTE to Offset(140f, 330f))
        for ((layout, cover) in covers) {
            val options = screen("cover-options", layout, destination = playing.copy(playerSheet = PlayerSheet.COVER))
            assertSameScreen(options, screen("cover-held", layout) { hold(cover, 700) })
        }
    }

    @Test
    fun theCoverTiltsUnderTheMouseAndComesBackFlat() {
        // The small cover on the cassette is printed on its label and lies still.
        val covers = mapOf(PlayerLayoutChoice.STANDARD to Offset(600f, 400f), PlayerLayoutChoice.WHEEL to Offset(250f, 250f))
        for ((layout, cover) in covers) {
            val rest = screen("rest", layout)
            var turned = 0f
            val after = screen("cover-tilted", layout) {
                // The mouse, because a finger that rests on the cover opens its options.
                sendPointerEvent(PointerEventType.Move, cover, timeMillis = sceneTimeMs, type = PointerType.Mouse)
                val now = settle()
                write(now, "gestures/$layout-tilted.png")
                turned = difference(rest, now)
                sendPointerEvent(PointerEventType.Exit, Offset(-1f, -1f), timeMillis = sceneTimeMs, type = PointerType.Mouse)
            }
            assertTrue(turned > 0.02f, "$layout: the cover didn't tilt: $turned")
            assertSameScreen(rest, after)
        }
    }

    @Test
    fun holdingAnArrowWindsAndDoesNotSkip() {
        var skips = 0
        val seeks = mutableListOf<Long>()
        val actions = sampleActions().copy(onNext = { skips++ }, onPrevious = { skips++ }, onSeekTo = { seeks += it })
        for ((layout, spot) in nextButtons) {
            seeks.clear(); skips = 0
            screen("wound", layout, actions = actions) { hold(spot, 900) }
            assertEquals(0, skips, "$layout skipped")
            assertTrue(seeks.size > 2 && seeks == seeks.sorted(), "$layout didn't wind: $seeks")
            screen("tapped", layout, actions = actions) { tap(spot.x, spot.y) }
            assertEquals(1, skips, "$layout didn't skip on a tap")
        }
    }

    @Test
    fun holdingShuffleRepeatQueueAndPlayOpensTheirOptions() {
        val holds = mapOf(
            PlayerSheet.SHUFFLE to Offset(158f, 1_351f),
            PlayerSheet.REPEAT to Offset(622f, 1_351f),
            PlayerSheet.QUEUE_OPTIONS to Offset(274f, 1_351f),
            PlayerSheet.SLEEP to Offset(390f, 1_508f),
        )
        var presses = 0
        val actions = sampleActions().copy(onPlayPause = { presses++ }, onSelectSleepTimer = {}, onSaveQueue = {})
        for ((sheet, spot) in holds) {
            val options = screen("$sheet-options", PlayerLayoutChoice.STANDARD, destination = playing.copy(playerSheet = sheet), actions = actions)
            assertSameScreen(options, screen("$sheet-held", PlayerLayoutChoice.STANDARD, actions = actions) { hold(spot, 700) })
        }
        val sleep = screen("sleep-options", PlayerLayoutChoice.WHEEL, destination = playing.copy(playerSheet = PlayerSheet.SLEEP), actions = actions)
        assertSameScreen(sleep, screen("play-held", PlayerLayoutChoice.WHEEL, actions = actions) { hold(Offset(390f, 1_337f), 700) })
        assertEquals(0, presses, "Holding play also paused the music")
    }

    @Test
    fun theSeekBarKeepsItsOwnSlides() {
        val seeks = mutableListOf<Long>()
        val rest = screen("rest", PlayerLayoutChoice.STANDARD)
        val sought = screen("sought", PlayerLayoutChoice.STANDARD, actions = sampleActions().copy(onSeekTo = { seeks += it })) {
            swipe(Offset(200f, 1_210f), Offset(600f, 1_217f), 200)
        }
        assertTrue(seeks.isNotEmpty() && seeks.last() > 100_000, "The seek bar didn't seek: $seeks")
        assertTrue(difference(rest, sought) < 3f, "Seeking moved the page")
    }

    private val nextButtons = mapOf(
        PlayerLayoutChoice.STANDARD to Offset(550f, 1_508f),
        PlayerLayoutChoice.WHEEL to Offset(600f, 1_335f),
        PlayerLayoutChoice.CASSETTE to Offset(648f, 1_250f),
        PlayerLayoutChoice.POCKET to Offset(592f, 1_005f),
        PlayerLayoutChoice.LAGOON to Offset(420f, 1_330f),
    )
}
