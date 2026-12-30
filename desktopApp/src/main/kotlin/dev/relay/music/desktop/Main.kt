package dev.relay.music.desktop

import okio.source
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.relay.music.DesktopCommand
import dev.relay.music.DesktopWindow
import dev.relay.music.HostFeature
import dev.relay.music.host.LocalHost
import dev.relay.music.host.LocalPlayerEngine
import dev.relay.music.host.LocalRelay
import dev.relay.music.host.LocalRelayApp
import java.awt.Desktop
import java.awt.Dimension
import java.awt.FileDialog
import java.awt.Frame
import java.awt.desktop.QuitStrategy
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import okio.Path.Companion.toOkioPath

fun main() {
    System.setProperty("apple.awt.application.name", "Relay")
    System.setProperty("apple.awt.application.appearance", "NSAppearanceNameDarkAqua")
    // Command-Q closes the window like its own button does, so the queue and settings are saved.
    if (isMac) runCatching { Desktop.getDesktop().setQuitStrategy(QuitStrategy.CLOSE_ALL_WINDOWS) }
    application {
        val scope = rememberCoroutineScope()
        val relay = remember {
            val folder = relayFolder().toOkioPath()
            LocalRelay(folder, ComputerDevice, scope, LocalPlayerEngine { NativeAudio() }).also(LocalRelay::start)
        }
        val saved = remember { relay.store.data }
        val window = rememberWindowState(size = DpSize(saved.desktopWidth.dp, saved.desktopHeight.dp))
        val desktop = remember { if (isMac) DesktopWindow(buttonsWidth = 92.dp, buttonsHeight = 28.dp) else DesktopWindow() }
        // What Relay's own back does now, null on a main page.
        var back by remember { mutableStateOf<(() -> Unit)?>(null) }
        val icon = remember {
            NativeAudio::class.java.getResourceAsStream("/relay.png")?.use { BitmapPainter(ImageIO.read(it).toComposeImageBitmap()) }
        }
        LaunchedEffect(window) {
            // Only a size the person chose: a window can settle a little smaller by itself as it opens.
            delay(1_500)
            snapshotFlow { window.size }.drop(1).collectLatest { size ->
                if (!desktop.small && size != SMALL_PLAYER) {
                    relay.store.update { copy(desktopWidth = size.width.value.toInt(), desktopHeight = size.height.value.toInt()) }
                }
            }
        }
        Window(
            onCloseRequest = { relay.close(); exitApplication() },
            state = window,
            title = "Relay",
            icon = icon,
            alwaysOnTop = desktop.small && desktop.smallOnTop,
            // Space is play and pause, also right after a button was clicked. Text fields take the typed space, Enter presses buttons.
            onPreviewKeyEvent = { it.key == Key.Spacebar && it.type != KeyEventType.Unknown },
            onKeyEvent = { event ->
                val goBack = back
                when {
                    event.typed == ' ' -> { relay.playPause(); true }
                    event.typed == 'q' -> { desktop.send(DesktopCommand.ENQUEUE); true }
                    event.typed == 'e' -> { desktop.send(DesktopCommand.EDIT_DETAILS); true }
                    event.typed == 'l' -> { desktop.send(DesktopCommand.LIKE); true }
                    event.type == KeyEventType.KeyDown && event.key == Key.Enter -> { desktop.send(DesktopCommand.PLAY_SELECTED); true }
                    // As in the Finder: Command and Backspace, or Delete on other computers.
                    event.type == KeyEventType.KeyDown && (if (isMac) event.key == Key.Backspace && event.isMetaPressed else event.key == Key.Delete) -> {
                        desktop.send(DesktopCommand.DELETE)
                        true
                    }
                    // Not in the menu, so that a text field gets it first.
                    event.type == KeyEventType.KeyDown && event.key == Key.A && (if (isMac) event.isMetaPressed else event.isCtrlPressed) -> {
                        desktop.send(DesktopCommand.SELECT_ALL)
                        true
                    }
                    event.key == Key.Escape && event.type == KeyEventType.KeyDown && goBack != null -> { goBack(); true }
                    else -> false
                }
            },
        ) {
            if (isMac) remember {
                // Relay draws up to the top edge, behind the window's three buttons.
                this@Window.window.rootPane.apply {
                    putClientProperty("apple.awt.fullWindowContent", true)
                    putClientProperty("apple.awt.transparentTitleBar", true)
                    putClientProperty("apple.awt.windowTitleVisible", false)
                }
            }
            LaunchedEffect(Unit) { followSmallPlayer(desktop, window) }
            RelayMenu(relay, desktop)
            val host = remember {
                LocalHost(
                    features = setOf(HostFeature.EDIT_DETAILS, HostFeature.MUSIC_FOLDER, HostFeature.FIND_LYRICS, HostFeature.TRACKING),
                    onChooseMusic = { chooseFolder(this@Window.window, relay) },
                    onImportLyrics = { importLyrics(this@Window.window, relay) },
                    changesVolume = true,
                    deletes = canTrash,
                    onSharePicture = { name, jpeg -> savePicture(this@Window.window, relay, name, jpeg) },
                    onChoosePicture = { onChosen ->
                        chooseFile(this@Window.window, "Choose a picture", null) { it.substringAfterLast('.').lowercase() in PICTURES }
                            ?.takeIf(File::canRead)?.let { onChosen(it.source()) }
                    },
                )
            }
            LocalRelayApp(relay, host, desktop, onBack = { back = it })
        }
    }
}

/** A plain letter or space that no text field took. */
private val KeyEvent.typed: Char?
    get() = awtEventOrNull
        ?.takeIf { it.id == java.awt.event.KeyEvent.KEY_TYPED && !it.isMetaDown && !it.isControlDown && !it.isAltDown }
        ?.keyChar?.lowercaseChar()

