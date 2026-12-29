import Foundation
import RelayShared

/// Hands the shared C sound code to Relay's Kotlin code, which sees to it that only one call comes at a time.
final class RelaySound: NSObject, SoundOutput {
    private var audio = relay_audio_create()

    func load(path: String) -> Bool { audio != nil && relay_audio_load(audio, path) }
    func playSound() -> Bool { audio != nil && relay_audio_play(audio) }
    func pause() { if audio != nil { relay_audio_pause(audio) } }
    func seek(ms: Int64) { if audio != nil { relay_audio_seek(audio, ms) } }
    func position() -> Int64 { audio == nil ? 0 : relay_audio_position(audio) }
    func duration() -> Int64 { audio == nil ? 0 : relay_audio_duration(audio) }
    func ended() -> Bool { audio != nil && relay_audio_ended(audio) }
    func speed(speed: Float) { if audio != nil { relay_audio_speed(audio, speed) } }
    func soundRate() -> Int32 { audio == nil ? 0 : relay_audio_sound_rate(audio) }
    func sound(into: UnsafeMutableRawPointer, frames: Int32) -> Int64 {
        audio == nil ? 0 : relay_audio_sound(audio, into.assumingMemoryBound(to: Int16.self), frames)
    }

    func close() {
        if audio != nil { relay_audio_destroy(audio) }
        audio = nil
    }
}
