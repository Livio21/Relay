package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.unit.dp
import dev.relay.music.settings.Appearance
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayTheme
import dev.relay.music.wallpaper.WallpaperEditorScreen
import dev.relay.music.wallpaper.WallpaperPreset
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The three kinds of settings row, and what a tap, a drag and the arrow keys do to them. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SettingControlsTest {
    private var on by mutableStateOf(false)
    private var speed by mutableStateOf("Normal")
    private var level by mutableIntStateOf(20)
    private val speeds = List(30) { if (it == 3) "Normal" else "Step $it" }

    @BeforeTest
    fun reset() = showPlainly(Appearance())

    private fun rows(name: String, act: androidx.compose.ui.ImageComposeScene.() -> Unit) = screenshot("controls/settings-$name.png", 720, 1200, act) {
        RelayTheme {
            Box(Modifier.fillMaxSize().background(RelayColors.Ink)) {
                Column {
                    SwitchRow("mono", on) { on = it }
                    SwitchRow("not now", true, enabled = false) { error("It is off") }
                    PickerRow("speed", speeds, speed, "Choose the speed", name = { it }) { speed = it }
                    Box(Modifier.height(8.dp))
                    StepSlider("level", "$level%", level, 0..100, 5) { level = it }
                }
            }
        }
    }

    @Test
    fun aSwitchTurnsAndOneThatIsOffDoesNot() {
        rows("switch") {
            tap(300f, 50f)
            settle(400)
            tap(300f, 160f)
        }
        assertEquals(true, on)
    }

    @Test
    fun theListOpensAtTheChoiceInUseAndScrolls() {
        rows("list") {
            tap(300f, 260f)
            settle(800)
        }
        assertEquals("Normal", speed)
    }

    @Test
    fun aSliderFollowsTheKeysInSteps() {
        rows("slider") {
            repeat(3) { press(Key.Tab) }
            press(Key.DirectionRight)
        }
        assertEquals(25, level)
    }

    @Test
    fun theWallpaperEditorShowsItsSlidersAndPlaces() {
        var saved: WallpaperPreset? = null
        screenshot("controls/wallpaper-editor.png", 780, 4_400, { tap(690f, 60f) }) {
            RelayTheme {
                Box(Modifier.fillMaxSize().background(RelayColors.Ink)) {
                    WallpaperEditorScreen(WallpaperPreset(), sampleState().tracks.first(), { 60_000L }, 200_000, "12:40", { saved = it }, {})
                }
            }
        }
        assertEquals(WallpaperPreset(), saved)
    }

    private fun androidx.compose.ui.ImageComposeScene.press(key: Key) {
        sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        settle(200)
    }
}
