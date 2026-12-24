package dev.relay.music.metadata

import android.content.Context
import android.graphics.BitmapFactory
import dev.relay.music.library.MetadataLookupEntity
import dev.relay.music.library.MetadataOverrideEntity
import dev.relay.music.library.RelayArtwork
import dev.relay.music.library.UserLibraryDao
import dev.relay.music.model.MetadataCandidate
import dev.relay.music.model.MetadataOverride
import dev.relay.music.model.Track
import dev.relay.music.model.gapsFilledFrom
import dev.relay.music.model.isMeaningfulMetadata
import dev.relay.music.model.withMetadataOverride
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Review-only metadata repair: resolves and caches artwork, persists user-confirmed overrides,
 * and serves MusicBrainz candidates through the host-owned lookup cache. UI state stays with
 * the caller; original audio files are never touched.
 */
class MetadataRepairCoordinator(
    private val context: Context,
    private val dao: UserLibraryDao,
    private val musicBrainzApi: MusicBrainzApi,
    private val appleSearchApi: AppleSearchApi,
) {
    class SavedOverride(val updatedTrack: Track, val artworkError: Throwable?)

    sealed interface SearchOutcome {
        data class Candidates(
            val candidates: List<MetadataCandidate>,
            /** Something about the match, such as the album, is one of several. */
            val reviewRequired: Boolean,
            val songIsSure: Boolean,
        ) : SearchOutcome
        data class Failure(val message: String) : SearchOutcome
    }

    suspend fun saveOverride(track: Track, override: MetadataOverride): SavedOverride {
        val artworkResult = withContext(Dispatchers.IO) {
            val primary = when (val artwork = override.artworkUri) {
                null -> Result.success(null)
                else -> when {
                    artwork.startsWith("https://", ignoreCase = true) -> runCatching { ArtworkCache.fetchLargest(context, artwork) }
                    artwork.startsWith("http://", ignoreCase = true) -> Result.failure(IllegalArgumentException("Artwork must use HTTPS."))
                    else -> Result.success(artwork)
                }
            }
            primary.recoverCatching { error ->
                val fallbackUrl = appleSearchApi.artwork(
                    title = override.title ?: track.title,
                    artist = override.artist ?: track.artist,
                    album = override.album ?: track.album,
                ).getOrNull() ?: throw error
                ArtworkCache.fetchLargest(context, fallbackUrl)
            }
        }
        // A cover that can't be fetched must not take away the one that was there.
        val artworkUri = artworkResult.getOrElse { saved(track)?.artworkUri }
        withContext(Dispatchers.IO) {
            dao.saveMetadataOverride(
                MetadataOverrideEntity(
                    sourceId = track.sourceId,
                    trackId = track.id,
                    title = override.title,
                    artist = override.artist,
                    album = override.album,
                    albumArtist = override.albumArtist,
                    artworkUri = artworkUri,
                    musicBrainzId = override.musicBrainzId,
                    trackNumber = override.trackNumber,
                    discNumber = override.discNumber,
                    musicBrainzReleaseId = override.musicBrainzReleaseId,
                    musicBrainzArtistId = override.musicBrainzArtistId,
                ),
            )
        }
        return SavedOverride(
            updatedTrack = track.withMetadataOverride(override.copy(artworkUri = artworkUri)),
            artworkError = artworkResult.exceptionOrNull(),
        )
    }

    private fun MetadataCandidateRanking.outcome() =
        SearchOutcome.Candidates(candidates.distinctBy { listOf(it.songKey(), it.album, it.compilation) }.take(SHOWN_MATCHES), reviewRequired, songIsSure)

    suspend fun saved(track: Track): MetadataOverrideEntity? =
        withContext(Dispatchers.IO) { dao.metadataOverride(track.sourceId, track.id) }

    /** Puts a song's saved details back to [entry], or to none at all. */
    suspend fun restore(track: Track, entry: MetadataOverrideEntity?) = withContext(Dispatchers.IO) {
        if (entry != null) dao.saveMetadataOverride(entry) else dao.removeMetadataOverride(track.sourceId, track.id)
    }

    /** Serves the cached lookup when the source revision and query still match; otherwise MusicBrainz. */
    suspend fun search(track: Track, title: String, artist: String, refresh: Boolean = false, onBusy: () -> Unit = {}): SearchOutcome {
        val target = MetadataSearchTarget(
            title = title,
            artist = artist,
            album = track.album,
            durationMs = track.durationMs,
            trackNumber = track.trackNumber,
            discNumber = track.discNumber,
            recordingId = track.musicBrainzId,
            releaseId = track.musicBrainzReleaseId,
        )
        val fingerprint = metadataSearchCacheKey(target)
        val now = System.currentTimeMillis()
        if (!refresh) {
            val cached = withContext(Dispatchers.IO) {
                dao.metadataLookup(track.sourceId, track.id)
                    ?.takeIf { it.sourceRevision == track.sourceRevision && it.queryFingerprint == fingerprint && it.expiresAtEpochMs > now }
                    ?: dao.metadataLookupForQuery(fingerprint, now)
            }?.candidates()
            if (cached != null) {
                val ranking = rankMetadataCandidates(target, cached)
                return ranking.outcome()
            }
        }
        return musicBrainzApi.search(target, refresh, onBusy).fold(
            onSuccess = { ranking ->
                // An empty answer isn't kept: trying again has to ask again.
                if (ranking.ranked.isNotEmpty()) withContext(Dispatchers.IO) {
                    dao.saveMetadataLookup(
                        MetadataLookupEntity(
                            track.sourceId, track.id, track.sourceRevision, fingerprint,
                            ranking.candidates.toCacheJson(), System.currentTimeMillis() + METADATA_CACHE_MS,
                        ),
                    )
                }
                ranking.outcome()
            },
            onFailure = { error -> SearchOutcome.Failure(searchProblem(error)) },
        )
    }

    /**
     * Fills the gaps of [incomplete] songs from matches that need no review, then looks for larger
     * covers among the matches already saved for [library]. MusicBrainz sets the pace: one search
     * a second.
     */
    suspend fun fillGaps(
        incomplete: List<Track>,
        library: List<Track>,
        onProgress: (String) -> Unit,
    ): FillResult {
        var filled = 0
        var failuresInARow = 0
        var checked = 0
        for (track in incomplete) {
            checked++
            onProgress("Checking song $checked of ${incomplete.size}")
            if (!track.title.isMeaningfulMetadata()) continue
            when (val outcome = search(track, track.title, track.artist)) {
                is SearchOutcome.Failure -> {
                    // Three in a row means the service or the connection is down, not the song.
                    if (++failuresInARow == MAX_FAILURES_IN_A_ROW) return FillResult(incomplete.size, filled, 0, outcome.message)
                }
                is SearchOutcome.Candidates -> {
                    failuresInARow = 0
                    val match = outcome.candidates.firstOrNull()?.takeUnless { outcome.reviewRequired } ?: continue
                    val saved = withContext(Dispatchers.IO) { dao.metadataOverride(track.sourceId, track.id) }?.asOverride()
                    val edits = track.gapsFilledFrom(match, saved)
                    if (edits != saved) {
                        saveOverride(track, edits)
                        filled++
                    }
                }
            }
        }
        val covers = withContext(Dispatchers.IO) { sharpenCovers(library, onProgress) }
        return FillResult(incomplete.size, filled, covers, null)
    }

    /**
     * Swaps the 250 pixel covers that older versions saved with a match. A cover you picked, or one
     * inside the audio file, is not one of those and stays.
     */
    private suspend fun sharpenCovers(library: List<Track>, onProgress: (String) -> Unit): Int {
        val keys = library.mapTo(hashSetOf()) { it.sourceId to it.id }
        val small = dao.metadataOverrides().filter { override ->
            override.musicBrainzReleaseId != null && (override.sourceId to override.trackId) in keys &&
                RelayArtwork.fileOf(override.artworkUri)
                    ?.let { it.name.startsWith("remote-") && longestSide(it) in 1..OLD_COVER_SIZE } == true
        }
        var replaced = 0
        small.forEachIndexed { index, override ->
            onProgress("Checking cover ${index + 1} of ${small.size}")
            coroutineContext.ensureActive()
            val url = "https://coverartarchive.org/release/${override.musicBrainzReleaseId}/front"
            val larger = runCatching { ArtworkCache.fetchLargest(context, url) }.getOrNull() ?: return@forEachIndexed
            if (RelayArtwork.fileOf(larger)?.let(::longestSide) ?: 0 <= OLD_COVER_SIZE) return@forEachIndexed
            dao.saveMetadataOverride(override.copy(artworkUri = larger))
            replaced++
        }
        return replaced
    }

    private fun longestSide(cover: File): Int = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        .also { BitmapFactory.decodeFile(cover.path, it) }
        .let { maxOf(it.outWidth, it.outHeight) }

    data class FillResult(val checked: Int, val filled: Int, val covers: Int, val stoppedBy: String?) {
        fun summary(): String = buildList {
            stoppedBy?.let { add("Stopped early. $it") }
            add("Filled $filled of $checked songs with gaps.")
            if (covers > 0) add("Improved $covers cover${if (covers == 1) "" else "s"}.")
            if (filled < checked) add("The rest wait for your review.")
        }.joinToString(" ")
    }

    /** Marks the track's review as suppressed until its source revision changes. */
    suspend fun suppressReview(track: Track) = withContext(Dispatchers.IO) {
        val existing = dao.metadataLookup(track.sourceId, track.id)
        dao.saveMetadataLookup(
            (existing ?: MetadataLookupEntity(track.sourceId, track.id, track.sourceRevision, "", "[]", Long.MAX_VALUE))
                .copy(sourceRevision = track.sourceRevision, suppressed = true),
        )
    }

    private companion object {
        const val MAX_FAILURES_IN_A_ROW = 3
        const val SHOWN_MATCHES = 12
        const val OLD_COVER_SIZE = 250
        const val METADATA_CACHE_MS = 7 * 24 * 60 * 60 * 1000L
    }
}

