package dev.relay.music

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayType

internal fun RepeatMode.next(): RepeatMode = when (this) {
    RepeatMode.OFF -> RepeatMode.ALL
    RepeatMode.ALL -> RepeatMode.ONE
    RepeatMode.ONE -> RepeatMode.OFF
}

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
