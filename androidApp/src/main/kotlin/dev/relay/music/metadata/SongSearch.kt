package dev.relay.music.metadata

import dev.relay.music.model.MetadataCandidate
import dev.relay.music.model.isMeaningfulMetadata
import java.io.IOException
import java.util.Locale
import kotlin.math.abs

/** What to look for: a title and the first credited artist, or no artist when none is known. */
internal data class SearchWords(val title: String, val artist: String?)

/**
 * The readings of a song's details worth searching, best first. File names and video titles carry
 * more than the song's own name, and a search for all of it finds nothing.
 */
internal fun searchWords(title: String, artist: String): List<SearchWords> {
    val name = cleanTitle(title.replace(QUOTED_TITLE, "$1 - $2"))
    val by = cleanArtist(artist)
    val readings = mutableListOf<SearchWords>()
    val split = SPLIT.split(name, limit = 2).map(String::trim).takeIf { it.size == 2 && it.all(String::isNotEmpty) }
    if (split == null) {
        readings += SearchWords(name, by)
    } else {
        val (left, right) = split
        val asWritten = SearchWords(cleanTitle(right), cleanArtist(left))
        val swapped = SearchWords(cleanTitle(left), cleanArtist(right))
        when {
            by == null -> readings += listOf(asWritten, swapped)
            sameName(left, by) -> readings += asWritten
            sameName(right, by) -> readings += swapped
            // The artist may be the channel that posted it, or the dash may belong to the title.
            else -> readings += listOf(SearchWords(name, by), asWritten, SearchWords(cleanTitle(left), by))
        }
    }
    val short = readings.map { it.copy(title = coreTitle(it.title), artist = it.artist?.let(::firstArtist)) }
    return (readings + short).filter { normalizeMetadataText(it.title).isNotEmpty() }
        .distinctBy { normalizeMetadataText(it.title) to normalizeMetadataText(it.artist) }
}

/**
 * The MusicBrainz queries for a song, usually answered by the first. That one asks for the exact
 * names and for looser readings at once, because each request can take a while to be let through.
 * The album only lifts a match: as a condition, a folder or playlist name in it would rule all out.
 * Well-known songs have hundreds of concert recordings, which would fill the answer and push the
 * song itself out of it, so the first query leaves those out.
 */
internal fun searchQueries(target: MetadataSearchTarget): List<String> {
    val words = searchWords(target.title, target.artist)
    val album = target.album?.takeIf { it.isMeaningfulMetadata() }?.let { " release:\"${it.quoted()}\"" }.orEmpty()
    val exact = words.take(MAX_EXACT_READINGS).map { (title, artist) ->
        "+recording:\"${title.quoted()}\"" + artist?.let { " +artist:\"${it.quoted()}\"" }.orEmpty() + album
    }
    val short = words.map { (title, artist) -> SearchWords(coreTitle(title), artist?.let(::firstArtist)) }.distinct()
    val loose = short.mapNotNull { (title, artist) ->
        artist?.let { "(+recording:(${title(title)}) +artist:(${normalizeMetadataText(it).words(" OR ")}))" }
    }
    val readings = (exact.map { "($it)^4" } + loose).distinct().joinToString(" OR ")
    val live = words.any { "live" in versionOf(it.title) }
    val together = "+($readings) +status:official" + if (live) "" else " -comment:live"
    // Without a known artist, the length is what tells one song from another of the same name.
    val byLength = target.durationMs?.takeIf { it > 0 }?.let { length ->
        val titles = short.map { "\"${it.title.quoted()}\"" }.distinct().joinToString(" OR ")
        "+recording:($titles) +dur:[${(length - LENGTH_SLACK_MS).coerceAtLeast(0)} TO ${length + LENGTH_SLACK_MS}]"
    }
    return listOfNotNull(together, byLength)
}

/** Every word has to be there, give or take a letter in the longer ones. */
private fun title(text: String): String = normalizeMetadataText(text).words(" AND ")

private fun String.words(join: String): String = split(' ').filter(String::isNotEmpty).joinToString(join) { word ->
    if (word.length >= FUZZY_LENGTH && word.all { it in 'a'..'z' }) "$word~1" else "\"$word\""
}