private fun MetadataLookupEntity.candidates(): List<MetadataCandidate>? = runCatching {
    JSONArray(candidatesJson).let { array ->
        List(array.length()) { index ->
            array.getJSONObject(index).let { item ->
                MetadataCandidate(
                    title = item.getString("title"),
                    artist = item.getString("artist"),
                    album = item.optString("album").takeIf { it.isNotBlank() },
                    albumArtist = item.optString("albumArtist").takeIf { it.isNotBlank() },
                    recordingId = item.getString("recordingId"),
                    releaseId = item.optString("releaseId").takeIf { it.isNotBlank() },
                    artworkUri = item.optString("artworkUri").takeIf { it.isNotBlank() },
                    trackNumber = item.optInt("trackNumber").takeIf { it > 0 },
                    discNumber = item.optInt("discNumber").takeIf { it > 0 },
                    durationMs = item.optLong("durationMs").takeIf { it > 0 },
                    artistId = item.optString("artistId").takeIf { it.isNotBlank() },
                    releaseDate = item.optString("releaseDate").takeIf { it.isNotBlank() },
                    compilation = item.optBoolean("compilation"),
                    official = item.optBoolean("official", true),
                    single = item.optBoolean("single"),
                    note = item.optString("note").takeIf { it.isNotBlank() },
                )
            }
        }
    }
}.getOrNull()

private fun List<MetadataCandidate>.toCacheJson(): String = JSONArray(map { candidate ->
    JSONObject()
        .put("title", candidate.title)
        .put("artist", candidate.artist)
        .put("album", candidate.album)
        .put("albumArtist", candidate.albumArtist)
        .put("recordingId", candidate.recordingId)
        .put("releaseId", candidate.releaseId)
        .put("artworkUri", candidate.artworkUri)
        .put("trackNumber", candidate.trackNumber)
        .put("discNumber", candidate.discNumber)
        .put("durationMs", candidate.durationMs)
        .put("artistId", candidate.artistId)
        .put("releaseDate", candidate.releaseDate)
        .put("compilation", candidate.compilation)
        .put("official", candidate.official)
        .put("single", candidate.single)
        .put("note", candidate.note)
}).toString()
