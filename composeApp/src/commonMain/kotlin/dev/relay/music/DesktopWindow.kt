package dev.relay.music

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The window Relay has to itself on a computer. The host owns the window and Relay's screens fill it. */
@Stable
class DesktopWindow(
    /** Room at the top left for the window's own buttons, where Relay draws behind them. */
    val buttonsWidth: Dp = 0.dp,
    /** How high those buttons reach, for the narrow view, which has its title there. */
    val buttonsHeight: Dp = 0.dp,
) {
    /** The window is only a cover with its controls. The host makes it that size. */
    var small by mutableStateOf(false)

    /** The small window stays in front of the others. */
    var smallOnTop by mutableStateOf(true)

    internal var onCommand: (DesktopCommand) -> Unit = {}

    /** Hands a menu item or a key to the screen that is open. */
    fun send(command: DesktopCommand) = onCommand(command)
}

/** What a menu or a key of the computer can ask for. */
enum class DesktopCommand { FIND, SELECT_ALL, PLAY_SELECTED, ENQUEUE, LIKE, EDIT_DETAILS, DELETE, LYRICS, QUEUE, FULL_PLAYER, LIBRARY, PLAYLISTS, INSIGHTS, SETTINGS }

/** What is open beside the music. The player bar and the full player share it, so it carries over between them. */
@Stable
internal class DesktopPanels {
    var lyrics by mutableStateOf(false)
        private set
    var queue by mutableStateOf(false)
        private set
    private var queueLast by mutableStateOf(false)

    /** The options of a control, in a card over the window. */
    var sheet by mutableStateOf<PlayerSheet?>(null)

    /** The queue's songs can be moved and taken out. */
    var editing by mutableStateOf(false)

    /** The search field takes the keys as soon as it is in view. */
    var findAsked by mutableStateOf(false)

    /** Where there is room for one of the two, the one opened last shows. */
    fun lyricsShown(one: Boolean) = lyrics && !(one && queue && queueLast)
    fun queueShown(one: Boolean) = queue && !(one && lyrics && !queueLast)

    fun toggleLyrics(one: Boolean) {
        val open = !lyricsShown(one)
        lyrics = open
        if (open) queueLast = false
        if (open && one) queue = false
    }

    fun toggleQueue(one: Boolean) {
        val open = !queueShown(one)
        queue = open
        if (open) queueLast = true
        if (open && one) lyrics = false
    }

    fun openLyrics() { lyrics = true; queueLast = false }
    fun openQueue() { queue = true; queueLast = true }
}
