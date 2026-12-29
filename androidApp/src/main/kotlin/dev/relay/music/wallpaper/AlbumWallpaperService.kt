package dev.relay.music.wallpaper

import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.content.res.Resources
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.SurfaceHolder
import dev.relay.music.playback.LivePlayback
import dev.relay.music.library.LocalArtworkCache
import dev.relay.music.library.RelayArtwork
import dev.relay.music.library.RoomNowPlayingSnapshotStore
import dev.relay.music.library.UserLibraryStore
import dev.relay.music.playback.NowPlayingSnapshot
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val INK = 0xFF101010.toInt()

/** Event-driven Canvas wallpaper. It consumes only Relay's local snapshot and artwork cache. */
class AlbumWallpaperService : WallpaperService() {
    override fun onCreateEngine(): Engine = AlbumWallpaperEngine()

    inner class AlbumWallpaperEngine : Engine() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val artworkCache = LocalArtworkCache(RelayArtwork.directory(this@AlbumWallpaperService))
        private val handler = Handler(Looper.getMainLooper())
        private var visible = false
        private var surfaceReady = false
        private var generation = 0
        private var artwork: Bitmap? = null
        private var coverSample: CoverSample? = null
        private var snapshot: NowPlayingSnapshot? = null
        private var preset = WallpaperPreset()
        private var picture: PictureKey? = null
        private val motion = WallpaperVisualizerMotion()
        private var audioJob: Job? = null
        private var animating = false
        private var lastFrameAtMs = 0L
        private var sound = WallpaperAudioFrame.Silent
        private var lastSoundAtMs = 0L
        private var rested = false
        private var pageOffset = 0.5f
        private var receiverRegistered = false
        private val timedRedraw = object : Runnable {
            override fun run() {
                if (!visible || !surfaceReady) return
                drawFrame()
                scheduleTimedRedraw()
            }
        }
        private val snapshotReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refresh()
            }
        }

        /** Follows the sound on the display's own rhythm and stops once everything is at rest. */
        private val animationFrame: Choreographer.FrameCallback = Choreographer.FrameCallback { frameTimeNanos ->
            if (!animating) return@FrameCallback
            val nowMs = frameTimeNanos / 1_000_000
            val elapsedMs = nowMs - lastFrameAtMs
            if (elapsedMs >= MIN_FRAME_MS) {
                lastFrameAtMs = nowMs
                val follows = followsSound()
                if (!follows) {
                    sound = WallpaperAudioFrame.Silent
                } else if (nowMs - lastSoundAtMs >= SOUND_MS) {
                    lastSoundAtMs = nowMs
                    sound = LivePlayback.tap?.frameNow() ?: WallpaperAudioFrame.Silent
                }
                val moving = motion.step(sound, elapsedMs)
                // A silent part of a song needs no new picture, but the sound after it does.
                if (moving || !rested) drawFrame()
                rested = !moving
                if (!moving && !follows) {
                    animating = false
                    return@FrameCallback
                }
            }
            postAnimationFrame()
        }

        /** Relay reads the sound it plays itself, so this needs no microphone. */
        private fun followsSound() = LivePlayback.sounding.value && reactsToSound()

        private fun reactsToSound() = preset.soundReactive && !preset.batterySaver

        private fun postAnimationFrame(): Unit = Choreographer.getInstance().postFrameCallback(animationFrame)

        private fun startAnimation() {
            if (animating || !visible || !surfaceReady) return
            animating = true
            rested = false
            lastFrameAtMs = SystemClock.uptimeMillis()
            postAnimationFrame()
        }

        private fun stopAnimation() {
            animating = false
            Choreographer.getInstance().removeFrameCallback(animationFrame)
            motion.clear()
        }

        override fun onVisibilityChanged(isVisible: Boolean) {
            visible = isVisible
            if (isVisible) {
                registerSnapshotReceiver()
                refresh()
                audioJob = audioJob ?: scope.launch(Dispatchers.Main.immediate) {
                    LivePlayback.sounding.collect { if (followsSound()) startAnimation() }
                }
            } else {
                audioJob?.cancel()
                audioJob = null
                stopAnimation()
                unregisterSnapshotReceiver()
                generation++
                handler.removeCallbacks(timedRedraw)
            }
        }

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            surfaceReady = true
            if (visible) refresh()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            surfaceReady = false
            stopAnimation()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            if (visible) refresh()
        }

        override fun onOffsetsChanged(
            xOffset: Float,
            yOffset: Float,
            xOffsetStep: Float,
            yOffsetStep: Float,
            xPixelOffset: Int,
            yPixelOffset: Int,
        ) {
            pageOffset = xOffset.coerceIn(0f, 1f)
            if (visible && preset.canvas.pageOffset == WallpaperPageOffset.FOLLOW) drawFrame()
        }

        override fun onDestroy() {
            visible = false
            stopAnimation()
            unregisterSnapshotReceiver()
            handler.removeCallbacks(timedRedraw)
            generation++
            scope.cancel()
            artwork?.recycle()
            artwork = null
            super.onDestroy()
        }

        private fun registerSnapshotReceiver() {
            if (receiverRegistered) return
            val filter = IntentFilter(ACTION_SNAPSHOT_CHANGED).apply {
                addAction(ACTION_PRESET_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(snapshotReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(snapshotReceiver, filter)
            }
            receiverRegistered = true
        }

        private fun unregisterSnapshotReceiver() {
            if (!receiverRegistered) return
            runCatching { unregisterReceiver(snapshotReceiver) }
            receiverRegistered = false
        }

        /** Rereads what is playing, but decodes and filters the cover only when the picture changes. */
        private fun refresh() {
            if (!visible || !surfaceReady) return
            val requestGeneration = ++generation
            val shown = picture
            val bounds = surfaceHolder.surfaceFrame
            val width = bounds.width().coerceAtLeast(1)
            val height = bounds.height().coerceAtLeast(1)
            scope.launch {
                val dao = UserLibraryStore.database(this@AlbumWallpaperService).userLibraryDao()
                val nextSnapshot = RoomNowPlayingSnapshotStore(dao).read()
                val nextPreset = dao.settingsSnapshot()?.asSettings()?.wallpaperPreset ?: WallpaperPreset()
                val file = artworkCache.resolve(nextSnapshot?.artworkCacheKey)
                val nextPicture = PictureKey(file?.path, file?.lastModified() ?: 0, nextPreset.filters, width, height)
                val pictureChanged = nextPicture != shown
                val filtered = if (pictureChanged) decodeArtwork(file, width, height)?.let { applyArtworkFilters(it, nextPreset.filters) } else null
                val sample = filtered?.let(::sampleOf)
                withContext(Dispatchers.Main.immediate) {
                    if (!visible || !surfaceReady || requestGeneration != generation) {
                        filtered?.recycle()
                        return@withContext
                    }
                    if (pictureChanged) {
                        artwork?.recycle()
                        artwork = filtered
                        coverSample = sample
                        picture = nextPicture
                    }
                    snapshot = nextSnapshot
                    preset = nextPreset
                    handler.removeCallbacks(timedRedraw)
                    drawFrame()
                    scheduleTimedRedraw()
                    if (followsSound()) startAnimation()
                }
            }
        }

        private fun scheduleTimedRedraw() {
            handler.removeCallbacks(timedRedraw)
            if (!visible || !surfaceReady) return
            val target = surfaceTarget()
            val hasClock = preset.elements.any { it is WallpaperElement.Clock && it.layout.visibility.includes(target) }
            val hasActiveProgress = snapshot?.isPlaying == true && preset.elements.any {
                it is WallpaperElement.Progress && it.layout.visibility.includes(target)
            }
            val delay = when {
                hasActiveProgress && !preset.batterySaver -> 1_000L
                hasClock -> 60_000L - System.currentTimeMillis() % 60_000L
                else -> return
            }
            handler.postDelayed(timedRedraw, delay.coerceAtLeast(250L))
        }

        private fun drawFrame() {
            if (!visible || !surfaceReady) return
            val canvas = lockCanvas() ?: return
            try {
                val width = canvas.width.toFloat()
                val height = canvas.height.toFloat()
                drawPicture(canvas, width, height, pulse = if (reactsToSound()) motion.pulse else 0f)
                val target = surfaceTarget()
                preset.elements.forEach { element ->
                    if (!element.layout.visibility.includes(target)) return@forEach
                    val bounds = element.layout.boundsOn(width, height)
                    val color = textColorAt(bounds, width, height)
                    when (element) {
                        is WallpaperElement.Artwork -> Unit
                        is WallpaperElement.Title -> if (preset.showMetadata) drawTextElement(canvas, snapshot?.title, bounds, element.layout, color)
                        is WallpaperElement.Artist -> if (preset.showMetadata) drawTextElement(canvas, snapshot?.artist, bounds, element.layout, color)
                        is WallpaperElement.Album -> if (preset.showMetadata) drawTextElement(canvas, snapshot?.album, bounds, element.layout, color)
                        is WallpaperElement.Clock -> drawTextElement(canvas, currentClockText(), bounds, element.layout, color)
                        is WallpaperElement.Progress -> drawProgress(canvas, snapshot, bounds, element.layout.opacity, color)
                    }
                }
                val lowerEdge = textColorAt(RectF(0f, height * 0.8f, width, height), width, height)
                if (artwork == null && preset.elements.any { it is WallpaperElement.Artwork }) drawFallback(canvas, lowerEdge)
                when (preset.activeVisualizer) {
                    WallpaperVisualizer.OFF -> Unit
                    WallpaperVisualizer.BARS -> drawBars(canvas, motion.bands, lowerEdge)
                    WallpaperVisualizer.WAVE -> drawWave(canvas, motion.wave, lowerEdge)
                }
            } finally {
                surfaceHolder.unlockCanvasAndPost(canvas)
            }
        }

        /** Canvas colour and cover: everything text and visualisers are drawn on top of. */
        private fun drawPicture(canvas: Canvas, width: Float, height: Float, pulse: Float) {
            canvas.drawColor(preset.backgroundArgb(coverSample))
            val cover = artwork ?: return
            val target = surfaceTarget()
            preset.elements.filter { it is WallpaperElement.Artwork && it.layout.visibility.includes(target) }.forEach { element ->
                val bounds = element.layout.boundsOn(width, height)
                drawArtwork(canvas, cover, bounds, preset.canvas.artworkFit, element.layout.opacity, pageShift(bounds), pulse)
            }
        }

        private fun textColorAt(bounds: RectF, width: Float, height: Float): Int {
            val area = WallpaperElementBounds(bounds.left, bounds.top, bounds.width(), bounds.height())
            return if (prefersDarkText(preset.colorBehind(area, width, height, coverSample, surfaceTarget()))) INK else Color.WHITE
        }

        private fun pageShift(bounds: RectF): Float = if (preset.canvas.pageOffset == WallpaperPageOffset.FOLLOW) {
            (pageOffset - 0.5f) * bounds.width() * -0.2f
        } else 0f

        private fun surfaceTarget(): WallpaperVisibility {
            if (isPreview || Build.VERSION.SDK_INT < 34) return WallpaperVisibility.BOTH
            val flags = wallpaperFlags
            return when {
                flags and WallpaperManager.FLAG_LOCK != 0 && flags and WallpaperManager.FLAG_SYSTEM == 0 -> WallpaperVisibility.LOCK
                flags and WallpaperManager.FLAG_SYSTEM != 0 && flags and WallpaperManager.FLAG_LOCK == 0 -> WallpaperVisibility.HOME
                else -> WallpaperVisibility.BOTH
            }
        }

        private fun lockCanvas(): Canvas? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) surfaceHolder.lockHardwareCanvas() else surfaceHolder.lockCanvas()
        }.getOrElse { runCatching { surfaceHolder.lockCanvas() }.getOrNull() }
    }

    companion object {
        const val ACTION_SNAPSHOT_CHANGED = "dev.relay.music.action.NOW_PLAYING_SNAPSHOT_CHANGED"
        const val ACTION_PRESET_CHANGED = "dev.relay.music.action.WALLPAPER_PRESET_CHANGED"

        /** Fast displays draw twice as often as the eye needs here, so frames stop at about 60. */
        private const val MIN_FRAME_MS = 14L
        /** How often the sound is asked for; the movement is eased in between. */
        private const val SOUND_MS = 33L
    }
}

