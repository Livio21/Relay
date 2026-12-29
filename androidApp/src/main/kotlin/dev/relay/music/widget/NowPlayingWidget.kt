package dev.relay.music.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.LocalAppWidgetOptions
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dev.relay.music.MainActivity
import dev.relay.music.R
import dev.relay.music.library.LocalArtworkCache
import dev.relay.music.library.RelayArtwork
import dev.relay.music.library.RoomNowPlayingSnapshotStore
import dev.relay.music.library.UserLibraryStore
import dev.relay.music.playback.NowPlayingSnapshot
import dev.relay.music.playback.PlaybackService
import dev.relay.music.playback.SavedModes
import dev.relay.music.playback.externalSurfaceSnapshot
import dev.relay.music.settings.WidgetColour
import dev.relay.music.ui.darkFromCover
import dev.relay.music.wallpaper.CoverSample
import dev.relay.music.wallpaper.sampleSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

private val BLACK = Color(0xFF050505)
private val PAPER = Color(0xFFFBFBF5)
private val TOUCH = 48.dp
private val LINE = 3.dp

class NowPlayingWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = readWidget(context)
        provideContent {
            // The widget stays composed for a while after it was drawn, so each change is read in here.
            val change by changes.collectAsState()
            val shown by produceState(first, change) { value = readWidget(context) }
            WidgetContent(context, shown)
        }
    }

    companion object {
        private val changes = MutableStateFlow(0)

        /** Draws every widget again with what is stored now. */
        suspend fun refresh(context: Context) {
            changes.update { it + 1 }
            NowPlayingWidget().updateAll(context)
        }
    }
}

class NowPlayingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowPlayingWidget()
}

internal class WidgetFacts(
    val song: NowPlayingSnapshot?,
    val cover: Bitmap?,
    /** The same cover, clear towards its right edge. */
    val fadedCover: Bitmap?,
    val background: Color,
    val liked: Boolean,
    val shuffled: Boolean,
    val shownOnLockScreen: Boolean,
)

private suspend fun readWidget(context: Context): WidgetFacts = withContext(Dispatchers.IO) {
    val dao = UserLibraryStore.database(context).userLibraryDao()
    val settings = dao.settingsSnapshot()?.asSettings()
    val song = externalSurfaceSnapshot(RoomNowPlayingSnapshotStore(dao).read(), PlaybackService.sessionPlaying)
    val cover = decodeCover(context, song?.artworkCacheKey)
    WidgetFacts(
        song = song,
        cover = cover,
        fadedCover = cover?.fadedToTheRight(),
        background = cover?.takeIf { settings?.appearance?.widgetColour != WidgetColour.BLACK }?.let { darkFromCover(it.sample()) } ?: BLACK,
        liked = song?.trackKey?.let { dao.isFavoriteKey(it) } ?: false,
        shuffled = SavedModes.shuffle(context),
        shownOnLockScreen = settings?.showLockscreenMetadata ?: false,
    )
}

internal enum class WidgetSizeClass { COMPACT, MEDIUM, EXPANDED }

/** The large one needs room for five buttons side by side. */
internal fun widgetSizeClass(widthDp: Float, heightDp: Float): WidgetSizeClass = when {
    heightDp >= 120f && widthDp >= 240f -> WidgetSizeClass.EXPANDED
    widthDp >= 200f -> WidgetSizeClass.MEDIUM
    else -> WidgetSizeClass.COMPACT
}

@Composable
private fun WidgetContent(context: Context, stored: WidgetFacts) {
    val size = LocalSize.current
    val locked = LocalAppWidgetOptions.current.getInt(
        AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY,
        AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,
    ) == AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD
    val hidden = locked && !stored.shownOnLockScreen
    val shown = if (hidden) stored.copyWithoutSong() else stored
    val open = actionStartActivity(
        Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_PLAYER, stored.song != null)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    )
    Box(
        GlanceModifier.fillMaxSize().cornerRadius(18.dp).background(ColorProvider(shown.background)).clickable(open)
            .semantics { contentDescription = "Open Relay" },
        contentAlignment = Alignment.BottomStart,
    ) {
        when (widgetSizeClass(size.width.value, size.height.value)) {
            WidgetSizeClass.COMPACT -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Cover(shown.cover, minOf(size.height, size.width - TOUCH - 8.dp))
                Box(GlanceModifier.defaultWeight().fillMaxHeight(), contentAlignment = Alignment.Center) { PlayButton(stored) }
            }
            WidgetSizeClass.MEDIUM -> {
                Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Cover(shown.cover, minOf(size.height, size.width / 3))
                    Names(shown, large = false, GlanceModifier.defaultWeight().padding(start = 12.dp, end = 4.dp))
                    PlayButton(stored)
                    WidgetControl(R.drawable.widget_next, "Next song", WidgetButton.NEXT, PAPER)
                }
                Place(shown.song)
            }
            WidgetSizeClass.EXPANDED -> {
                shown.fadedCover?.let { Image(ImageProvider(it), null, GlanceModifier.fillMaxHeight().width(size.height), ContentScale.Crop) }
                Column(GlanceModifier.fillMaxSize().padding(bottom = 8.dp)) {
                    val start = if (shown.fadedCover != null) minOf(size.height * 0.68f, size.width * 0.42f) else 16.dp
                    Names(shown, large = true, GlanceModifier.fillMaxWidth().defaultWeight().padding(start = start, end = 16.dp, top = 12.dp))
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val quiet = lerp(shown.background, PAPER, 0.5f)
                        val place = GlanceModifier.defaultWeight()
                        WidgetControl(R.drawable.widget_shuffle, if (stored.shuffled) "Turn shuffle off" else "Turn shuffle on", WidgetButton.SHUFFLE, if (stored.shuffled) PAPER else quiet, place)
                        WidgetControl(R.drawable.widget_previous, "Previous song", WidgetButton.PREVIOUS, PAPER, place)
                        PlayButton(stored, place)
                        WidgetControl(R.drawable.widget_next, "Next song", WidgetButton.NEXT, PAPER, place)
                        WidgetControl(
                            if (shown.liked) R.drawable.widget_heart_filled else R.drawable.widget_heart,
                            if (shown.liked) "Remove from liked songs" else "Like this song",
                            WidgetButton.LIKE,
                            if (shown.liked) PAPER else quiet,
                            place,
                        )
                    }
                }
                Place(shown.song)
            }
        }
    }
}

