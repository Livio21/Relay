package dev.relay.music.model

/** A detail that a match can change, one tick on the page that compares them. */
enum class DetailField(val label: String) {
    COVER("cover"),
    TITLE("title"),
    ARTIST("artist"),
    ALBUM("album"),
    ALBUM_ARTIST("album artist"),
    TRACK_NUMBER("track number"),
    DISC_NUMBER("disc number"),
}

/** Where the search for one song's details stands. */
data class MetadataFind(
    val searching: Boolean = false,
    /** The service turned the search away for now, and it is being asked again. */
    val busy: Boolean = false,
    /** Best first. Empty after a search means that nothing fits, unless [problem] says otherwise. */
    val matches: List<MetadataCandidate> = emptyList(),
    /** The first match is this song, not only one that looks like it. */
    val sure: Boolean = false,
    /** Why the search could not be done, which says nothing about whether the song is there. */
    val problem: String? = null,
    /** Details that were changed in Relay before. They are never replaced without a tick. */
    val edited: Set<DetailField> = emptySet(),
    /** Details from a match were saved since the search. */
    val saved: Boolean = false,
)

data class DetailChange(val field: DetailField, val now: String?, val found: String)

/** The details of [match] to save for [track]. */
data class DetailChoice(val track: Track, val match: MetadataCandidate, val fields: Set<DetailField>)

/** What [match] would change on this song. Details that already agree are left out. */
fun Track.changesFrom(match: MetadataCandidate): List<DetailChange> = buildList {
    fun compare(field: DetailField, now: String?, found: String?) {
        if (!found.isNullOrBlank() && found != now) add(DetailChange(field, now.takeIf { it.isMeaningfulMetadata() }, found))
    }
    compare(DetailField.COVER, artworkUri, match.artworkUri)
    compare(DetailField.TITLE, title, match.title)
    compare(DetailField.ARTIST, artist, match.artist)
    compare(DetailField.ALBUM, album, match.album)
    compare(DetailField.ALBUM_ARTIST, albumArtist, match.albumArtist)
    compare(DetailField.TRACK_NUMBER, trackNumber?.toString(), match.trackNumber?.toString())
    compare(DetailField.DISC_NUMBER, discNumber?.toString(), match.discNumber?.toString())
}

/**
 * The ticks a comparison starts with: all but a cover that is there, whatever was edited before, and
 * the album when it is only a collection that the song also appeared on.
 */
fun Track.suggestedFields(match: MetadataCandidate, edited: Set<DetailField>): Set<DetailField> =
    changesFrom(match).filter { change ->
        (change.now == null || (change.field != DetailField.COVER && change.field !in edited)) &&
            (!match.compilation || match.album == album || change.field in setOf(DetailField.TITLE, DetailField.ARTIST))
    }.mapTo(linkedSetOf()) { it.field }

/** Adds [fields] of [match] to what is saved, and leaves every other saved detail alone. */
fun MetadataOverride.withMatch(match: MetadataCandidate, fields: Set<DetailField>): MetadataOverride {
    fun <T> pick(field: DetailField, found: T?, saved: T?): T? = if (field in fields) found ?: saved else saved
    val sameSong = DetailField.TITLE in fields || DetailField.ARTIST in fields || musicBrainzId == null
    return copy(
        title = pick(DetailField.TITLE, match.title, title),
        artist = pick(DetailField.ARTIST, match.artist, artist),
        album = pick(DetailField.ALBUM, match.album, album),
        albumArtist = pick(DetailField.ALBUM_ARTIST, match.albumArtist, albumArtist),
        artworkUri = pick(DetailField.COVER, match.artworkUri, artworkUri),
        trackNumber = pick(DetailField.TRACK_NUMBER, match.trackNumber, trackNumber),
        discNumber = pick(DetailField.DISC_NUMBER, match.discNumber, discNumber),
        musicBrainzId = if (sameSong) match.recordingId.ifEmpty { musicBrainzId } else musicBrainzId,
        musicBrainzArtistId = pick(DetailField.ARTIST, match.artistId, musicBrainzArtistId),
        musicBrainzReleaseId = pick(DetailField.ALBUM, match.releaseId, musicBrainzReleaseId),
    )
}

/**
 * Adds what was typed by hand to what is saved. Null leaves a detail as it is; an empty text or a
 * zero takes the edit away, so the file's own value shows again.
 */
fun MetadataOverride.withEdits(edits: MetadataOverride): MetadataOverride {
    fun text(edit: String?, saved: String?) = if (edit == null) saved else edit.trim().ifEmpty { null }
    fun number(edit: Int?, saved: Int?) = if (edit == null) saved else edit.takeIf { it > 0 }
    return copy(
        title = text(edits.title, title),
        artist = text(edits.artist, artist),
        album = text(edits.album, album),
        albumArtist = text(edits.albumArtist, albumArtist),
        artworkUri = text(edits.artworkUri, artworkUri),
        trackNumber = number(edits.trackNumber, trackNumber),
        discNumber = number(edits.discNumber, discNumber),
        // The ID names one artist, so it goes when the name is typed over.
        musicBrainzArtistId = musicBrainzArtistId.takeIf { edits.artist == null },
    )
}

/** Which details of this saved edit differ from what the song has by itself in [original]. */
fun MetadataOverride.editedFields(original: Track): Set<DetailField> = buildSet {
    fun check(field: DetailField, edit: Any?, own: Any?) { if (edit != null && edit != "" && edit != own) add(field) }
    check(DetailField.COVER, artworkUri, original.artworkUri)
    check(DetailField.TITLE, title, original.title)
    check(DetailField.ARTIST, artist, original.artist)
    check(DetailField.ALBUM, album, original.album)
    check(DetailField.ALBUM_ARTIST, albumArtist, original.albumArtist)
    check(DetailField.TRACK_NUMBER, trackNumber, original.trackNumber)
    check(DetailField.DISC_NUMBER, discNumber, original.discNumber)
}

/**
 * The match to offer for each of [finds]. One song is on many releases, so songs that are looked up
 * as an album get the release that holds most of them instead of a different one each.
 */
fun matchesTogether(finds: List<MetadataFind>, oneAlbum: Boolean): List<MetadataCandidate?> {
    val sameSong = finds.map { find ->
        val top = find.matches.firstOrNull()
        find.matches.filter { it.title.equals(top?.title, ignoreCase = true) && it.artist.equals(top?.artist, ignoreCase = true) }
    }
    val shared = if (!oneAlbum) null else sameSong
        .flatMap { matches -> matches.mapNotNull { it.releaseId }.distinct() }
        .groupingBy { it }.eachCount()
        .maxByOrNull { it.value }
        ?.takeIf { it.value * 2 > finds.count { find -> find.matches.isNotEmpty() } }?.key
    return sameSong.map { matches -> matches.firstOrNull { shared != null && it.releaseId == shared } ?: matches.firstOrNull() }
}
