package dev.relay.music.player

import kotlin.math.hypot

/** What a press can do on any playing screen. */
enum class PressPoint { PLAY_PAUSE, PLAY, PAUSE, PREVIOUS, NEXT, SHUFFLE, REPEAT, FAVOURITE, LYRICS, COVERS, QUEUE, OPTIONS, BACK }

/** What holding a control down can do. */
enum class HoldPoint { WIND_BACK, WIND_FORWARD }

/** What a control that turns or slides can change. */
enum class TurnPoint { VOLUME, POSITION }

/**
 * The pieces a playing layout is made of. [controls] take presses or drags, so they need room for
 * a finger and may not lie over each other. The rest only shows something.
 */
enum class PlayerPart(val controls: Boolean = false) {
    /** A dark or raised surface behind other parts. */
    PANEL,
    COVER(controls = true),
    TITLE,
    ARTIST,
    ALBUM,
    PICTURE,
    LYRICS(controls = true),
    /** The progress bar with the time under it. */
    PROGRESS(controls = true),
    /** A plain bar with a name and a value, for whatever the wheel changes at the moment. */
    READOUT,
    /** One turn point in words, such as "volume 60%". */
    LABEL,
    /** Says that the keys wind while they are held. */
    HINT,
    /** Previous, play and next in the arrangement the theme picks. */
    TRANSPORT(controls = true),
    BUTTON(controls = true),
    KEY(controls = true),
    /** Presses in the order centre, left, right. Two turn points are switched at the top of the ring. */
    WHEEL(controls = true),
    /** A ridged strip that slides along its longer side. */
    STRIP(controls = true),
    CASSETTE(controls = true),
    /** A whole small player: a screen with a menu, and a wheel that moves through it. */
    POCKET(controls = true),
    /** A whole media player in a frame: page names, a window for the picture, the queue and round buttons. */
    LAGOON(controls = true),
}

/** The edge a part keeps its distance to when the screen is taller than the layout. */
enum class LayoutEdge { TOP, BOTTOM }

/** One part: what it is, where it sits in the layout's own units (dp at full size) and what it connects to. */
data class PlacedPart(
    val part: PlayerPart,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val press: List<PressPoint> = emptyList(),
    val hold: List<HoldPoint> = emptyList(),
    val turn: List<TurnPoint> = emptyList(),
    val textSize: Int = 0,
    val edge: LayoutEdge = LayoutEdge.TOP,
    /** Gives up its height first when the screen is short. At most one part of a side. */
    val stretch: Boolean = false,
)

/** The parts for one way of holding the phone, on a sheet of [width] by [height]. */
data class LayoutSide(val width: Int, val height: Int, val parts: List<PlacedPart>) {
    /** Press points that have a control of their own here. The options menu offers the others. */
    val pressPoints: Set<PressPoint> = parts.flatMap { it.press }.toSet()
}

/** A playing layout is only data: it can move, resize and swap parts, never change what a function does. */
data class PlayerLayout(val name: String, val portrait: LayoutSide, val landscape: LayoutSide) {
    val hasWheel: Boolean
        get() = listOf(portrait, landscape).any { side -> side.parts.any { it.part == PlayerPart.WHEEL || it.part == PlayerPart.POCKET } }
}

const val CUSTOM_LAYOUT = "CUSTOM"
private const val MAX_PARTS = 24
private const val SMALLEST_CONTROL = 48

/** Why this layout can't be used, or null when it can. */
fun PlayerLayout.problem(): String? =
    portrait.problem()?.let { "Portrait: $it" } ?: landscape.problem()?.let { "Landscape: $it" }

