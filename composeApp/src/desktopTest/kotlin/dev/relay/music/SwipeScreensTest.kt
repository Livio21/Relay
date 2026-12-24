package dev.relay.music

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import dev.relay.music.settings.Appearance
import dev.relay.music.ui.applyAppearance
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image

/** Swipes between pages, frame by frame, as a finger makes them. */
@OptIn(ExperimentalComposeUiApi::class)
class SwipeScreensTest {
    @AfterTest
    fun reset() = applyAppearance(Appearance())

    private val playback = RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.PLAYBACK)

    private fun still(destination: RelayDestination): Image {
        lateinit var image: Image
        screenshot("swipe/still-${destination.view}-${destination.settingsSubmenu}.png", interact = { image = settle() }) {
            RelayAppContent(sampleState(coveredTracks()), sampleActions(), initialDestination = destination)
        }
        return image
    }

    private fun after(destination: RelayDestination, name: String, textSize: Float = 1f, act: ImageComposeScene.(back: () -> Unit, pull: (Float?) -> Unit) -> Unit): Image {
        lateinit var image: Image
        var back: (() -> Unit)? = null
        var pull: ((Float?) -> Unit)? = null
        screenshot("swipe/$name.png", interact = { act({ back?.invoke() }, { pull?.invoke(it) }); image = settle() }) {
            CompositionLocalProvider(LocalDensity provides Density(2f, textSize)) {
                RelayAppContent(
                    sampleState(coveredTracks()),
                    sampleActions().copy(onBackActionChanged = { back = it }, onBackPullChanged = { pull = it }),
                    initialDestination = destination,
                )
            }
        }
        return image
    }

    @Test
    fun swipingRightOnASettingsPageGoesBackToTheSettings() {
        val settings = still(RelayDestination(SETTINGS_VIEW))
        for (y in listOf(60f, 800f, 1_600f)) for (ms in listOf(96, 400)) {
            assertSameScreen(settings, after(playback, "back-${y.toInt()}-$ms") { _, _ -> swipe(Offset(150f, y), Offset(650f, y + 20f), ms) })
        }
    }

    @Test
    fun theSystemsBackOnTopOfTheSwipeIsTheSameStep() {
        val settings = still(RelayDestination(SETTINGS_VIEW))
        assertSameScreen(settings, after(playback, "back-twice") { back, _ -> swipe(Offset(6f, 800f), Offset(500f, 820f), 96); back() })
    }

    @Test
    fun aBackPullFollowsTheFingerAndCanBeTakenBack() {
        val page = still(playback)
        assertSameScreen(page, after(playback, "pull-cancelled") { _, pull ->
            for (step in 1..10) { pull(step * 30f); frame() }
            assertTrue(difference(page, frame()) > 5f, "The page didn't follow the finger")
            pull(null)
        })
        assertSameScreen(still(RelayDestination(SETTINGS_VIEW)), after(playback, "pull-done") { back, pull ->
            for (step in 1..10) { pull(step * 30f); frame() }
            back()
        })
    }

    @Test
    fun aShortSwipeLetGoComesBack() =
        assertSameScreen(still(playback), after(playback, "short") { _, _ -> swipe(Offset(300f, 800f), Offset(420f, 800f), 600); })

    /** The background and everything on it move on without one frame that jumps. */
    @Test
    fun noFrameJumpsBetweenTheMainPages() {
        val steps = mutableListOf<Float>()
        after(RelayDestination(NOW_PLAYING_VIEW), "sections") { _, _ ->
            var last: Image? = null
            var n = 0
            swipe(Offset(700f, 1_250f), Offset(60f, 1_250f), 800, letGo = false) { image ->
                last?.let { steps += difference(it, image) }
                last = image
                if (n++ % 6 == 0) write(image, "swipe/sections-$n.png")
            }
        }
        val moving = steps.drop(6)
        assertTrue(moving.max() < moving.average() * 2.2, "A frame jumped: $moving")
    }

    /** The travelling title is the resting one at both ends, so nothing changes when they swap. */
    @Test
    fun titlesDontJumpWhenTheyArrive() {
        for (textSize in listOf(1f, 1.6f)) for ((name, from) in listOf("settings" to RelayDestination(SETTINGS_VIEW), "library" to RelayDestination(LIBRARY_VIEW), "playing" to RelayDestination(NOW_PLAYING_VIEW))) {
            val steps = mutableListOf<Float>()
            after(from, "titles-$name", textSize) { _, _ ->
                tap(200f, if (from.view == NOW_PLAYING_VIEW) 500f else 620f)
                var last = frame()
                repeat(70) { n ->
                    val next = frame()
                    steps += difference(last, next)
                    if (n % 6 == 0) write(next, "swipe/titles-$name-${n.toString().padStart(2, '0')}.png")
                    last = next
                }
            }
            // Once the page slows down, each frame changes less than the one before: nothing swaps on arrival.
            val slowing = steps.dropWhile { it < steps.max() }
            for ((before, next) in slowing.zipWithNext()) assertTrue(next < before + 0.9f, "$name jumped from $before to $next in $steps")
        }
    }


}
