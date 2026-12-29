package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.CoverTurn
import dev.relay.music.settings.PlayerLayoutChoice
import dev.relay.music.ui.COVER_MATERIAL_SHADER
import dev.relay.music.ui.applyAppearance
import dev.relay.music.ui.shaderBrush
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import kotlin.math.abs
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class CoverTiltTest {
    @AfterTest
    fun theme() = applyAppearance(Appearance())

    /** A cover of 400 pixels, 100 from every edge of a blue picture. */
    private fun cover(appearance: Appearance, depth: Boolean = false, interact: ImageComposeScene.() -> Unit) {
        applyAppearance(appearance)
        val scene = ImageComposeScene(600, 600, Density(2f), coroutineContext = SceneThread) {
            Box(Modifier.fillMaxSize().background(Color.Blue).padding(50.dp)) {
                TiltingCover(sampleCover("Low Tide").toURI().toString(), Modifier.fillMaxSize(), whole = true, depth = depth) { onShown ->
                    RelayCover(sampleCover("Low Tide").toURI().toString(), Modifier.fillMaxSize(), whole = true, onShown = onShown)
                }
            }
        }
        try {
            scene.settle().close()
            scene.interact()
        } finally {
            scene.close()
        }
    }

    /** With depth the cover looks the same at rest and different when it is turned, inside the same edges. */
    @Test
    fun depthMovesTheFrontOnlyWhenTheCoverTurns() {
        fun pictures(depth: Boolean): Pair<Image, Image> {
            lateinit var both: Pair<Image, Image>
            cover(Appearance(coverMaterial = CoverMaterial.NONE), depth) {
                val rest = settle()
                touch(PointerEventType.Press, 498f, 300f)
                both = rest to settle().also { write(it, "cover-turned-depth-$depth.png") }
            }
            return both
        }
        val (flat, turned) = pictures(false)
        val (deepFlat, deepTurned) = pictures(true)
        assertEquals(0, differences(flat, deepFlat))
        assertTrue(differences(turned, deepTurned) > 500, "${differences(turned, deepTurned)}")
        assertEquals(turned.edges(300), deepTurned.edges(300))
    }

    private fun differences(one: Image, other: Image): Int {
        fun pixels(image: Image) = Bitmap().also { it.allocN32Pixels(image.width, image.height); image.readPixels(it) }
        val (a, b) = pixels(one) to pixels(other)
        return (0 until one.width * one.height).count { at ->
            val (first, second) = a.getColor(at % one.width, at / one.width) to b.getColor(at % one.width, at / one.width)
            (0..16 step 8).any { kotlin.math.abs((first shr it and 255) - (second shr it and 255)) > 12 }
        }
    }

    /** A long name scrolls by, which would count as a difference between two pictures. */
    private fun shortNames() = coveredTracks().map { it.copy(title = "Slow Return") }

    private fun ImageComposeScene.touch(type: PointerEventType, x: Float, y: Float) =
        sendPointerEvent(type, Offset(x, y), timeMillis = sceneTimeMs, type = PointerType.Touch)

    /** Where the cover begins and ends on the line through [y]. */
    private fun Image.edges(y: Int): Pair<Int, Int> {
        val bitmap = Bitmap().also { it.allocN32Pixels(width, height); readPixels(it) }
        val row = (0 until width).filter { bitmap.getColor(it, y) and 0xFFFFFF != 0x0000FF }
        return row.first() to row.last()
    }

    @Test
    fun theCornerUnderAFingerSinksAndComesBack() = cover(Appearance(coverMaterial = CoverMaterial.NONE)) {
        val flat = settle()
        assertEquals(100 to 499, flat.edges(300), "flat")
        touch(PointerEventType.Press, 498f, 300f)
        val pressed = settle()
        write(pressed, "cover-tilt-right.png")
        val (left, right) = pressed.edges(300)
        // 9 degrees, seen from 1.9 cover widths: the near side grows by about 4 percent, the far one shrinks.
        assertTrue(left in 88..98 && right in 483..494, "$left $right")
        touch(PointerEventType.Release, 498f, 300f)
        assertTrue(difference(flat, settle()) < 0.05f)
        touch(PointerEventType.Press, 300f, 498f)
        val low = settle()
        // The far edge at the bottom is narrower than the near one at the top.
        assertTrue(low.edges(480).let { it.second - it.first } < low.edges(110).let { it.second - it.first })
    }

    @Test
    fun everyMaterialIsDrawnAndMovesItsLight() {
        assertNotNull(shaderBrush(COVER_MATERIAL_SHADER))
        lateinit var bare: Image
        cover(Appearance(coverMaterial = CoverMaterial.NONE)) { bare = settle() }
        CoverMaterial.entries.drop(1).forEach { material ->
            cover(Appearance(coverMaterial = material)) {
                val still = settle()
                write(still, "cover-${material.name.lowercase()}.png")
                assertTrue(difference(bare, still) > 0.5f, "$material can't be seen")
                touch(PointerEventType.Press, 440f, 180f)
                val turned = settle()
                write(turned, "cover-${material.name.lowercase()}-turned.png")
                assertTrue(difference(still, turned) > 1f, "$material doesn't move")
            }
        }
    }

    @Test
    fun nothingTurnsWhenTiltIsOffOrMotionIsReduced() {
        listOf(Appearance(coverTouch = CoverTurn(on = false)), Appearance(reducedMotion = true)).forEach { appearance ->
            cover(appearance) {
                val flat = settle()
                touch(PointerEventType.Press, 480f, 480f)
                assertEquals(0f, abs(difference(flat, settle())))
            }
        }
    }

    @Test
    fun theLayoutsWithALargeCoverHaveTheMaterialOnIt() {
        // Pocket opens on its menu, one step before the cover, and on the cassette the cover is printed on the label.
        for (layout in listOf(PlayerLayoutChoice.STANDARD, PlayerLayoutChoice.WHEEL)) {
            fun player(material: CoverMaterial): Image {
                lateinit var image: Image
                val look = Appearance(playerLayout = layout, coverMaterial = material)
                applyAppearance(look)
                val state = sampleState(shortNames()).run { copy(settings = settings.copy(appearance = look)) }
                screenshot("cover-on-$layout-$material.png", interact = { image = settle() }) {
                    RelayAppContent(state, sampleActions(), initialDestination = RelayDestination(NOW_PLAYING_VIEW))
                }
                return image
            }
            assertTrue(difference(player(CoverMaterial.NONE), player(CoverMaterial.CD_CASE)) > 0.02f, "$layout shows no material")
        }
    }

    /** Opens the player from the small one and goes back again, a frame at a time. */
    @Test
    fun theMaterialTravelsWithTheCoverAndNothingAppearsOnArrival() {
        val look = Appearance(coverMaterial = CoverMaterial.CD_CASE)
        applyAppearance(look)
        var back: (() -> Unit)? = null
        val state = sampleState(shortNames()).run { copy(settings = settings.copy(appearance = look)) }
        screenshot("cover-travelled.png", interact = {
            fun travel(name: String): List<Image> = (0..45).map { at -> frame().also { if (at in listOf(8, 16, 24, 30)) write(it, "cover-$name-$at.png") } }
            fun check(frames: List<Image>, rest: Image) {
                val left = frames.map { difference(it, rest) }
                // The way ends in ever smaller steps, so the last picture on the way is the one at rest.
                val steps = left.zipWithNext { a, b -> abs(a - b) }
                val landing = left.indexOfFirst { it < 0.05f }
                assertTrue(landing > 5, "no way seen: $left")
                assertTrue(steps.drop(landing - 3).all { it < 1f }, "something appears on arrival: $left")
            }
            tap(200f, 1610f)
            val there = travel("goes")
            check(there, settle())
            back!!()
            check(travel("returns"), settle())
        }) {
            RelayAppContent(state, sampleActions().copy(onBackActionChanged = { back = it }), initialDestination = RelayDestination(LIBRARY_VIEW))
        }
    }
}