private fun WidgetFacts.copyWithoutSong() = WidgetFacts(null, null, null, BLACK, false, shuffled, false)

@Composable
private fun Cover(cover: Bitmap?, width: Dp) {
    if (cover != null) {
        Image(ImageProvider(cover), null, GlanceModifier.fillMaxHeight().width(width), ContentScale.Crop)
    } else {
        Box(GlanceModifier.fillMaxHeight().width(width).background(ColorProvider(Color(0xFF1A1A1A))), contentAlignment = Alignment.Center) {
            Text("relay", style = TextStyle(ColorProvider(PAPER), 14.sp), maxLines = 1)
        }
    }
}

@Composable
private fun Names(facts: WidgetFacts, large: Boolean, modifier: GlanceModifier) {
    val quiet = ColorProvider(lerp(facts.background, PAPER, 0.8f))
    Column(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            facts.song?.title ?: "relay",
            style = TextStyle(ColorProvider(PAPER), if (large) 22.sp else 15.sp, if (large) FontWeight.Normal else FontWeight.Medium),
            maxLines = if (large) 2 else 1,
        )
        Text(facts.song?.let { it.artist ?: "Unknown artist" } ?: "Press play to go on", style = TextStyle(quiet, if (large) 14.sp else 13.sp), maxLines = 1)
    }
}

/** How far the song is, along the bottom edge. */
@Composable
private fun Place(song: NowPlayingSnapshot?) {
    if (song == null || song.durationMs <= 0) return
    LinearProgressIndicator(
        progress = (song.positionMs.toFloat() / song.durationMs).coerceIn(0f, 1f),
        modifier = GlanceModifier.fillMaxWidth().height(LINE),
        color = ColorProvider(PAPER),
        backgroundColor = ColorProvider(PAPER.copy(alpha = 0.25f)),
    )
}

@Composable
private fun PlayButton(facts: WidgetFacts, modifier: GlanceModifier = GlanceModifier) {
    val playing = facts.song?.isPlaying == true
    WidgetControl(if (playing) R.drawable.widget_pause else R.drawable.widget_play, if (playing) "Pause" else "Play", WidgetButton.PLAY, PAPER, modifier)
}

@Composable
private fun WidgetControl(@DrawableRes icon: Int, name: String, button: WidgetButton, color: Color, modifier: GlanceModifier = GlanceModifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            GlanceModifier.size(TOUCH).cornerRadius(24.dp).semantics { contentDescription = name }
                .clickable(actionRunCallback<WidgetAction>(actionParametersOf(WIDGET_BUTTON to button.name))),
            contentAlignment = Alignment.Center,
        ) {
            Image(ImageProvider(icon), null, GlanceModifier.size(26.dp), colorFilter = ColorFilter.tint(ColorProvider(color)))
        }
    }
}

private fun decodeCover(context: Context, artworkCacheKey: String?): Bitmap? {
    val file = LocalArtworkCache(RelayArtwork.directory(context)).resolve(artworkCacheKey) ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val read = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
        inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, COVER_PIXELS, COVER_PIXELS)
    }) ?: return null
    // Every picture in a widget counts towards a limit, so a large cover is brought down to one size.
    val most = maxOf(read.width, read.height)
    if (most <= COVER_PIXELS) return read
    val by = COVER_PIXELS.toFloat() / most
    return read.scale((read.width * by).toInt().coerceAtLeast(1), (read.height * by).toInt().coerceAtLeast(1))
}

private fun Bitmap.sample(): CoverSample {
    val small = scale(SAMPLE_PIXELS, SAMPLE_PIXELS)
    val pixels = IntArray(SAMPLE_PIXELS * SAMPLE_PIXELS)
    small.getPixels(pixels, 0, SAMPLE_PIXELS, 0, 0, SAMPLE_PIXELS, SAMPLE_PIXELS)
    return CoverSample(SAMPLE_PIXELS, SAMPLE_PIXELS, pixels)
}

private fun Bitmap.fadedToTheRight(): Bitmap {
    val faded = createBitmap(width, height)
    val canvas = Canvas(faded)
    canvas.drawBitmap(this, 0f, 0f, null)
    val fade = Paint().apply {
        shader = LinearGradient(width * 0.35f, 0f, width.toFloat(), 0f, android.graphics.Color.BLACK, android.graphics.Color.TRANSPARENT, Shader.TileMode.CLAMP)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fade)
    return faded
}

private const val COVER_PIXELS = 320
private const val SAMPLE_PIXELS = 32