private data class PictureKey(
    val path: String?,
    val modifiedAt: Long,
    val filters: List<ArtworkFilter>,
    val width: Int,
    val height: Int,
)

private fun WallpaperElementLayout.boundsOn(width: Float, height: Float): RectF =
    wallpaperElementBounds(this, width, height).let { RectF(it.left, it.top, it.left + it.width, it.top + it.height) }

internal fun sampleSize(width: Int, height: Int, targetWidth: Int, targetHeight: Int): Int {
    var sample = 1
    while (width / sample > targetWidth * 2 || height / sample > targetHeight * 2) sample *= 2
    return sample
}

private fun decodeArtwork(file: File?, targetWidth: Int, targetHeight: Int): Bitmap? {
    file ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
        inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, targetWidth, targetHeight)
        inPreferredConfig = Bitmap.Config.ARGB_8888
    })
}

/** Static filters run once per artwork/preset refresh; render frames only reuse the returned bitmap. */
internal fun applyArtworkFilters(source: Bitmap, filters: List<ArtworkFilter>): Bitmap {
    var current = source
    filters.forEach { filter ->
        val next = when (filter) {
            is ArtworkFilter.Grayscale, is ArtworkFilter.Duotone, is ArtworkFilter.BrightnessContrast ->
                filter.colorMatrix()?.let { colorMatrixBitmap(current, ColorMatrix(it)) } ?: current
            is ArtworkFilter.Blur -> blurBitmap(current, filter)
            is ArtworkFilter.Vignette -> vignetteBitmap(current, filter.strength)
            is ArtworkFilter.Grain -> grainBitmap(current, filter.strength, filter.seed)
        }
        if (next !== current) {
            if (current !== source) current.recycle()
            current = next
        }
    }
    if (current !== source) source.recycle()
    return current
}

