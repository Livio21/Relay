package dev.relay.music.extension

import dev.relay.music.model.Track
import dev.relay.music.settings.AudioQuality
import dev.relay.music.source.api.RelaySourceAccountSpec
import kotlinx.coroutines.CancellationException

/**
 * Runs search/browse across installed source extensions and resolves selected tracks just in
 * time for playback or download. Owns the track → source mapping; persistence and UI state stay
 * with the host activity, which decides what a reported failure means.
 */
internal class ExtensionSourceCoordinator(
    private val loader: AndroidExtensionLoader,
    private val storedSettings: (extensionId: String) -> Map<String, String>,
    private val accounts: ExtensionAccountManager,
    private val audioQuality: () -> AudioQuality,
) {
    private val origins = mutableMapOf<String, LoadedRelaySource>()

    suspend fun query(
        entries: List<Pair<InstalledExtension, ExtensionCatalogEntry>>,
        request: SourceBrowseRequest,
    ): SourceQueryOutcome {
        if (!request.appendsResults) origins.clear()
        val results = mutableListOf<ExtensionSourceResults>()
        val failures = mutableListOf<SourceQueryFailure>()
        val sourceQuery = request.field.toSourceQuery(request.query)
        entries.forEach { (installed, entry) ->
            val sources = loader.load(entry).getOrElse { error ->
                if (error is CancellationException) throw error
                failures += SourceQueryFailure(installed, entry.name, error, error is ExtensionContractViolation)
                emptyList()
            }.onEach { source ->
                runCatching { loader.applySettings(source, storedSettings(entry.id)) }
                runCatching { loader.applyQuality(source, audioQuality()) }
            }
            if (sources.isEmpty()) return@forEach
            when (val gate = prepareAccount(entry, sources)) {
                AccountGate.Ready -> Unit
                is AccountGate.Unavailable -> {
                    failures += SourceQueryFailure(installed, entry.name, IllegalStateException(gate.message), contractViolation = false)
                    return@forEach
                }
            }
            var failure: Throwable? = null
            for (source in sources) {
                try {
                    val listingId = request.listingId
                    val result = if (listingId != null) {
                        loader.browse(source, listingId, request.page)
                    } else {
                        loader.search(source, sourceQuery, request.page)
                    }
                    // Browse shelves are a bonus on top of search results: a listings timeout
                    // must not throw away tracks the source already returned.
                    val listings = if (request.page == 1) {
                        try {
                            loader.listings(source)
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Throwable) {
                            failures += SourceQueryFailure(
                                installed, entry.name, error, error is ExtensionContractViolation,
                            )
                            emptyList()
                        }
                    } else {
                        emptyList()
                    }
                    result.tracks.forEach { track -> if (source.account == null) origins[track.key] = source }
                    if (result.tracks.isNotEmpty() || listings.isNotEmpty()) {
                        results += result.copy(listings = listings)
                    }
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    failure = error
                    break
                }
            }
            failure?.let {
                failures += SourceQueryFailure(installed, entry.name, it, it is ExtensionContractViolation)
            }
        }
        return SourceQueryOutcome(results, failures)
    }

    fun isExtensionTrack(track: Track): Boolean = track.sourceId.startsWith("extension:")

    /** Loads the extension, its combined preference schema, and its optional browser-account spec. */
    suspend fun sourceSetup(entry: ExtensionCatalogEntry): Result<SourceSetup> = runCatching {
        val sources = loader.load(entry).getOrThrow().onEach { loaded ->
            runCatching { loader.applySettings(loaded, storedSettings(entry.id)) }
        }
        SourceSetup(
            settings = sources.flatMap { loader.settingDefinitions(it) }.distinctBy { it.id },
            accountSpec = accountSourceOf(sources)?.let { loader.accountSpec(it) },
        )
    }

    fun clearOrigins() = origins.clear()

    /**
     * Applies a valid token before source work. An account source without a token is skipped
     * with a visible reason; an extension with no account, or one whose account spec returns
     * null, is left to the source.
     */
    private suspend fun prepareAccount(entry: ExtensionCatalogEntry, sources: List<LoadedRelaySource>): AccountGate {
        val account = accountSourceOf(sources)?.account ?: return AccountGate.Ready
        val source = sources.firstOrNull { it.account === account } ?: return AccountGate.Ready
        val spec = try {
            loader.accountSpec(source)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            return AccountGate.Unavailable(
                "${entry.name} sign-in could not be checked: ${error.message ?: "the source did not respond."}",
            )
        }
        if (spec == null) {
            runCatching { loader.applyAccessToken(account, null, 0L) }
            return AccountGate.Ready
        }
        val hadTokens = runCatching { accounts.hasTokens(entry.id, spec) }.getOrDefault(false)
        val token = try {
            accounts.accessToken(entry.id, spec)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            return AccountGate.Unavailable(
                "${spec.providerName} sign-in could not be refreshed: ${error.message ?: "try again."}",
            )
        }
        if (token == null) {
            runCatching { loader.applyAccessToken(account, null, 0L) }
            val message = if (hadTokens) {
                "${spec.providerName} sign-in has expired. Sign in again to search ${entry.name}."
            } else {
                "Sign in to ${spec.providerName} to search ${entry.name}."
            }
            return AccountGate.Unavailable(message)
        }
        return try {
            loader.applyAccessToken(account, token.accessToken, token.expiresAtEpochMs)
            AccountGate.Ready
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            AccountGate.Unavailable("${spec.providerName} sign-in could not be applied: ${error.message ?: "try again."}")
        }
    }

    private fun accountSourceOf(sources: List<LoadedRelaySource>): LoadedRelaySource? =
        sources.firstOrNull { it.account != null }

    /**
     * The loaded source that produced this track. Falls back to reloading the owning extension
     * when the origin is not in memory, which happens for anything persisted across a restart
     * (playlist entries, restored queues). `sourceId` is `extension:<extensionId>:<inSourceId>`.
     */
    private suspend fun sourceFor(
        track: Track,
        entries: List<Pair<InstalledExtension, ExtensionCatalogEntry>>,
    ): LoadedRelaySource {
        origins[track.key]?.takeIf { it.account == null }?.let { return it }
        val parts = track.sourceId.split(':', limit = 3)
        require(parts.size == 3 && parts[0] == "extension") { "This track's source is not an extension." }
        val (_, extensionId, inSourceId) = parts
        val entry = entries.firstOrNull { it.second.id == extensionId }?.second
            ?: error("Install and enable the $extensionId extension to play this track.")
        val loadedSources = loader.load(entry).getOrThrow()
            .onEach { loaded -> runCatching { loader.applySettings(loaded, storedSettings(entry.id)) } }
        val accountSource = accountSourceOf(loadedSources)
        accountSource?.account?.let { account ->
            val spec = runCatching { loader.accountSpec(accountSource) }.getOrNull()
            if (spec != null) {
                val token = accounts.accessToken(entry.id, spec)
                    ?: error("Sign in to ${spec.providerName} to use this source again.")
                loader.applyAccessToken(account, token.accessToken, token.expiresAtEpochMs)
            } else {
                runCatching { loader.applyAccessToken(account, null, 0L) }
            }
        }
        val source = loadedSources.firstOrNull { it.source.getId() == inSourceId }
            ?: error("The $extensionId extension no longer offers this source.")
        origins[track.key] = source
        return source
    }

    /**
     * Resolves the stream URL (when the search result carried none), missing artwork, and the
     * source's media headers. Fails with a user-readable message when the source is gone.
     */
    suspend fun preparePlayback(
        track: Track,
        entries: List<Pair<InstalledExtension, ExtensionCatalogEntry>> = emptyList(),
    ): Result<Track> = runCatching {
        if (track.playbackUri.isNotBlank() && origins[track.key] == null) return@runCatching track
        val source = sourceFor(track, entries)
        loader.applyQuality(source, audioQuality())
        val streamUrl = track.playbackUri.ifBlank {
            loader.resolveStreamUrl(source, track.sourceTrackId(source))
                ?: error("The source could not resolve a stream for this track.")
        }
        registerMediaHeaders(source, streamUrl)
        track.copy(playbackUri = streamUrl, artworkUri = coverUrl(source, track))
    }

    private suspend fun coverUrl(source: LoadedRelaySource, track: Track): String? = track.artworkUri
        ?: runCatching { loader.resolveArtworkUrl(source, track.sourceTrackId(source)) }.getOrNull()

    class ResolvedDownload(val url: String, val headers: Map<String, String>)

    /** Where the source keeps the song's cover, or null when it has none. */
    suspend fun prepareCover(
        track: Track,
        entries: List<Pair<InstalledExtension, ExtensionCatalogEntry>>,
    ): ResolvedDownload? = runCatching {
        val source = sourceFor(track, entries)
        coverUrl(source, track)?.let { ResolvedDownload(it, loader.mediaRequestHeaders(source)) }
    }.getOrElse { error -> if (error is CancellationException) throw error else null }

    /** Looks a known song up by title again. Only the same song ID counts, never a similar song. */
    suspend fun findAgain(
        track: Track,
        entries: List<Pair<InstalledExtension, ExtensionCatalogEntry>>,
    ): Track? = runCatching {
        val source = sourceFor(track, entries)
        listOf(SourceSearchField.TITLE, SourceSearchField.ALL).firstNotNullOfOrNull { field ->
            loader.search(source, field.toSourceQuery(track.title), page = 1).tracks.firstOrNull { it.key == track.key }
        }
    }.getOrElse { error -> if (error is CancellationException) throw error else null }

    suspend fun prepareDownload(
        track: Track,
        entries: List<Pair<InstalledExtension, ExtensionCatalogEntry>> = emptyList(),
    ): Result<ResolvedDownload> = runCatching {
        val source = sourceFor(track, entries)
        loader.applyQuality(source, audioQuality())
        val trackId = track.sourceTrackId(source)
        val url = runCatching { loader.resolveDownloadUrl(source, trackId) }.getOrNull()
            ?: loader.resolveStreamUrl(source, trackId)
            ?: track.playbackUri.takeUnless { it.isBlank() || it.startsWith("$EXTENSION_STREAM_SCHEME://") }
            ?: error("The source could not resolve a download for this track.")
        ResolvedDownload(url, registerMediaHeaders(source, url))
    }

    private suspend fun registerMediaHeaders(source: LoadedRelaySource, url: String): Map<String, String> {
        val headers = runCatching { loader.mediaRequestHeaders(source) }.getOrDefault(emptyMap())
        ExtensionMediaHeaders.register(url, headers)
        return headers
    }

    private val Track.key: String
        get() = "$sourceId:$id"

    /** Track IDs are prefixed with the in-extension source ID during mapping; sources see their own ID. */
    private fun Track.sourceTrackId(source: LoadedRelaySource): String =
        id.removePrefix("${source.source.getId()}:")
}

