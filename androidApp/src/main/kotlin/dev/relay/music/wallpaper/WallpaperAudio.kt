package dev.relay.music.wallpaper

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** The wallpaper, the player and the settings page share one process, so they meet here. */
internal object WallpaperAudio {
    /** Home, lock screen and system preview each run their own engine. */
    val visibleEngines = MutableStateFlow(0)

    val frame = MutableStateFlow(WallpaperAudioFrame.Silent)

    /** Set when Android refuses sound capture, so the settings page can say so. */
    val problem = MutableStateFlow<String?>(null)

    /** Counts Relay's own appearances on screen; the only moments Android allows a new capture. */
    val appShown = MutableStateFlow(0)

    fun engineVisible(visible: Boolean) = visibleEngines.update { (it + if (visible) 1 else -1).coerceAtLeast(0) }

    fun onAppShown() = appShown.update { it + 1 }
}
