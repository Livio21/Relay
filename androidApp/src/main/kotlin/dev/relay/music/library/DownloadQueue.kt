package dev.relay.music.library

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.relay.music.extension.RemoteTrackDownloadProgress
import dev.relay.music.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How a download ended: with [error] null the song was saved. */
internal class DownloadEnd(val title: String, val error: String?, val left: Int)

/** Downloads one song after another in the order they were asked for. A failed one doesn't hold up the rest. */
internal class DownloadQueue(private val scope: CoroutineScope) {
    private class Download(val key: Pair<String, String>, val work: suspend (progress: (Long, Long) -> Unit) -> Unit)

    private val waiting = ArrayDeque<Download>()
    private var running: Pair<Download, Job>? = null
    private val mutableSongs = MutableStateFlow(emptyList<RemoteTrackDownloadProgress>())
    private val mutableEnds = MutableSharedFlow<DownloadEnd>(extraBufferCapacity = 64)

    /** The song being downloaded, then the ones that wait. */
    val songs: StateFlow<List<RemoteTrackDownloadProgress>> = mutableSongs.asStateFlow()
    val ends: SharedFlow<DownloadEnd> = mutableEnds.asSharedFlow()

    /** False when the song is already in line. [work] throws when it fails. */
    fun add(track: Track, work: suspend (progress: (Long, Long) -> Unit) -> Unit): Boolean {
        val key = track.sourceId to track.id
        if (mutableSongs.value.any { it.key == key }) return false
        waiting += Download(key, work)
        mutableSongs.update { it + RemoteTrackDownloadProgress(track.sourceId, track.id, track.title, 0, 0, waiting = true) }
        startNext()
        return true
    }

    fun cancel(track: Track): Boolean {
        val key = track.sourceId to track.id
        val now = running
        if (now?.first?.key == key) {
            now.second.cancel()
            return true
        }
        if (!waiting.removeAll { it.key == key }) return false
        forget(key)
        return true
    }

    private fun startNext() {
        if (running != null) return
        val next = waiting.removeFirstOrNull() ?: return
        val title = mutableSongs.value.first { it.key == next.key }.name
        change(next.key) { it.copy(waiting = false) }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val error = try {
                next.work { downloaded, total -> change(next.key) { it.copy(downloadedBytes = downloaded, totalBytes = total) } }
                null
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                error.message ?: "Download failed."
            }
            mutableEnds.tryEmit(DownloadEnd(title, error, waiting.size))
        }
        running = next to job
        job.invokeOnCompletion {
            scope.launch {
                running = null
                forget(next.key)
                startNext()
            }
        }
        job.start()
    }

    private fun change(key: Pair<String, String>, to: (RemoteTrackDownloadProgress) -> RemoteTrackDownloadProgress) =
        mutableSongs.update { songs -> songs.map { if (it.key == key) to(it) else it } }

    private fun forget(key: Pair<String, String>) = mutableSongs.update { songs -> songs.filterNot { it.key == key } }

    private val RemoteTrackDownloadProgress.key get() = sourceId to trackId
}

/** The downloads of this process, so they go on when the screen that asked for them is closed. */
internal object SongDownloads {
    val queue = DownloadQueue(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))

    /** Asks Android to let Relay run until the downloads are done, also after the app is left. */
    fun keepGoing(context: Context) {
        WorkManager.getInstance(context)
            .enqueueUniqueWork("relay.downloads", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<DownloadKeeper>().build())
    }
}

/** Does no downloading itself: Android keeps the app alive while this waits, for about ten minutes at a time. */
internal class DownloadKeeper(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        SongDownloads.queue.songs.first { it.isEmpty() }
        return Result.success()
    }
}
