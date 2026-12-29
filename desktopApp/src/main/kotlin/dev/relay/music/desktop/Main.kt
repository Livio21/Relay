package dev.relay.music.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import dev.relay.music.RelayApp
import dev.relay.music.RelayAppActions
import dev.relay.music.RelayAppState
import dev.relay.music.lastfm.LastFmConnectionState
import dev.relay.music.model.LocalProfile
import dev.relay.music.playback.appendToQueue
import dev.relay.music.playback.insertInQueue
import dev.relay.music.playback.moveInQueue
import dev.relay.music.playback.playNextInQueue
import dev.relay.music.playback.removeFromQueue
import dev.relay.music.trackKey
import java.awt.Desktop
import java.awt.Dimension
import java.awt.FileDialog
import java.awt.Frame
import java.awt.desktop.QuitStrategy
import java.io.File
import java.net.URI
import java.util.TimeZone
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first

fun main() {
    System.setProperty("apple.awt.application.name", "Relay")
    System.setProperty("apple.awt.application.appearance", "NSAppearanceNameDarkAqua")
    // Command-Q closes the window like its own button does, so the queue and settings are saved.
    if (isMac) runCatching { Desktop.getDesktop().setQuitStrategy(QuitStrategy.CLOSE_ALL_WINDOWS) }
    application {
        val scope = rememberCoroutineScope()
        val relay = remember { DesktopRelay(relayFolder(), scope).also(DesktopRelay::start) }
        val saved = remember { relay.store.data }
        val window = rememberWindowState(size = DpSize(saved.desktopWidth.dp, saved.desktopHeight.dp))
        val desktop = remember { if (isMac) DesktopWindow(buttonsWidth = 92.dp, buttonsHeight = 28.dp) else DesktopWindow() }
        // What Relay's own back does now, null on a main page.
        var back by remember { mutableStateOf<(() -> Unit)?>(null) }
        val icon = remember {
            DesktopRelay::class.java.getResourceAsStream("/relay.png")?.use { BitmapPainter(ImageIO.read(it).toComposeImageBitmap()) }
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
            RelayWindow(relay, desktop, onBack = { back = it })
        }
    }
}

/** A plain letter or space that no text field took. */
private val KeyEvent.typed: Char?
    get() = awtEventOrNull
        ?.takeIf { it.id == java.awt.event.KeyEvent.KEY_TYPED && !it.isMetaDown && !it.isControlDown && !it.isAltDown }
        ?.keyChar?.lowercaseChar()

private val canTrash = Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)

private val SMALL_PLAYER = DpSize(320.dp, 320.dp)

