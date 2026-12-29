package dev.relay.music.metadata

import dev.relay.music.model.SongFact
import dev.relay.music.model.songCredits
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Reads who made a recording, and who wrote the song, from MusicBrainz. Null for something that isn't its ID. */
internal suspend fun MusicBrainzApi.credits(recordingId: String): List<SongFact>? {
    if (!RECORDING_ID.matches(recordingId)) return null
    return entry("recording/$recordingId?inc=artist-rels+work-rels+work-level-rels&fmt=json").recordingCredits()
}

internal fun JsonObject.recordingCredits(): List<SongFact> {
    val own = relations("relations")
    val works = own.filter { it.string("type") == "performance" }.mapNotNull { it["work"] as? JsonObject }.flatMap { it.relations("relations") }
    return songCredits((works + own).mapNotNull(::credit))
}

private fun credit(relation: JsonObject): SongFact? {
    val name = (relation["artist"] as? JsonObject)?.string("name") ?: return null
    val details = (relation["attributes"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    val role = when (relation.string("type")) {
        "writer" -> "written by"
        "composer" -> "composer"
        "lyricist" -> "lyrics"
        "producer" -> "producer"
        "arranger", "instrument arranger", "vocal arranger" -> "arranged by"
        "conductor" -> "conductor"
        "remixer" -> "remixed by"
        "engineer", "recording", "sound" -> "engineer"
        "mix" -> "mixed by"
        "mastering" -> "mastered by"
        // Each name is on the line of what they played.
        "instrument" -> details.filterNot { it in SIDE_NOTES }.joinToString(" and ").ifEmpty { "instruments" }
        "vocal" -> details.filterNot { it in SIDE_NOTES }.joinToString(" and ").ifEmpty { "vocals" }
        else -> return null
    }
    return SongFact(role, name)
}

private fun JsonObject.relations(name: String): List<JsonObject> = (this[name] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)
private fun JsonArray?.orEmpty() = this ?: JsonArray(emptyList())

private val SIDE_NOTES = setOf("additional", "guest", "solo", "co", "assistant", "associate", "executive")
private val RECORDING_ID = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
