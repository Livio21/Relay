package dev.relay.music.playback

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import android.util.Log
import androidx.core.content.ContextCompat
import dev.relay.music.wallpaper.WallpaperAudio
import dev.relay.music.wallpaper.WallpaperAudioFrame
import dev.relay.music.wallpaper.visualizerBands
import dev.relay.music.wallpaper.visualizerWave

/**
 * Listens to Relay's own playback for Relay's own wallpaper; no audio is stored or exported.
 *
 * Attaching and capturing are separate on purpose. Android checks microphone access when the
 * effect is created and refuses apps in the background, which is exactly where Relay is while its
 * wallpaper shows. So the effect is created as early as possible and only switched on and off.
 */
internal class WallpaperAudioVisualizer(
    private val context: Context,
    private val audioSessionId: Int,
) {
    private var effect: Visualizer? = null
    private var wave = WallpaperAudioFrame.Silent.wave

    fun update(wanted: Boolean, capturing: Boolean) {
        if (!wanted) {
            release()
            WallpaperAudio.problem.value = null
            return
        }
        if (effect == null) attach()
        val current = effect ?: return
        if (current.enabled != capturing) {
            runCatching { check(current.setEnabled(capturing) == Visualizer.SUCCESS) }.onFailure(::reportFailure)
        }
        if (!capturing) WallpaperAudio.frame.value = WallpaperAudioFrame.Silent
    }

    fun release() {
        effect?.let { runCatching { it.enabled = false; it.release() } }
        effect = null
        WallpaperAudio.frame.value = WallpaperAudioFrame.Silent
    }

    private fun attach() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        var created: Visualizer? = null
        runCatching {
            created = Visualizer(audioSessionId)
            created?.configure()
        }.onSuccess {
            effect = created
            WallpaperAudio.problem.value = null
        }.onFailure { error ->
            runCatching { created?.release() }
            reportFailure(error)
        }
    }

    private fun Visualizer.configure() {
        // The capture size can only change while the effect is off, and it may start switched on.
        enabled = false
        val (smallest, largest) = Visualizer.getCaptureSizeRange()
        check(setCaptureSize(CAPTURE_SIZE.coerceIn(smallest, largest)) == Visualizer.SUCCESS)
        val listener = object : Visualizer.OnDataCaptureListener {
            override fun onWaveFormDataCapture(visualizer: Visualizer, waveform: ByteArray, samplingRate: Int) {
                wave = visualizerWave(waveform)
            }

            override fun onFftDataCapture(visualizer: Visualizer, fft: ByteArray, samplingRate: Int) {
                if (effect !== visualizer) return
                WallpaperAudio.frame.value = WallpaperAudioFrame(visualizerBands(fft, samplingRate / 1_000), wave)
            }
        }
        check(setDataCaptureListener(listener, Visualizer.getMaxCaptureRate(), true, true) == Visualizer.SUCCESS)
    }

    private fun reportFailure(error: Throwable) {
        Log.w("RelayWallpaper", "Sound capture failed", error)
        WallpaperAudio.problem.value = "Android refused the sound capture. Play a song, then open Relay again to retry."
    }

    private companion object {
        const val CAPTURE_SIZE = 1024
    }
}