private fun String.quoted(): String = replace("\\", " ").replace("\"", " ").replace(SPACES, " ").trim()

/** Drops what a file name or a video title adds, and keeps "(live)" or "(someone's remix)". */
internal fun cleanTitle(title: String): String {
    var text = title.trim().replace(EXTENSION, "").replace('_', ' ')
    text = text.replace(VIDEO_ID, "").replace(TRACK_NUMBER, "")
    text = BRACKETS.replace(text) { if (NOISE.containsMatchIn(it.value) || FEATURED.containsMatchIn(it.value)) " " else it.value }
    text = text.replace(TAIL, "").replace(FEATURED_TAIL, "")
    text = text.replace(SPACES, " ").trim(' ', '-', '–', '|', '·', '"')
    return text.ifEmpty { title.trim() }
}

/** The first credited name, without what a channel adds. Null when there is no real name. */
internal fun cleanArtist(artist: String): String? = artist.trim()
    .replace(CHANNEL, "").replace(FEATURED_TAIL, "").trim()
    .takeIf { it.isMeaningfulMetadata() }

private fun firstArtist(artist: String): String = ARTIST_JOIN.split(artist).first().trim().ifEmpty { artist }

/** The name alone, without anything in brackets or after a dash. */
internal fun coreTitle(title: String): String =
    title.replace(BRACKETS, " ").split(SPLIT).first().replace(SPACES, " ").trim().ifEmpty { title }

private fun sameName(first: String, second: String): Boolean {
    val left = normalizeMetadataText(first)
    val right = normalizeMetadataText(second)
    return left.isNotEmpty() && right.isNotEmpty() && (left == right || left.startsWith("$right ") || right.startsWith("$left "))
}

/** "Live", "remix" and the like: a match has to agree with the song on these. */
internal fun versionOf(title: String): Set<String> =
    VERSION.findAll(normalizeMetadataText(title)).mapTo(hashSetOf()) { if (it.value == "unplugged") "live" else it.value }

/** Whether both are the original, or both live, or both a remix by the same name. */
internal fun sameVersion(target: MetadataSearchTarget, candidate: MetadataCandidate): Boolean {
    val wanted = remixer(target.title)
    val found = remixer(candidate.title)
    return versionOf(target.title) == versionOf("${candidate.title} ${candidate.note.orEmpty()}") &&
        (wanted == null || found == null || normalizedTextSimilarity(wanted, found) >= SAME_TITLE)
}

private fun remixer(title: String): String? = REMIXER.find(title)?.groupValues?.get(1)?.trim()?.ifEmpty { null }

/**
 * Whether [candidate] can be the song at all. Loose searches also bring back songs that only share
 * a word, and those are worse than nothing.
 */
internal fun couldBe(target: MetadataSearchTarget, candidate: MetadataCandidate): Boolean =
    searchWords(target.title, target.artist).any { (title, artist) ->
        val names = maxOf(
            normalizedTextSimilarity(title, candidate.title),
            normalizedTextSimilarity(coreTitle(title), coreTitle(candidate.title)),
        )
        val length = target.durationMs?.let { expected -> candidate.durationMs?.let { abs(expected - it) <= LENGTH_SLACK_MS } }
        names >= SAME_TITLE && if (artist == null) length != false else artistSimilarity(artist, candidate.artist) >= SAME_ARTIST
    }

/** A credit such as "A feat. B" is as good as the name when it holds the name that was looked for. */
internal fun artistSimilarity(wanted: String, credited: String): Int {
    val name = normalizeMetadataText(firstArtist(wanted)).split(' ')
    val words = normalizeMetadataText(credited).split(' ')
    val held = name.first().isNotEmpty() && words.windowed(name.size).any { it == name }
    return maxOf(normalizedTextSimilarity(wanted, credited), if (held) 95 else 0)
}

/** Why a search brought back nothing, in words for the screen. Finding no match is not one of these. */
internal fun searchProblem(error: Throwable): String = when (error) {
    is ServiceBusyException -> "MusicBrainz is busy. The song may well be there, so try again in a moment."
    is IOException ->
        if (error::class.simpleName.orEmpty().contains("Timeout")) "MusicBrainz took too long to answer. Try again."
        else "Couldn't reach MusicBrainz. Check the connection and try again."
    else -> error.message ?: "Couldn't search MusicBrainz."
}

