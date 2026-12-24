package dev.relay.music.model

data class Playlist(
    val id: Long,
    val name: String,
    val trackCount: Int = 0,
)
