package dev.relay.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.ui.soundBrush
import dev.relay.music.wallpaper.SampleAudioFrame
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class VisualizerPageTest {
    private var appearance by mutableStateOf(Appearance(visualizer = VisualizerChoice.TUNNEL))
    private val page = RelayDestination(NOW_PLAYING_VIEW, visualizerOpen = true)

    @AfterTest
    fun reset() = showPlainly(Appearance())

    private fun open(name: String, act: androidx.compose.ui.ImageComposeScene.() -> Unit) = screenshot("visualizer/$name.png", interact = act) {
        val state = sampleState(coveredTracks())
        RelayAppContent(
            state.copy(settings = state.settings.copy(appearance = appearance), playback = state.playback.copy(isPlaying = true)),
            sampleActions().copy(onAppearanceChange = { appearance = it; showPlainly(it) }, soundFrame = { SampleAudioFrame }),
            initialDestination = page,
        )
    }

    @Test
    fun everyShaderCompiles() {
        for (choice in shownVisualizers - VisualizerChoice.FLOW) {
            val brush = assertNotNull(soundBrush(assertNotNull(visualizerShader(choice))), "$choice doesn't compile")
            brush(FloatArray(VISUALIZER_NUMBERS), ImageBitmap(64, 64), ImageBitmap(8, 8))
        }
        assertEquals(8, shownVisualizers.size)
    }

    @Test
    fun aSwipeSidewaysChangesTheVisualizerAndAShortOneDoesNot() = open("swipe") {
        settle(600).close()
        swipe(Offset(650f, 700f), Offset(150f, 710f), 160)
        settle(600).close()
        assertEquals(VisualizerChoice.HALO, appearance.visualizer)
        swipe(Offset(200f, 700f), Offset(700f, 710f), 160)
        settle(600).close()
        assertEquals(VisualizerChoice.TUNNEL, appearance.visualizer)
        swipe(Offset(400f, 700f), Offset(480f, 710f), 160)
        settle(600).close()
        assertEquals(VisualizerChoice.TUNNEL, appearance.visualizer)
    }

    @Test
    fun lookingAroundWithItOffLeavesItOff() {
        appearance = Appearance()
        open("off") {
            settle(600).close()
            swipe(Offset(650f, 700f), Offset(150f, 710f), 160)
            settle(600).close()
            assertEquals(VisualizerChoice.OFF, appearance.visualizer)
        }
    }

    @Test
    fun swipingDownLeaves() = open("down") {
        val whole = settle(600)
        swipe(Offset(400f, 400f), Offset(410f, 900f), 160)
        assertTrue(difference(whole, settle(1_600)) > 5f, "The page stayed open")
    }

    @Test
    fun theThreePanelsOpen() {
        for ((name, x) in listOf("all" to 130f, "options" to 400f, "packs" to 670f)) open("panel-$name") {
            val before = settle(600)
            val y = before.height - 70f
            tap(x, y)
            write(settle(600), "visualizer/panel-$name-open.png")
        }
    }
}
