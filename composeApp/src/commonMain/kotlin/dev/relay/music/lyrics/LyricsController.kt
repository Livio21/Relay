package dev.relay.music.lyrics

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.relay.music.model.Track
import dev.relay.music.model.parseLrc
import dev.relay.music.trackKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Where a device keeps the words of a song. */
interface LyricsStore {
    suspend fun read(track: Track): String?

    /** An empty [text] means that the words were taken out. */
    suspend fun save(track: Track, text: String)
}

/**
 * The words of the song on screen: what is saved, what was typed or read from a file, and what is
 * found online. Files are read and written by the app around it, which hands their text to [save].
 */
class LyricsController(
    private val scope: CoroutineScope,
    private val store: LyricsStore,
    private val find: suspend (Track) -> Result<FoundLyrics>,
    private val say: (String) -> Unit,
    private val onFailed: (Throwable) -> Unit = {},
) {
    var text by mutableStateOf<String?>(null)
        private set
    var trackKey by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    fun load(track: Track) {
        val key = trackKey(track)
        if (trackKey == key) return
        trackKey = key
        text = null
        message = null
        scope.launch {
            val kept = store.read(track)
            // Another song, or words saved in the meantime, are not written over.
            if (trackKey == key && text == null) text = kept
        }
    }

    fun save(track: Track, content: String) {
        trackKey = trackKey(track)
        text = content.trim().takeIf { it.isNotEmpty() }
        message = null
        scope.launch { store.save(track, content.trim()) }
    }

    fun fetch(track: Track) {
        if (track.title.isBlank() || track.artist.isBlank()) return
        val key = trackKey(track)
        trackKey = key
        message = "Fetching lyrics…"
        scope.launch {
            find(track).fold(
                onSuccess = { found ->
                    if (trackKey != key) return@fold
                    val kept = store.read(track)
                    if (trackKey != key) return@fold
                    // Words that are saved already only make way for ones that scroll with the song.
                    if (kept.isNullOrBlank() || (found.timed && parseLrc(kept) == null)) {
                        save(track, found.text)
                        message = if (found.timed) "Synced lyrics from ${found.from}." else "Lyrics from ${found.from}, without times."
                    } else {
                        message = if (parseLrc(kept) != null) "This song already has synced lyrics." else "No synced lyrics found. Yours are kept."
                    }
                    say(message.orEmpty())
                },
                onFailure = { error ->
                    if (trackKey == key) {
                        message = error.message ?: "Could not fetch lyrics."
                        say(message.orEmpty())
                    }
                    onFailed(error)
                },
            )
        }
    }
}
