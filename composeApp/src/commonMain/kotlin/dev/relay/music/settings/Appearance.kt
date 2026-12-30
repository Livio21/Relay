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

enum class PlayerLayoutChoice { THEME, STANDARD, WHEEL, CASSETTE, POCKET, LAGOON }

/** How far one step of a wheel goes: percents of the volume, or seconds of the song. Larger steps are further apart. */
enum class WheelStep(val size: Int, val degrees: Float) { ONE(1, 6f), TWO(2, 8f), FIVE(5, 12f) }

enum class LandscapeChoice { PLAYER, COVER_FLOW }

enum class LibraryDensity(val label: String) { THREE("3-UP"), TWO("2-UP"), LIST("LIST") }

/** How the line that shows the place in the song looks. Only the seek bar on now playing gets the handle. */
enum class SeekStyle(val label: String) { HANDLE("Rounded with a handle"), ROUND("Rounded"), FLAT("Flat") }

enum class SeekThickness(val dp: Int, val label: String) { THIN(2, "Thin"), MEDIUM(4, "Medium"), THICK(7, "Thick") }

enum class SeekColour(val label: String) { ACCENT("Accent"), COVER("From the cover"), WHITE("White") }

/** The home screen widget's background. */
enum class WidgetColour(val label: String) { COVER("From the cover"), BLACK("Black") }

/** What lies on the cover on now playing. [number] is its place in the shader. */
enum class CoverMaterial(val number: Int, val label: String) {
    NONE(0, "None"),
    CD_CASE(1, "CD case"),
    PAPER(2, "Paper sleeve"),
    FOIL(3, "Foil"),
    METAL(4, "Brushed metal"),
    /** From before every material could be worn. Only those who have it still see it. */
    WORN(5, "Worn sleeve"),
    LINEN(6, "Linen"),
    WRAP(7, "Shrink wrap"),
    GLASS(8, "Glass"),
    PEARL(9, "Pearl"),
}

/** How the cover follows a finger or the phone: [degrees] at most, and quicker with a higher [speed]. */
@Serializable
data class CoverTurn(val on: Boolean = true, val degrees: Int = 9, val speed: Int = 50)

/** THEME keeps the theme's own fonts: one for names and one for small print. Any other is used for both. */
enum class FontChoice(val label: String) {
    THEME("Theme"),
    INTER("Inter"),
    GROTESK("Space Grotesk"),
    READABLE("Atkinson"),
    SYSTEM("System"),
    SERIF("Serif"),
    MONO("Typewriter"),
}

/** How much heavier or lighter every text gets. */
enum class TextWeight(val shift: Int, val label: String) { LIGHTER(-100, "Lighter"), NORMAL(0, "Normal"), BOLDER(150, "Bolder") }

enum class TitleCase(val label: String) { THEME("Theme"), AS_WRITTEN("As written"), SMALL("None"), CAPITALS("All") }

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
    val font: FontChoice = FontChoice.THEME,
    val textWeight: TextWeight = TextWeight.NORMAL,
    /** The capitals in the titles of songs and albums and the names on artist pages. */
    val titleCase: TitleCase = TitleCase.THEME,
    val lyricsSize: LyricsSize = LyricsSize.MEDIUM,
    val artistPicture: Boolean = true,
    val reducedMotion: Boolean = false,
    val libraryView: LibraryDensity = LibraryDensity.THREE,
    val visualizer: VisualizerChoice = VisualizerChoice.OFF,
    /** Behind the whole player instead of on the cover. */
    val visualizerFills: Boolean = false,
    /** A quiet line of bars behind the page title. */
    val titleVisualizer: Boolean = false,
    /** One for each visualizer that was changed. */
    val looks: List<VisualizerLook> = emptyList(),
    /** Looks the user named and kept. */
    val savedLooks: List<VisualizerLook> = emptyList(),
    /** Packs that were added, without the ones that come with Relay. */
    val visualizerPacks: List<VisualizerPack> = emptyList(),
    val visualizerChange: VisualizerChange = VisualizerChange.OFF,
    val visualizerDetail: VisualizerDetail = VisualizerDetail.AUTO,
    val seekStyle: SeekStyle = SeekStyle.HANDLE,
    val seekThickness: SeekThickness = SeekThickness.MEDIUM,
    val seekColour: SeekColour = SeekColour.ACCENT,
    val widgetColour: WidgetColour = WidgetColour.COVER,
    val coverMaterial: CoverMaterial = CoverMaterial.CD_CASE,
    /** Albums with a material of their own: the album's key and the material's number. */
    val albumMaterials: Map<String, Int> = emptyMap(),
    val coverShinePercent: Int = 100,
    /** How used every cover looks, whatever lies on it. */
    val coverWearPercent: Int = 0,
    /** What stands in front on the cover moves more than what is behind it when the cover turns. */
    val coverDepth: Boolean = false,
    val depthSource: DepthSource = DepthSource.GUESS,
    /** Albums that differ from [coverDepth]: the album's key, and whether it has depth. */
    val albumDepths: Map<String, Boolean> = emptyMap(),
    /** Lets the brightest parts of the cover's effects go above normal white, on screens that can. */
    val coverHdr: Boolean = false,
    /** How bright they get, where 100 is normal white. */
    val coverHdrPercent: Int = 160,
    /** Under a finger or the mouse. */
    val coverTouch: CoverTurn = CoverTurn(),
    /** Only counts where there is a phone to move. */
    val coverPhone: CoverTurn = CoverTurn(),
    /** Low notes tap the phone while now playing is open. */
    val beatTaps: Boolean = false,
    /** Low notes lift the HDR shine while now playing is open. */
    val beatLight: Boolean = false,
    val beatStrengthPercent: Int = 50,
) {
    /** The material this album has instead of the one for every album. */
    fun materialOf(albumKey: String?): CoverMaterial? = albumMaterials[albumKey]?.let { number -> CoverMaterial.entries.firstOrNull { it.number == number } }

    /** Whether this album's cover has depth. */
    fun depthOf(albumKey: String?): Boolean = albumDepths[albumKey] ?: coverDepth

    /** An album that is like the others again is no longer kept on its own. */
    fun withDepth(albumKey: String, depth: Boolean): Appearance =
        copy(albumDepths = if (depth == coverDepth) albumDepths - albumKey else albumDepths + (albumKey to depth))

    /** Null gives the album the same material as the others. */
    fun withMaterial(albumKey: String, material: CoverMaterial?): Appearance =
        copy(albumMaterials = if (material == null) albumMaterials - albumKey else albumMaterials + (albumKey to material.number))
}