internal data class SourceSetup(
    val settings: List<SourceSettingDefinition>,
    val accountSpec: RelaySourceAccountSpec?,
)

/** One source that could not answer. Only a contract violation is grounds for disabling it. */
internal data class SourceQueryFailure(
    val installed: InstalledExtension,
    val extensionName: String,
    val error: Throwable,
    val contractViolation: Boolean,
)

internal data class SourceQueryOutcome(
    val results: List<ExtensionSourceResults>,
    val failures: List<SourceQueryFailure>,
)

/**
 * User-facing text for a query with failures. Contract violations are shown as a disable,
 * everything else (timeout, network, sign-in required) leaves the source enabled.
 */
internal fun sourceSearchMessage(failures: List<SourceQueryFailure>, resultCount: Int): String? {
    val lines = failures.map { failure ->
        val reason = failure.error.message?.trim()?.take(240)?.ifBlank { null } ?: "the source did not respond."
        if (failure.contractViolation) "${failure.extensionName} was disabled: $reason"
        else "${failure.extensionName}: $reason"
    }
    return when {
        lines.isNotEmpty() -> lines.joinToString("\n")
        resultCount == 0 -> "No source results found."
        else -> null
    }
}

private sealed interface AccountGate {
    data object Ready : AccountGate
    data class Unavailable(val message: String) : AccountGate
}
