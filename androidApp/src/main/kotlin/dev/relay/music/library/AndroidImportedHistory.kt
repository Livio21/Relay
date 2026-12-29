package dev.relay.music.library

import dev.relay.music.lastfm.ImportedHistory
import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.ListeningOrigin

class AndroidImportedHistory(private val dao: UserLibraryDao) : ImportedHistory {
    override suspend fun known(): List<ListeningEvent> = dao.historySnapshot().map { it.asListeningEvent() }

    override suspend fun add(events: List<ListeningEvent>) = events.forEach { dao.addHistory(it.asHistoryEntry()) }

    override suspend fun link(username: String?) {
        if (username != null) dao.ensureLocalProfile("Relay", System.currentTimeMillis())
        dao.localProfile()?.let { dao.saveLocalProfile(it.copy(lastFmUsername = username)) }
    }

    override suspend fun removeImported() = dao.deleteHistoryByOrigin(ListeningOrigin.LASTFM_IMPORT.name)
}