private fun DesktopRelay.playPause() = if (engine.state.value.isPlaying) engine.pause() else engine.play()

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
private fun FrameWindowScope.RelayMenu(relay: DesktopRelay, desktop: DesktopWindow) = MenuBar {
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

@Composable
private fun FrameWindowScope.RelayWindow(relay: DesktopRelay, desktop: DesktopWindow, onBack: ((() -> Unit)?) -> Unit) {
    val engine = relay.engine
    val store = relay.store
    // While a song simply plays on, only its time moves; the rest of the app is left alone.
    val live = engine.state.collectAsState()
    val playback by remember { derivedStateOf { live.value.copy(positionMs = 0, bufferedPositionMs = 0) } }
    val livePositionMs = remember { { relay.positionMs } }
    val now by produceState(System.currentTimeMillis()) {
        while (true) { delay(60_000); value = System.currentTimeMillis() }
    }
    val tracks = relay.tracks
    RelayApp(
        state = RelayAppState(
            tracks = tracks,
            playback = playback,
            livePositionMs = livePositionMs,
            library = relay.library,
            favoriteTrackKeys = store.data.liked,
            trackFlags = relay.flags,
            settings = relay.settings,
            features = setOf(HostFeature.EDIT_DETAILS),
            messages = relay.messages,
            playlists = relay.playlists,
            playlistTracks = relay.playlistTracks,
            metadataIgnoredTrackKeys = emptySet(),
            lyricsText = relay.lyrics,
            lyricsTrackKey = relay.lyricsKey,
            lyricsMessage = null,
            lastFmConnectionState = LastFmConnectionState.SETUP_REQUIRED,
            lastFmErrorMessage = null,
            repositoryCatalogs = emptyMap(),
            repositoryMessages = emptyMap(),
            volume = store.data.volume,
            window = desktop,
            localProfile = LocalProfile(store.data.profileName, store.data.createdAtEpochMs),
            listeningEvents = relay.listeningEvents,
            nowEpochMs = now,
            utcOffsetMs = TimeZone.getDefault().getOffset(now).toLong(),
            sleepTimer = relay.sleepTimer,
            sleepLeftMs = relay::sleepLeftMs,
        ),
        actions = RelayAppActions(
            onTrackSelected = { track -> tracks.indexOf(track).takeIf { it >= 0 }?.let { relay.startQueue(tracks, it) } },
            onPlayTracks = relay::startQueue,
            onPlayPause = { relay.playPause() },
            onPrevious = engine::skipPrevious,
            onNext = engine::skipNext,
            onSeekTo = engine::seekTo,
            onRetry = { relay.readLibrary() },
            onFavoriteToggle = { track -> trackKey(track).let { store.update { withLiked(listOf(it), it !in liked) } } },
            onLikedChange = { songs, on -> store.update { withLiked(songs.map(::trackKey), on) } },
            onTrackFlagsChange = { songs, change -> store.update { withFlags(songs.map(::trackKey), change) } },
            onResumeQueueChange = { relay.changeSettings(relay.settings.copy(resumeQueue = it)) },
            onChooseStorageRoot = { chooseFolder(window, relay) },
            onBackupExport = {},
            onBackupImport = {},
            onBackupScheduleChange = {},
            onAutoBackupExpiryChange = {},
            onCreatePlaylist = { name -> store.update { withPlaylist(name) } },
            onAddToPlaylist = relay::addToPlaylist,
            onCreateAndAddToPlaylist = { name, songs -> store.update { withPlaylist(name, songs.map(::trackKey)) } },
            onPlayPlaylist = { id, index -> relay.playlistTracks[id]?.takeIf { it.isNotEmpty() }?.let { relay.startQueue(it, index) } },
            onRemovePlaylistEntry = relay::removePlaylistEntry,
            onMovePlaylistEntry = relay::movePlaylistEntry,
            onRenamePlaylist = { id, name ->
                name.trim().take(100).takeIf { it.isNotEmpty() }?.let { store.update { changePlaylist(id) { list -> list.copy(name = it) } } }
            },
            onDeletePlaylist = { id -> store.update { copy(playlists = playlists.filterNot { it.id == id }) } },
            onInsertPlaylistEntry = relay::insertPlaylistEntry,
            onSaveMetadataOverride = relay::saveDetails,
            onResetDetails = relay::resetDetails,
            onDeleteTracks = if (canTrash) { songs -> relay.trash(songs, Desktop.getDesktop()::moveToTrash) } else null,
            onSearchMetadata = { _, _, _ -> },
            onMetadataReviewIgnored = {},
            onLoadLyrics = relay::loadLyrics,
            onSaveLyrics = relay::saveLyrics,
            onFetchLyrics = {},
            onImportLyricsFile = { importLyrics(window, relay) },
            onSelectSleepTimer = relay::sleep,
            onLastFmAction = {},
            onProfileNameChange = { name -> store.update { copy(profileName = name.trim().take(40)) } },
            onBackActionChanged = onBack,
            onAudioSettingsChange = relay::changeSettings,
            onShuffleEnabledChange = relay::changeShuffle,
            onRepeatModeChange = engine::setRepeatMode,
            onShuffleQueue = relay::shuffleQueue,
            onPlayQueueIndex = engine::seekToIndex,
            onRemoveQueueIndex = { index -> relay.applyQueueEdit(removeFromQueue(playback.queue, playback.currentIndex, index)) },
            onMoveQueueIndex = { from, to -> relay.applyQueueEdit(moveInQueue(playback.queue, playback.currentIndex, from, to)) },
            onClearQueue = relay::clearQueue,
            onRestoreQueue = relay::bringBackQueue,
            onSaveQueue = relay::saveQueue,
            soundFrame = engine::soundFrame,
            onPlayNext = { songs -> relay.applyQueueEdit(playNextInQueue(playback.queue, playback.currentIndex, songs)) },
            onEnqueue = { songs -> relay.applyQueueEdit(appendToQueue(playback.queue, playback.currentIndex, songs)) },
            onInsertInQueue = { songs, at -> relay.applyQueueEdit(insertInQueue(playback.queue, playback.currentIndex, at, songs)) },
            onApplyThemePack = { id -> relay.changeSettings(relay.settings.copy(activeThemePackId = id)) },
            onOpenExternalUrl = { url -> if (url.startsWith("https://")) runCatching { Desktop.getDesktop().browse(URI(url)) } },
            onVolumeStep = relay::changeVolume,
            onAppearanceChange = { relay.changeSettings(relay.settings.copy(appearance = it)) },
        ),
    )
}

private fun chooseFolder(window: Frame, relay: DesktopRelay) {
    val title = "Choose your music folder"
    val chosen = if (isMac) {
        // The Mac's own window for choosing, which Java otherwise only offers for files.
        System.setProperty("apple.awt.fileDialogForDirectories", "true")
        try {
            chooseFile(window, title, relay.musicRoot)
        } finally {
            System.setProperty("apple.awt.fileDialogForDirectories", "false")
        }
    } else {
        JFileChooser(relay.musicRoot).run {
            dialogTitle = title
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            if (showOpenDialog(window) == JFileChooser.APPROVE_OPTION) selectedFile else null
        }
    }
    chosen?.takeIf(File::isDirectory)?.let(relay::changeMusicRoot)
}

private fun importLyrics(window: Frame, relay: DesktopRelay) {
    val track = relay.engine.state.value.currentTrack ?: return
    val file = chooseFile(window, "Choose a lyrics file", relay.musicRoot) { it.endsWith(".lrc", true) || it.endsWith(".txt", true) } ?: return
    if (file.length() < 256 * 1024) runCatching { relay.saveLyrics(track, file.readText()) }
}

private fun chooseFile(window: Frame, title: String, start: File?, accepts: (String) -> Boolean = { true }): File? {
    val dialog = FileDialog(window, title, FileDialog.LOAD)
    dialog.directory = start?.path
    dialog.setFilenameFilter { _, name -> accepts(name) }
    dialog.isVisible = true
    return dialog.file?.let { File(dialog.directory, it) }
}
