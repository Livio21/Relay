package dev.relay.music.model

enum class MetadataHealth {
    COMPLETE,
    NEEDS_REVIEW,
}

enum class MetadataIssue {
    TITLE,
    ARTIST,
    ALBUM,
    ALBUM_ARTIST,
    ARTWORK,
    ARTWORK_UNREADABLE,
    ALBUM_GROUP_CONFLICT,
    UNREVIEWED_PROVIDER_SUGGESTION,
}

data class MetadataOverride(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val artworkUri: String? = null,
    val musicBrainzId: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val musicBrainzReleaseId: String? = null,
    val musicBrainzArtistId: String? = null,
)

data class MetadataCandidate(
    val title: String,
    val artist: String,
    val album: String?,
    val albumArtist: String?,
    val recordingId: String,
    val releaseId: String? = null,
    val artworkUri: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val durationMs: Long? = null,
    /** The first credited artist, whose picture the playing screen shows. */
    val artistId: String? = null,
    val releaseDate: String? = null,
    /** A best-of or a various artists album, which is rarely the one wanted. */
    val compilation: Boolean = false,
    /** False for bootlegs and promotional copies. */
    val official: Boolean = true,
    val single: Boolean = false,
    /** What tells this recording apart, such as "live" or a remaster. */
    val note: String? = null,
)

/** Metadata supplied by a trusted source separately from the embedded/source [Track] snapshot. */
data class TrackMetadataLayer(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val releaseDate: String? = null,
    val durationMs: Long? = null,
    val artworkUri: String? = null,
    val artworkHue: Int? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val musicBrainzId: String? = null,
    val musicBrainzReleaseId: String? = null,
    val musicBrainzArtistId: String? = null,
)

data class DisplayTrackMetadata(
    val title: String = "Untitled track",
    val artist: String = "Unknown artist",
    val album: String = "Unknown album",
)

data class EffectiveTrackMetadata(
    val track: Track,
    val display: DisplayTrackMetadata,
) {
    val trackerEligible: Boolean
        get() = track.title.isMeaningfulMetadata() && track.artist.isMeaningfulMetadata()
}

/** Inputs that are known only after bounded local/provider checks; null means artwork was not checked. */
data class MetadataHealthSignals(
    val artworkReadable: Boolean? = null,
    val hasAlbumGroupConflict: Boolean = false,
    val hasUnreviewedProviderSuggestion: Boolean = false,
)

/**
 * Resolves user override -> trusted source -> embedded/source metadata. Display fallbacks are
 * returned separately and never replace canonical fields or the track's playback identity.
 */
fun Track.resolveEffectiveMetadata(
    userOverride: MetadataOverride? = null,
    trustedSource: TrackMetadataLayer? = null,
    displayFallback: DisplayTrackMetadata = DisplayTrackMetadata(),
): EffectiveTrackMetadata {
    val overrideArtwork = userOverride?.artworkUri.presentText()
    val trustedArtwork = trustedSource?.artworkUri.presentText()
    val embeddedArtwork = artworkUri.presentText()
    val (resolvedArtwork, resolvedArtworkHue) = when {
        overrideArtwork != null -> overrideArtwork to null
        trustedArtwork != null -> trustedArtwork to trustedSource?.artworkHue
        else -> embeddedArtwork to artworkHue.takeIf { embeddedArtwork != null }
    }
    val resolved = copy(
        title = firstText(userOverride?.title, trustedSource?.title, title).orEmpty(),
        artist = firstText(userOverride?.artist, trustedSource?.artist, artist).orEmpty(),
        album = firstText(userOverride?.album, trustedSource?.album, album),
        albumArtist = firstText(userOverride?.albumArtist, trustedSource?.albumArtist, albumArtist),
        releaseDate = trustedSource?.releaseDate.presentText() ?: releaseDate.presentText(),
        durationMs = trustedSource?.durationMs ?: durationMs,
        artworkUri = resolvedArtwork,
        artworkHue = resolvedArtworkHue,
        trackNumber = userOverride?.trackNumber ?: trustedSource?.trackNumber ?: trackNumber,
        discNumber = userOverride?.discNumber ?: trustedSource?.discNumber ?: discNumber,
        musicBrainzId = firstText(userOverride?.musicBrainzId, trustedSource?.musicBrainzId, musicBrainzId),
        musicBrainzReleaseId = firstText(
            userOverride?.musicBrainzReleaseId,
            trustedSource?.musicBrainzReleaseId,
            musicBrainzReleaseId,
        ),
        musicBrainzArtistId = firstText(
            userOverride?.musicBrainzArtistId,
            trustedSource?.musicBrainzArtistId,
            musicBrainzArtistId,
        ),
    )
    return EffectiveTrackMetadata(
        track = resolved,
        display = DisplayTrackMetadata(
            title = resolved.title.takeIf { it.isMeaningfulMetadata() } ?: displayFallback.title,
            artist = resolved.artist.takeIf { it.isMeaningfulMetadata() } ?: displayFallback.artist,
            album = resolved.album.takeIf { it.isMeaningfulMetadata() } ?: displayFallback.album,
        ),
    )
}

