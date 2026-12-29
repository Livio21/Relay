package dev.relay.music.lyrics

import dev.relay.music.library.TrackLyricsEntity
import dev.relay.music.library.UserLibraryDao
import dev.relay.music.model.Track

class AndroidLyricsStore(private val dao: UserLibraryDao) : LyricsStore {
    override suspend fun read(track: Track): String? = dao.lyrics(track.sourceId, track.id)?.content

    override suspend fun save(track: Track, text: String) =
        dao.saveLyrics(TrackLyricsEntity(track.sourceId, track.id, text, "local", System.currentTimeMillis()))
}