internal fun LayoutSide.problem(): String? {
    if (width !in 240..1_200 || height !in 240..1_600) return "the layout's size is out of range."
    if (parts.size > MAX_PARTS) return "the layout has too many parts."
    parts.forEach { it.problem(this)?.let { problem -> return problem } }
    if (parts.count { it.stretch } > 1) return "only one part can stretch."
    if (!pressPoints.contains(PressPoint.PLAY_PAUSE) && !pressPoints.containsAll(listOf(PressPoint.PLAY, PressPoint.PAUSE))) {
        return "play and pause are missing."
    }
    if (PressPoint.PREVIOUS !in pressPoints) return "previous is missing."
    if (PressPoint.NEXT !in pressPoints) return "next is missing."
    if (PressPoint.OPTIONS !in pressPoints) return "the options button is missing."
    val winds = parts.flatMap { it.hold }.toSet()
    val seeks = parts.any { it.part.controls && TurnPoint.POSITION in it.turn } || winds.containsAll(HoldPoint.entries)
    if (!seeks) return "nothing moves through the song."
    parts.forEachIndexed { index, one ->
        parts.drop(index + 1).forEach { other -> if (one.collidesWith(other)) return "two parts overlap." }
    }
    return null
}

private fun PlacedPart.problem(side: LayoutSide): String? = when {
    width <= 0 || height <= 0 || x < 0 || y < 0 || x + width > side.width || y + height > side.height -> "a part is outside the layout."
    part.controls && (width < SMALLEST_CONTROL || height < SMALLEST_CONTROL) -> "a control is smaller than 48 dp."
    textSize !in 0..80 -> "a text size is out of range."
    stretch && part != PlayerPart.COVER && part != PlayerPart.LYRICS -> "only the cover or the lyrics can stretch."
    part == PlayerPart.POCKET && press != POCKET_POINTS -> "the pocket player needs play or pause, previous, next and options."
    part == PlayerPart.POCKET && minOf(width, height) < 300 -> "the pocket player must be at least 300 dp."
    part == PlayerPart.LAGOON && press != LAGOON_POINTS -> "the lagoon player needs all of its buttons."
    part == PlayerPart.LAGOON && minOf(width, height) < 300 -> "the lagoon player must be at least 300 dp."
    part != PlayerPart.POCKET && part != PlayerPart.LAGOON && press.size > (if (part == PlayerPart.WHEEL || part == PlayerPart.TRANSPORT) 3 else 1) -> "a part has too many press points."
    hold.size > (if (part == PlayerPart.KEY) 1 else 0) -> "only a key can be held."
    turn.size > (if (part == PlayerPart.WHEEL || part == PlayerPart.READOUT || part == PlayerPart.POCKET || part == PlayerPart.LAGOON) 2 else 1) -> "a part has too many turn points."
    turn.distinct().size != turn.size -> "a part names a turn point twice."
    part in PRESSED && press.isEmpty() -> "a button has nothing to do."
    part == PlayerPart.TRANSPORT && press != TRANSPORT_POINTS -> "the button row needs previous, play or pause, and next."
    part in TURNED && turn.isEmpty() -> "a slider has nothing to change."
    part == PlayerPart.WHEEL && press.size != 3 -> "the wheel needs three press points."
    part == PlayerPart.WHEEL && (width != height || width < 220) -> "the wheel must be round and at least 220 dp."
    part !in PRESSED && press.isNotEmpty() -> "a part can't be pressed."
    part !in TURNED && turn.isNotEmpty() -> "a part can't be turned."
    else -> null
}

val TRANSPORT_POINTS = listOf(PressPoint.PREVIOUS, PressPoint.PLAY_PAUSE, PressPoint.NEXT)
val POCKET_POINTS = listOf(PressPoint.PLAY_PAUSE, PressPoint.PREVIOUS, PressPoint.NEXT, PressPoint.OPTIONS)
val LAGOON_POINTS = POCKET_POINTS +
    listOf(PressPoint.SHUFFLE, PressPoint.REPEAT, PressPoint.FAVOURITE, PressPoint.LYRICS, PressPoint.QUEUE)
private val PRESSED = setOf(PlayerPart.POCKET, PlayerPart.LAGOON, PlayerPart.COVER, PlayerPart.TRANSPORT, PlayerPart.BUTTON, PlayerPart.KEY, PlayerPart.WHEEL)
private val TURNED =
    setOf(PlayerPart.PROGRESS, PlayerPart.READOUT, PlayerPart.LABEL, PlayerPart.WHEEL, PlayerPart.STRIP, PlayerPart.CASSETTE, PlayerPart.POCKET, PlayerPart.LAGOON)

