package dev.relay.music

import androidx.compose.ui.geometry.Offset
import dev.relay.music.extension.decodeThemeLayouts
import dev.relay.music.extension.encodeThemeLayouts
import dev.relay.music.player.CUSTOM_LAYOUT
import dev.relay.music.player.CassetteLayout
import dev.relay.music.player.HoldPoint
import dev.relay.music.player.LayoutSide
import dev.relay.music.player.LyricsLayout
import dev.relay.music.player.PlayerPart
import dev.relay.music.player.PressPoint
import dev.relay.music.player.StandardLayout
import dev.relay.music.player.TurnPoint
import dev.relay.music.player.WheelLayout
import dev.relay.music.player.builtInLayouts
import dev.relay.music.player.fit
import dev.relay.music.player.problem
import dev.relay.music.player.roomWithoutPicture
import dev.relay.music.player.turnedDegrees
import dev.relay.music.playback.PlaybackState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerLayoutTest {
    @Test
    fun relaysOwnLayoutsAreComplete() {
        (builtInLayouts + LyricsLayout).forEach { assertNull(it.problem(), it.name) }
    }

    @Test
    fun everyPartStaysOnTheScreen() {
        val upright = listOf(360f to 520f, 390f to 700f, 412f to 780f, 430f to 860f, 540f to 700f)
        val sideways = listOf(640f to 336f, 800f to 336f, 915f to 388f, 1_280f to 780f)
        (builtInLayouts + LyricsLayout).forEach { layout ->
            upright.forEach { (w, h) -> layout.portrait.staysIn(w, h, layout.name) }
            sideways.forEach { (w, h) -> layout.landscape.staysIn(w, h, layout.name) }
        }
    }

    @Test
    fun theStandardCoverIsAsWideAsTheScreen() {
        listOf(360f to 520f, 390f to 700f, 412f to 780f, 430f to 860f).forEach { (width, height) ->
            val cover = StandardLayout.portrait.parts.indexOfFirst { it.part == PlayerPart.COVER }
            val place = StandardLayout.portrait.fit(width, height).places[cover]
            assertEquals(0f, place.x, 0.5f)
            assertEquals(width, place.width, 0.5f, "$width x $height")
            assertTrue(place.height <= width + 0.5f)
        }
    }

    @Test
    fun theNamesMoveOverOnlyForAPictureOnTheirLeft() {
        fun room(side: LayoutSide, part: PlayerPart) = side.roomWithoutPicture(side.parts.first { it.part == part })
        val upright = StandardLayout.portrait
        val names = upright.parts.first { it.part == PlayerPart.ARTIST }
        assertEquals(upright.parts.first { it.part == PlayerPart.TITLE }.x, names.x - room(upright, PlayerPart.ARTIST))
        assertEquals(room(upright, PlayerPart.ARTIST), room(upright, PlayerPart.ALBUM))
        assertEquals(0, room(upright, PlayerPart.TITLE))
        assertEquals(0, room(StandardLayout.landscape, PlayerPart.ARTIST))
    }

    private fun LayoutSide.staysIn(width: Float, height: Float, name: String) {
        val fit = fit(width, height)
        parts.zip(fit.places).forEach { (item, place) ->
            val on = "$name ${item.part} at $width x $height: $place"
            assertTrue(place.x >= -0.5f && place.y >= -0.5f, on)
            assertTrue(place.x + place.width <= width + 0.5f && place.y + place.height <= height + 0.5f, on)
        }
        // Nothing may slide under a control when the screen is short.
        parts.indices.forEach { a ->
            parts.indices.filter { it > a }.forEach { b ->
                if (parts[a].part.controls && parts[b].part.controls && PlayerPart.WHEEL !in setOf(parts[a].part, parts[b].part)) {
                    val (one, other) = fit.places[a] to fit.places[b]
                    val apart = one.x + one.width <= other.x + 0.5f || other.x + other.width <= one.x + 0.5f ||
                        one.y + one.height <= other.y + 0.5f || other.y + other.height <= one.y + 0.5f
                    assertTrue(apart, "$name ${parts[a].part} and ${parts[b].part} at $width x $height")
                }
            }
        }
    }

    @Test
    fun aLayoutThatLosesAFunctionIsRefused() {
        fun without(point: PressPoint) = WheelLayout.copy(
            portrait = WheelLayout.portrait.copy(parts = WheelLayout.portrait.parts.filterNot { point in it.press && it.part == PlayerPart.BUTTON }),
        )
        assertNotNull(without(PressPoint.OPTIONS).problem())
        val small = StandardLayout.portrait.parts.map { if (it.part == PlayerPart.BUTTON) it.copy(width = 40) else it }
        assertNotNull(StandardLayout.copy(portrait = StandardLayout.portrait.copy(parts = small)).problem())
        val piled = CassetteLayout.landscape.parts.map { if (it.part == PlayerPart.KEY) it.copy(x = 26) else it }
        assertNotNull(CassetteLayout.copy(landscape = CassetteLayout.landscape.copy(parts = piled)).problem())
    }

    @Test
    fun aThemeFileCarriesALayoutByNameOrPartByPart() {
        builtInLayouts.forEach { assertEquals(it, decodeThemeLayouts(encodeThemeLayouts(it))) }
        val own = CassetteLayout.copy(name = CUSTOM_LAYOUT)
        assertEquals(own, decodeThemeLayouts(encodeThemeLayouts(own)))
    }

    @Test
    fun aBrokenLayoutMeansTheStandardOne() {
        val broken = encodeThemeLayouts(CassetteLayout.copy(name = CUSTOM_LAYOUT))
        listOf(
            "", "[]", """{"player":"SOMETHING"}""", """{"player":{}}""", """{"library":"WHEEL"}""",
            broken.replaceFirst("\"PLAY\"", "\"DELETE_ALL\""),
            broken.replaceFirst("\"x\":", "\"script\":1,\"x\":"),
            broken.replaceFirst("\"width\":", "\"width\":99999"),
        ).forEach { assertEquals(StandardLayout, decodeThemeLayouts(it), it.take(60)) }
    }

    @Test
    fun turningAndWindingCountOnFromTheirOwnStart() {
        val seeks = mutableListOf<Long>()
        val steps = mutableListOf<Int>()
        val player = PlayerFunctions(
            playback = PlaybackState(positionMs = 10_000, durationMs = 20_000),
            presses = emptyMap(),
            onSeekTo = seeks::add,
            volume = 50,
            onVolumeStep = steps::add,
        )
        val move = PlayerFunctions.Move { player }
        move.begin()
        move.turn(TurnPoint.POSITION, 1)
        move.turn(TurnPoint.POSITION, 2)
        move.wind(HoldPoint.WIND_BACK)
        assertEquals(listOf(11_000L, 13_000L, 10_000L), seeks)
        move.turn(TurnPoint.VOLUME, -2)
        player.turnTo(TurnPoint.VOLUME, 0.8f)
        assertEquals(listOf(-2, 30), steps)
        assertEquals("50%", player.reading(TurnPoint.VOLUME))
    }

    @Test
    fun aTurnPastTheLeftSideKeepsItsDirection() {
        assertEquals(90f, turnedDegrees(Offset(1f, 0f), Offset(0f, 1f)), 0.01f)
        assertEquals(20f, turnedDegrees(Offset(-10f, 1.763f), Offset(-10f, -1.763f)), 0.1f)
    }
}
