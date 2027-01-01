package dev.relay.music

import org.jetbrains.skia.Bitmap
import kotlin.math.abs
import androidx.compose.ui.input.pointer.PointerType
import kotlinx.coroutines.CoroutineDispatcher
import kotlin.coroutines.CoroutineContext
import java.util.concurrent.ConcurrentLinkedQueue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import dev.relay.music.ui.applyAppearance
import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.Appearance
import dev.relay.music.lastfm.LastFmConnectionState
import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.Track
import dev.relay.music.playback.PlaybackState
import dev.relay.music.settings.RelaySettings
import java.awt.Color
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/** Songs, state and rendering shared by the offscreen screen tests. */
internal val sampleTracks = listOf(
    Track("1", "local", "file:///one.wav", "The Long Way Home (Live at the Harbor)", "Harbor Lights", "Low Tide", durationMs = 222_000),
    Track("2", "local", "file:///two.wav", "Slow Return", "Harbor Lights", "Low Tide", durationMs = 258_000),
    Track("3", "local", "file:///three.wav", "Field Notes", "North Signal", "Field Notes", durationMs = 201_000),
)

internal fun sampleState(tracks: List<Track> = sampleTracks) = RelayAppState(
    tracks = tracks,
        playback = PlaybackState(queue = tracks, currentIndex = 0, isPlaying = true, positionMs = 72_000, durationMs = 222_000),
        library = LibraryUiState.Ready,
        favoriteTrackKeys = emptySet(),
        trackFlags = emptyMap(),
        settings = RelaySettings(),
        playlists = emptyList(),
        metadataIgnoredTrackKeys = emptySet(),
        lyricsText = null,
        lyricsTrackKey = null,
        lyricsMessage = null,
        lastFmConnectionState = LastFmConnectionState.SETUP_REQUIRED,
        lastFmErrorMessage = null,
        repositoryCatalogs = emptyMap(),
        repositoryMessages = emptyMap(),
        listeningEvents = listOf(
            ListeningEvent("local", "2", 3_000),
            ListeningEvent("local", "1", 2_000),
            ListeningEvent("local", "3", 1_000),
        ),
        nowEpochMs = 10_000,
    )

internal fun sampleActions() = RelayAppActions(
    onStartParty = {},
        onTrackSelected = {},
        onPlayPause = {},
        onPrevious = {},
        onNext = {},
        onSeekTo = {},
        onRetry = {},
        onFavoriteToggle = {},
        onTrackFlagsChange = { _, _ -> },
        onResumeQueueChange = {},
        onChooseStorageRoot = {},
        onBackupExport = {},
        onBackupImport = {},
        onBackupScheduleChange = {},
        onAutoBackupExpiryChange = {},
        onCreatePlaylist = {},
        onAddToPlaylist = { _, _ -> },
        onSaveMetadataOverride = { _, _ -> },
        onSearchMetadata = { _, _, _ -> },
        onMetadataReviewIgnored = {},
        onLoadLyrics = {},
        onSaveLyrics = { _, _ -> },
        onFetchLyrics = {},
        onLastFmAction = {},
        onBackActionChanged = {},
    )

/** The sample songs with real cover files, one per album, so colours and covers can be looked at. */
internal fun coveredTracks(): List<Track> = sampleTracks.map { it.copy(artworkUri = sampleCover(it.album.orEmpty()).toURI().toString()) }

/** A drawn stand-in for an album cover. Its colours follow from the name. */
internal fun sampleCover(name: String, pale: Boolean = false): File {
    val file = File("build/test-covers/${name.replace(' ', '-').lowercase()}${if (pale) "-pale" else ""}.png")
    if (file.isFile) return file
    file.parentFile.mkdirs()
    val hue = (name.hashCode() and 0xFFFF) / 65_535f
    val image = BufferedImage(600, 600, BufferedImage.TYPE_INT_RGB)
    image.createGraphics().apply {
        fun shade(offset: Float, saturation: Float, brightness: Float) =
            if (pale) Color.getHSBColor(hue + offset, saturation * 0.2f, 0.95f) else Color.getHSBColor(hue + offset, saturation, brightness)
        paint = GradientPaint(0f, 0f, shade(0f, 0.75f, 0.75f), 600f, 600f, shade(0.15f, 0.8f, 0.3f))
        fillRect(0, 0, 600, 600)
        paint = shade(0.5f, 0.6f, 0.9f)
        fillOval(300, 90, 210, 210)
        paint = shade(0.08f, 0.8f, 0.2f)
        fillPolygon(intArrayOf(0, 260, 600, 600, 0), intArrayOf(420, 300, 470, 600, 600), 5)
        dispose()
    }
    ImageIO.write(image, "png", file)
    return file
}

