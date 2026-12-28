package dev.relay.music.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** THEME keeps what the theme picks. STILL never changes between songs or moves. */
enum class BackgroundChoice { THEME, ALBUM, STILL, PICTURE }

enum class TintStrength { LIGHT, SOFT, STRONG }

enum class AccentChoice(val argb: Long? = null) {
    THEME,
    BLUE(0xFF4AA8EC),
    GREEN(0xFF58C284),
    PINK(0xFFEE7AB0),
    COVER,
}

enum class PlayerLayoutChoice { THEME, STANDARD, WHEEL, CASSETTE, POCKET }

/** How far one step of a wheel goes: percents of the volume, or seconds of the song. Larger steps are further apart. */
enum class WheelStep(val size: Int, val degrees: Float) { ONE(1, 6f), TWO(2, 8f), FIVE(5, 12f) }

enum class LandscapeChoice { PLAYER, COVER_FLOW }

enum class LibraryDensity(val label: String) { THREE("3-UP"), TWO("2-UP"), LIST("LIST") }

/** What moves with the music on now playing. */
enum class VisualizerChoice(val label: String) { OFF("off"), FLOW("flow"), BARS("bars"), WAVE("wave") }

/** What lies on the cover on now playing. [number] is its place in the shader. */
enum class CoverMaterial(val number: Int, val label: String) {
    NONE(0, "None"),
    CD_CASE(1, "CD case"),
    PAPER(2, "Paper sleeve"),
    FOIL(3, "Foil"),
    METAL(4, "Brushed metal"),
    WORN(5, "Worn sleeve"),
}

enum class CoverShine(val amount: Float, val label: String) { SOFT(0.6f, "Soft"), NORMAL(1f, "Normal"), STRONG(1.4f, "Strong") }

/** How far the cover turns when a corner is pressed, in degrees. */
enum class CoverTilt(val degrees: Float, val label: String) { OFF(0f, "Off"), SMALL(5f, "Small"), NORMAL(9f, "Normal"), LARGE(14f, "Large") }

enum class LyricsSize(val sp: Int) { SMALL(26), MEDIUM(32), LARGE(40) }

/** The user's own choices, applied on top of the theme. The defaults change nothing. */
@Serializable
data class Appearance(
    val background: BackgroundChoice = BackgroundChoice.THEME,
    /** Name of the user's picture inside Relay's own storage, never a path or an address. */
    val picture: String? = null,
    val tintStrength: TintStrength = TintStrength.SOFT,
    val accent: AccentChoice = AccentChoice.THEME,
    val playerLayout: PlayerLayoutChoice = PlayerLayoutChoice.THEME,
    val wheelStep: WheelStep = WheelStep.ONE,
    val landscape: LandscapeChoice = LandscapeChoice.PLAYER,
    /** Null keeps the theme's text size. */
    val textSizePercent: Int? = null,
    val lyricsSize: LyricsSize = LyricsSize.MEDIUM,
    val artistPicture: Boolean = true,
    val reducedMotion: Boolean = false,
    val libraryView: LibraryDensity = LibraryDensity.THREE,
    val visualizer: VisualizerChoice = VisualizerChoice.OFF,
    /** Behind the whole player instead of on the cover. */
    val visualizerFills: Boolean = false,
    /** A quiet line of bars behind the page title. */
    val titleVisualizer: Boolean = false,
    val coverMaterial: CoverMaterial = CoverMaterial.CD_CASE,
    val coverShine: CoverShine = CoverShine.NORMAL,
    val coverTilt: CoverTilt = CoverTilt.NORMAL,
    /** Only counts where there is a phone to move. */
    val coverFollowsPhone: Boolean = true,
)

val TEXT_SIZE_PERCENT = 85..125

/** Where the listener's own background picture lives in the store that keeps theme pictures. */
const val OWN_PICTURE_PACK = "relay.own-picture"
const val MAX_APPEARANCE_JSON_CHARS = 4 * 1024

fun encodeAppearance(appearance: Appearance): String = appearanceJson.encodeToString(appearance.checked())

/** Unknown choices from a newer Relay fall back to their defaults. Null when it is not readable. */
fun decodeAppearance(raw: String): Appearance? = raw.takeIf { it.length <= MAX_APPEARANCE_JSON_CHARS }
    ?.let { runCatching { appearanceJson.decodeFromString<Appearance>(it).checked() }.getOrNull() }

private fun Appearance.checked() = copy(
    picture = picture?.takeIf(PICTURE_NAME::matches),
    textSizePercent = textSizePercent?.coerceIn(TEXT_SIZE_PERCENT),
)

private val PICTURE_NAME = Regex("[0-9a-f]{24}\\.(jpg|png|webp)")

private val appearanceJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}
