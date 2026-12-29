package dev.relay.music.online

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** What Relay goes online with. The platform's own engine does the work: it is the one in that target's dependencies. */
internal fun onlineClient(): HttpClient = HttpClient {
    install(HttpTimeout) {
        connectTimeoutMillis = TIMEOUT_MS
        requestTimeoutMillis = TIMEOUT_MS
        socketTimeoutMillis = TIMEOUT_MS
    }
    install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    defaultRequest { header(HttpHeaders.UserAgent, "Relay/0.1 (personal music player)") }
}

/** Keeps a failure as a result. A cancelled job still ends. */
internal suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    Result.failure(error)
}

internal fun JsonObject.text(name: String): String? = (get(name) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private const val TIMEOUT_MS = 15_000L
