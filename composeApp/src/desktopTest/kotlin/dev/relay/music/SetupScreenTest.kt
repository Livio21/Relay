package dev.relay.music

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import dev.relay.music.model.Track
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.settings.RelaySettings
import dev.relay.music.ui.applyAppearance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.jetbrains.skia.Image

/** The first setup, clicked and slid through as on a phone. */
class SetupScreenTest : AppScreens() {
    private var state by mutableStateOf(sampleState(emptyList()))
    private var finished = 0
    private var chosen = 0
    private var added = 0
    private var back: (() -> Unit)? = null

    private fun open(name: String, start: RelayAppState, width: Int = 780, height: Int = 1688, at: RelayDestination = RelayDestination(LIBRARY_VIEW), interact: ImageComposeScene.() -> Unit) {
        state = start
        val actions = sampleActions().copy(
            onChooseStorageRoot = {
                chosen++
                state = state.copy(tracks = coveredTracks(), library = LibraryUiState.Ready, mainFolderName = "Music")
            },
            onAddMusicFolder = {
                added++
                state = state.copy(extraFolders = listOf(MusicFolder("content://one", "Download/Albums"), MusicFolder("content://two", "Music on the SD card", reachable = false)))
            },
            onAppearanceChange = { state = state.copy(settings = state.settings.copy(appearance = it)) },
            onFinishSetup = {
                finished++
                state = state.copy(setupOpen = false)
            },
            onRunSetup = { state = state.copy(setupOpen = true) },
            onBackActionChanged = { back = it },
        )
        screenshot("setup-$name.png", width, height, interact) {
            val shown = state
            SideEffect { applyAppearance(shown.settings.appearance) }
            RelayAppContent(shown, actions, initialDestination = at)
        }
    }

    private fun fresh(tracks: List<Track> = emptyList()) = sampleState(tracks).copy(
        library = LibraryUiState.StorageRequired, setupOpen = true, settings = RelaySettings(appearance = Appearance()),
    )

    /** What a gesture brought in stays for a moment, which is counted on the real clock. */
    private fun ImageComposeScene.afterGesture(): Image {
        settle(600).close()
        Thread.sleep(1_100)
        settle(800).close()
        return settle(400)
    }

    private fun ImageComposeScene.next() = tap(size().first - 90f, size().second - 72f)
    private fun ImageComposeScene.size() = constraints.maxWidth.toFloat() to constraints.maxHeight.toFloat()

    @Test
    fun everyStepUpright() = open("done", fresh()) {
        assertNull(back, "Nothing to go back to on the first page")
        write(settle(), "setup-1-welcome.png")
        next()
        write(settle(), "setup-2-music-empty.png")
        assertNotNull(back)
        tap(390f, 720f)
        write(settle(), "setup-3-music-chosen.png")
        assertEquals(1, chosen)
        tap(390f, 1015f)
        write(settle(), "setup-3b-music-more.png")
        assertEquals(1, added)
        next()
        write(settle(), "setup-4-look.png")
        swipe(Offset(500f, 600f), Offset(150f, 600f), 200)
        write(settle(), "setup-5-look-swiped.png")
        assertEquals(PlayerLayoutChoice.WHEEL, state.settings.appearance.playerLayout)
        next()
        write(settle(), "setup-6-sources.png")
        next()
        write(settle(), "setup-7-gesture-1.png")
        swipe(Offset(650f, 800f), Offset(150f, 800f), 300, letGo = false)
        write(settle(100), "setup-8-gesture-half.png")
    }

    /** Each gesture is done by hand, and the last one ends in the library. */
    @Test
    fun everyGestureWorks() = open("gestures-done", fresh(coveredTracks())) {
        repeat(4) { next(); settle().close() }
        swipe(Offset(650f, 800f), Offset(150f, 800f), 300)
        afterGesture().close()
        swipe(Offset(390f, 500f), Offset(390f, 1100f), 300, letGo = false)
        write(settle(100), "setup-9-gesture-down.png")
        sendPointerEvent(PointerEventType.Release, Offset(390f, 1100f), timeMillis = sceneTimeMs, type = PointerType.Touch)
        afterGesture().close()
        swipe(Offset(390f, 1100f), Offset(390f, 500f), 300, letGo = false)
        write(settle(100), "setup-10-gesture-up.png")
        sendPointerEvent(PointerEventType.Release, Offset(390f, 500f), timeMillis = sceneTimeMs, type = PointerType.Touch)
        afterGesture().close()
        sendPointerEvent(PointerEventType.Press, Offset(390f, 1328f), timeMillis = sceneTimeMs, type = PointerType.Touch)
        val before = settle(200)
        Thread.sleep(700)
        val held = settle(500)
        assertTrue(difference(before, held) > 1f, "Holding play opens the sleep timer")
        write(held, "setup-11-gesture-hold.png")
        sendPointerEvent(PointerEventType.Release, Offset(390f, 1328f), timeMillis = sceneTimeMs, type = PointerType.Touch)
        write(afterGesture(), "setup-12-gestures-end.png")
        // Only after the last gesture the button is lit up, and it opens the library.
        assertEquals(0, finished)
        write(settle(), "setup-13-all-done.png")
        next()
        settle().close()
        assertEquals(1, finished)
    }

    @Test
    fun backGoesOneStepBack() = open("back", fresh()) {
        repeat(2) { next(); settle().close() }
        repeat(2) { assertNotNull(back).invoke(); settle().close() }
        assertNull(back)
    }

    @Test
    fun theStorageSettingsShowTheFolders() {
        val folders = listOf(MusicFolder("content://one", "Download/Albums"), MusicFolder("content://two", "Music on the SD card", reachable = false))
        val start = sampleState(coveredTracks()).let { it.copy(mainFolderName = "Music", extraFolders = folders, settings = it.settings.copy(storageRootUri = "content://main")) }
        open("storage", start, height = 3000, at = RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.STORAGE)) {}
        open("settings", start, height = 2600, at = RelayDestination(SETTINGS_VIEW)) {}
    }

    @Test
    fun skippingEverythingFinishes() = open("skipped", fresh()) {
        repeat(5) { next(); settle() }
        assertEquals(1, finished)
    }

    @Test
    fun smallAndSideways() {
        open("small", fresh(), 640, 1136) { repeat(4) { next(); write(settle(), "setup-small-$it.png") } }
        open("sideways", fresh(), 1600, 720) { repeat(4) { next(); write(settle(), "setup-sideways-$it.png") } }
    }
}
