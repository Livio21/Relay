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
import dev.relay.music.settings.CoverTurn
import dev.relay.music.settings.LandscapeChoice
import dev.relay.music.settings.LibraryDensity
import dev.relay.music.settings.LyricsSize
import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.settings.OWN_PICTURE_PACK
import dev.relay.music.settings.TintStrength
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.settings.SeekColour
import dev.relay.music.settings.SeekStyle
import dev.relay.music.settings.SeekThickness
import dev.relay.music.settings.WheelStep
import dev.relay.music.settings.WidgetColour
import dev.relay.music.ui.RelayPresentation
import dev.relay.music.ui.applyAppearance
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.skia.Surface
import org.jetbrains.skia.Image

/** The appearance settings: what a press changes, and that the preview follows it. */
class AppearanceScreenTest : AppScreens() {
    private var appearance by mutableStateOf(Appearance())
    private val page = RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.APPEARANCE)

    private fun open(start: Appearance, name: String, width: Int = 780, height: Int = 1688, onPickPicture: (() -> Unit)? = null, at: RelayDestination = page, interact: ImageComposeScene.() -> Unit = {}) {
        val actions = sampleActions().copy(onAppearanceChange = { appearance = it }, onPickOwnPicture = onPickPicture)
        appearance = start
        applyAppearance(start)
        screenshot("appearance-$name.png", width, height, interact) {
            val shown = appearance
            SideEffect { applyAppearance(shown) }
            RelayAppContent(state(appearance = shown), actions, initialDestination = at)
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
        press(70f, 1652f) { copy(seekStyle = SeekStyle.FLAT) }
        press(430f, 1868f) { copy(seekThickness = SeekThickness.THICK) }
        press(622f, 2028f) { copy(seekColour = SeekColour.WHITE) }
        press(434f, 2188f) { copy(widgetColour = WidgetColour.BLACK) }
        // Only a layout with a wheel has steps to set.
        press(200f, 2603f) { this }
        press(504f, 2347f) { copy(playerLayout = PlayerLayoutChoice.WHEEL) }
        press(200f, 2603f) { copy(wheelStep = WheelStep.TWO) }
        press(120f, 2443f) { copy(playerLayout = PlayerLayoutChoice.CASSETTE) }
        press(147f, 1396f) { copy(accent = AccentChoice.COVER) }
        press(315f, 2763f) { copy(landscape = LandscapeChoice.COVER_FLOW) }
        press(447f, 3083f) { copy(lyricsSize = LyricsSize.LARGE) }
        press(199f, 3243f) { copy(artistPicture = false) }
        // Without a visualiser there is nothing to place.
        press(480f, 3693f) { this }
        press(230f, 3532f) { copy(visualizer = VisualizerChoice.FLOW) }
        press(480f, 3693f) { copy(visualizerFills = true) }
        press(62f, 3804f) { copy(titleVisualizer = true) }
        press(258f, 3934f) { copy(reducedMotion = true) }
        press(496f, 4113f) { copy(libraryView = LibraryDensity.LIST) }
        press(423f, 981f) { copy(background = BackgroundChoice.STILL) }
        // The strength does nothing over a still background, so it can't be pressed.
        press(50f, 1141f) { this }
        press(740f, 2921f) { copy(textSizePercent = 125) }
        // Nothing in the preview can be pressed.
        press(400f, 620f) { this }
    }

    @Test
    fun theCoverPageKeepsEveryPressAndTheCoverShowsIt() {
        val cover = page.copy(settingsSubmenu = SettingsSubmenu.COVER)
        val album = checkNotNull(coveredTracks().first().albumKey())
        open(Appearance(albumMaterials = mapOf(album to CoverMaterial.METAL.number)), "cover", height = 2_600, at = cover) {
            settle().close()
            fun press(x: Float, y: Float, moves: Boolean = true, expected: Appearance.() -> Appearance) {
                val before = appearance
                tap(x, y)
                settle(500).close()
                val moving = settle(100)
                val still = settle(5_000)
                write(still, "appearance-cover-press-${++presses}.png")
                assertEquals(before.expected(), appearance)
                assertEquals(moves, difference(theCover(moving), theCover(still)) > 1f, "The cover moves by itself after a change")
            }
            press(65f, 1110f) { copy(coverMaterial = CoverMaterial.FOIL) }
            press(745f, 1365f) { copy(coverShinePercent = 150) }
            press(745f, 1685f) { copy(coverTouch = CoverTurn(degrees = 20)) }
            press(36f, 1845f) { copy(coverTouch = CoverTurn(degrees = 20, speed = 0)) }
            press(200f, 1527f, moves = false) { copy(coverTouch = coverTouch.copy(on = false)) }
            // Nothing to set while it is off.
            press(200f, 1685f, moves = false) { this }
            // Opening the album shows it with its own material.
            press(170f, 2007f, moves = false) { this }
            press(80f, 2262f, moves = false) { copy(albumMaterials = mapOf(album to CoverMaterial.CD_CASE.number)) }
        }
        open(Appearance(coverTouch = CoverTurn(on = false)), "cover-sideways", 1600, 720, at = cover)
    }

    /** Only the cover: the song title below it scrolls all the time. */
    private fun theCover(screen: Image): Image = Surface.makeRasterN32Premul(500, 500).run {
        canvas.drawImage(screen, -140f, -390f)
        makeImageSnapshot()
    }

    @Test
    fun theAlbumOnNowPlayingGetsItsOwnMaterial() {
        val album = checkNotNull(coveredTracks().first().albumKey())
        val playing = RelayDestination(NOW_PLAYING_VIEW)
        open(Appearance(), "cover-sheet", at = playing.copy(playerSheet = PlayerSheet.COVER))
        open(Appearance(), "cover-material", at = playing.copy(playerSheet = PlayerSheet.COVER_MATERIAL)) {
            settle().close()
            write(settle(), "appearance-cover-material-open.png")
            tap(200f, 1300f)
            settle().close()
        }
        assertEquals(setOf(album), appearance.albumMaterials.keys)
    }

    @Test
    fun resetGoesBackToTheThemeAndKeepsThePicture() {
        val name = "0123456789abcdef01234567.jpg"
        val changed = Appearance(BackgroundChoice.STILL, name, TintStrength.LIGHT, AccentChoice.PINK, artistPicture = false, reducedMotion = true, albumMaterials = mapOf("album" to 3))
        open(changed, "reset", height = TALL) { tap(184f, 4239f) }
        assertEquals(Appearance(picture = name, albumMaterials = mapOf("album" to 3)), appearance)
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
        const val TALL = 4_552
    }
}
