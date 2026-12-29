package dev.relay.music.playback

import android.content.Context
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.Player
import dev.relay.music.extension.extensionStreamPlaceholder
import dev.relay.music.library.LocalMusicSource
import dev.relay.music.library.QueueEntryEntity
import dev.relay.music.library.UserLibraryStore
import dev.relay.music.model.Track
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The queue as it was left, for the app and for the service when the widget starts it alone. */
internal suspend fun savedQueue(context: Context): SavedPlace? = withContext(Dispatchers.IO) {
    val dao = UserLibraryStore.database(context).userLibraryDao()
    if (dao.settingsSnapshot()?.asSettings()?.resumeQueue == false) return@withContext null
    val state = dao.queueState() ?: return@withContext null
    val entries = dao.queueEntries()
    val downloads = dao.offlineDownloadList().associate { "${it.sourceId}\u0000${it.trackId}" to it.documentUri }
    // Music that played on after the app was closed is only known to the playback service.
    val heard = dao.nowPlayingSnapshot()
    val heardAt = entries.indices.filter { "${entries[it].sourceId}:${entries[it].trackId}" == heard?.trackKey }.minByOrNull { abs(it - state.currentIndex) }
    val index = heardAt ?: state.currentIndex
    val position = if (heardAt != null && (heard!!.positionMs > 0 || heardAt != state.currentIndex)) heard.positionMs else state.positionMs
    // Only the songs from the current one on are looked up now; the library check that follows finds the others.
    var found = false
    savedPlace(entries.withIndex().toList(), index, position) { (at, entry) ->
        entry.asRestoredTrack(context, downloads, check = at >= index && !found)?.also { if (at >= index) found = true }
    }
}

/**
 * Rebuilds a queued track from its stored snapshot. A file plays from its own address while it is
 * still there, a remote track gets a placeholder the playback service resolves, the rest is dropped.
 */
private fun QueueEntryEntity.asRestoredTrack(context: Context, downloads: Map<String, String>, check: Boolean): Track? {
    val track = Track(
        id = trackId,
        sourceId = sourceId,
        playbackUri = "",
        title = title ?: trackId,
        artist = artist ?: "Unknown artist",
        album = album,
        albumArtist = albumArtist,
        releaseDate = releaseDate,
        durationMs = durationMs,
        artworkUri = artworkUri,
        artworkHue = artworkHue,
    )
    val file = downloads["$sourceId\u0000$trackId"] ?: trackId.takeIf { sourceId == LocalMusicSource.ID }
    val uri = file?.takeIf { !check || DocumentFile.fromSingleUri(context, it.toUri())?.exists() == true }
        ?: track.extensionStreamPlaceholder()
        ?: return null
    return track.copy(playbackUri = uri)
}

/** Repeat and shuffle as they were left. */
internal object SavedModes {
    private const val REPEAT = "repeat"
    private const val SHUFFLE = "shuffle"

    private fun saved(context: Context) = context.getSharedPreferences("relay_playback_modes", Context.MODE_PRIVATE)

    /** True when shuffle changed, which the widget shows. */
    fun save(context: Context, repeat: RepeatMode, shuffle: Boolean): Boolean {
        val changed = shuffle(context) != shuffle
        if (changed || repeat(context) != repeat) saved(context).edit { putString(REPEAT, repeat.name).putBoolean(SHUFFLE, shuffle) }
        return changed
    }

    fun repeat(context: Context): RepeatMode =
        RepeatMode.entries.firstOrNull { it.name == saved(context).getString(REPEAT, null) } ?: RepeatMode.OFF

    fun shuffle(context: Context): Boolean = saved(context).getBoolean(SHUFFLE, false)
}