internal class ServiceBusyException : IllegalStateException("MusicBrainz is busy.")

private const val LENGTH_SLACK_MS = 7_000L
private const val MAX_EXACT_READINGS = 4
private const val FUZZY_LENGTH = 5
private const val SAME_TITLE = 60
private const val SAME_ARTIST = 55

/** Japanese titles are often written as artist「title」. */
private val QUOTED_TITLE = Regex("""^(.*?[^\s「『])\s*[「『]([^」』]+)[」』].*$""")
private val REMIXER = Regex("""[(\[]([^()\[\]]*?)\s*\bremix\b""", RegexOption.IGNORE_CASE)
private val SPACES = Regex("""\s+""")
private val EXTENSION = Regex("""\.(mp3|m4a|aac|flac|ogg|opus|wav|wma|webm|mp4|mka)$""", RegexOption.IGNORE_CASE)
/** yt-dlp and similar tools end a file name with the video's ID. */
private val VIDEO_ID = Regex("""\s*(\[[A-Za-z0-9_-]{11}]|-(?=[A-Za-z0-9-]*\d)(?=[A-Za-z0-9-]*[A-Z])[A-Za-z0-9-]{11})$""")
/** "01 - ", "01. " and "1-03 ". A bare number stays, because it can be part of the name. */
private val TRACK_NUMBER = Regex("""^\s*(\d{1,2}-\d{2}\s+|\d{1,3}\s*[.)]\s+|\d{1,3}\s+-\s+|0\d\s+)(?=\S)""")
private val BRACKETS = Regex("""\s*(\([^()]*\)|\[[^\[\]]*]|\{[^{}]*\}|【[^】]*】)""")
private const val NOISE_WORDS =
    "official|oficial|officiel|zyrtare?|video ?clip|videoklip|music video|video|audio|lyrics?|letra|teksti?|visuali[sz]er|" +
        "hd|hq|uhd|4k|1080p|720p|\\d{2,3} ?kbps|free download|explicit|clean|prod\\.?|(\\d{4} )?remaster(ed)?( \\d{4})?|" +
        "album version|single version|radio edit|original mix|full song|new song|out now|premiere"
private val NOISE = Regex("""(?<![\p{L}\d])($NOISE_WORDS)(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
/** The same words after a dash or a bar, as streaming services and video titles write them. */
private val TAIL = Regex("""\s+[-–|•]\s+(?=[^-–|•]*(?<![\p{L}\d])($NOISE_WORDS)(?![\p{L}\d]))[^-–|•]*$|\s*[|•].*$|\s+(official|lyrics?|music)\s+(music\s+)?(video|audio).*$""", RegexOption.IGNORE_CASE)
private const val FEATURED_WORDS = "feat\\.?|ft\\.?|featuring"
private val FEATURED = Regex("""^\s*[(\[{]\s*($FEATURED_WORDS|with)\s""", RegexOption.IGNORE_CASE)
private val FEATURED_TAIL = Regex("""\s+($FEATURED_WORDS)\s+[^-–]*""", RegexOption.IGNORE_CASE)
private val CHANNEL = Regex("""(\s+-\s+topic|\s*vevo|\s+official(\s+channel)?|\s+music)$""", RegexOption.IGNORE_CASE)
private val ARTIST_JOIN = Regex("""\s*[,;/]\s*|\s+(&|x|vs\.?|and|with|$FEATURED_WORDS)\s+""", RegexOption.IGNORE_CASE)
private val SPLIT = Regex("""\s+[-–—]\s+""")
private val VERSION = Regex("""\b(live|unplugged|remix|acoustic|instrumental|karaoke|demo|cover|sped up|slowed|nightcore|a cappella|acapella)\b""")

internal fun MetadataCandidate.songKey(): String =
    "${normalizeMetadataText(coreTitle(title))}\u0000${normalizeMetadataText(artist)}".lowercase(Locale.ROOT)