/**
 * Applies [appearance] without a cover material. A computer's processor needs so long to draw one that a
 * slide turns into a hold, which goes by the real time. `CoverTiltTest` looks at the materials.
 */
internal fun showPlainly(appearance: Appearance) = applyAppearance(appearance.copy(coverMaterial = CoverMaterial.NONE))

/** Renders a screen after its pictures have loaded and its opening animations have ended. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun screenshot(
    name: String,
    width: Int = 780,
    height: Int = 1688,
    interact: ImageComposeScene.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    val scene = ImageComposeScene(width = width, height = height, density = Density(2f), coroutineContext = SceneThread, content = content)
    try {
        scene.settle()
        scene.interact()
        write(scene.settle(), name)
    } finally {
        scene.close()
    }
}

/** Runs the scene's clock forward; the pauses give image loading, which is on real time, room to finish. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun ImageComposeScene.settle(durationMs: Long = 1_600, fromMs: Long = sceneTimeMs): Image {
    var image = render(fromMs * 1_000_000)
    val step = if (durationMs > 500) 160L else 32L
    for (time in fromMs..(fromMs + durationMs) step step) {
        SceneThread.runWaiting()
        // A picture's pixels are outside the heap, so they pile up until it is closed.
        image.close()
        image = render(time * 1_000_000)
        Thread.sleep(step / 8)
    }
    sceneTimeMs = fromMs + durationMs
    return image
}

@OptIn(ExperimentalComposeUiApi::class)
internal fun ImageComposeScene.tap(x: Float, y: Float) {
    sendPointerEvent(PointerEventType.Press, Offset(x, y))
    sendPointerEvent(PointerEventType.Release, Offset(x, y))
}

internal var sceneTimeMs = 0L

/** Runs the screen's own work between two frames, as the app's main thread does, and never during one. */
internal object SceneThread : CoroutineDispatcher() {
    private val waiting = ConcurrentLinkedQueue<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        waiting += block
    }

    fun runWaiting() {
        while (true) (waiting.poll() ?: return).run()
    }
}

internal fun write(image: Image, name: String) {
    val data = image.encodeToData(EncodedImageFormat.PNG)
    assertTrue(data != null && data.bytes.isNotEmpty())
    val output = File("build/screenshots/$name")
    output.parentFile.mkdirs()
    output.writeBytes(data.bytes)
}

@OptIn(ExperimentalComposeUiApi::class)
internal fun ImageComposeScene.frame(): Image {
    settle(16).close()
    // What the first pass changed is sometimes told to the drawing too late for that same picture.
    render(sceneTimeMs * 1_000_000).close()
    Snapshot.sendApplyNotifications()
    SceneThread.runWaiting()
    return render(sceneTimeMs * 1_000_000)
}

/** A finger going from one place to another in [ms], one frame at a time; [each] sees every frame. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun ImageComposeScene.swipe(from: Offset, to: Offset, ms: Int, letGo: Boolean = true, each: (Image) -> Unit = {}) {
    sendPointerEvent(PointerEventType.Press, from, timeMillis = sceneTimeMs, type = PointerType.Touch)
    val steps = ms / 16
    for (step in 1..steps) {
        each(frame())
        sendPointerEvent(PointerEventType.Move, from + (to - from) * (step / steps.toFloat()), timeMillis = sceneTimeMs, type = PointerType.Touch)
    }
    if (letGo) sendPointerEvent(PointerEventType.Release, to, timeMillis = sceneTimeMs, type = PointerType.Touch)
}

internal fun assertSameScreen(expected: Image, actual: Image) =
    difference(expected, actual).let { assertTrue(it < 1.5f, "The screen is another one: differs by $it") }

/** Mean difference of two pictures in steps of 0 to 255. */
internal fun difference(one: Image, other: Image): Float {
    fun pixels(image: Image) = Bitmap().apply { allocN32Pixels(image.width, image.height); image.readPixels(this) }.readPixels()!!
    val a = pixels(one)
    val b = pixels(other)
    var sum = 0L
    for (i in a.indices step 4) for (c in 0..2) sum += abs((a[i + c].toInt() and 255) - (b[i + c].toInt() and 255))
    return sum / (a.size / 4 * 3f)
}
