package dev.relay.music

import dev.relay.music.wallpaper.ArtworkFilter
import dev.relay.music.wallpaper.VISUALIZER_BANDS
import dev.relay.music.wallpaper.WallpaperAudioFrame
import dev.relay.music.wallpaper.WallpaperElement
import dev.relay.music.wallpaper.WallpaperPreset
import dev.relay.music.wallpaper.WallpaperVisualizer
import dev.relay.music.wallpaper.WallpaperVisualizerMotion
import dev.relay.music.wallpaper.activeVisualizer
import dev.relay.music.wallpaper.colorMatrix
import dev.relay.music.wallpaper.softBlur
import dev.relay.music.wallpaper.visualizerBands
import dev.relay.music.wallpaper.visualizerBarBounds
import dev.relay.music.wallpaper.visualizerWave
import dev.relay.music.wallpaper.withMetadataShown
import dev.relay.music.wallpaper.withSoundReactive
import dev.relay.music.wallpaper.withVisualizer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WallpaperVisualsTest {
    private fun tone(hz: Int, strength: Int = 100) = ByteArray(1024).also { fft ->
        fft[(hz * 1024f / 44_100).roundToInt() * 2] = strength.toByte()
    }

    private fun loudestBand(hz: Int) = visualizerBands(tone(hz), 44_100).let { bands -> bands.indices.maxBy { bands[it] } }

    @Test
    fun eachOctaveOfMusicGetsItsOwnShareOfTheBars() {
        val places = listOf(60, 250, 1_000, 4_000, 12_000).map(::loudestBand)
        assertEquals(places.sorted(), places)
        assertTrue(places.zipWithNext().all { (low, high) -> high - low >= 2 }, "bands $places")
        assertTrue(places.last() >= VISUALIZER_BANDS * 3 / 4)
    }

    @Test
    fun aToneLightsOneBarAndSilenceNone() {
        val bands = visualizerBands(tone(1_000), 44_100)
        assertEquals(1, bands.count { it > 0f })
        assertTrue(bands.max() > 0.9f)
        assertTrue(visualizerBands(ByteArray(1024), 44_100).all { it == 0f })
        // The smallest capture some devices offer must still work.
        assertEquals(VISUALIZER_BANDS, visualizerBands(ByteArray(128), 48_000).size)
    }

    @Test
    fun waveStartsOnARisingEdgeSoItDoesNotJump() {
        fun capture(phase: Double) = ByteArray(1024) { (128 + 90 * sin(2 * PI * it / 128 + phase)).roundToInt().toByte() }
        val first = visualizerWave(capture(0.0))
        val later = visualizerWave(capture(2.0))
        assertTrue(first.indices.all { abs(first[it] - later[it]) < 0.08f })
        assertTrue(first.max() > 0.5f && first.min() < -0.5f)
    }

    @Test
    fun barsRiseFastFallSlowlyAndComeToRest() {
        val motion = WallpaperVisualizerMotion()
        val loud = WallpaperAudioFrame(bands = FloatArray(VISUALIZER_BANDS) { 1f })
        motion.step(loud, 50)
        assertTrue(motion.bands[0] > 0.75f)
        motion.step(WallpaperAudioFrame.Silent, 50)
        assertTrue(motion.bands[0] > 0.5f)
        var frames = 0
        while (motion.step(WallpaperAudioFrame.Silent, 16) && frames < 500) frames++
        assertTrue(frames in 10..200, "settled after $frames")
        assertTrue(motion.bands.all { it == 0f })
    }

    @Test
    fun barsStayOnTheScreen() {
        val bars = visualizerBarBounds(FloatArray(VISUALIZER_BANDS) { it / 23f }, 1080f, 2400f)
        assertTrue(bars.all { it.left >= 0f && it.left + it.width <= 1080f && it.top + it.height <= 2400f })
        assertTrue(bars.last().height > bars.first().height)
    }

    @Test
    fun visualizerAndSoundAlwaysAgree() {
        val bars = WallpaperPreset().withVisualizer(WallpaperVisualizer.BARS)
        assertTrue(bars.soundReactive)
        assertEquals(WallpaperVisualizer.BARS, bars.activeVisualizer)
        assertEquals(WallpaperVisualizer.OFF, bars.copy(batterySaver = true).activeVisualizer)
        assertEquals(WallpaperVisualizer.OFF, bars.withSoundReactive(false).visualizer)
    }

    @Test
    fun showingDetailsAddsTheMissingTextOnce() {
        val shown = WallpaperPreset().withMetadataShown(true)
        assertTrue(shown.showMetadata && shown.elements.any { it is WallpaperElement.Title })
        assertEquals(shown.elements, shown.withMetadataShown(false).withMetadataShown(true).elements)
        assertFalse(shown.withMetadataShown(false).showMetadata)
    }

    @Test
    fun duotoneMapsBlackAndWhiteToItsTwoColours() {
        val matrix = ArtworkFilter.Duotone(shadowColorArgb = 0xFF112244, highlightColorArgb = 0xFFFFAA55).colorMatrix()!!
        fun red(level: Float) = matrix[0] * level + matrix[1] * level + matrix[2] * level + matrix[4]
        assertEquals(0x11, red(0f).roundToInt())
        assertEquals(0xFF, red(255f).roundToInt())
    }

    @Test
    fun blurSpreadsAnEdgeAndKeepsFlatColour() {
        val flat = IntArray(64) { 0xFF336699.toInt() }
        softBlur(flat, 8, 8, 2)
        assertTrue(flat.all { it == 0xFF336699.toInt() })
        val edge = IntArray(32) { if (it % 32 < 16) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        softBlur(edge, 32, 1, 3)
        assertTrue((edge[15] and 0xFF) in 60..195)
        assertTrue((0 until 31).all { (edge[it] and 0xFF) <= (edge[it + 1] and 0xFF) })
    }
}
