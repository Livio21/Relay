package dev.relay.music

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalPlatformWindowInsets
import androidx.compose.ui.platform.PlatformInsets
import androidx.compose.ui.platform.PlatformWindowInsets
import dev.relay.music.wallpaper.SampleAudioFrame
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.settings.VisualizerChoice
import java.awt.image.BufferedImage
import dev.relay.music.model.Track
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

private const val STATUS_BAR = 100
private const val GESTURE_BAR = 56
private const val CAMERA = 100

/** Under the phone's own bars there is colour, and never a word, a line or a button. */
class EdgesTest {
    @AfterTest
    fun reset() = showPlainly(Appearance())

    @OptIn(InternalComposeUiApi::class)
    private fun shot(
        name: String,
        destination: RelayDestination,
        appearance: Appearance = Appearance(),
        landscape: Boolean = false,
        tracks: List<Track> = coveredTracks(),
        act: androidx.compose.ui.ImageComposeScene.() -> Unit = {},
    ): BufferedImage {
        val sample = sampleState(tracks)
        val state = sample.copy(settings = sample.settings.copy(appearance = appearance))
        showPlainly(appearance)
        val bars = object : PlatformWindowInsets {
            override val statusBars = PlatformInsets(top = if (landscape) 48 else STATUS_BAR)
            override val navigationBars = PlatformInsets(bottom = GESTURE_BAR)
            override val systemBars = PlatformInsets(top = if (landscape) 48 else STATUS_BAR, bottom = GESTURE_BAR)
            override val displayCutout = PlatformInsets(left = if (landscape) CAMERA else 0, top = if (landscape) 0 else STATUS_BAR)
        }
        val (width, height) = if (landscape) 1688 to 780 else 780 to 1688
        val file = "edges/$name.png"
        screenshot(file, width, height, { act(); settle() }) {
            CompositionLocalProvider(LocalPlatformWindowInsets provides bars) {
                RelayAppContent(state, sampleActions().copy(soundFrame = { SampleAudioFrame }), initialDestination = destination)
            }
        }
        return ImageIO.read(java.io.File("build/screenshots/$file"))
    }

    /** The largest step between two neighbouring pixels; backgrounds are soft, words and lines are not. */
    private fun BufferedImage.sharpest(rows: IntRange, columns: IntRange = 1 until width): Int = rows.maxOf { y ->
        columns.maxOf { x -> maxOf(step(x, y, x - 1, y), if (y > rows.first) step(x, y, x, y - 1) else 0) }
    }

    private fun BufferedImage.step(x: Int, y: Int, x2: Int, y2: Int): Int {
        val a = getRGB(x, y)
        val b = getRGB(x2, y2)
        return listOf(16, 8, 0).maxOf { abs((a shr it and 255) - (b shr it and 255)) }
    }

