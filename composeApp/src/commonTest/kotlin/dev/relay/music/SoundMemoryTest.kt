package dev.relay.music

import dev.relay.music.playback.SoundMemory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SoundMemoryTest {
    private fun SoundMemory.fill(fromMs: Long, ms: Int, rate: Int = 44_100, value: (Double) -> Int) {
        val chunk = 1_024
        var frame = 0
        while (frame < rate.toLong() * ms / 1_000) {
            val start = frame
            add(fromMs * 1_000 + start * 1_000_000L / rate, chunk, 2, rate) { at, _ -> value((start + at) / rate.toDouble()) }
            frame += chunk
        }
    }

    @Test
    fun keepsWhatWasPlayedAtItsTime() {
        val memory = SoundMemory(seconds = 4)
        memory.fill(0, 10_000) { (it * 1_000).toInt() }
        assertEquals(9_000.0, memory.at(9_000_000, 0).toDouble(), 3.0)
        assertFalse(memory.holds(5_000_000), "Only the last four seconds are kept")
    }

    @Test
    fun aJumpBackReplacesWhatFollowedAndAJumpAwayStartsAfresh() {
        val memory = SoundMemory()
        memory.fill(0, 5_000) { 100 }
        memory.fill(3_000, 1_000) { 200 }
        assertEquals(100, memory.at(2_900_000, 0))
        assertEquals(200, memory.at(3_500_000, 0))
        assertFalse(memory.holds(4_500_000))
        memory.fill(60_000, 1_000) { 300 }
        assertFalse(memory.holds(3_500_000))
        assertEquals(300, memory.at(60_500_000, 1))
    }

    @Test
    fun aToneLightsItsOwnBand() {
        val memory = SoundMemory()
        memory.fill(0, 1_000) { (sin(it * 2 * PI * 440) * 20_000).toInt() }
        val low = memory.frameAt(500_000)
        memory.fill(5_000, 1_000) { (sin(it * 2 * PI * 5_000) * 20_000).toInt() }
        val high = memory.frameAt(5_500_000)
        fun loudest(bands: FloatArray) = bands.indices.maxBy { bands[it] }
        assertTrue(low.bands.max() > 0.5f && low.wave.any { abs(it) > 0.3f })
        assertTrue(loudest(low.bands) in 6..13 && loudest(high.bands) > loudest(low.bands) + 4)
        assertTrue(memory.frameAt(90_000_000).bands.all { it == 0f })
    }
}
