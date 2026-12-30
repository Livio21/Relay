package dev.relay.music.settings

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The one thing that only this visualizer has, as whole numbers. */
data class OwnOption(val label: String, val range: IntRange, val step: Int, val usual: Int)

/** What moves with the music on now playing. */
@Serializable
enum class VisualizerChoice(val label: String, val about: String = "", val own: OwnOption? = null) {
    OFF("off"),
    FLOW("flow", "Folded colour that swells with the low notes.", OwnOption("Folds", 0..10, 1, 4)),
    BARS("bars", "One bar for each band of sound, with marks that show the last peak.", OwnOption("Bars", 8..48, 4, 24)),

    /** Called wave before there were several strings, and still kept under that name. */
    @SerialName("WAVE")
    STRINGS("strings", "Each string follows its own part of the sound, with the low notes at the bottom.", OwnOption("Strings", 1..12, 1, 7)),
    TUNNEL("tunnel", "What you just heard moves outward along the walls.", OwnOption("Panels", 8..40, 2, 24)),
    HALO("halo", "The sound stands around the cover in a circle.", OwnOption("Ring size", 30..62, 2, 50)),
    HILLS("hills", "The last few seconds of the song become a landscape.", OwnOption("Height", 2..16, 1, 8)),
    KALEIDO("kaleidoscope", "Folds the cover of the song into a pattern.", OwnOption("Mirrors", 4..16, 2, 8)),
    SPARKS("sparks", "Sparks burst on the beat, over points of light that follow the high notes.", OwnOption("Sparks in each burst", 4..18, 1, 14)),
}

/** Three colours from dark to light. THEME, COVER and OWN are worked out where they are drawn. */
@Serializable
enum class VisualizerColours(val label: String, val argb: List<Long> = emptyList()) {
    THEME("Theme"),
    COVER("From the cover"),
    NEON("Neon", listOf(0xFF1B1470, 0xFFF02F8A, 0xFF39E6FF)),
    EMBER("Ember", listOf(0xFF3A0A12, 0xFFE2491F, 0xFFFFD27A)),
    SEA("Sea", listOf(0xFF04243F, 0xFF1F8FA8, 0xFFD6FFF0)),
    VIOLET("Violet", listOf(0xFF1D1147, 0xFF8B4FE0, 0xFFFFC3EC)),
    MONO("Grey", listOf(0xFF23272B, 0xFF8D959B, 0xFFF6F7F5)),
    OWN("Your own"),
}

@Serializable
enum class VisualizerChange(val label: String) { OFF("Never"), SONG("Every song"), MINUTE("Every minute") }

/** BATTERY draws less often and coarser, SHARP always in full. AUTO starts fine and gets coarser when the phone can't keep up. */
@Serializable
enum class VisualizerDetail(val label: String) { BATTERY("Saves battery"), AUTO("Automatic"), SHARP("Always sharp") }

/** How one visualizer looks and moves. It is only numbers and names, so one from somebody else can do no harm. */
@Serializable
data class VisualizerLook(
    val visualizer: VisualizerChoice = VisualizerChoice.OFF,
    val name: String = "",
    /** The visualizer's [OwnOption]. Null keeps the usual one. */
    val amount: Int? = null,
    val colours: VisualizerColours = VisualizerColours.THEME,
    /** Three colours as 0xRRGGBB, for [VisualizerColours.OWN]. */
    val own: List<Int> = USUAL_OWN_COLOURS,
    val reaction: Int = 100,
    val speed: Int = 100,
    val beat: Int = 100,
) {
    val shownAmount: Int get() = amount ?: visualizer.own?.usual ?: 0

    fun checked(): VisualizerLook = copy(
        name = name.plain(MAX_NAME_CHARS),
        amount = amount?.let { set -> visualizer.own?.let { set.coerceIn(it.range) } },
        own = if (own.size == 3) own.map { it and 0xFFFFFF } else USUAL_OWN_COLOURS,
        reaction = reaction.coerceIn(LOOK_REACTION),
        speed = speed.coerceIn(LOOK_SPEED),
        beat = beat.coerceIn(LOOK_BEAT),
    )
}

/** Looks that somebody made and shared. */
@Serializable
data class VisualizerPack(
    val format: Int = PACK_FORMAT,
    val id: String = "",
    val name: String = "",
    val author: String = "",
    val version: Int = 1,
    val looks: List<VisualizerLook> = emptyList(),
)

val LOOK_REACTION = 20..200
val LOOK_SPEED = 20..200
val LOOK_BEAT = 0..150
const val MAX_PACK_BYTES = 64 * 1024
const val MAX_SAVED_LOOKS = 24
private const val MAX_PACKS = 20
private const val MAX_PACK_LOOKS = 24
private const val MAX_NAME_CHARS = 40
private const val PACK_FORMAT = 1
private val USUAL_OWN_COLOURS = listOf(0x1B1470, 0xF02F8A, 0x39E6FF)
private val PACK_ID = Regex("[a-z0-9][a-z0-9.-]{2,79}")

