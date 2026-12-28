package dev.relay.music

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import dev.relay.music.settings.AccentChoice
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.BackgroundChoice
import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.CoverShine
import dev.relay.music.settings.CoverTilt
import dev.relay.music.settings.LandscapeChoice
import dev.relay.music.settings.LibraryDensity
import dev.relay.music.settings.LyricsSize
import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.settings.OWN_PICTURE_PACK
import dev.relay.music.settings.TintStrength
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.settings.WheelStep
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.applyAppearance
import kotlin.test.Test
import kotlin.test.assertEquals

/** The appearance settings: what a press changes, and that the preview follows it. */
class AppearanceScreenTest : AppScreens() {
    private var appearance by mutableStateOf(Appearance())
    private val page = RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.APPEARANCE)

    private fun open(start: Appearance, name: String, width: Int = 780, height: Int = 1688, onPickPicture: (() -> Unit)? = null, interact: ImageComposeScene.() -> Unit = {}) {
        val actions = sampleActions().copy(onAppearanceChange = { appearance = it }, onPickOwnPicture = onPickPicture)
        appearance = start
        applyAppearance(start)
        screenshot("appearance-$name.png", width, height, interact) {
            val shown = appearance
            SideEffect { applyAppearance(shown) }
            RelayAppContent(state(appearance = shown), actions, initialDestination = page)
        }
    }

    @Test
    fun theSettingsUprightAndSideways() {
        open(Appearance(), "start")
        open(Appearance(background = BackgroundChoice.STILL, accent = AccentChoice.PINK), "still")
        open(Appearance(accent = AccentChoice.COVER), "sideways", 1600, 720)
    }

    /** Presses one choice of every setting on a screen tall enough to show them all. */
    @Test
    fun everyPressIsKeptAndShown() = open(Appearance(), "all", height = TALL) {
        fun press(x: Float, y: Float, expected: Appearance.() -> Appearance) {
            val before = appearance
            tap(x, y)
            write(settle(), "appearance-press-${++presses}.png")
            assertEquals(before.expected(), appearance)
        }
        press(375f, 1141f) { copy(tintStrength = TintStrength.STRONG) }
        // Only a layout with a wheel has steps to set.
        press(200f, 1813f) { this }
        press(504f, 1557f) { copy(playerLayout = PlayerLayoutChoice.WHEEL) }
        press(200f, 1813f) { copy(wheelStep = WheelStep.TWO) }
        press(120f, 1653f) { copy(playerLayout = PlayerLayoutChoice.CASSETTE) }
        press(147f, 1396f) { copy(accent = AccentChoice.COVER) }
        press(315f, 1973f) { copy(landscape = LandscapeChoice.COVER_FLOW) }
        press(447f, 2293f) { copy(lyricsSize = LyricsSize.LARGE) }
        press(199f, 2453f) { copy(artistPicture = false) }
        press(60f, 2709f) { copy(coverMaterial = CoverMaterial.FOIL) }
        press(420f, 2965f) { copy(coverShine = CoverShine.STRONG) }
        press(60f, 3125f) { copy(coverTilt = CoverTilt.OFF) }
        press(85f, 2613f) { copy(coverMaterial = CoverMaterial.NONE) }
        // Nothing shines without a material.
        press(70f, 2965f) { this }
        // Without a visualiser there is nothing to place.
        press(480f, 3444f) { this }
        press(230f, 3284f) { copy(visualizer = VisualizerChoice.FLOW) }
        press(480f, 3444f) { copy(visualizerFills = true) }
        press(62f, 3604f) { copy(titleVisualizer = true) }
        press(258f, 3764f) { copy(reducedMotion = true) }
        press(496f, 3924f) { copy(libraryView = LibraryDensity.LIST) }
        press(423f, 981f) { copy(background = BackgroundChoice.STILL) }
        // The strength does nothing over a still background, so it can't be pressed.
        press(50f, 1141f) { this }
        press(740f, 2131f) { copy(textSizePercent = 125) }
        // Nothing in the preview can be pressed.
        press(400f, 620f) { this }
    }

    @Test
    fun resetGoesBackToTheThemeAndKeepsThePicture() {
        val name = "0123456789abcdef01234567.jpg"
        val changed = Appearance(BackgroundChoice.STILL, name, TintStrength.LIGHT, AccentChoice.PINK, artistPicture = false, reducedMotion = true)
        open(changed, "reset", height = TALL) { tap(184f, 4047f) }
        assertEquals(Appearance(picture = name), appearance)
    }

    @Test
    fun anOwnPictureIsPickedOnceAndFallsBackWhenItIsGone() {
        val name = "0123456789abcdef01234567.jpg"
        var picks = 0
        val theme = RelayPresentation.assetResolver
        try {
            open(Appearance(), "picture-first", onPickPicture = { picks++ }) { tap(560f, 981f) }
            assertEquals(1, picks)
            // Nothing changes until a picture has been picked.
            assertEquals(Appearance(), appearance)

            RelayPresentation.assetResolver = { pack, picture ->
                "file://${sampleCover("Field Notes").absolutePath}".takeIf { pack == OWN_PICTURE_PACK && picture == name }
            }
            open(Appearance(picture = name), "picture", onPickPicture = { picks++ }) { tap(560f, 981f) }
            assertEquals(1, picks)
            assertEquals(Appearance(BackgroundChoice.PICTURE, name), appearance)
        } finally {
            RelayPresentation.assetResolver = theme
        }
    }

    private var presses = 0

    private companion object {
        const val TALL = 4_272
    }
}