private val canTrash = Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)

private val PICTURES = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "tif", "tiff", "bmp")

private val SMALL_PLAYER = DpSize(320.dp, 320.dp)

/** The small player is a window of its own size, and leaving it brings the old one back. */
private suspend fun FrameWindowScope.followSmallPlayer(desktop: DesktopWindow, state: WindowState) {
    window.minimumSize = Dimension(360, 560)
    while (true) {
        snapshotFlow { desktop.small }.first { it }
        val size = state.size
        val placement = state.placement
        state.placement = WindowPlacement.Floating
        window.minimumSize = Dimension(280, 280)
        state.size = SMALL_PLAYER
        snapshotFlow { desktop.small }.first { !it }
        state.size = size
        state.placement = placement
        // The window follows a moment later. Asked for at once, its smallest size would become its size.
        delay(500)
        if (!desktop.small) window.minimumSize = Dimension(360, 560)
    }
}

@Composable
private fun FrameWindowScope.RelayMenu(relay: LocalRelay, desktop: DesktopWindow) = MenuBar {
    fun shortcut(key: Key, shift: Boolean = false, alt: Boolean = false) = KeyShortcut(key, meta = isMac, ctrl = !isMac, shift = shift, alt = alt)
    fun show(command: DesktopCommand) {
        desktop.small = false
        desktop.send(command)
    }
    Menu("File") {
        Item("Choose Music Folder…", shortcut = shortcut(Key.O)) { chooseFolder(window, relay) }
        Item("Refresh Library", shortcut = shortcut(Key.R)) { relay.readLibrary() }
    }
    Menu("Song") {
        Item("Edit Details") { show(DesktopCommand.EDIT_DETAILS) }
        Item("Like or Unlike") { show(DesktopCommand.LIKE) }
        Separator()
        Item("Move to the Trash", enabled = canTrash) { show(DesktopCommand.DELETE) }
    }
    Menu("View") {
        Item("Library", shortcut = shortcut(Key.One)) { show(DesktopCommand.LIBRARY) }
        Item("Playlists", shortcut = shortcut(Key.Two)) { show(DesktopCommand.PLAYLISTS) }
        Item("Insights", shortcut = shortcut(Key.Three)) { show(DesktopCommand.INSIGHTS) }
        Item("Settings", shortcut = shortcut(Key.Comma)) { show(DesktopCommand.SETTINGS) }
        Separator()
        Item("Search", shortcut = shortcut(Key.F)) { show(DesktopCommand.FIND) }
        Item("Lyrics", shortcut = shortcut(Key.L, alt = true)) { show(DesktopCommand.LYRICS) }
        Item("Queue", shortcut = shortcut(Key.U, alt = true)) { show(DesktopCommand.QUEUE) }
        Separator()
        Item("Full Player", shortcut = shortcut(Key.F, shift = true)) { show(DesktopCommand.FULL_PLAYER) }
        Item("Small Player", shortcut = shortcut(Key.M, shift = true)) { desktop.small = !desktop.small }
    }
    Menu("Playback") {
        Item("Play or Pause", shortcut = shortcut(Key.P)) { relay.playPause() }
        Item("Next Song", shortcut = shortcut(Key.DirectionRight)) { relay.engine.skipNext() }
        Item("Previous Song", shortcut = shortcut(Key.DirectionLeft)) { relay.engine.skipPrevious() }
        Separator()
        Item("Louder", shortcut = shortcut(Key.DirectionUp)) { relay.changeVolume(5) }
        Item("Quieter", shortcut = shortcut(Key.DirectionDown)) { relay.changeVolume(-5) }
    }
}

private fun chooseFolder(window: Frame, relay: LocalRelay) {
    val title = "Choose your music folder"
    val chosen = if (isMac) {
        // The Mac's own window for choosing, which Java otherwise only offers for files.
        System.setProperty("apple.awt.fileDialogForDirectories", "true")
        try {
            chooseFile(window, title, relay.musicRoot?.toFile())
        } finally {
            System.setProperty("apple.awt.fileDialogForDirectories", "false")
        }
    } else {
        JFileChooser(relay.musicRoot?.toFile()).run {
            dialogTitle = title
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            if (showOpenDialog(window) == JFileChooser.APPROVE_OPTION) selectedFile else null
        }
    }
    chosen?.takeIf(File::isDirectory)?.let { relay.changeMusicRoot(it.absoluteFile.toOkioPath()) }
}

private fun importLyrics(window: Frame, relay: LocalRelay) {
    val track = relay.engine.state.value.currentTrack ?: return
    val file = chooseFile(window, "Choose a lyrics file", relay.musicRoot?.toFile()) { it.endsWith(".lrc", true) || it.endsWith(".txt", true) } ?: return
    relay.readText(file.toOkioPath())?.let { relay.lyrics.save(track, it) }
}

/** Computers have no share menu, so the picture becomes a file where the person wants it. */
private fun savePicture(window: Frame, relay: LocalRelay, name: String, jpeg: ByteArray) {
    val dialog = FileDialog(window, "Save picture", FileDialog.SAVE)
    dialog.file = name
    dialog.isVisible = true
    val file = dialog.file?.let { File(dialog.directory, it) } ?: return
    relay.messages.say(if (runCatching { file.writeBytes(jpeg) }.isSuccess) "Saved ${file.name}." else "The picture couldn't be saved.")
}

private fun chooseFile(window: Frame, title: String, start: File?, accepts: (String) -> Boolean = { true }): File? {
    val dialog = FileDialog(window, title, FileDialog.LOAD)
    dialog.directory = start?.path
    dialog.setFilenameFilter { _, name -> accepts(name) }
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}
