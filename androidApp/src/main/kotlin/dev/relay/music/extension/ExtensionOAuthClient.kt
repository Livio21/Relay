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

internal sealed interface DeviceAuthorizationStart {
    data class Success(val authorization: DeviceAuthorization) : DeviceAuthorizationStart
    data class Failure(val message: String) : DeviceAuthorizationStart
}

internal sealed interface DeviceTokenPoll {
    data class Success(val tokens: OAuthTokenResult) : DeviceTokenPoll
    data object Pending : DeviceTokenPoll
    data object SlowDown : DeviceTokenPoll
    data class Failure(val message: String, val retryable: Boolean = false) : DeviceTokenPoll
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

    suspend fun refresh(spec: RelaySourceAccountSpec, refreshToken: String): OAuthTokenExchange {
        val form = mutableListOf(
            "grant_type" to "refresh_token",
            "refresh_token" to refreshToken,
            "client_id" to spec.refreshClientId.ifBlank { spec.clientId },
            "scope" to spec.scopes,
        )
        val secret = spec.refreshClientSecret.ifBlank {
            if (spec.isDeviceCode) spec.clientSecret else ""
        }
        if (secret.isNotBlank()) form += "client_secret" to secret
        return tokenRequest(spec = spec, form = form, previousRefreshToken = refreshToken)
    }

    suspend fun startDeviceAuthorization(spec: RelaySourceAccountSpec): DeviceAuthorizationStart =
        withContext(Dispatchers.IO) {
            val response = postForm(
                spec.authorizationUrl,
                listOf("client_id" to spec.clientId, "scope" to spec.scopes),
            ) ?: return@withContext DeviceAuthorizationStart.Failure("Could not reach the sign-in service.")
            if (response.first !in 200..299) {
                val code = ExtensionOAuth.errorCode(response.second)
                return@withContext DeviceAuthorizationStart.Failure(
                    if (code != null) "Could not start sign-in ($code)." else "Could not start sign-in (HTTP ${response.first}).",
                )
            }
            val authorization = parseDeviceAuthorization(response.second)
                ?: return@withContext DeviceAuthorizationStart.Failure("The sign-in service returned an invalid device authorization.")
            DeviceAuthorizationStart.Success(authorization)
        }

    /** Polls the token endpoint for a device authorization. Pending/slow-down are not failures. */
    suspend fun pollDeviceAuthorization(
        spec: RelaySourceAccountSpec,
        deviceCode: String,
    ): DeviceTokenPoll = withContext(Dispatchers.IO) {
        val form = mutableListOf(
            "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
            "device_code" to deviceCode,
            "client_id" to spec.clientId,
            "scope" to spec.scopes,
        )
        if (spec.clientSecret.isNotEmpty()) form += "client_secret" to spec.clientSecret
        val response = postForm(spec.tokenUrl, form)
            ?: return@withContext DeviceTokenPoll.Failure("Could not reach the sign-in service.", retryable = true)
        val (status, raw) = response
        if (status in 200..299) {
            val tokens = ExtensionOAuth.parseTokenResponse(raw, nowEpochMs())
                ?: return@withContext DeviceTokenPoll.Failure("The sign-in service returned an invalid token response.")
            return@withContext DeviceTokenPoll.Success(tokens)
        }
        val code = ExtensionOAuth.errorCode(raw)
        return@withContext when (code) {
            "authorization_pending" -> DeviceTokenPoll.Pending
            "slow_down" -> DeviceTokenPoll.SlowDown
            "access_denied" -> DeviceTokenPoll.Failure("${spec.providerName} sign-in was cancelled.")
            "expired_token" -> DeviceTokenPoll.Failure("${spec.providerName} sign-in expired. Try again.")
            "invalid_grant" -> DeviceTokenPoll.Failure("${spec.providerName} sign-in expired. Try again.", retryable = false)
            null -> DeviceTokenPoll.Failure(
                "Could not reach the sign-in service.",
                retryable = status >= 500 || status == 429,
            )
            else -> DeviceTokenPoll.Failure("${spec.providerName} sign-in failed ($code).")
        }
    }

    /** Bounded form POST used by the device flow; null means an I/O failure before a response. */
    private fun postForm(url: String, form: List<Pair<String, String>>): Pair<Int, String>? {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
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
            return null
        }
        return try {
            val body = form.joinToString("&") { (name, value) -> "${encode(name)}=${encode(value)}" }
            connection.outputStream.use { output -> output.write(body.toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.use { readBounded(it, MAX_RESPONSE_BYTES) }.orEmpty()
            status to raw
        } catch (error: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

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
