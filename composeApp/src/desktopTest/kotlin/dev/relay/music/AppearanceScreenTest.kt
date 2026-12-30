package dev.relay.music

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import dev.relay.music.settings.FontChoice
import dev.relay.music.settings.TextWeight
import dev.relay.music.settings.TitleCase
import dev.relay.music.settings.AccentChoice
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.BackgroundChoice
import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.CoverTurn
import dev.relay.music.settings.DepthSource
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

    private fun open(start: Appearance, name: String, width: Int = 780, height: Int = 1688, onPickPicture: (() -> Unit)? = null, at: RelayDestination = page, addOn: DepthAddOnState? = null, asked: MutableList<String> = mutableListOf(), interact: ImageComposeScene.() -> Unit = {}) {
        val actions = sampleActions().copy(onAppearanceChange = { appearance = it }, onPickOwnPicture = onPickPicture,
            onGetDepthAddOn = { asked += "get" }, onRemoveDepthAddOn = { asked += "remove" })
        appearance = start
        applyAppearance(start)
        screenshot("appearance-$name.png", width, height, interact) {
            val shown = appearance
            SideEffect { applyAppearance(shown) }
            RelayAppContent(state(appearance = shown).copy(depthAddOn = addOn), actions, initialDestination = at)
        }
    }

    @Test
    fun theSettingsUprightAndSideways() {
        open(Appearance(), "start")
        open(Appearance(background = BackgroundChoice.STILL, accent = AccentChoice.PINK), "still")
        open(Appearance(accent = AccentChoice.COVER), "sideways", 1600, 720)
    }

    /** Presses choices on one of the appearance pages, on a screen tall enough to show all of it. */
    private fun pressing(submenu: SettingsSubmenu, act: ((Float, Float, Appearance.() -> Appearance) -> Unit) -> Unit) =
        open(Appearance(), "all-${submenu.name.lowercase()}", height = TALL, at = page.copy(settingsSubmenu = submenu)) {
            act { x, y, expected ->
                val before = appearance
                tap(x, y)
                write(settle(), "appearance-press-${submenu.name.lowercase()}-${++presses}.png")
                assertEquals(before.expected(), appearance)
            }
        }

    @Test
    fun everyColourIsKeptAndShown() = pressing(SettingsSubmenu.COLOURS) { press ->
        press(376f, 1140f) { copy(tintStrength = TintStrength.STRONG) }
        press(146f, 1396f) { copy(accent = AccentChoice.COVER) }
        press(434f, 1556f) { copy(widgetColour = WidgetColour.BLACK) }
        // Nothing in the preview can be pressed.
        press(400f, 620f) { this }
        press(422f, 980f) { copy(background = BackgroundChoice.STILL) }
        // The strength does nothing over a still background, so the accent colours move up into its place.
        press(130f * 2, 1140f) { copy(accent = AccentChoice.BLUE) }
    }

    @Test
    fun everyPlayerChoiceIsKeptAndShown() = pressing(SettingsSubmenu.PLAYER) { press ->
        // Only a layout with a wheel has steps to set.
        press(504f, 980f) { copy(playerLayout = PlayerLayoutChoice.WHEEL) }
        press(200f, 1236f) { copy(wheelStep = WheelStep.TWO) }
        press(314f, 1396f) { copy(landscape = LandscapeChoice.COVER_FLOW) }
        press(704f, 1508f) { copy(artistPicture = false) }
        press(70f, 1782f) { copy(seekStyle = SeekStyle.FLAT) }
        press(430f, 1998f) { copy(seekThickness = SeekThickness.THICK) }
        press(622f, 2158f) { copy(seekColour = SeekColour.WHITE) }
        press(120f, 1076f) { copy(playerLayout = PlayerLayoutChoice.CASSETTE) }
        press(120f, 1236f) { copy(landscape = LandscapeChoice.PLAYER) }
    }

    @Test
    fun everyLightChoiceIsKeptAndShown() = pressing(SettingsSubmenu.LIGHT) { press ->
        // Where it shows can only be set once there is a visualiser.
        press(216f, 980f) { copy(visualizer = VisualizerChoice.FLOW) }
        press(475f, 1333f) { copy(visualizerFills = true) }
        press(700f, 1443f) { copy(titleVisualizer = true) }
    }

    @Test
    fun theFontsOnTheirPages() {
        FontChoice.entries.forEach { open(Appearance(font = it, textWeight = TextWeight.BOLDER, titleCase = TitleCase.SMALL), "font-${it.name.lowercase()}", height = TALL, at = page.copy(settingsSubmenu = SettingsSubmenu.PAGES)) }
    }

    @Test
    fun everyPageChoiceIsKeptAndShown() = pressing(SettingsSubmenu.PAGES) { press ->
        press(496f, 980f) { copy(libraryView = LibraryDensity.LIST) }
        press(446f, 1812f) { copy(lyricsSize = LyricsSize.LARGE) }
        press(496f, 1972f) { copy(titleCase = TitleCase.SMALL) }
        press(704f, 2084f) { copy(reducedMotion = true) }
        press(508f, 1140f) { copy(font = FontChoice.GROTESK) }
        press(480f, 1500f) { copy(textWeight = TextWeight.BOLDER) }
        press(740f, 1662f) { copy(textSizePercent = 125) }
    }

    @Test
    fun theCoverPageKeepsEveryPressAndTheCoverShowsIt() {
        val cover = page.copy(settingsSubmenu = SettingsSubmenu.COVER)
        val album = checkNotNull(coveredTracks().first().albumKey())
        open(Appearance(albumMaterials = mapOf(album to CoverMaterial.METAL.number)), "cover", height = 3_400, at = cover) {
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
            press(66f, 1110f) { copy(coverMaterial = CoverMaterial.FOIL) }
            press(745f, 1460f) { copy(coverShinePercent = 150) }
            press(745f, 1620f) { copy(coverWearPercent = 100) }
            press(704f, 1734f) { copy(coverDepth = true) }
            press(745f, 2156f) { copy(coverTouch = CoverTurn(degrees = 20)) }
            press(36f, 2316f) { copy(coverTouch = CoverTurn(degrees = 20, speed = 0)) }
            press(200f, 1980f, moves = false) { copy(coverTouch = coverTouch.copy(on = false)) }
            // Nothing to set while it is off.
            press(200f, 2156f, moves = false) { this }
            // Opening the album shows it with its own material.
            press(170f, 2478f, moves = false) { this }
            press(80f, 2733f, moves = false) { copy(albumMaterials = mapOf(album to CoverMaterial.CD_CASE.number)) }
        }
        open(Appearance(coverTouch = CoverTurn(on = false)), "cover-sideways", 1600, 720, at = cover)
    }

    @Test
    fun theDepthAddOnIsOfferedAndCanBeRemoved() {
        val cover = page.copy(settingsSubmenu = SettingsSubmenu.COVER)
        val asked = mutableListOf<String>()
        fun shows(name: String, addOn: DepthAddOnState?, source: DepthSource = DepthSource.GUESS, act: ImageComposeScene.() -> Unit = {}) =
            open(Appearance(coverDepth = true, depthSource = source), "depth-$name", height = 3_800, at = cover, addOn = addOn, asked = asked, interact = act)
        shows("no-choice", null)
        shows("offered", DepthAddOnState()) {
            tap(512f, 2028f)
            write(settle(), "appearance-depth-chosen.png")
            assertEquals(DepthSource.DEPTH_ANYTHING, appearance.depthSource)
            tap(233f, 2241f)
            settle().close()
        }
        shows("installed", DepthAddOnState(installed = true)) {
            tap(233f, 2153f)
            settle().close()
        }
        assertEquals(listOf("get", "remove"), asked)
        shows("working", DepthAddOnState(installed = true, working = true), DepthSource.DEPTH_ANYTHING)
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
        val changed = Appearance(BackgroundChoice.STILL, name, TintStrength.LIGHT, AccentChoice.PINK, artistPicture = false, reducedMotion = true, albumMaterials = mapOf("album" to 3), albumDepths = mapOf("album" to true))
        open(changed, "reset", height = TALL) { tap(160f, 1566f) }
        assertEquals(Appearance(picture = name, albumMaterials = mapOf("album" to 3), albumDepths = mapOf("album" to true)), appearance)
    }

    @Test
    fun anOwnPictureIsPickedOnceAndFallsBackWhenItIsGone() {
        val name = "0123456789abcdef01234567.jpg"
        var picks = 0
        val theme = RelayPresentation.assetResolver
        try {
            open(Appearance(), "picture-first", onPickPicture = { picks++ }, at = page.copy(settingsSubmenu = SettingsSubmenu.COLOURS)) { tap(630f, 981f) }
            assertEquals(1, picks)
            // Nothing changes until a picture has been picked.
            assertEquals(Appearance(), appearance)

            RelayPresentation.assetResolver = { pack, picture ->
                "file://${sampleCover("Field Notes").absolutePath}".takeIf { pack == OWN_PICTURE_PACK && picture == name }
            }
            open(Appearance(picture = name), "picture", onPickPicture = { picks++ }, at = page.copy(settingsSubmenu = SettingsSubmenu.COLOURS)) { tap(630f, 981f) }
            assertEquals(1, picks)
            assertEquals(Appearance(BackgroundChoice.PICTURE, name), appearance)
        } finally {
            RelayPresentation.assetResolver = theme
        }
    }

    private var presses = 0

    private companion object {
        const val TALL = 3_000
    }
}
