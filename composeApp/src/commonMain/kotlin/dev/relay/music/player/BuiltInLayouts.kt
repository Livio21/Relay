package dev.relay.music.player

import dev.relay.music.player.LayoutEdge.BOTTOM
import dev.relay.music.player.PlayerPart.ALBUM
import dev.relay.music.player.PlayerPart.ARTIST
import dev.relay.music.player.PlayerPart.BUTTON
import dev.relay.music.player.PlayerPart.CASSETTE
import dev.relay.music.player.PlayerPart.COVER
import dev.relay.music.player.PlayerPart.HINT
import dev.relay.music.player.PlayerPart.KEY
import dev.relay.music.player.PlayerPart.LABEL
import dev.relay.music.player.PlayerPart.LAGOON
import dev.relay.music.player.PlayerPart.LYRICS
import dev.relay.music.player.PlayerPart.PANEL
import dev.relay.music.player.PlayerPart.PICTURE
import dev.relay.music.player.PlayerPart.POCKET
import dev.relay.music.player.PlayerPart.PROGRESS
import dev.relay.music.player.PlayerPart.READOUT
import dev.relay.music.player.PlayerPart.STRIP
import dev.relay.music.player.PlayerPart.TITLE
import dev.relay.music.player.PlayerPart.TRANSPORT
import dev.relay.music.player.PlayerPart.WHEEL

private val POSITION = listOf(TurnPoint.POSITION)
private val VOLUME = listOf(TurnPoint.VOLUME)
private val EITHER = listOf(TurnPoint.VOLUME, TurnPoint.POSITION)
private val WHEEL_POINTS = listOf(PressPoint.PLAY_PAUSE, PressPoint.PREVIOUS, PressPoint.NEXT)

private fun button(point: PressPoint, x: Int, y: Int, width: Int = 48, height: Int = 48, edge: LayoutEdge = LayoutEdge.TOP) =
    PlacedPart(BUTTON, x, y, width, height, press = listOf(point), edge = edge)

private fun key(point: PressPoint, x: Int, y: Int, width: Int, height: Int, hold: HoldPoint? = null, edge: LayoutEdge = LayoutEdge.TOP) =
    PlacedPart(KEY, x, y, width, height, press = listOf(point), hold = listOfNotNull(hold), edge = edge)

/**
 * Progress, the small buttons close together, and play below them, all within reach of either thumb.
 * The playing screen and the lyrics page share them.
 */
private val STANDARD_CONTROLS = listOf(
    PlacedPart(PROGRESS, 16, 496, 358, 53, turn = POSITION, edge = BOTTOM),
    button(PressPoint.SHUFFLE, 50, 554, 58, 61, edge = BOTTOM),
    button(PressPoint.QUEUE, 108, 554, 58, 61, edge = BOTTOM),
    button(PressPoint.LYRICS, 166, 554, 58, 61, edge = BOTTOM),
    button(PressPoint.OPTIONS, 224, 554, 58, 61, edge = BOTTOM),
    button(PressPoint.REPEAT, 282, 554, 58, 61, edge = BOTTOM),
    PlacedPart(TRANSPORT, 16, 619, 358, 88, press = TRANSPORT_POINTS, edge = BOTTOM),
)

private val STANDARD_LANDSCAPE = LayoutSide(
    800,
    360,
    listOf(
        PlacedPart(COVER, 0, 0, 360, 360, press = listOf(PressPoint.COVERS)),
        button(PressPoint.BACK, 380, 8, 56, 56),
        button(PressPoint.QUEUE, 684, 8, 56, 56),
        button(PressPoint.OPTIONS, 740, 8, 56, 56),
        PlacedPart(TITLE, 392, 94, 284, 48, textSize = 40),
        PlacedPart(ARTIST, 392, 146, 284, 32, textSize = 25),
        PlacedPart(PICTURE, 688, 94, 96, 96),
        PlacedPart(PROGRESS, 392, 220, 392, 50, turn = POSITION),
        button(PressPoint.LYRICS, 380, 280, 80, 64),
        button(PressPoint.PREVIOUS, 464, 280, 80, 64),
        button(PressPoint.PLAY_PAUSE, 548, 280, 80, 64),
        button(PressPoint.NEXT, 632, 280, 80, 64),
        button(PressPoint.COVERS, 716, 280, 80, 64),
    ),
)

val StandardLayout = PlayerLayout(
    name = "STANDARD",
    portrait = LayoutSide(
        390,
        753,
        listOf(
            PlacedPart(COVER, 0, 0, 390, 390, press = listOf(PressPoint.LYRICS), stretch = true),
            PlacedPart(TITLE, 16, 402, 358, 40, textSize = 40),
            PlacedPart(PICTURE, 16, 446, 48, 48),
            PlacedPart(ARTIST, 76, 445, 298, 28, textSize = 25),
            PlacedPart(ALBUM, 76, 478, 298, 12, textSize = 9),
        ) + STANDARD_CONTROLS,
    ),
    landscape = STANDARD_LANDSCAPE,
)

/** The lyrics page keeps the standard controls: the words take the place of the cover and the names. */
internal val LyricsLayout = PlayerLayout(
    name = "LYRICS",
    portrait = LayoutSide(390, 753, listOf(PlacedPart(LYRICS, 0, 0, 390, 490, stretch = true)) + STANDARD_CONTROLS),
    landscape = STANDARD_LANDSCAPE.copy(
        parts = STANDARD_LANDSCAPE.parts.filterNot { it.part in setOf(TITLE, ARTIST, PICTURE) } +
            PlacedPart(LYRICS, 376, 64, 424, 156),
    ),
)

