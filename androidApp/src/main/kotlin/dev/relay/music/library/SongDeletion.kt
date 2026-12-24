package dev.relay.music.library

import android.content.Context
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import dev.relay.music.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

data class SongId(val sourceId: String, val trackId: String)

/**
 * Deletes the files of [tracks] and then forgets the songs. A song whose file could not be deleted
 * keeps everything, so nothing is lost when Android refuses. Returns the ids that are gone.
 */
internal suspend fun deleteSongs(
    tracks: List<Track>,
    dao: UserLibraryDao,
    deleteFile: (String) -> Boolean,
): Set<SongId> = withContext(Dispatchers.IO + NonCancellable) {
    val gone = songsToForget(tracks.filter { deleteFile(it.id) }, dao.offlineDownloadList())
    if (gone.isNotEmpty()) dao.forgetSongs(gone)
    gone
}

/** A downloaded song is known twice: as the file in the library, and as the source's song. */
internal fun songsToForget(deleted: List<Track>, downloads: List<OfflineDownloadEntity>): Set<SongId> {
    val files = deleted.mapTo(mutableSetOf()) { it.id }
    return deleted.mapTo(mutableSetOf()) { SongId(it.sourceId, it.id) } +
        downloads.filter { it.documentUri in files }.map { SongId(it.sourceId, it.trackId) }
}

/** The playlists that lose songs, each with what is left of it, numbered from the top again. */
internal fun playlistsWithout(entries: List<PlaylistEntryEntity>, songs: Set<SongId>): Map<Long, List<PlaylistEntryEntity>> =
    entries.groupBy { it.playlistId }.mapNotNull { (playlistId, all) ->
        val left = all.filterNot { SongId(it.sourceId, it.trackId) in songs }
        if (left.size == all.size) null
        else playlistId to left.sortedBy { it.position }.mapIndexed { index, entry -> entry.copy(position = index) }
    }.toMap()

/** Goes through the folder access given to Relay; false when Android refuses or the file stays. */
internal fun deleteDocument(context: Context, uri: String): Boolean =
    runCatching { DocumentFile.fromSingleUri(context, uri.toUri())?.delete() == true }.getOrDefault(false)

internal fun deletionMessage(asked: Int, deleted: Int): String = when {
    deleted == 0 && asked == 1 -> "Android wouldn't let Relay delete this file. Choose the folder again in settings."
    deleted == 0 -> "Android wouldn't let Relay delete these files. Choose the folder again in settings."
    deleted < asked -> "Deleted $deleted of $asked. Android wouldn't let Relay delete the others."
    deleted == 1 -> "Deleted 1 song from the phone."
    else -> "Deleted $deleted songs from the phone."
}
