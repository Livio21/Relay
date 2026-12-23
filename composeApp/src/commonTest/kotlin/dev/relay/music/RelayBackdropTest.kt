package dev.relay.music

import dev.relay.music.extension.ThemeBackground
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.BackgroundChoice
import dev.relay.music.settings.TintStrength
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.TintPlace
import dev.relay.music.ui.applyAppearance
import dev.relay.music.ui.applyThemePack
import dev.relay.music.ui.tintOpacity
import dev.relay.music.wallpaper.CoverSample
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RelayBackdropTest {
    @AfterTest
    fun reset() {
        applyThemePack(null)
        applyAppearance(Appearance())
    }

    @Test
    fun textStaysReadableOverAnyCoverAtEveryStrength() {
        applyThemePack(null)
        val covers = listOf(
            Color.White to plain(Color.White),
            Color.Black to plain(Color.Black),
            // Dark on average, but white where the text may be.
            Color.White to CoverSample(4, 4, IntArray(16) { if (it < 4) WHITE else BLACK }),
        )
        covers.forEach { (brightest, sample) ->
            TintPlace.entries.forEach { place ->
                TintStrength.entries.forEach { choice ->
                    val behind = lerp(RelayColors.Ink, brightest, tintOpacity(place.strength(choice), sample, 5f))
                    assertTrue(contrast(RelayColors.Paper, behind) >= 4.5f)
                    assertTrue(contrast(RelayColors.Muted, behind) >= 4.5f)
                    assertTrue(contrast(RelayColors.Signal, behind) >= 3f, "$place $choice")
                }
            }
        }
    }

    @Test
    fun lightThemesHoldBackDarkCoversInstead() {
        val black = tintOpacity(TintPlace.LYRICS.strength(TintStrength.STRONG), plain(Color.Black), 240f)
        val white = tintOpacity(TintPlace.LYRICS.strength(TintStrength.STRONG), plain(Color.White), 240f)
        assertTrue(black < white)
    }

    @Test
    fun ordinaryCoversKeepTheAgreedStrength() {
        val opacity = tintOpacity(TintPlace.LIBRARY.strength(TintStrength.SOFT), plain(Color(0xFF805040)), 5f)
        assertEquals(0.30f * 0.8f, opacity, 0.001f)
    }

    @Test
    fun theBackgroundSettingWinsOverTheTheme() {
        applyThemePack(null)
        assertEquals(ThemeBackground.ARTWORK_BLEED, RelayPresentation.shownBackground)
        applyAppearance(Appearance(background = BackgroundChoice.STILL))
        assertEquals(ThemeBackground.NONE, RelayPresentation.shownBackground)

        RelayPresentation.background = ThemeBackground.ASSET
        assertEquals(ThemeBackground.ASSET, RelayPresentation.shownBackground)
        applyAppearance(Appearance(background = BackgroundChoice.ALBUM))
        assertEquals(ThemeBackground.ARTWORK_BLEED, RelayPresentation.shownBackground)
    }

    private fun plain(color: Color) = CoverSample(2, 2, IntArray(4) { if (color == Color.White) WHITE else if (color == Color.Black) BLACK else 0xFF805040.toInt() })

    private fun contrast(text: Color, behind: Color): Float {
        val a = text.luminance() + 0.05f
        val b = behind.luminance() + 0.05f
        return maxOf(a, b) / minOf(a, b)
    }

    private companion object {
        const val WHITE = -1
        const val BLACK = -0x1000000
    }
}
