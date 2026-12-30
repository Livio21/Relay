package dev.relay.music.playback

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import dev.relay.music.model.Track

internal fun Track.mediaId() = "$sourceId:$id"

internal fun Track.asMediaItem(): MediaItem {
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album)
        .setExtras(
            Bundle().apply {
                putString(EXTRA_SOURCE_ID, sourceId)
                putString(EXTRA_TRACK_ID, id)
                durationMs?.let { putLong(EXTRA_DURATION_MS, it) }
                albumArtist?.let { putString(EXTRA_ALBUM_ARTIST, it) }
                releaseDate?.let { putString(EXTRA_RELEASE_DATE, it) }
                artworkHue?.let { putInt(EXTRA_ARTWORK_HUE, it) }
            },
        )
        .apply { artworkUri?.takeIf { it.isNotBlank() }?.let { setArtworkUri(it.toUri()) } }
        .build()
    return MediaItem.Builder()
        .setMediaId(mediaId())
        .setUri(playbackUri)
        .setMediaMetadata(metadata)
        .build()
}

/**
 * Whether [asMediaItem] says the same about both. A queue from the last time lacks what only the library
 * knows, like when a song was added, and that is no reason to hand the whole queue to the player again.
 */
internal fun Track.sameInSession(other: Track): Boolean =
    id == other.id && sourceId == other.sourceId && playbackUri == other.playbackUri && title == other.title && artist == other.artist &&
        album == other.album && albumArtist == other.albumArtist && releaseDate == other.releaseDate &&
        durationMs == other.durationMs && artworkUri == other.artworkUri && artworkHue == other.artworkHue

internal fun MediaItem.asTrack(): Track? {
    val extras = mediaMetadata.extras ?: return null
    val sourceId = extras.getString(EXTRA_SOURCE_ID) ?: return null
    val trackId = extras.getString(EXTRA_TRACK_ID) ?: return null
    return Track(
        id = trackId,
        sourceId = sourceId,
        playbackUri = localConfiguration?.uri?.toString().orEmpty(),
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString().orEmpty(),
        album = mediaMetadata.albumTitle?.toString(),
        albumArtist = extras.getString(EXTRA_ALBUM_ARTIST),
        releaseDate = extras.getString(EXTRA_RELEASE_DATE),
        durationMs = extras.getLong(EXTRA_DURATION_MS).takeIf { it > 0 },
        artworkUri = mediaMetadata.artworkUri?.toString(),
        artworkHue = extras.getInt(EXTRA_ARTWORK_HUE, -1).takeIf { it in 0..359 },
    )
}

private const val EXTRA_SOURCE_ID = "relay.sourceId"
private const val EXTRA_TRACK_ID = "relay.trackId"
private const val EXTRA_DURATION_MS = "relay.durationMs"
private const val EXTRA_ALBUM_ARTIST = "relay.albumArtist"
private const val EXTRA_RELEASE_DATE = "relay.releaseDate"
private const val EXTRA_ARTWORK_HUE = "relay.artworkHue"
