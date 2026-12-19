package dev.relay.music.extension

import dev.relay.music.source.api.RelaySourceAccountSpec
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal sealed interface OAuthTokenExchange {
    data class Success(val tokens: OAuthTokenResult) : OAuthTokenExchange
    data class Failure(val message: String, val invalidGrant: Boolean = false) : OAuthTokenExchange
}

/** The only place account tokens cross the network. No token is ever printed or logged here. */
internal class ExtensionOAuthClient(
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) {
    suspend fun exchangeCode(spec: RelaySourceAccountSpec, code: String, codeVerifier: String): OAuthTokenExchange =
        tokenRequest(
            spec = spec,
            form = listOf(
                "grant_type" to "authorization_code",
                "code" to code,
                "redirect_uri" to dev.relay.music.source.api.RelaySourceApi.OAUTH_REDIRECT_URI,
                "client_id" to spec.clientId,
                "code_verifier" to codeVerifier,
                "scope" to spec.scopes,
            ),
            previousRefreshToken = null,
        )

    suspend fun refresh(spec: RelaySourceAccountSpec, refreshToken: String): OAuthTokenExchange =
        tokenRequest(
            spec = spec,
            form = listOf(
                "grant_type" to "refresh_token",
                "refresh_token" to refreshToken,
                "client_id" to spec.clientId,
                "scope" to spec.scopes,
            ),
            previousRefreshToken = refreshToken,
        )

    private suspend fun tokenRequest(
        spec: RelaySourceAccountSpec,
        form: List<Pair<String, String>>,
        previousRefreshToken: String?,
    ): OAuthTokenExchange = withContext(Dispatchers.IO) {
        val connection = try {
            (URL(spec.tokenUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = REQUEST_TIMEOUT_MS
                readTimeout = REQUEST_TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("User-Agent", "Relay")
            }
        } catch (error: Exception) {
            return@withContext OAuthTokenExchange.Failure("Could not reach the sign-in service.")
        }
        try {
            val body = form.joinToString("&") { (name, value) ->
                "${encode(name)}=${encode(value)}"
            }
            connection.outputStream.use { output -> output.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.use { readBounded(it, MAX_RESPONSE_BYTES) }.orEmpty()
            if (status !in 200..299) {
                val code = ExtensionOAuth.errorCode(raw)
                return@withContext OAuthTokenExchange.Failure(
                    message = if (code != null) "Sign-in failed ($code)." else "Sign-in failed (HTTP $status).",
                    invalidGrant = code == "invalid_grant" || code == "access_denied",
                )
            }
            val tokens = ExtensionOAuth.parseTokenResponse(raw, nowEpochMs(), previousRefreshToken)
            if (tokens != null) {
                OAuthTokenExchange.Success(tokens)
            } else {
                OAuthTokenExchange.Failure("The sign-in service returned an invalid token response.")
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            OAuthTokenExchange.Failure("Could not reach the sign-in service.")
        } finally {
            connection.disconnect()
        }
    }

    private fun readBounded(stream: InputStream, limit: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4_096)
        stream.use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                check(output.size() + count <= limit) { "Sign-in response is too large." }
                output.write(buffer, 0, count)
            }
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private companion object {
        const val REQUEST_TIMEOUT_MS = 10_000
        const val MAX_RESPONSE_BYTES = 64 * 1024
    }
}
