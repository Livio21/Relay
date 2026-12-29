package dev.relay.music

import dev.relay.music.settings.Appearance
import dev.relay.music.settings.decodeAppearance
import dev.relay.music.settings.encodeAppearance
import dev.relay.music.wallpaper.WallpaperAudioFrame
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BeatEffectsTest {
    /** The times at which [bass] gives a beat, asked 40 times a second for four seconds. */
    private fun beats(bass: (Long) -> Float): List<Long> {
        val finder = BeatFinder()
        return (0L..4_000L step 25).filter { finder.beat(bass(it), it) > 0f }
    }

    /** A drum that dies away, [everyMs] apart. */
    private fun drum(everyMs: Long, quiet: Float = 0.3f, loud: Float = 0.8f) = { at: Long ->
        quiet + (loud - quiet) * (1f - (at % everyMs) / 200f).coerceAtLeast(0f)
    }

    @Test
    fun everyDrumIsFoundOnceAndWhenItStarts() {
        val found = beats { drum(500)(it + 250) }
        assertEquals(8, found.size, "$found")
        assertTrue(found.all { (it + 250) % 500 <= 25 }, "$found")
    }

    @Test
    fun nothingTapsInSilenceOrOnAHeldNoteOrAQuietOne() {
        assertEquals(emptyList(), beats { 0f })
        assertTrue(beats { if (it < 500) 0f else 0.8f }.size <= 1)
        assertEquals(emptyList(), beats(drum(500, quiet = 0f, loud = 0.2f)))
    }

    @Test
    fun quickDrumsNeverBecomeABuzz() {
        val found = beats(drum(75))
        assertTrue(found.zipWithNext().all { (a, b) -> b - a >= 250 }, "$found")
    }

    @Test
    fun louderBeatsAreStronger() {
        fun strength(loud: Float) = BeatFinder().run { beat(0.3f, 0); beat(loud, 25) }
        assertTrue(strength(0.45f) in 0.01f..strength(0.65f))
        assertEquals(1f, strength(0.95f))
    }

    @Test
    fun theLightNeverFlashesWhateverTheMusicAsks() {
        for (everyMs in listOf(25L, 100L, 160L, 250L)) {
            var light = 1f
            val seen = (0L..4_000L step 25).map { at ->
                light = nextLight(light, if (at / everyMs % 2 == 0L) 0f else 1f, 25)
                light
            }
            assertTrue(seen.zipWithNext().all { (a, b) -> abs(a - b) <= 0.0251f })
            // Three or more flashes a second only move a small part of the light there is.
            if (everyMs <= 160) assertTrue(seen.drop(40).let { it.max() - it.min() } < 0.22f, "$everyMs")
        }
        // A long pause between two pictures is no reason to jump.
        assertTrue(1f - nextLight(1f, 0f, 60_000) <= 0.11f)
    }

    @Test
    fun aPhoneIsFlatOnlyAfterLyingStillForAMoment() {
        val phone = FlatPhone()
        assertFalse(phone.isFlat(0.7f, 0.0))
        assertFalse(phone.isFlat(1f, 0.1))
        assertFalse(phone.isFlat(1f, 0.9))
        assertTrue(phone.isFlat(0.99f, 1.2))
        assertTrue(phone.isFlat(0.98f, 1.3))
        assertFalse(phone.isFlat(0.9f, 1.4))
        assertFalse(phone.isFlat(-1f, 2.0))
        assertTrue(phone.isFlat(-1f, 3.1))
    }

    @Test
    fun onlyLowNotesCount() {
        assertEquals(1f, WallpaperAudioFrame(bands = FloatArray(24) { if (it < 5) 1f else 0f }).bass)
        assertEquals(0f, WallpaperAudioFrame(bands = FloatArray(24) { if (it < 5) 0f else 1f }).bass)
        assertEquals(0f, WallpaperAudioFrame(bands = FloatArray(0)).bass)
    }

    @Test
    fun bothAreOffUntilChosenAndTheChoicesAreKept() {
        val first = decodeAppearance("{}")
        assertEquals(false, first?.beatTaps)
        assertEquals(false, first?.beatLight)
        val chosen = Appearance(beatTaps = true, beatLight = true, beatStrengthPercent = 80)
        assertEquals(chosen, decodeAppearance(encodeAppearance(chosen)))
        assertEquals(100, decodeAppearance("""{"beatStrengthPercent":900}""")?.beatStrengthPercent)
    }
}
