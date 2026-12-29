package dev.relay.music.model

/** One thing that is known about a song, such as "producer" and the names of its producers. */
data class SongFact(val label: String, val value: String)

/** What is known about a song beyond the details Relay keeps for every song. Empty when nothing is. */
data class SongInfo(
    val credits: List<SongFact> = emptyList(),
    /** The genre, the label and what kind of file it is. */
    val about: List<SongFact> = emptyList(),
    /** Whether some credits were looked up at MusicBrainz, which then has to be named. */
    val lookedUp: Boolean = false,
    /** Whether credits are being looked up right now. */
    val looking: Boolean = false,
) {
    /** Adds what was looked up. What the song's own file says about a role stays as it is. */
    fun with(found: List<SongFact>): SongInfo {
        val new = found.filter { it.label !in credits.map(SongFact::label) }
        return if (new.isEmpty()) this else copy(credits = songCredits(credits + new), lookedUp = true)
    }
}

/** Puts names with the same role on one line, each name once, and the roles in the order of a record sleeve. */
fun songCredits(credits: List<SongFact>): List<SongFact> = credits
    .filter { it.value.isNotBlank() }
    .groupBy(SongFact::label)
    .map { (role, names) -> SongFact(role, names.flatMap { it.value.split(", ") }.map(String::trim).distinct().joinToString(", ")) }
    .sortedBy { credit -> ROLE_ORDER.indexOf(credit.label).takeIf { it >= 0 } ?: ROLE_ORDER.indexOf(OTHERS) }

private const val OTHERS = "others"
private val ROLE_ORDER = listOf(
    "written by", "composer", "lyrics", "producer", "arranged by", "conductor", OTHERS, "remixed by", "engineer", "mixed by", "mastered by",
)

/** Facts about [this] song that Relay already has. */
fun Track.knownFacts(): List<SongFact> = listOfNotNull(
    albumArtist?.takeIf { it.isNotBlank() && it != artist }?.let { SongFact("album artist", it) },
    releaseDate?.takeIf(String::isNotBlank)?.let { SongFact("released", it) },
    trackNumber?.let { SongFact("track", if (discNumber != null && discNumber > 1) "$it on disc $discNumber" else "$it") },
)
