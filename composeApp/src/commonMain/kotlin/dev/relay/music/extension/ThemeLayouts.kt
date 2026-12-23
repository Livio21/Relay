package dev.relay.music.extension

import dev.relay.music.player.CUSTOM_LAYOUT
import dev.relay.music.player.HoldPoint
import dev.relay.music.player.LayoutEdge
import dev.relay.music.player.LayoutSide
import dev.relay.music.player.PlacedPart
import dev.relay.music.player.PlayerLayout
import dev.relay.music.player.PlayerPart
import dev.relay.music.player.PressPoint
import dev.relay.music.player.StandardLayout
import dev.relay.music.player.TurnPoint
import dev.relay.music.player.builtInLayouts
import dev.relay.music.player.problem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Reads the "layouts" part of a theme file: `{"player": "WHEEL"}` for one of Relay's own, or a
 * `portrait` and a `landscape` side full of parts. A layout that can't be used is never a reason
 * to refuse the theme, it only means the standard one.
 */
fun decodeThemeLayouts(json: String): PlayerLayout = runCatching {
    val player = Json.parseToJsonElement(json).jsonObject.only("player").getValue("player")
    if (player is JsonPrimitive) {
        builtInLayouts.first { it.name == player.content }
    } else {
        val sides = player.jsonObject.only("portrait", "landscape")
        PlayerLayout(CUSTOM_LAYOUT, sides.getValue("portrait").side(), sides.getValue("landscape").side())
            .also { layout -> layout.problem()?.let { error(it) } }
    }
}.getOrDefault(StandardLayout)

fun encodeThemeLayouts(layout: PlayerLayout): String = buildJsonObject {
    if (layout.name == CUSTOM_LAYOUT) {
        put("player", buildJsonObject {
            put("portrait", layout.portrait.toJson())
            put("landscape", layout.landscape.toJson())
        })
    } else {
        put("player", layout.name)
    }
}.toString()

private fun JsonElement.side(): LayoutSide {
    val side = jsonObject.only("width", "height", "parts")
    val parts = side.getValue("parts").jsonArray
    require(parts.size <= 64)
    return LayoutSide(side.number("width"), side.number("height"), parts.map { it.part() })
}

private fun JsonElement.part(): PlacedPart {
    val item = jsonObject.only("part", "x", "y", "width", "height", "press", "hold", "turn", "textSize", "edge", "stretch")
    return PlacedPart(
        part = named<PlayerPart>(item.getValue("part")),
        x = item.number("x"),
        y = item.number("y"),
        width = item.number("width"),
        height = item.number("height"),
        press = item.names<PressPoint>("press"),
        hold = item.names<HoldPoint>("hold"),
        turn = item.names<TurnPoint>("turn"),
        textSize = if ("textSize" in item) item.number("textSize") else 0,
        edge = item["edge"]?.let { named<LayoutEdge>(it) } ?: LayoutEdge.TOP,
        stretch = item["stretch"]?.let { requireNotNull(it.jsonPrimitive.booleanOrNull) } ?: false,
    )
}

private fun LayoutSide.toJson() = buildJsonObject {
    put("width", width)
    put("height", height)
    put("parts", JsonArray(parts.map { it.toJson() }))
}

private fun PlacedPart.toJson() = buildJsonObject {
    put("part", part.name)
    put("x", x)
    put("y", y)
    put("width", width)
    put("height", height)
    if (press.isNotEmpty()) put("press", press.toNames())
    if (hold.isNotEmpty()) put("hold", hold.toNames())
    if (turn.isNotEmpty()) put("turn", turn.toNames())
    if (textSize != 0) put("textSize", textSize)
    if (edge != LayoutEdge.TOP) put("edge", edge.name)
    if (stretch) put("stretch", true)
}

private fun List<Enum<*>>.toNames() = JsonArray(map { JsonPrimitive(it.name) })

private fun JsonObject.only(vararg allowed: String) = apply { require(keys.all { it in allowed }) }

private fun JsonObject.number(key: String): Int = requireNotNull(getValue(key).jsonPrimitive.intOrNull)

private inline fun <reified T : Enum<T>> JsonObject.names(key: String): List<T> =
    get(key)?.takeIf { it !is JsonNull }?.jsonArray?.map { named<T>(it) }.orEmpty()

private inline fun <reified T : Enum<T>> named(value: JsonElement): T =
    enumValues<T>().first { it.name == value.jsonPrimitive.contentOrNull }
