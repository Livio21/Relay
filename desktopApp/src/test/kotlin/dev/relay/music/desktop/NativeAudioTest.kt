package dev.relay.music.desktop

import java.io.File
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Relay's real audio library, playing to nowhere (RELAY_AUDIO_NULL, set for the tests in build.gradle.kts). */
class NativeAudioTest {
    private val folder = kotlin.io.path.createTempDirectory("relay ujë").toFile()
    private val audio = NativeAudio()

    @AfterTest
    fun close() {
        audio.close()
        folder.deleteRecursively()
    }

    @Test
    fun aSongPlaysIsHeardAndEnds() = plays(song())

    @Test
    fun aFileThatIsNoSongIsRefused() {
        val file = File(folder, "words.mp3").apply { writeText("not music") }
        assertFalse(audio.load(file.toURI().toString()))
        assertFalse(audio.load(File(folder, "missing.mp3").toURI().toString()))
        assertTrue(audio.load(song().toURI().toString()), "a song still opens after one that didn't")
    }

    /** What macOS reads for Relay; afconvert comes with every Mac. */
    @Test
    fun onAMacAppleFormatsPlayToo() {
        if (!isMac) return
        val wav = song()
        for ((codec, type, name) in listOf(Triple("aac", "m4af", "aac.m4a"), Triple("alac", "m4af", "alac.m4a"), Triple("BEI16", "AIFF", "song.aiff"))) {
            val file = File(folder, name)
            val made = ProcessBuilder("/usr/bin/afconvert", "-f", type, "-d", codec, wav.path, file.path).inheritIO().start().waitFor()
            assertEquals(0, made, name)
            plays(file)
        }
    }

    private fun plays(file: File) {
        assertTrue(audio.load(file.toURI().toString()), "${file.name} opens")
        assertTrue(abs(audio.durationMs() - 2_000) < 120, "${file.name} lasts ${audio.durationMs()}")
        assertEquals(0, audio.positionMs())
        audio.play()
        assertTrue(waitFor { audio.positionMs() > 200 }, "${file.name} moves on")
        val frames = ShortArray(2_048)
        assertTrue(audio.latestSound(frames) > 0)
        assertTrue(frames.maxOf { abs(it.toInt()) } > 5_000, "${file.name} is heard")
        audio.pause()
        audio.seekTo(1_700)
        assertTrue(abs(audio.positionMs() - 1_700) < 60, "${file.name} seeks to ${audio.positionMs()}")
        assertFalse(audio.ended())
        audio.play()
        assertTrue(waitFor { audio.ended() }, "${file.name} ends")
    }

    private fun waitFor(isTrue: () -> Boolean): Boolean {
        repeat(300) { if (isTrue()) return true; Thread.sleep(10) }
        return false
    }

    private fun song(): File {
        val rate = 44_100
        val bytes = ByteArray(rate * 2 * 4)
        for (frame in 0 until rate * 2) {
            val value = (sin(2 * PI * 440 * frame / rate) * 12_000).toInt()
            for (channel in 0..1) {
                bytes[frame * 4 + channel * 2] = value.toByte()
                bytes[frame * 4 + channel * 2 + 1] = (value shr 8).toByte()
            }
        }
        val format = AudioFormat(rate.toFloat(), 16, 2, true, false)
        return File(folder, "këngë 🌊.wav").also {
            AudioSystem.write(AudioInputStream(bytes.inputStream(), format, rate * 2L), AudioFileFormat.Type.WAVE, it)
        }
    }
}