    @Test
    fun nothingLiesUnderThePhonesBars() {
        val pages = mapOf(
            "library" to RelayDestination(LIBRARY_VIEW),
            "playing" to RelayDestination(NOW_PLAYING_VIEW),
            "queue" to RelayDestination(NOW_PLAYING_VIEW, playerSheet = PlayerSheet.QUEUE),
            "edit-queue" to RelayDestination(NOW_PLAYING_VIEW, queueOpen = true),
            "lyrics" to RelayDestination(NOW_PLAYING_VIEW, lyricsOpen = true),
            "playlists" to RelayDestination(PLAYLISTS_VIEW),
            "insights" to RelayDestination(INSIGHTS_VIEW),
            "extensions" to RelayDestination(EXTENSIONS_VIEW),
            "settings" to RelayDestination(SETTINGS_VIEW),
            "appearance" to RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.APPEARANCE),
            "player-over" to RelayDestination(LIBRARY_VIEW, playerFrom = PlayerEntry.SMALL_PLAYER),
        )
        val wrong = pages.map { (name, page) -> name to shot(name, page) }
            .map { (name, image) -> Triple(name, image.sharpest(0 until STATUS_BAR - 14), image.sharpest(image.height - GESTURE_BAR + 4 until image.height)) }
        assertTrue(wrong.all { it.second < 24 && it.third < 24 }, "Something sharp lies under a bar: $wrong")
    }

    @Test
    fun sidewaysNothingLiesUnderTheCamera() {
        for (layout in PlayerLayoutChoice.entries - PlayerLayoutChoice.THEME) {
            shot("side-$layout", RelayDestination(NOW_PLAYING_VIEW), Appearance(playerLayout = layout), landscape = true)
        }
        // The picture of the music has no edge of its own beside the camera or above the gesture bar.
        val flow = shot("flow-full-side", RelayDestination(NOW_PLAYING_VIEW), Appearance(visualizer = VisualizerChoice.FLOW, visualizerFills = true), landscape = true)
        assertTrue(flow.sharpest(200..500, CAMERA - 20..CAMERA + 20) < 40, "The picture stops beside the camera")
        shot("side-library", RelayDestination(LIBRARY_VIEW), landscape = true)
        shot("side-settings", RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.APPEARANCE), landscape = true)
    }

    @Test
    fun theCoverStaysInSightUnderEveryPictureOfTheMusic() {
        val bare = coveredTracks().map { it.copy(artworkUri = null) }
        val playing = RelayDestination(NOW_PLAYING_VIEW)
        for (layout in PlayerLayoutChoice.entries - PlayerLayoutChoice.THEME) for (landscape in listOf(false, true)) {
            /** The sun on the sample cover. Nothing else on the page has its pink, so it says where the cover is. */
            fun BufferedImage.sun() = (0 until height step 4).flatMap { y -> (0 until width step 4).map { x -> x to y } }
                .filter { (x, y) -> getRGB(x, y).let { abs((it shr 16 and 255) - 232) + abs((it shr 8 and 255) - 93) + abs((it and 255) - 158) } < 60 }
            // Lagoon moves the cover beside the title to make room for the picture, so it is looked for there.
            if (layout == PlayerLayoutChoice.LAGOON) {
                val moved = shot("cover-moved-$landscape", playing, Appearance(playerLayout = layout, visualizer = VisualizerChoice.FLOW), landscape).sun()
                assertTrue(moved.size > 20, "$layout, sideways $landscape: no cover beside the title")
                continue
            }
            val sun = shot("cover-off-$layout-$landscape", playing, Appearance(playerLayout = layout), landscape).sun()
            assertTrue(sun.size > 20, "$layout, sideways $landscape: no cover to look at")
            for (fills in if (layout == PlayerLayoutChoice.STANDARD) listOf(false, true) else listOf(false)) {
                val look = Appearance(playerLayout = layout, visualizer = VisualizerChoice.FLOW, visualizerFills = fills)
                val with = shot("cover-flow-$fills-$layout-$landscape", playing, look, landscape)
                val without = shot("cover-none", playing, look, landscape, bare)
                val seen = sun.count { (x, y) -> listOf(16, 8, 0).maxOf { abs((with.getRGB(x, y) shr it and 255) - (without.getRGB(x, y) shr it and 255)) } > 40 }
                assertTrue(seen > sun.size * 0.8, "$layout, sideways $landscape, whole screen $fills: only $seen of ${sun.size} cover pixels are left")
            }
        }
    }

    @Test
    fun pictures() {
        val sound = Appearance(titleVisualizer = true)
        shot("sound-title", RelayDestination(LIBRARY_VIEW), sound)
        shot("sound-title-settings", RelayDestination(SETTINGS_VIEW), sound)
        for (layout in PlayerLayoutChoice.entries - PlayerLayoutChoice.THEME) {
            shot("flow-$layout", RelayDestination(NOW_PLAYING_VIEW), Appearance(playerLayout = layout, visualizer = VisualizerChoice.FLOW))
            shot("flow-full-$layout", RelayDestination(NOW_PLAYING_VIEW), Appearance(playerLayout = layout, visualizer = VisualizerChoice.FLOW, visualizerFills = true))
        }
        shot("menu", RelayDestination(LIBRARY_VIEW)) {
            swipeDown(Offset(200f, 160f), 700f)
        }
    }

    private fun androidx.compose.ui.ImageComposeScene.swipeDown(from: Offset, by: Float) {
        val touch = androidx.compose.ui.input.pointer.PointerType.Touch
        sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, from, timeMillis = sceneTimeMs, type = touch)
        repeat(12) {
            frame()
            sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, from + Offset(0f, by * (it + 1) / 12), timeMillis = sceneTimeMs, type = touch)
        }
        sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, from + Offset(0f, by), timeMillis = sceneTimeMs, type = touch)
    }
}