fun Track.withMetadataOverride(override: MetadataOverride?): Track =
    resolveEffectiveMetadata(userOverride = override).track

/**
 * The edits to save when [match] is trusted to fill this song's gaps. Whatever is already saved
 * or already shown stays as it is.
 */
fun Track.gapsFilledFrom(match: MetadataCandidate, saved: MetadataOverride?): MetadataOverride {
    val edits = saved ?: MetadataOverride()
    fun fill(edit: String?, shown: String?, found: String?) =
        edit.presentText() ?: found.takeUnless { shown.isMeaningfulMetadata() }
    return edits.copy(
        title = fill(edits.title, title, match.title),
        artist = fill(edits.artist, artist, match.artist),
        album = fill(edits.album, album, match.album),
        albumArtist = fill(edits.albumArtist, albumArtist, match.albumArtist),
        artworkUri = fill(edits.artworkUri, artworkUri, match.artworkUri),
        trackNumber = edits.trackNumber ?: match.trackNumber.takeIf { trackNumber == null },
        discNumber = edits.discNumber ?: match.discNumber.takeIf { discNumber == null },
        musicBrainzId = fill(edits.musicBrainzId, musicBrainzId, match.recordingId),
        musicBrainzReleaseId = fill(edits.musicBrainzReleaseId, musicBrainzReleaseId, match.releaseId),
        musicBrainzArtistId = fill(edits.musicBrainzArtistId, musicBrainzArtistId, match.artistId),
    )
}

fun EffectiveTrackMetadata.metadataIssues(
    signals: MetadataHealthSignals = MetadataHealthSignals(),
): Set<MetadataIssue> = buildSet {
    if (!track.title.isMeaningfulMetadata()) add(MetadataIssue.TITLE)
    if (!track.artist.isMeaningfulMetadata()) add(MetadataIssue.ARTIST)
    if (!track.album.isMeaningfulMetadata()) add(MetadataIssue.ALBUM)
    if (track.album.isMeaningfulMetadata() && !track.albumArtist.isMeaningfulMetadata()) {
        add(MetadataIssue.ALBUM_ARTIST)
    }
    if (track.artworkUri.isNullOrBlank()) {
        add(MetadataIssue.ARTWORK)
    } else if (signals.artworkReadable == false) {
        add(MetadataIssue.ARTWORK_UNREADABLE)
    }
    if (signals.hasAlbumGroupConflict) add(MetadataIssue.ALBUM_GROUP_CONFLICT)
    if (signals.hasUnreviewedProviderSuggestion) add(MetadataIssue.UNREVIEWED_PROVIDER_SUGGESTION)
}

fun String?.isMeaningfulMetadata(): Boolean =
    !isNullOrBlank() && trim().lowercase() !in GENERIC_METADATA

fun Track.metadataIssues(signals: MetadataHealthSignals = MetadataHealthSignals()): Set<MetadataIssue> =
    resolveEffectiveMetadata().metadataIssues(signals)

fun EffectiveTrackMetadata.metadataHealth(signals: MetadataHealthSignals = MetadataHealthSignals()): MetadataHealth =
    if (metadataIssues(signals).isEmpty()) MetadataHealth.COMPLETE else MetadataHealth.NEEDS_REVIEW

fun Track.metadataHealth(signals: MetadataHealthSignals = MetadataHealthSignals()): MetadataHealth =
    resolveEffectiveMetadata().metadataHealth(signals)

private fun firstText(first: String?, second: String?, third: String?): String? =
    first.presentText() ?: second.presentText() ?: third.presentText()

private fun String?.presentText(): String? = this?.takeIf { it.isNotBlank() }

private val GENERIC_METADATA = setOf(
    "<unknown>",
    "unknown",
    "unknown album",
    "unknown artist",
    "unknown title",
    "untitled",
    "untitled track",
)
