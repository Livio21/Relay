package dev.relay.music

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dev.relay.music.settings.AccentChoice
import dev.relay.music.settings.Appearance
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.applyAppearance
import dev.relay.music.ui.contrast
import dev.relay.music.ui.readableOn
import dev.relay.music.ui.strongestColor
import dev.relay.music.wallpaper.CoverSample
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccentTest {
    @AfterTest
    fun reset() {
        RelayPresentation.coverColor = null
        applyAppearance(Appearance())
    }

    @Test
    fun aColourIsMovedOnlyAsFarAsReadingNeeds() {
        val black = listOf(Color.Black)
        assertEquals(Color.Yellow, Color.Yellow.readableOn(black))
        listOf(Color(0xFF101040), Color.Black, Color(0xFF7A1020)).forEach {
            assertTrue(contrast(it.readableOn(black), Color.Black) >= 4.5f)
            assertTrue(contrast(it.readableOn(listOf(Color.White)), Color.White) >= 4.5f)
        }
    }

    @Test
    fun aSmallBrightAreaWinsOverADullCoverAndGreyCoversHaveNone() {
        val dull = Color(0xFF4A5A4A)
        val red = Color(0xFFE02020)
        fun cover(redPixels: Int, rest: Color) =
            CoverSample(10, 10, IntArray(100) { (if (it < redPixels) red else rest).toArgb() })

        assertEquals(red.toArgb(), cover(10, dull).strongestColor()?.toArgb())
        // Two stray pixels are not the cover's colour.
        assertNull(cover(2, Color.Gray).strongestColor())
        assertNull(cover(0, Color.White).strongestColor())
    }

    @Test
    fun theThemeColourStaysUntilAnotherIsPickedOrFound() {
        val theme = RelayColors.Signal
        applyAppearance(Appearance(accent = AccentChoice.COVER))
        assertEquals(theme, RelayColors.Signal)

        applyAppearance(Appearance(accent = AccentChoice.GREEN))
        assertEquals(Color(0xFF58C284), RelayColors.Signal)

        applyAppearance(Appearance())
        assertEquals(theme, RelayColors.Signal)
    }
}
