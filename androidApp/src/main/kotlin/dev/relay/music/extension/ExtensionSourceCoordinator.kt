package dev.relay.music.extension

import android.os.SystemClock
import dev.relay.music.model.Track
import dev.relay.music.settings.AudioQuality
import dev.relay.music.source.api.RelaySourceAccountSpec
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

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
    private val origins: MutableMap<String, LoadedRelaySource> = ConcurrentHashMap()
    private val memory = SourceMemory<KeptAnswer>(SystemClock::elapsedRealtime)

    /**
     * Asks every entry side by side and hands each one's answer to [onAnswer] as it comes, so a
     * slow source holds nothing up. For a further page, [shown] says where each source is. What a
     * source answered a moment ago is handed over again without asking it, and one that said it is
     * asked too often is left alone for a while.
     * Returns the sources that broke the contract, for the host to disable.
     */
    suspend fun query(
        entries: List<Pair<InstalledExtension, ExtensionCatalogEntry>>,
        request: SourceBrowseRequest,
        shown: List<ExtensionSourceResults> = emptyList(),
        onAnswer: (SourceAnswer, List<ExtensionSourceResults>) -> Unit,
    ): List<SourceQueryFailure> = coroutineScope {
        if (!request.appendsResults) origins.clear()
        val turns = Semaphore(SOURCES_AT_ONCE)
        entries.map { (installed, entry) ->
            async {
                val outcome = turns.withPermit { answerOf(installed, entry, request, shown) }
                onAnswer(outcome.answer(entry), outcome.results)
                outcome.failures.filter { it.contractViolation }
            }
        }.awaitAll().flatten()
    }

    private suspend fun answerOf(
        installed: InstalledExtension,
        entry: ExtensionCatalogEntry,
        request: SourceBrowseRequest,
        shown: List<ExtensionSourceResults>,
    ): SourceOutcome {
        val question = SourceQuestion(
            extensionId = entry.id,
            version = entry.version,
            // The same question, whether all sources were asked or this one alone.
            request = request.copy(query = request.query.trim(), extensionId = null),
            pages = if (request.appendsResults) shown.filter { it.extensionId == entry.id }.associate { it.sourceKey to it.page } else emptyMap(),
            settings = storedSettings(entry.id),
            quality = audioQuality(),
        )
        memory.answerTo(question)?.let { kept ->
            origins.putAll(kept.origins)
            return SourceOutcome(kept.results, emptyList())
        }
        memory.pauseLeft(entry.id)?.let { left ->
            val waiting = IllegalStateException(pauseMessage(entry.name, left))
            return SourceOutcome(emptyList(), listOf(SourceQueryFailure(installed, entry.name, waiting, contractViolation = false)))
        }
        val outcome = ask(installed, entry, request, shown)
        outcome.failures.mapNotNull { askedToWaitMs(it.error.message) }.maxOrNull()?.let { memory.pause(entry.id, it) }
        if (outcome.failures.isEmpty()) {
            val from = outcome.results.flatMap { it.tracks }.mapNotNull { track -> origins[track.key]?.let { track.key to it } }
            memory.keep(question, KeptAnswer(outcome.results, from.toMap()))
        }
        return outcome
    }

    private suspend fun ask(
        installed: InstalledExtension,
        entry: ExtensionCatalogEntry,
        request: SourceBrowseRequest,
        shown: List<ExtensionSourceResults>,
    ): SourceOutcome {
        val results = mutableListOf<ExtensionSourceResults>()
        val failures = mutableListOf<SourceQueryFailure>()
        fun failed(error: Throwable) {
            failures += SourceQueryFailure(installed, entry.name, error, error is ExtensionContractViolation)
        }
        val sources = loader.load(entry).getOrElse { error ->
            if (error is CancellationException) throw error
            failed(error)
            return SourceOutcome(results, failures)
        }
        sources.forEach { source ->
            runCatching { loader.applySettings(source, storedSettings(entry.id)) }
            runCatching { loader.applyQuality(source, audioQuality()) }
        }
        when (val gate = prepareAccount(entry, sources)) {
            AccountGate.Ready -> Unit
            is AccountGate.Unavailable -> {
                failed(IllegalStateException(gate.message))
                return SourceOutcome(results, failures, needsSignIn = gate.signIn)
            }
        }
        for (source in sources) {
            try {
                val page = if (request.appendsResults) {
                    val last = shown.firstOrNull { it.sourceKey == "${entry.id}:${source.sourceId}" }
                    if (last == null || !last.hasNextPage) continue
                    last.page + 1
                } else {
                    1
                }
                val listingId = request.listingId
                val result = if (listingId != null) loader.browse(source, listingId, page) else find(source, request, page)
                result.tracks.forEach { track -> if (source.account == null) origins[track.key] = source }
                // Categories are for looking around. They are a bonus: when they fail, the
                // songs the source already returned still count.
                val listings = if (page == 1 && request.query.isBlank()) {
                    try {
                        loader.listings(source)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Throwable) {
                        failed(error)
                        emptyList()
                    }
                } else {
                    emptyList()
                }
                results += result.copy(listings = listings)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                failed(error)
                break
            }
        }
        return SourceOutcome(results, failures)
    }

    /** Searches as typed and, when that finds nothing, in the other ways worth trying. */
    private suspend fun find(source: LoadedRelaySource, request: SourceBrowseRequest, page: Int): ExtensionSourceResults {
        val attempts = sourceAttempts(request.query, request.field)
        val asTyped = loader.search(source, attempts.first().query, attempts.first().field, page)
        if (page > 1 || asTyped.tracks.isNotEmpty()) return asTyped
        attempts.drop(1).forEach { attempt ->
            val found = loader.search(source, attempt.query, attempt.field, page)
            val fitting = if (attempt.filtered) found.tracks.filter { it.fits(request.query, request.field) } else found.tracks
            // Further pages are asked for as typed, which found nothing, so there are none.
            if (fitting.isNotEmpty()) return found.copy(tracks = fitting, hasNextPage = false)
        }
        return asTyped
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

    /** After signing in or out, when what this extension answered may no longer hold. */
    fun forget(extensionId: String) {
        origins.keys.removeAll { it.startsWith("extension:$extensionId:") }
        memory.forget(extensionId)
    }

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
            return AccountGate.Unavailable(message, signIn = true)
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
            loader.search(source, track.title, field, page = 1).tracks.firstOrNull { it.key == track.key }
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

/** An answer to give again, with the source of each song that needs no account. */
private class KeptAnswer(val results: List<ExtensionSourceResults>, val origins: Map<String, LoadedRelaySource>)

/** What one extension came back with. */
private class SourceOutcome(
    val results: List<ExtensionSourceResults>,
    val failures: List<SourceQueryFailure>,
    val needsSignIn: Boolean = false,
) {
    fun answer(entry: ExtensionCatalogEntry) = SourceAnswer(
        extensionId = entry.id,
        name = entry.name,
        state = when {
            needsSignIn -> SourceState.SIGN_IN
            failures.any { it.contractViolation } || (failures.isNotEmpty() && results.isEmpty()) -> SourceState.FAILED
            else -> SourceState.DONE
        },
        message = failures.takeIf { it.isNotEmpty() }?.joinToString("\n", transform = ::sourceFailureMessage),
    )
}

/**
 * User-facing text for a source that couldn't answer. Contract violations are shown as a disable,
 * everything else (timeout, network, sign-in required) leaves the source enabled.
 */
internal fun sourceFailureMessage(failure: SourceQueryFailure): String {
    val reason = failure.error.message?.trim()?.take(240)?.ifBlank { null } ?: "The source did not respond."
    return if (failure.contractViolation) "It was switched off: $reason" else reason
}

/** Enough to be quick, few enough to go easy on the phone and its connection. */
private const val SOURCES_AT_ONCE = 4

private sealed interface AccountGate {
    data object Ready : AccountGate
    data class Unavailable(val message: String, val signIn: Boolean = false) : AccountGate
}