/** Who tells what stands in front on a cover. */
@Serializable
enum class DepthSource(val label: String) {
    GUESS("Relay's guess"),

    /** Relay guesses as well while its add-on is missing. */
    DEPTH_ANYTHING("Depth Anything"),
}

val TEXT_SIZE_PERCENT = 85..125
val COVER_SHINE_PERCENT = 0..150
val COVER_WEAR_PERCENT = 0..100
val COVER_HDR_PERCENT = 120..400
val COVER_DEGREES = 1..20
val COVER_SPEED = 0..100
val BEAT_STRENGTH_PERCENT = 10..100

/** Where the listener's own background picture lives in the store that keeps theme pictures. */
const val OWN_PICTURE_PACK = "relay.own-picture"
const val MAX_APPEARANCE_JSON_CHARS = 256 * 1024

fun encodeAppearance(appearance: Appearance): String = appearanceJson.encodeToString(appearance.checked())

/** Unknown choices from a newer Relay fall back to their defaults. Null when it is not readable. */
fun decodeAppearance(raw: String): Appearance? = raw.takeIf { it.length <= MAX_APPEARANCE_JSON_CHARS }
    ?.let { runCatching { appearanceJson.decodeFromString<Appearance>(it).checked() }.getOrNull() }

private fun Appearance.checked() = copy(
    picture = picture?.takeIf(PICTURE_NAME::matches),
    textSizePercent = textSizePercent?.coerceIn(TEXT_SIZE_PERCENT),
    // The newest ones stay, and together they fit in what may be read back.
    albumMaterials = albumMaterials.entries
        .filter { (album, material) -> album.length <= MAX_ALBUM_KEY_CHARS && CoverMaterial.entries.any { it.number == material } }
        .takeLast(MAX_ALBUM_MATERIALS).associate { it.key to it.value },
    albumDepths = albumDepths.entries.filter { it.key.length <= MAX_ALBUM_KEY_CHARS }.takeLast(MAX_ALBUM_MATERIALS).associate { it.key to it.value },
    looks = looks.checkedLooks(VisualizerChoice.entries.size).associateBy { it.visualizer }.values.toList(),
    savedLooks = savedLooks.checkedLooks(MAX_SAVED_LOOKS),
    visualizerPacks = visualizerPacks.checkedPacks(),
    coverShinePercent = coverShinePercent.coerceIn(COVER_SHINE_PERCENT),
    coverWearPercent = coverWearPercent.coerceIn(COVER_WEAR_PERCENT),
    coverHdrPercent = coverHdrPercent.coerceIn(COVER_HDR_PERCENT),
    coverTouch = coverTouch.checked(),
    coverPhone = coverPhone.checked(),
    beatStrengthPercent = beatStrengthPercent.coerceIn(BEAT_STRENGTH_PERCENT),
)

private fun CoverTurn.checked() = copy(degrees = degrees.coerceIn(COVER_DEGREES), speed = speed.coerceIn(COVER_SPEED))

private const val MAX_ALBUM_MATERIALS = 200
private const val MAX_ALBUM_KEY_CHARS = 200

private val PICTURE_NAME = Regex("[0-9a-f]{24}\\.(jpg|png|webp)")

private val appearanceJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}
