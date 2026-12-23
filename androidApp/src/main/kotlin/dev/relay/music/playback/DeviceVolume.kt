package dev.relay.music.playback

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings

/** The phone's media volume, one of its own levels at a time, kept current while Relay is on screen. */
class DeviceVolume(private val context: Context, private val onChange: (VolumeLevel?) -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = report()
    }

    fun start() {
        // The volume keys and other apps change it too.
        context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        report()
    }

    fun stop() = context.contentResolver.unregisterContentObserver(observer)

    fun step(by: Int) {
        val now = level() ?: return
        // Refused on phones with a fixed volume and in some Do Not Disturb modes.
        runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (now.level + by).coerceIn(0, now.max), 0) }
        report()
    }

    private fun report() = onChange(level())

    private fun level(): VolumeLevel? {
        if (audio.isVolumeFixed) return null
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return if (max > 0) VolumeLevel(audio.getStreamVolume(AudioManager.STREAM_MUSIC), max) else null
    }
}