private fun colorMatrixBitmap(source: Bitmap, matrix: ColorMatrix): Bitmap = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).also { output ->
    Canvas(output).drawBitmap(source, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(matrix)
    })
}

private fun blurBitmap(source: Bitmap, filter: ArtworkFilter.Blur): Bitmap {
    if (filter.radius <= 0f) return source
    val width = min(BLUR_WORKING_WIDTH, source.width)
    val height = (source.height.toLong() * width / source.width).toInt().coerceAtLeast(1)
    val pixels = IntArray(width * height)
    val small = Bitmap.createScaledBitmap(source, width, height, true)
    small.getPixels(pixels, 0, width, 0, 0, width, height)
    if (small !== source) small.recycle()
    softBlur(pixels, width, height, blurWorkingRadius(filter))
    val blurred = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    return Bitmap.createScaledBitmap(blurred, source.width, source.height, true).also { if (it !== blurred) blurred.recycle() }
}

private fun vignetteBitmap(source: Bitmap, strength: Float): Bitmap {
    if (strength <= 0f) return source
    return source.copy(Bitmap.Config.ARGB_8888, true).also { output ->
        val radius = max(output.width, output.height) * 0.72f
        Canvas(output).drawCircle(
            output.width / 2f,
            output.height / 2f,
            radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    output.width / 2f,
                    output.height / 2f,
                    radius,
                    intArrayOf(Color.TRANSPARENT, Color.argb((220 * strength).toInt(), 0, 0, 0)),
                    floatArrayOf(0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
    }
}

private fun grainBitmap(source: Bitmap, strength: Float, seed: Int): Bitmap {
    if (strength <= 0f) return source
    return source.copy(Bitmap.Config.ARGB_8888, true).also { output ->
        val count = (output.width.toLong() * output.height * strength / 80).toInt().coerceIn(1, 30_000)
        val light = FloatArray(count * 2)
        val dark = FloatArray(count * 2)
        val random = Random(seed)
        for (index in 0 until count * 2 step 2) {
            light[index] = random.nextInt(output.width).toFloat()
            light[index + 1] = random.nextInt(output.height).toFloat()
            dark[index] = random.nextInt(output.width).toFloat()
            dark[index + 1] = random.nextInt(output.height).toFloat()
        }
        val alpha = (80 * strength).toInt().coerceIn(1, 80)
        Canvas(output).apply {
            drawPoints(light, Paint().apply { color = Color.WHITE; this.alpha = alpha })
            drawPoints(dark, Paint().apply { color = Color.BLACK; this.alpha = alpha })
        }
    }
}

private fun sampleOf(cover: Bitmap): CoverSample {
    val small = Bitmap.createScaledBitmap(cover, 32, 32, true)
    val pixels = IntArray(32 * 32).also { small.getPixels(it, 0, 32, 0, 0, 32, 32) }
    if (small !== cover) small.recycle()
    return CoverSample(32, 32, pixels)
}

private fun drawArtwork(
    canvas: Canvas,
    bitmap: Bitmap,
    bounds: RectF,
    fit: WallpaperArtworkFit,
    opacity: Float,
    pageShift: Float,
    pulse: Float,
) {
    val shifted = RectF(bounds).apply {
        offset(pageShift, 0f)
        // Slightly oversized at rest too, so moving with the music or the page never bares an edge.
        val growth = pulse * 0.03f + abs(pageShift) * 2f / width()
        inset(-width() * growth / 2f, -height() * growth / 2f)
    }
    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (opacity.coerceIn(0f, 1f) * 255).toInt() }
    canvas.save()
    canvas.clipRect(bounds)
    if (fit == WallpaperArtworkFit.FIT) {
        val scale = min(shifted.width() / bitmap.width, shifted.height() / bitmap.height)
        val width = bitmap.width * scale
        val height = bitmap.height * scale
        val destination = RectF(shifted.centerX() - width / 2, shifted.centerY() - height / 2, shifted.centerX() + width / 2, shifted.centerY() + height / 2)
        canvas.drawBitmap(bitmap, null, destination, paint)
    } else {
        val targetRatio = shifted.width() / shifted.height()
        val sourceRatio = bitmap.width.toFloat() / bitmap.height
        val source = if (sourceRatio > targetRatio) {
            val width = (bitmap.height * targetRatio).toInt()
            Rect((bitmap.width - width) / 2, 0, (bitmap.width + width) / 2, bitmap.height)
        } else {
            val height = (bitmap.width / targetRatio).toInt()
            Rect(0, (bitmap.height - height) / 2, bitmap.width, (bitmap.height + height) / 2)
        }
        canvas.drawBitmap(bitmap, source, shifted, paint)
    }
    canvas.restore()
}

private fun drawTextElement(canvas: Canvas, raw: String?, bounds: RectF, layout: WallpaperElementLayout, color: Int) {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        alpha = (layout.opacity.coerceIn(0f, 1f) * 255).toInt()
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, if (layout.font == WallpaperFont.TITLE || layout.font == WallpaperFont.DISPLAY) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        textSize = min(bounds.height() * 0.82f, when (layout.font) {
            WallpaperFont.METADATA -> 14f
            WallpaperFont.BODY -> 18f
            WallpaperFont.TITLE -> 26f
            WallpaperFont.DISPLAY -> 40f
        } * Resources.getSystem().displayMetrics.scaledDensity)
    }
    val label = ellipsize(text.take(128), paint, bounds.width())
    val x = when (layout.alignment) {
        WallpaperTextAlignment.START -> bounds.left
        WallpaperTextAlignment.CENTER -> bounds.centerX() - paint.measureText(label) / 2f
        WallpaperTextAlignment.END -> bounds.right - paint.measureText(label)
    }
    canvas.drawText(label, x, bounds.top - paint.ascent(), paint)
}

