package dev.relay.music.library

import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.ListeningOrigin

internal fun ListeningHistoryEntity.asListeningEvent() = ListeningEvent(
    sourceId = sourceId,
    trackId = trackId,
    playedAtEpochMs = playedAtEpochMs,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    origin = ListeningOrigin.entries.firstOrNull { it.name == origin } ?: ListeningOrigin.LOCAL,
    identityFingerprint = identityFingerprint,
)

internal fun ListeningEvent.asHistoryEntry() = ListeningHistoryEntity(
    sourceId = sourceId,
    trackId = trackId,
    playedAtEpochMs = playedAtEpochMs,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    origin = origin.name,
    identityFingerprint = identityFingerprint?.take(512),
)
