package dev.relay.music

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.ui.RelayTheme
import dev.relay.music.wallpaper.SampleAudioFrame
import dev.relay.music.wallpaper.WallpaperAudioFrame
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

class SoundPictureTest {
    private fun shots(choice: VisualizerChoice, playing: Boolean, times: List<Long>, asked: () -> Unit = {}): List<ByteArray> {
        val scene = ImageComposeScene(720, 720, Density(2f)) {
            RelayTheme {
                CompositionLocalProvider(LocalSound provides Sound(playing) { asked(); SampleAudioFrame }) {
                    SoundPicture(choice, Modifier.fillMaxSize())
                }
            }
        }
        try {
            var at = 0L
            return times.map { until ->
                while (at < until) { scene.render(at * 1_000_000).close(); at += 16; Thread.sleep(17) }
                scene.render(at * 1_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun everyPictureMovesWithTheMusicAndRestsWithoutIt() {
        val folder = File("build/screenshots/visualisers").apply { mkdirs() }
        for (choice in VisualizerChoice.entries - VisualizerChoice.OFF) {
            val playing = shots(choice, playing = true, times = listOf(300, 1500))
            playing.forEachIndexed { index, bytes -> File(folder, "${choice.name.lowercase()}-$index.png").writeBytes(bytes) }
            var asked = 0
            val paused = shots(choice, playing = false, times = listOf(400, 900)) { asked++ }
            assertTrue(paused[0].contentEquals(paused[1]), "$choice moves while the music is paused")
            assertTrue(asked <= 1, "$choice keeps listening while the music is paused")
            if (choice != VisualizerChoice.FLOW) assertFalse(playing[0].contentEquals(paused[0]), "$choice ignores the music")
            else assertFalse(playing[0].contentEquals(playing[1]), "the flow stands still")
        }
    }

    @Test
    fun loudMusicMakesTheFlowRunFasterAndCalmMotionIgnoresIt() {
        fun after(frame: WallpaperAudioFrame, calm: Boolean) = SoundMotion().apply { repeat(60) { step(frame, 33, playing = true, calm = calm) } }
        assertTrue(after(SampleAudioFrame, calm = false).flow > after(WallpaperAudioFrame.Silent, calm = false).flow + 0.5f)
        assertEquals(0f, after(SampleAudioFrame, calm = true).bass)
        assertNotEquals(SoundMotion().flow, after(WallpaperAudioFrame.Silent, calm = true).flow)
    }
}
