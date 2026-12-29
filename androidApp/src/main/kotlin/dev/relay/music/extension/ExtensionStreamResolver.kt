package dev.relay.music.extension

import android.content.Context
import android.os.SystemClock
import dev.relay.music.library.UserLibraryStore
import kotlinx.coroutines.flow.first

/**
 * Turns a `relay-extension://` placeholder into a live stream URL plus the source's media
 * headers, immediately before playback. The playback service owns no activity state, so this
 * reads installed extensions from the database and reuses the catalog row verified at install.
 * Resolved URLs are short-lived and never persisted.
 */
object ExtensionStreamResolver {
    class Resolved(val url: String, val headers: Map<String, String>)

    private val addresses = StreamAddresses { SystemClock.elapsedRealtime() }

    suspend fun resolve(context: Context, placeholderUri: String): Resolved {
        addresses[placeholderUri]?.let { return it }
        val ref = parseExtensionStreamUri(placeholderUri) ?: error("Track reference is invalid.")
        val dao = UserLibraryStore.database(context).userLibraryDao()
        // A downloaded copy always wins, so an offline track never re-streams.
        dao.offlineDownload(ref.trackSourceId, ref.hostTrackId)?.let { download ->
            return Resolved(download.documentUri, emptyMap())
        }
        val settings = dao.settings().first()?.asSettings()
            ?: error("Relay settings are unavailable.")
        val installed = settings.installedExtensions.firstOrNull {
            it.extensionId == ref.extensionId && it.enabled && it.kind == ExtensionKind.SOURCE
        } ?: error("Install and enable the ${ref.extensionId} extension to play this track.")
        val legacyCatalog = if (installed.catalogSnapshot == null) {
            settings.trustedRepositories.firstOrNull { it.id == installed.repositoryId }
                ?.let { RepositoryCatalogClient(context).cachedCatalog(it) }
        } else {
            null
        }
        val entry = installed.resolvedCatalogEntry(legacyCatalog?.extensions.orEmpty())
            ?: error("Trusted install details for ${ref.extensionId} are unavailable. Refresh its repository or reinstall the extension.")

        val loader = AndroidExtensionLoader(context)
        val loadedSources = loader.load(entry).getOrThrow()
            .onEach { loaded ->
                runCatching { loader.applySettings(loaded, settings.sourceSettings[entry.id].orEmpty()) }
                runCatching { loader.applyQuality(loaded, settings.audioQuality) }
            }
        val accountSource = loadedSources.firstOrNull { it.account != null }
        accountSource?.account?.let { account ->
            val spec = runCatching { loader.accountSpec(accountSource) }.getOrNull()
            if (spec != null) {
                val token = ExtensionAccountManager(context).accessToken(entry.id, spec)
                    ?: error("Sign in to ${spec.providerName} to play this track.")
                loader.applyAccessToken(account, token.accessToken, token.expiresAtEpochMs)
            } else {
                runCatching { loader.applyAccessToken(account, null, 0L) }
            }
        }
        val source = loadedSources.firstOrNull { it.source.getId() == ref.sourceId }
            ?: error("The ${ref.extensionId} extension no longer offers this source.")

        val url = loader.resolveStreamUrl(source, ref.trackId)
            ?: error("The source could not resolve a stream for this track.")
        val headers = runCatching { loader.mediaRequestHeaders(source) }.getOrDefault(emptyMap())
        ExtensionMediaHeaders.register(url, headers)
        return Resolved(url, headers).also { addresses[placeholderUri] = it }
    }

    /** Drops an address that didn't play. True when it was old enough that a new one may well work. */
    fun forget(placeholderUri: String?): Boolean = placeholderUri != null && addresses.forget(placeholderUri)

    /** Dropped when an extension is disabled, updated, or uninstalled so stale URLs are not reused. */
    fun clearCache() = addresses.clear()
}

/** The addresses of streamed songs. Sources let them expire, so none is used for long. */
internal class StreamAddresses(private val nowMs: () -> Long) {
    private class Kept(val address: ExtensionStreamResolver.Resolved, val sinceMs: Long)

    private val kept = LinkedHashMap<String, Kept>()

    @Synchronized
    operator fun get(song: String): ExtensionStreamResolver.Resolved? =
        kept[song]?.takeIf { nowMs() - it.sinceMs < USED_FOR_MS }?.address

    @Synchronized
    operator fun set(song: String, address: ExtensionStreamResolver.Resolved) {
        kept.remove(song)
        kept[song] = Kept(address, nowMs())
        while (kept.size > MOST_KEPT) kept.remove(kept.keys.first())
    }

    @Synchronized
    fun forget(song: String): Boolean = kept.remove(song)?.let { nowMs() - it.sinceMs >= NEW_FOR_MS } == true

    @Synchronized
    fun clear() = kept.clear()

    private companion object {
        const val MOST_KEPT = 32
        const val USED_FOR_MS = 20 * 60_000L
        const val NEW_FOR_MS = 60_000L
    }
}