val WheelLayout = PlayerLayout(
    name = "WHEEL",
    portrait = LayoutSide(
        390,
        600,
        listOf(
            PlacedPart(PANEL, 21, 12, 348, 212),
            PlacedPart(COVER, 36, 27, 117, 117, press = listOf(PressPoint.LYRICS)),
            PlacedPart(TITLE, 170, 36, 142, 34, textSize = 26),
            PlacedPart(ARTIST, 170, 74, 184, 24, textSize = 18),
            button(PressPoint.OPTIONS, 317, 16),
            PlacedPart(READOUT, 36, 160, 318, 50, turn = EITHER),
            PlacedPart(WHEEL, 34, 262, 322, 322, press = WHEEL_POINTS, turn = EITHER, edge = BOTTOM),
        ),
    ),
    landscape = LayoutSide(
        800,
        360,
        listOf(
            PlacedPart(PANEL, 15, 13, 415, 334),
            PlacedPart(COVER, 36, 34, 175, 175, press = listOf(PressPoint.COVERS)),
            PlacedPart(TITLE, 230, 52, 184, 42, textSize = 32),
            PlacedPart(ARTIST, 230, 100, 184, 30, textSize = 22),
            PlacedPart(READOUT, 36, 254, 373, 64, turn = EITHER),
            PlacedPart(WHEEL, 451, 13, 334, 334, press = WHEEL_POINTS, turn = EITHER),
            button(PressPoint.BACK, 436, 4, 52, 52),
            button(PressPoint.OPTIONS, 747, 4, 52, 52),
        ),
    ),
)

val CassetteLayout = PlayerLayout(
    name = "CASSETTE",
    portrait = LayoutSide(
        390,
        622,
        listOf(
            button(PressPoint.OPTIONS, 325, 0),
            PlacedPart(CASSETTE, 21, 52, 348, 224, turn = POSITION),
            PlacedPart(PANEL, 16, 304, 358, 176, edge = BOTTOM),
            PlacedPart(HINT, 24, 312, 342, 24, textSize = 14, edge = BOTTOM),
            key(PressPoint.PREVIOUS, 24, 350, 82, 118, HoldPoint.WIND_BACK, BOTTOM),
            key(PressPoint.PLAY, 111, 350, 82, 118, edge = BOTTOM),
            key(PressPoint.PAUSE, 198, 350, 82, 118, edge = BOTTOM),
            key(PressPoint.NEXT, 285, 350, 82, 118, HoldPoint.WIND_FORWARD, BOTTOM),
            PlacedPart(LABEL, 21, 494, 348, 22, turn = VOLUME, textSize = 15, edge = BOTTOM),
            PlacedPart(STRIP, 21, 522, 348, 58, turn = VOLUME, edge = BOTTOM),
        ),
    ),
    landscape = LayoutSide(
        800,
        360,
        listOf(
            PlacedPart(CASSETTE, 20, 14, 330, 212, turn = POSITION),
            PlacedPart(TITLE, 372, 70, 236, 40, textSize = 32),
            PlacedPart(ARTIST, 372, 116, 236, 30, textSize = 22),
            button(PressPoint.BACK, 624, 6, 52, 52),
            button(PressPoint.OPTIONS, 742, 6, 52, 52),
            PlacedPart(LABEL, 626, 62, 154, 24, turn = VOLUME, textSize = 16),
            PlacedPart(STRIP, 626, 92, 154, 132, turn = VOLUME),
            PlacedPart(PANEL, 14, 236, 772, 116),
            key(PressPoint.PREVIOUS, 26, 246, 180, 100, HoldPoint.WIND_BACK),
            key(PressPoint.PLAY, 215, 246, 180, 100),
            key(PressPoint.PAUSE, 404, 246, 180, 100),
            key(PressPoint.NEXT, 593, 246, 180, 100, HoldPoint.WIND_FORWARD),
        ),
    ),
)

/** A small player with a screen, a menu and a wheel. The part draws all of it, so it is alone on its side. */
val PocketLayout = PlayerLayout(
    name = "POCKET",
    portrait = LayoutSide(390, 668, listOf(PlacedPart(POCKET, 16, 6, 358, 652, press = POCKET_POINTS, turn = EITHER))),
    landscape = LayoutSide(800, 360, listOf(PlacedPart(POCKET, 8, 6, 784, 348, press = POCKET_POINTS, turn = EITHER))),
)

/** A media player in a silver and blue frame. The part draws all of it, so it is alone on its side. */
val LagoonLayout = PlayerLayout(
    name = "LAGOON",
    portrait = LayoutSide(390, 668, listOf(PlacedPart(LAGOON, 8, 6, 374, 652, press = LAGOON_POINTS, turn = EITHER))),
    landscape = LayoutSide(800, 360, listOf(PlacedPart(LAGOON, 8, 6, 784, 348, press = LAGOON_POINTS, turn = EITHER))),
)

val builtInLayouts: List<PlayerLayout> = listOf(StandardLayout, WheelLayout, CassetteLayout, PocketLayout, LagoonLayout)
