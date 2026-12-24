@file:OptIn(InternalComposeTracingApi::class, ExperimentalComposeUiApi::class)

package dev.relay.music

import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import dev.relay.music.model.Track
import dev.relay.music.settings.Appearance
import dev.relay.music.ui.applyAppearance
import dev.relay.music.playback.VolumeLevel
import dev.relay.music.settings.PlayerLayoutChoice
import kotlin.math.sin
import kotlin.math.cos
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.wallpaper.SampleAudioFrame
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** Counts the parts of the screen that are worked out again, which is what makes a phone miss frames. */
class FrameCostTest {
    private object Counter : CompositionTracer {
        val names = mutableListOf<String>()
        override fun isTraceInProgress() = true
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) { names += info }
        override fun traceEventEnd() = Unit
    }

    private fun ImageComposeScene.press(at: Offset) = sendPointerEvent(PointerEventType.Press, at, timeMillis = sceneTimeMs, type = PointerType.Touch)
    private fun ImageComposeScene.move(at: Offset) = sendPointerEvent(PointerEventType.Move, at, timeMillis = sceneTimeMs, type = PointerType.Touch)
    private fun ImageComposeScene.release(at: Offset) = sendPointerEvent(PointerEventType.Release, at, timeMillis = sceneTimeMs, type = PointerType.Touch)

    private fun library() = (0 until 400).map {
        Track("$it", "local", "file:///$it.wav", "Song number $it", "Artist ${it / 20}", "Album ${it / 10}", durationMs = 200_000, artworkUri = coveredTracks()[it % 3].artworkUri)
    }

    private class Cost(val parts: List<Int>, val ms: List<Float>, val names: List<String>) {
        override fun toString() = "parts ${parts.sum()} worst ${parts.max()} | ms mean %.1f worst %.1f".format(ms.average(), ms.max()) + " n${parts.withIndex().filter { it.value > 60 }.map { "${it.index}:${it.value}/${ms[it.index].toInt()}" }}" +
            " | " + names.groupingBy { it.substringBefore(" (").substringAfterLast('.') }.eachCount().entries.sortedByDescending { it.value }.take(8)
    }

    private fun ImageComposeScene.cost(act: (frame: () -> Unit) -> Unit): Cost {
        val parts = mutableListOf<Int>()
        val ms = mutableListOf<Float>()
        val all = mutableListOf<String>()
        act {
            SceneThread.runWaiting()
            Counter.names.clear()
            val from = System.nanoTime()
            sceneTimeMs += 16
            render(sceneTimeMs * 1_000_000).close()
            ms += (System.nanoTime() - from) / 1e6f
            parts += Counter.names.size
            all += Counter.names
        }
        return Cost(parts, ms, all)
    }

    @AfterTest
    fun stopCounting() = Composer.setTracer(null)

    @Test
    fun movingWorksOutNextToNothingAgain() {
        Composer.setTracer(Counter)
        measure("plain", Appearance())
        measure("title", Appearance(titleVisualizer = true))
    }

    @Test
    fun turningThePocketWheelStaysCheapInALongList() {
        Composer.setTracer(Counter)
        val look = Appearance(playerLayout = PlayerLayoutChoice.POCKET)
        applyAppearance(look)
        val position = mutableLongStateOf(30_000)
        val state = sampleState(library()).let { it.copy(settings = it.settings.copy(appearance = look), volume = VolumeLevel(6, 15)) }.copy(livePositionMs = { position.longValue })
        screenshot("cost/pocket.png", content = { RelayAppContent(state, sampleActions(), initialDestination = RelayDestination(NOW_PLAYING_VIEW)) }, interact = {
            fun check(move: String, cost: Cost, atMost: Int) {
                println("COST pocket $move $cost")
                assertTrue(cost.parts.max() <= atMost, "$move: one frame works out ${cost.parts.max()} parts again")
            }
            // Music, then its songs, by touching the lines.
            tap(120f, 340f); settle()
            tap(120f, 410f); settle()
            val hub = Offset(390f, 1_005f)
            fun at(degrees: Int) = hub + Offset(cos(degrees * 0.01745f), sin(degrees * 0.01745f)) * 240f
            press(at(30))
            check("turn", cost { frame -> for (step in 1..40) { move(at(30 + step * 9)); frame() } }, 400)
            release(at(30))
            settle()
            check("tick", cost { frame -> repeat(10) { position.longValue += 500; frame() } }, 10)
        })
        applyAppearance(Appearance())
    }

    private fun measure(name: String, look: Appearance) {
        applyAppearance(look)
        val position = mutableLongStateOf(30_000)
        val state = sampleState(library()).let { it.copy(settings = it.settings.copy(appearance = look)) }.copy(livePositionMs = { position.longValue })
        screenshot("cost/end.png", content = { RelayAppContent(state, sampleActions().copy(soundFrame = { SampleAudioFrame })) }, interact = {
            fun check(move: String, cost: Cost, atMost: Int) {
                println("COST $name $move $cost")
                assertTrue(cost.parts.max() <= atMost, "$name, $move: one frame works out ${cost.parts.max()} parts again")
            }
            write(settle(), "cost/rest-$name.png")
            check("rest", cost { frame -> repeat(20) { frame() } }, 0)
            check("tick", cost { frame -> repeat(10) { position.longValue += 500; frame() } }, 10)
            for (turn in 1..6) {
                val from = Offset(700f, 1300f)
                press(from)
                // The next section is put together in the first frame; from then on nothing may be.
                cost { frame -> repeat(2) { move(from - Offset(32f * (it + 1), 0f)); frame() } }
                check("slide $turn", cost { frame ->
                    for (step in 3..18) { move(from - Offset(step * 32f, 0f)); frame() }
                    release(from - Offset(576f, 0f))
                    repeat(18) { frame() }
                }, 60)
                settle()
            }
            press(Offset(200f, 100f))
            check("menu", cost { frame ->
                for (step in 1..18) { move(Offset(200f, 100f + step * 40f)); frame() }
                for (step in 18 downTo 1) { move(Offset(200f, 100f + step * 40f)); frame() }
            }, 250)
            release(Offset(200f, 100f))
        })
    }
}
