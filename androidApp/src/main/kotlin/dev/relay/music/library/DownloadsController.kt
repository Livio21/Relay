package dev.relay.music.library

import android.content.Context
import android.widget.Toast
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import dev.relay.music.extension.ExtensionCatalogEntry
import dev.relay.music.extension.ExtensionSourceCoordinator
import dev.relay.music.extension.InstalledExtension
import dev.relay.music.metadata.ArtworkCache
import dev.relay.music.model.OfflineDownloadEvictionEntry
import dev.relay.music.model.Track
import dev.relay.music.model.isMeaningfulMetadata
import dev.relay.music.model.offlineDownloadsToEvict
import dev.relay.music.platform.UserMessenger
import dev.relay.music.settings.RelaySettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Offline download management: saving details, deletion, storage limits, automatic cleanup. */
internal class DownloadsController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val dao: UserLibraryDao,
    private val currentSettings: () -> RelaySettings,
    private val modifySettings: suspend ((RelaySettings) -> RelaySettings) -> Unit,
    private val onLibraryChanged: () -> Unit,
    private val messenger: UserMessenger,
    private val sources: ExtensionSourceCoordinator,
    private val enabledSources: () -> List<Pair<InstalledExtension, ExtensionCatalogEntry>>,
) {
    /** Records a finished download with everything the source said about it. */
    suspend fun save(track: Track, file: RemoteTrackDownloadResult.Success) = withContext(Dispatchers.IO) {
        val previous = dao.offlineDownload(track.sourceId, track.id)
        val download = OfflineDownloadEntity(
            sourceId = track.sourceId,
            trackId = track.id,
            documentUri = file.documentUri,
            mimeType = file.mimeType,
            sizeBytes = file.sizeBytes,
            downloadedAtEpochMs = System.currentTimeMillis(),
            title = track.title,
            artworkUri = previous?.artworkUri,
            artworkHue = previous?.artworkHue,
        )
        val saved = saveDetails(download, track)
        // The song is kept as it was downloaded when its file can't take the details.
        val written = SongFiles.write(
            context,
            saved.documentUri,
            track.copy(
                id = saved.documentUri, title = saved.title.orEmpty(), artist = saved.artist.orEmpty(), album = saved.album,
                albumArtist = saved.albumArtist, releaseDate = saved.releaseDate, artworkUri = saved.artworkUri,
            ),
        )
        if (written is RewriteResult.Written) dao.saveOfflineDownload(saved.copy(sizeBytes = written.sizeBytes))
        if (previous != null && previous.documentUri != file.documentUri) deleteFile(previous)
    }

    /** What the song's source says about it now, with its cover saved. Null when the source doesn't have it any more. */
    suspend fun askSourceAgain(download: OfflineDownloadEntity): Track? {
        val title = download.title?.takeIf { it.isMeaningfulMetadata() } ?: return null
        val known = Track(id = download.trackId, sourceId = download.sourceId, playbackUri = "", title = title, artist = "")
        val found = sources.findAgain(known, enabledSources()) ?: return null
        return withContext(Dispatchers.IO) { found.copy(artworkUri = saveDetails(download, found).artworkUri) }
    }

    /** The text is saved before the cover is fetched, so a slow or missing cover costs nothing else. */
    private suspend fun saveDetails(download: OfflineDownloadEntity, details: Track): OfflineDownloadEntity {
        val described = download.withDetails(details)
        dao.saveOfflineDownload(described)
        val cover = sources.prepareCover(details, enabledSources())
            ?.let { runCatching { ArtworkCache.fetch(context, it.url, it.headers) }.getOrNull() }
            ?: return described
        return described.copy(
            artworkUri = cover,
            artworkHue = RelayArtwork.fileOf(cover)?.let { artworkHue(it.readBytes()) },
        ).also { dao.saveOfflineDownload(it) }
    }

    /** Removes the file, its row, and its cover unless another song still shows that cover. */
    private suspend fun remove(download: OfflineDownloadEntity) {
        deleteFile(download)
        dao.deleteOfflineDownload(download.sourceId, download.trackId)
        val cover = download.artworkUri ?: return
        if (cover !in dao.savedArtworkUris()) RelayArtwork.fileOf(cover)?.delete()
    }

    private fun deleteFile(download: OfflineDownloadEntity) {
        runCatching { DocumentFile.fromSingleUri(context, download.documentUri.toUri())?.delete() }
            .onFailure { messenger.quietError("Could not delete download file", it) }
    }

    fun delete(sourceId: String, trackId: String) {
        scope.launch {
            val removed = withContext(Dispatchers.IO) {
                val entity = dao.offlineDownload(sourceId, trackId) ?: return@withContext false
                remove(entity)
                true
            }
            if (removed) {
                onLibraryChanged()
                messenger.info("Download removed.")
            }
        }
    }

    fun deleteAll() {
        scope.launch {
            withContext(Dispatchers.IO) {
                dao.offlineDownloadList().forEach { remove(it) }
            }
            onLibraryChanged()
            messenger.info("Downloads removed.")
        }
    }

    fun setStorageLimit(limitGb: Int) {
        scope.launch(Dispatchers.IO) {
            modifySettings { it.copy(downloadStorageLimitGb = limitGb) }
            val settings = currentSettings()
            if (settings.downloadAutoCleanup && limitGb > 0) {
                enforceStorageLimit(limitGb)
            }
        }
    }

    fun setAutoCleanup(enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            modifySettings { it.copy(downloadAutoCleanup = enabled) }
            val settings = currentSettings()
            if (enabled && settings.downloadStorageLimitGb > 0) {
                enforceStorageLimit(settings.downloadStorageLimitGb)
            }
        }
    }

    fun evictExceeded() {
        scope.launch {
            val limitGb = currentSettings().downloadStorageLimitGb
            if (limitGb <= 0) return@launch
            enforceStorageLimit(limitGb)
        }
    }

    /**
     * Deletes oldest downloads (by [OfflineDownloadEntity.downloadedAtEpochMs]) until total
     * storage is within [limitGb] GB. Called on limit/cleanup-toggle changes and after each
     * new download when auto-cleanup is enabled.
     */
    suspend fun enforceStorageLimit(limitGb: Int) {
        val limitBytes = limitGb * 1024L * 1024L * 1024L
        withContext(Dispatchers.IO) {
            val downloads = dao.offlineDownloadList()
            val byKey = downloads.associateBy { it.sourceId to it.trackId }
            val toEvict = offlineDownloadsToEvict(
                downloads.map {
                    OfflineDownloadEvictionEntry(
                        sourceId = it.sourceId,
                        trackId = it.trackId,
                        sizeBytes = it.sizeBytes,
                        downloadedAtEpochMs = it.downloadedAtEpochMs,
                    )
                },
                limitBytes,
            )
            if (toEvict.isEmpty()) return@withContext
            toEvict.forEach { key -> byKey[key]?.let { remove(it) } }
            onLibraryChanged()
            withContext(Dispatchers.Main) {
                val evicted = toEvict.size
                Toast.makeText(
                    context,
                    "Removed $evicted download${if (evicted == 1) "" else "s"} to stay within limit.",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
}
