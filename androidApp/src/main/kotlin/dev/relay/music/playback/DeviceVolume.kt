package dev.relay.music.playback

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The media volume in percent. Many phones have only 15 or 30 levels of their own, so the percents
 * between two levels come from Relay's player, which plays a little softer than the level above.
 */
class DeviceVolume private constructor(private val context: Context) {
    /** Null where the volume is fixed. */
    val percent = MutableStateFlow<Int?>(null)

    /** What the player multiplies its own volume with. */
    val trim = MutableStateFlow(1f)

    private val audio = context.getSystemService(AudioManager::class.java)
    private var chosen: FineVolume? = null
    private var shown = false
    private var watching = false
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = report()
    }

    fun onAppShown(isShown: Boolean) {
        shown = isShown
        report()
    }

    fun step(by: Int) {
        val now = percent.value ?: return
        val wanted = fineVolume(now + by, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
        chosen = wanted
        // Refused on phones with a fixed volume and in some Do Not Disturb modes.
        if (level() != wanted.level) runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, wanted.level, 0) }
        report()
    }

    /** The volume keys and other apps change the level too. Then the level counts as it is, with nothing taken off. */
    private fun report() {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val level = level()
        val mine = chosen?.takeIf { it.level == level }
        chosen = mine
        percent.value = if (audio.isVolumeFixed || max <= 0) null else mine?.percent ?: (level * 100f / max).roundToInt()
        trim.value = mine?.trim ?: 1f
        watch(shown || trim.value < 1f)
    }

    private fun level() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    /** In the background only while the player is turned down, so that a volume key always ends that. */
    private fun watch(on: Boolean) {
        if (on == watching) return
        watching = on
        if (on) context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        else context.contentResolver.unregisterContentObserver(observer)
    }

    companion object {
        private var instance: DeviceVolume? = null

        /** The screen and the playback service share one. Only for the main thread. */
        fun of(context: Context) = instance ?: DeviceVolume(context.applicationContext).also { instance = it }
    }
}
