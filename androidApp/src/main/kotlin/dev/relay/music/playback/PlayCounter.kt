package dev.relay.music.playback

/** Counts each time a song is played once, from the moment it is first heard. */
internal class PlayCounter {
    private var song: String? = null
    private var counted = false

    /** [startsOver] is false when only the queue or the song's details changed around what is playing. */
    fun songIs(id: String?, startsOver: Boolean) {
        if (!startsOver && id == song) return
        song = id
        counted = false
    }

    /** True once for each play. */
    fun heard(): Boolean = song != null && !counted.also { counted = true }
}