private fun ellipsize(text: String, paint: Paint, width: Float): String {
    if (paint.measureText(text) <= width) return text
    val suffix = "…"
    var end = text.length
    while (end > 0 && paint.measureText(text, 0, end) + paint.measureText(suffix) > width) end--
    return text.take(end) + suffix
}

private fun drawProgress(canvas: Canvas, snapshot: NowPlayingSnapshot?, bounds: RectF, opacity: Float, color: Int) {
    val duration = snapshot?.durationMs?.takeIf { it > 0 } ?: return
    val elapsed = if (snapshot.isPlaying) System.currentTimeMillis() - snapshot.updatedAtEpochMs else 0L
    val position = (snapshot.positionMs + elapsed.coerceAtLeast(0)).coerceIn(0, duration)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; alpha = (opacity.coerceIn(0f, 1f) * 90).toInt() }
    canvas.drawRect(bounds, paint)
    paint.alpha = (opacity.coerceIn(0f, 1f) * 255).toInt()
    canvas.drawRect(bounds.left, bounds.top, bounds.left + bounds.width() * position / duration.toFloat(), bounds.bottom, paint)
}

private fun currentClockText(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

private fun drawFallback(canvas: Canvas, color: Int) {
    canvas.drawText(
        "NO ARTWORK",
        24f,
        canvas.height - 32f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = 14f * Resources.getSystem().displayMetrics.scaledDensity
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.NORMAL)
        },
    )
}

private fun drawBars(canvas: Canvas, bands: FloatArray, color: Int) {
    val paint = Paint().apply { this.color = color; alpha = 190 }
    visualizerBarBounds(bands, canvas.width.toFloat(), canvas.height.toFloat()).forEach {
        canvas.drawRect(it.left, it.top, it.left + it.width, it.top + it.height, paint)
    }
}

private fun drawWave(canvas: Canvas, wave: FloatArray, color: Int) {
    val points = visualizerWavePoints(wave, canvas.width.toFloat(), canvas.height.toFloat())
    val path = Path().apply {
        moveTo(points.first().first, points.first().second)
        // Curves through the middle of each pair of points, so the line has no corners.
        points.zipWithNext { from, to -> quadTo(from.first, from.second, (from.first + to.first) / 2f, (from.second + to.second) / 2f) }
        lineTo(points.last().first, points.last().second)
    }
    canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        alpha = 215
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * Resources.getSystem().displayMetrics.density
        strokeJoin = Paint.Join.ROUND
    })
}
