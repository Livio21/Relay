package dev.relay.music.metadata

import dev.relay.music.library.RelayArtwork
import dev.relay.music.model.ArtistPicture
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.json.JSONObject

/**
 * Finds an artist's picture by going from the MusicBrainz artist to its Wikidata entry and on to
 * the picture on Wikimedia Commons. Answers are kept in [index], so a picture is there offline and
 * an artist without one is not asked about again for a month.
 */
internal class ArtistPictures(
    private val index: File,
    /** Reads a MusicBrainz address below `/ws/2/`, within its limit of one request a second. */
    private val musicBrainz: suspend (path: String) -> JsonObject,
    private val wikimedia: suspend (url: String) -> JsonObject,
    /** Saves a picture and answers its local address. */
    private val save: suspend (url: String) -> String,
    private val isSaved: (uri: String) -> Boolean = { RelayArtwork.fileOf(it) != null },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private class Entry(val picture: ArtistPicture?, val checkedAt: Long)

    private val turn = Mutex()
    private val entries: LinkedHashMap<String, Entry> by lazy(::read)

    /** The picture for an [artistPictureKey][dev.relay.music.model.artistPictureKey]; null when there is none. */
    suspend fun find(key: String): ArtistPicture? = turn.withLock {
        entries[key]?.let { entry ->
            val usable = entry.picture?.let { isSaved(it.uri) } ?: (now() - entry.checkedAt < ASK_AGAIN_MS)
            if (usable) return@withLock entry.picture
        }
        val picture = try {
            lookUp(key)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Offline or refused: nothing is remembered, so the next play asks again.
            return@withLock null
        }
        entries.remove(key)
        entries[key] = Entry(picture, now())
        while (entries.size > MAX_ENTRIES) entries.remove(entries.keys.first())
        write()
        picture
    }

    /** The saved pictures, which the clean-up of old covers has to leave alone. */
    suspend fun savedAddresses(): List<String> = turn.withLock { entries.values.mapNotNull { it.picture?.uri } }

    private suspend fun lookUp(key: String): ArtistPicture? {
        val (kind, id) = key.split('/', limit = 2).takeIf { it.size == 2 } ?: return null
        if (!MBID.matches(id)) return null
        val artistId = when (kind) {
            "artist" -> id
            "recording" -> musicBrainz("recording/$id?inc=artist-credits&fmt=json").creditedArtistId() ?: return null
            else -> return null
        }
        val entity = musicBrainz("artist/$artistId?inc=url-rels&fmt=json").wikidataEntity() ?: return null
        val file = wikimedia("$WIKIDATA?action=wbgetclaims&entity=$entity&property=P18&format=json").pictureFile() ?: return null
        val page = wikimedia(
            "$COMMONS?action=query&prop=imageinfo&iiprop=url%7Cextmetadata&iiurlwidth=$PICTURE_WIDTH&format=json&titles=" +
                java.net.URLEncoder.encode("File:$file", "UTF-8"),
        )
        val found = page.commonsPicture() ?: return null
        return found.copy(uri = save(found.uri))
    }

    private fun read(): LinkedHashMap<String, Entry> = LinkedHashMap<String, Entry>().apply {
        runCatching {
            if (!index.isFile || index.length() > MAX_INDEX_BYTES) return@runCatching
            val saved = JSONObject(index.readText())
            saved.keys().forEach { key ->
                val item = saved.getJSONObject(key)
                val picture = item.optString("uri").takeIf(String::isNotEmpty)
                    ?.let { ArtistPicture(it, item.getString("credit"), item.getString("page")) }
                put(key, Entry(picture, item.getLong("at")))
            }
        }
    }

    private fun write() {
        val saved = JSONObject()
        entries.forEach { (key, entry) ->
            val item = JSONObject().put("at", entry.checkedAt)
            entry.picture?.let { item.put("uri", it.uri).put("credit", it.credit).put("page", it.pageUrl) }
            saved.put(key, item)
        }
        runCatching {
            val temporary = File(index.path + ".tmp")
            temporary.writeText(saved.toString())
            check(temporary.renameTo(index) || (index.delete() && temporary.renameTo(index)))
        }
    }

    private companion object {
        val MBID = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
        const val WIKIDATA = "https://www.wikidata.org/w/api.php"
        const val COMMONS = "https://commons.wikimedia.org/w/api.php"
        const val PICTURE_WIDTH = 500
        const val ASK_AGAIN_MS = 30 * 24 * 60 * 60 * 1000L
        const val MAX_ENTRIES = 5_000
        const val MAX_INDEX_BYTES = 8L * 1024 * 1024
    }
}

internal fun JsonObject.creditedArtistId(): String? =
    ((this["artist-credit"] as? JsonArray)?.firstOrNull() as? JsonObject)?.obj("artist")?.text("id")

/** The artist's Wikidata entry, such as Q42, from MusicBrainz's own link to it. */
internal fun JsonObject.wikidataEntity(): String? = (this["relations"] as? JsonArray).orEmpty()
    .filterIsInstance<JsonObject>()
    .firstOrNull { it.text("type") == "wikidata" && (it["ended"] as? JsonPrimitive)?.contentOrNull != "true" }
    ?.obj("url")?.text("resource")
    ?.let { Regex("^https?://www\\.wikidata\\.org/(?:wiki|entity)/(Q\\d{1,12})$").find(it)?.groupValues?.get(1) }

/** The file name of the entry's picture; the one its editors prefer when there are several. */
internal fun JsonObject.pictureFile(): String? = (obj("claims")?.get("P18") as? JsonArray).orEmpty()
    .filterIsInstance<JsonObject>()
    .filter { it.text("rank") != "deprecated" }
    .sortedByDescending { it.text("rank") == "preferred" }
    .firstNotNullOfOrNull { it.obj("mainsnak")?.obj("datavalue")?.text("value") }
    ?.takeIf { it.length <= 255 && '|' !in it }

/** The address, credit and page of one Commons picture. The address is still the one online. */
internal fun JsonObject.commonsPicture(): ArtistPicture? {
    val info = obj("query")?.obj("pages")?.values?.firstOrNull()?.let { it as? JsonObject }
        ?.let { it["imageinfo"] as? JsonArray }?.firstOrNull() as? JsonObject ?: return null
    val address = (info.text("thumburl") ?: info.text("url"))
        ?.takeIf { it.startsWith("https://upload.wikimedia.org/") } ?: return null
    val page = info.text("descriptionurl")?.takeIf { it.startsWith("https://commons.wikimedia.org/") } ?: return null
    val details = info.obj("extmetadata")
    val author = details?.obj("Artist")?.text("value")?.plainText()
    val licence = details?.obj("LicenseShortName")?.text("value")?.plainText()
    return ArtistPicture(address, listOfNotNull(author, licence, "Wikimedia Commons").joinToString(" · "), page)
}

/** Commons writes the author as HTML, often with a link around the name. */
private fun String.plainText(): String? = replace(Regex("<[^>]*>"), " ")
    .replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'").replace("&nbsp;", " ")
    .replace(Regex("\\s+"), " ").trim().take(120).takeIf(String::isNotEmpty)

private fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject

private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)

private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
