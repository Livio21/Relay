package dev.relay.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.relay.music.playback.PlaybackState
import dev.relay.music.playback.RepeatMode
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayType

@Composable
internal fun QueueScreen(
    playbackState: PlaybackState,
    shuffleProfileName: String,
    onPlayIndex: (Int) -> Unit,
    onRemoveIndex: (Int) -> Unit,
    onMoveIndex: (Int, Int) -> Unit,
    onShuffleEnabledChange: (Boolean) -> Unit,
    onRepeatModeChange: (RepeatMode) -> Unit,
    /** Null where the order is fixed by a picture. */
    onReshuffle: (() -> Unit)?,
    onOpenShuffleSettings: () -> Unit,
    onClear: () -> Unit,
    songs: SongActions? = null,
    onOpenLibrary: (() -> Unit)? = null,
) {
    var editing by remember { mutableStateOf(playbackState.queue.isNotEmpty()) }
    val queue = playbackState.queue
    HeaderAndList(
        modifier = Modifier.padding(horizontal = 16.dp),
        header = {
            PageTitle("queue")
            BasicText(
                text = when {
                    queue.isEmpty() -> "NOTHING QUEUED"
                    playbackState.currentIndex in queue.indices ->
                        "${queue.size} TRACKS · PLAYING ${playbackState.currentIndex + 1}"
                    else -> "${queue.size} TRACKS"
                },
                style = RelayType.Kicker.copy(color = RelayColors.Muted),
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TransportAction(
                    label = repeatLabel(playbackState.repeatMode),
                    description = "Change repeat mode; current setting ${repeatDescription(playbackState.repeatMode)}",
                    enabled = queue.isNotEmpty(),
                    onClick = { onRepeatModeChange(playbackState.repeatMode.next()) },
                    modifier = Modifier.weight(1f),
                )
                TransportAction(
                    label = "SHUFFLE ${if (playbackState.shuffleEnabled) "ON" else "OFF"}",
                    description = "Turn playback shuffle ${if (playbackState.shuffleEnabled) "off" else "on"}",
                    enabled = queue.size > 1,
                    onClick = { onShuffleEnabledChange(!playbackState.shuffleEnabled) },
                    modifier = Modifier.weight(1f),
                )
                TransportAction(
                    label = "Mode: ${if (shuffleProfileName == "DEFAULT") "default" else shuffleProfileName}",
                    description = "Choose how Relay reshuffles the queue",
                    enabled = true,
                    onClick = onOpenShuffleSettings,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TransportAction(
                    label = "RESHUFFLE",
                    description = "Apply the selected shuffle profile to this queue",
                    enabled = queue.size > 1 && onReshuffle != null,
                    onClick = { onReshuffle?.invoke() },
                    modifier = Modifier.weight(1f),
                )
                TransportAction(
                    label = if (editing) "DONE" else "EDIT",
                    description = if (editing) "Finish editing the queue" else "Reorder or remove queued tracks",
                    enabled = queue.isNotEmpty(),
                    onClick = { editing = !editing },
                    modifier = Modifier.weight(1f),
                )
                TransportAction(
                    label = "CLEAR",
                    description = "Clear the queue and stop playback",
                    enabled = queue.isNotEmpty(),
                    onClick = onClear,
                    modifier = Modifier.weight(1f),
                    kind = ActionKind.DELETE,
                )
            }
            if (queue.isEmpty()) {
                BasicText(
                    "Play a track, or hold one in your library and choose play next or add to queue.",
                    style = RelayType.Metadata,
                    modifier = Modifier.padding(top = 16.dp),
                )
                onOpenLibrary?.let { TransportAction("OPEN LIBRARY", "Choose music from your library", true, it, Modifier.padding(top = 12.dp), kind = ActionKind.MAIN) }
            }
        },
        list = {
            // Lazy with stable keys: long queues reuse rows instead of composing them all.
            val header = LocalListHeader.current ?: { }
            val list = rememberLazyListState()
            val order = rememberRowOrder(queue)
            WithSongOptions(songs, Modifier.fillMaxWidth().weight(1f)) { hold -> LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().scrollsFor(order, list).underTitle().padding(start = if (LocalLandscape.current) 12.dp else 0.dp),
                contentPadding = pageRoom(bottom = 16.dp),
            ) {
                item(key = "header") { header() }
                itemsIndexed(queue, key = { index, track -> "$index-${track.sourceId}-${track.id}" }) { index, track ->
                    TrackOrderRow(
                        index = index,
                        track = track,
                        active = index == playbackState.currentIndex,
                        editing = editing,
                        order = order,
                        listName = "the queue",
                        isLast = index == queue.lastIndex,
                        onPlay = { onPlayIndex(index) },
                        onRemove = { onRemoveIndex(index) },
                        onMove = onMoveIndex,
                        onHold = hold?.let { { it(heldSong(track, RemoveFrom("remove from the queue") { onRemoveIndex(index) })) } },
                    )
                }
            } }
        },
    )
}

internal fun RepeatMode.next(): RepeatMode = when (this) {
    RepeatMode.OFF -> RepeatMode.ALL
    RepeatMode.ALL -> RepeatMode.ONE
    RepeatMode.ONE -> RepeatMode.OFF
}

/** The setting alone, for a row that already says "repeat". */
internal fun repeatValue(mode: RepeatMode): String = repeatLabel(mode).removePrefix("REPEAT ").lowercase()

internal fun repeatLabel(mode: RepeatMode): String = when (mode) {
    RepeatMode.OFF -> "REPEAT OFF"
    RepeatMode.ALL -> "REPEAT QUEUE"
    RepeatMode.ONE -> "REPEAT TRACK"
}

private fun repeatDescription(mode: RepeatMode): String = when (mode) {
    RepeatMode.OFF -> "repeat off"
    RepeatMode.ALL -> "repeat the queue"
    RepeatMode.ONE -> "repeat the current track"
}
