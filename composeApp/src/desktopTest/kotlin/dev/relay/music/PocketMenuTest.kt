package dev.relay.music

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.ImageComposeScene
import dev.relay.music.playback.VolumeLevel
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.ui.applyAppearance
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PocketMenuTest {
    @Test
    fun turningStopsAtBothEndsAndKeepsTheHighlightInView() {
        val menu = PocketMenu()
        assertFalse(menu.turn(-1, 20, 6))
        repeat(7) { assertTrue(menu.turn(1, 20, 6)) }
        assertEquals(7 to 2, menu.spot.index to menu.spot.top)
        assertTrue(menu.turn(500, 20, 6))
        assertEquals(19 to 14, menu.spot.index to menu.spot.top)
        assertFalse(menu.turn(1, 20, 6))
        assertFalse(PocketMenu().turn(1, 0, 6), "An empty page has nowhere to go")
    }

    @Test
    fun aFingerOnTheListTakesTheHighlightAlongOnlyWhenItLeavesTheView() {
        val menu = PocketMenu()
        menu.pointAt(3, 20, 6)
        menu.scroll(2, 20, 6)
        assertEquals(3 to 2, menu.spot.index to menu.spot.top)
        menu.scroll(100, 20, 6)
        assertEquals(14 to 14, menu.spot.index to menu.spot.top)
        menu.scroll(-100, 20, 6)
        assertEquals(5 to 0, menu.spot.index to menu.spot.top)
    }

    @Test
    fun backGoesOnePageUpToTheSameLineAndTheMenuSurvivesARestart() {
        val menu = PocketMenu()
        menu.turn(1, 6, 6)
        menu.open(PocketSpot(PocketPage.MUSIC))
        menu.turn(2, 4, 6)
        menu.open(PocketSpot(PocketPage.ALBUM, "a key, with a comma"))
        val saved = with(PocketMenu.Saver) { SaverScope { true }.save(menu) }!!
        val again = PocketMenu.Saver.restore(saved)!!
        assertEquals(menu.spots, again.spots)
        assertTrue(again.back())
        assertEquals(PocketSpot(PocketPage.MUSIC, index = 2), again.spot)
        assertTrue(again.back())
        assertEquals(1, again.spot.index)
        assertFalse(again.back())
    }

    @Test
    fun longListsGoFasterTheFasterTheWheelTurns() {
        assertEquals(1, pocketStride(6, 4))
        assertEquals(3, pocketStride(80, 3))
        assertEquals(16, pocketStride(4_000, 4))
        assertEquals(1, pocketStride(4_000, 1), "A slow turn always goes line by line")
    }

    /** Runs the real screen, upright, and says what the app was asked to do. */
    private fun on(name: String, act: ImageComposeScene.() -> Unit): List<String> {
        val done = mutableListOf<String>()
        applyAppearance(Appearance(playerLayout = PlayerLayoutChoice.POCKET))
        val base = sampleState(coveredTracks())
        val state = base.copy(volume = VolumeLevel(6, 15), settings = base.settings.copy(appearance = Appearance(playerLayout = PlayerLayoutChoice.POCKET)))
        val actions = sampleActions().copy(
            onVolumeStep = { done += "volume" },
            onAppearanceChange = { done += "layout ${it.playerLayout}" },
            onPlayPause = { done += "play" },
            onSeekTo = { done += "seek" },
        )
        screenshot("pocket-$name.png", 780, 1688, { act(); settle() }) { RelayAppContent(state, actions, initialDestination = RelayDestination(NOW_PLAYING_VIEW)) }
        return done
    }

    private val hub = Offset(390f, 1_005f)
    private fun ImageComposeScene.press() { tap(hub.x, hub.y); settle() }

    /** Turns the wheel by [degrees] from its right side, slowly enough to go line by line. */
    private fun ImageComposeScene.turn(degrees: Int) {
        fun at(angle: Int) = hub + Offset(cos(angle * 0.01745f), sin(angle * 0.01745f)) * 240f
        val touch = androidx.compose.ui.input.pointer.PointerType.Touch
        sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, at(30), timeMillis = sceneTimeMs, type = touch)
        val way = if (degrees < 0) -1 else 1
        for (angle in 0..degrees * way step 4) {
            repeat(2) { frame() }
            sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, at(30 + angle * way), timeMillis = sceneTimeMs, type = touch)
        }
        sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, at(30 + degrees), timeMillis = sceneTimeMs, type = touch)
        settle()
    }

    @Test
    fun theWheelChoosesTheMiddleOpensAndOnTheSongItChangesTheVolumeThenSeeks() {
        // One line down is music, two more are its songs.
        on("music") { turn(24); press() }
        on("songs") { turn(24); press(); turn(48); press() }
        val now = on("now") { press(); turn(60) }
        assertTrue(now.isNotEmpty() && now.all { it == "volume" }, "$now")
        val seek = on("now-seek") { press(); press(); turn(60) }
        assertTrue("seek" in seek && "volume" !in seek, "$seek")
        assertEquals(emptyList(), on("menu-turned") { turn(60) }, "The menu's turns reached the song")
    }

    @Test
    fun theWayOutIsAlwaysThere() {
        assertEquals(listOf("layout STANDARD"), on("exit") { tap(94f, 1_388f) })
    }
}