/** The look this visualizer has now. */
fun Appearance.lookOf(choice: VisualizerChoice): VisualizerLook =
    looks.firstOrNull { it.visualizer == choice } ?: VisualizerLook(choice)

/** Shows this look, in place of the one its visualizer had. */
fun Appearance.withLook(look: VisualizerLook): Appearance =
    copy(looks = looks.filter { it.visualizer != look.visualizer } + look.checked().copy(name = ""))

/** A saved look with the same name is replaced, and the oldest one goes when there are too many. */
fun Appearance.withSavedLook(look: VisualizerLook): Appearance =
    copy(savedLooks = (savedLooks.filter { it.name != look.name } + look.checked()).takeLast(MAX_SAVED_LOOKS))

fun Appearance.withPack(pack: VisualizerPack): Appearance =
    copy(visualizerPacks = (visualizerPacks.filter { it.id != pack.id } + pack).takeLast(MAX_PACKS))

fun Appearance.withoutPack(id: String): Appearance = copy(visualizerPacks = visualizerPacks.filter { it.id != id })

internal fun List<VisualizerLook>.checkedLooks(most: Int) =
    map(VisualizerLook::checked).filter { it.visualizer != VisualizerChoice.OFF }.takeLast(most)

internal fun List<VisualizerPack>.checkedPacks() = filter { PACK_ID.matches(it.id) }.takeLast(MAX_PACKS).map(VisualizerPack::checked)

private fun VisualizerPack.checked() = copy(
    name = name.plain(MAX_NAME_CHARS),
    author = author.plain(MAX_NAME_CHARS),
    looks = looks.checkedLooks(MAX_PACK_LOOKS),
)

/** Reads a pack from outside. It throws an [IllegalArgumentException] that says what is wrong in words for the user. */
fun readVisualizerPack(raw: String): VisualizerPack {
    require(raw.length <= MAX_PACK_BYTES) { "This file is too large to be a visualiser pack." }
    val pack = try {
        packJson.decodeFromString<VisualizerPack>(raw)
    } catch (_: SerializationException) {
        throw IllegalArgumentException("This file isn't a visualiser pack that Relay can read.")
    }
    require(pack.format == PACK_FORMAT) { "This pack needs a newer version of Relay." }
    require(PACK_ID.matches(pack.id)) { "This pack has no valid id." }
    require(BUILT_IN_PACKS.none { it.id == pack.id }) { "Relay already has a pack with this id." }
    val checked = pack.checked()
    require(checked.name.isNotEmpty()) { "This pack has no name." }
    require(checked.looks.isNotEmpty()) { "This pack has no visualisers in it." }
    return checked
}

/** One line of ordinary characters. */
private fun String.plain(most: Int) = filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }.trim().take(most)

private val packJson = Json

private fun look(name: String, visualizer: VisualizerChoice, amount: Int, colours: VisualizerColours, reaction: Int, speed: Int, beat: Int) =
    VisualizerLook(visualizer, name, amount, colours, reaction = reaction, speed = speed, beat = beat)

val BUILT_IN_PACKS = listOf(
    VisualizerPack(
        id = "relay.night-drive", name = "Night drive", author = "Relay",
        looks = listOf(
            look("Road", VisualizerChoice.HILLS, 6, VisualizerColours.VIOLET, 90, 70, 60),
            look("Underpass", VisualizerChoice.TUNNEL, 16, VisualizerColours.EMBER, 120, 60, 70),
            look("City rain", VisualizerChoice.STRINGS, 10, VisualizerColours.SEA, 80, 60, 30),
        ),
    ),
    VisualizerPack(
        id = "relay.loud", name = "Loud", author = "Relay",
        looks = listOf(
            look("Wall", VisualizerChoice.BARS, 48, VisualizerColours.NEON, 150, 120, 150),
            look("Drill", VisualizerChoice.TUNNEL, 40, VisualizerColours.NEON, 160, 160, 150),
            look("Crackle", VisualizerChoice.SPARKS, 18, VisualizerColours.EMBER, 150, 120, 150),
        ),
    ),
    VisualizerPack(
        id = "relay.cut-paper", name = "Cut paper", author = "Relay",
        looks = listOf(
            look("Rosette", VisualizerChoice.KALEIDO, 12, VisualizerColours.COVER, 90, 60, 60),
            look("Record", VisualizerChoice.HALO, 60, VisualizerColours.COVER, 110, 80, 80),
        ),
    ),
)
