package dev.relay.music.metadata

import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.ktor3.KtorNetworkFetcherFactory
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.UserAgent
import io.ktor.http.contentLength

/**
 * Lets every picture on screen have an online address, as the covers of songs that a source found do.
 * They stay on the phone until there are [KEPT_BYTES] of them, then the ones not seen for longest go.
 * A song that is played or downloaded gets its cover from [ArtworkCache], which keeps it with the library.
 */
fun loadCoversOnline(context: Context) = SingletonImageLoader.setSafe {
    ImageLoader.Builder(context.applicationContext)
        .components { add(KtorNetworkFetcherFactory(httpClient = ::coverClient)) }
        .diskCache { DiskCache.Builder().directory(context.applicationContext.cacheDir.resolve("covers")).maxSizeBytes(KEPT_BYTES).build() }
        .build()
}

private fun coverClient() = HttpClient(Android) {
    engine {
        connectTimeout = TIMEOUT_MS
        socketTimeout = TIMEOUT_MS
    }
    install(UserAgent) { agent = ArtworkCache.USER_AGENT }
    HttpResponseValidator {
        validateResponse { response -> require((response.contentLength() ?: 0L) <= ArtworkCache.MAX_BYTES) { "Cover is too large." } }
    }
}

private const val KEPT_BYTES = 100L * 1024 * 1024
private const val TIMEOUT_MS = 15_000