/** Panels lie behind other parts and the faded picture may reach over the cover. Nothing else overlaps. */
private fun PlacedPart.collidesWith(other: PlacedPart): Boolean {
    if (part == PlayerPart.PANEL || other.part == PlayerPart.PANEL) return false
    if (setOf(part, other.part) == setOf(PlayerPart.PICTURE, PlayerPart.COVER)) return false
    if (part == PlayerPart.WHEEL) return reaches(other)
    if (other.part == PlayerPart.WHEEL) return other.reaches(this)
    return x < other.x + other.width && other.x < x + width && y < other.y + other.height && other.y < y + height
}

/** The wheel is round, so the corners beside it are free. */
private fun PlacedPart.reaches(other: PlacedPart): Boolean {
    val radius = width / 2f
    val centreX = x + radius
    val centreY = y + radius
    val nearestX = centreX.coerceIn(other.x.toFloat(), (other.x + other.width).toFloat())
    val nearestY = centreY.coerceIn(other.y.toFloat(), (other.y + other.height).toFloat())
    return hypot(nearestX - centreX, nearestY - centreY) < radius
}

/** How far [item] moves to the left when there is no picture beside it to make room for. */
fun LayoutSide.roomWithoutPicture(item: PlacedPart): Int {
    if (item.part != PlayerPart.ARTIST && item.part != PlayerPart.ALBUM) return 0
    val picture = parts.firstOrNull { it.part == PlayerPart.PICTURE } ?: return 0
    val beside = item.x >= picture.x + picture.width && item.y < picture.y + picture.height && picture.y < item.y + item.height
    return if (beside) item.x - picture.x else 0
}

/** Where one part ends up on the screen, in dp. */
data class PartPlace(val x: Float, val y: Float, val width: Float, val height: Float)

/** How a side fits a real screen: one [scale] for everything, and a place for each part in order. */
class LayoutFit(val scale: Float, val places: List<PartPlace>)

/**
 * Fits the side into [screenWidth] by [screenHeight] dp. With a part that stretches, the side takes
 * the full width and that part gives or takes the height. Without one everything shrinks in step.
 * [textScale] is the listener's text size, which needs taller lines.
 */
fun LayoutSide.fit(screenWidth: Float, screenHeight: Float, textScale: Float = 1f): LayoutFit {
    val stretching = parts.firstOrNull { it.stretch }
    val across = (screenWidth / width).coerceAtMost(LARGEST_SCALE)
    val scale = if (stretching != null) across else minOf(across, screenHeight / height)
    val left = (screenWidth - width * scale) / 2
    val spare = screenHeight / scale - height
    // Only a column with a stretching part has somewhere to take the room for taller lines from.
    fun growth(item: PlacedPart) =
        if (stretching != null && item.part in TEXT && item.edge == LayoutEdge.TOP) item.height * (textScale - 1f).coerceAtLeast(0f) else 0f
    val grown = parts.sumOf { growth(it).toDouble() }.toFloat()
    val stretched = stretching?.let {
        val room = it.height + spare - grown
        val largest = if (it.part == PlayerPart.COVER) minOf(it.width, it.height).toFloat() else Float.MAX_VALUE
        room.coerceIn(minOf(SMALLEST_STRETCH, it.height.toFloat()), largest)
    } ?: 0f
    val places = parts.map { item ->
        val x = item.x.toFloat()
        var y = item.y.toFloat()
        var partWidth = item.width.toFloat()
        var partHeight = item.height + growth(item)
        if (item === stretching) {
            partHeight = stretched
            // A cover from edge to edge stays that wide and loses height only.
            if (item.part == PlayerPart.COVER && item.width < width) partWidth = stretched
        } else if (item.edge == LayoutEdge.BOTTOM) {
            y += spare
        } else if (stretching != null && item.y + item.height > stretching.y + stretching.height) {
            y += stretched - stretching.height
            y += parts.filter { it.y + it.height <= item.y + item.height / 2 }.sumOf { growth(it).toDouble() }.toFloat()
        }
        PartPlace(left + x * scale, y * scale, partWidth * scale, partHeight * scale)
    }
    return LayoutFit(scale, places)
}

private val TEXT = setOf(PlayerPart.TITLE, PlayerPart.ARTIST, PlayerPart.ALBUM)
private const val LARGEST_SCALE = 1.6f
private const val SMALLEST_STRETCH = 96f
