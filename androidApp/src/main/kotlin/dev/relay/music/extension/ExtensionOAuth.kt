package dev.relay.music.extension

import dev.relay.music.source.api.RelaySourceAccountSpec
import dev.relay.music.source.api.RelaySourceApi
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import org.json.JSONObject

internal data class OAuthTokenResult(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtEpochMs: Long,
    val scope: String?,
)

/** Pure OAuth/PKCE helpers. The security-sensitive parts are unit tested without Android. */
internal object ExtensionOAuth {
    private const val B64_URL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private const val DEFAULT_EXPIRES_IN_SECONDS = 3_600L
    private const val MAX_EXPIRES_IN_SECONDS = 30L * 24 * 60 * 60

    fun newCodeVerifier(random: SecureRandom = SecureRandom()): String =
        base64UrlNoPadding(ByteArray(64).also(random::nextBytes))

    fun newState(random: SecureRandom = SecureRandom()): String =
        base64UrlNoPadding(ByteArray(32).also(random::nextBytes))

    fun codeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64UrlNoPadding(digest)
    }

    fun authorizationUrl(
        spec: RelaySourceAccountSpec,
        state: String,
        codeChallenge: String,
    ): String {
        val parameters = listOf(
            "response_type" to "code",
            "client_id" to spec.clientId,
            "redirect_uri" to RelaySourceApi.OAUTH_REDIRECT_URI,
            "scope" to spec.scopes,
            "state" to state,
            "code_challenge" to codeChallenge,
            "code_challenge_method" to "S256",
        ).filter { (_, value) -> value.isNotEmpty() }
        val separator = if (spec.authorizationUrl.contains('?')) '&' else '?'
        return spec.authorizationUrl + separator + parameters.joinToString("&") { (name, value) ->
            "${encode(name)}=${encode(value)}"
        }
    }

    /**
     * Parses a standard OAuth token response. Returns null for a malformed or unbounded response.
     * A refresh response may omit refresh_token; the previous one is retained in that case.
     */
    fun parseTokenResponse(
        raw: String,
        nowEpochMs: Long,
        previousRefreshToken: String? = null,
    ): OAuthTokenResult? {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val accessToken = json.optString("access_token")
        if (accessToken.isBlank() || accessToken.length > 8_192) return null
        val refreshToken = json.optString("refresh_token")
            .takeIf { it.isNotBlank() && it.length <= 8_192 }
            ?: previousRefreshToken
        val expires = json.optLong("expires_in", DEFAULT_EXPIRES_IN_SECONDS)
            .takeIf { it in 1..MAX_EXPIRES_IN_SECONDS }
            ?: DEFAULT_EXPIRES_IN_SECONDS
        if (nowEpochMs <= 0L) return null
        return OAuthTokenResult(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtEpochMs = nowEpochMs + expires * 1_000L,
            scope = json.optString("scope").takeIf { it.isNotBlank() && it.length <= 1_024 },
        )
    }

/** Short, display-safe OAuth error code, with no arbitrary provider text. */
    fun errorCode(raw: String): String? = runCatching {
        JSONObject(raw).optString("error").takeIf { it.matches(Regex("[A-Za-z0-9_.-]{1,64}")) }
    }.getOrNull()

    fun base64UrlNoPadding(input: ByteArray): String {
        val out = StringBuilder((input.size + 2) / 3 * 4)
        var i = 0
        while (i + 2 < input.size) {
            val value = ((input[i].toInt() and 0xFF) shl 16) or
                ((input[i + 1].toInt() and 0xFF) shl 8) or
                (input[i + 2].toInt() and 0xFF)
            out.append(B64_URL[(value ushr 18) and 63])
            out.append(B64_URL[(value ushr 12) and 63])
            out.append(B64_URL[(value ushr 6) and 63])
            out.append(B64_URL[value and 63])
            i += 3
        }
        when (input.size - i) {
            1 -> {
                val value = (input[i].toInt() and 0xFF) shl 16
                out.append(B64_URL[(value ushr 18) and 63])
                out.append(B64_URL[(value ushr 12) and 63])
            }
            2 -> {
                val value = ((input[i].toInt() and 0xFF) shl 16) or
                    ((input[i + 1].toInt() and 0xFF) shl 8)
                out.append(B64_URL[(value ushr 18) and 63])
                out.append(B64_URL[(value ushr 12) and 63])
                out.append(B64_URL[(value ushr 6) and 63])
            }
        }
        return out.toString()
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}

/** Validated response from a provider's device-authorization endpoint. */
internal data class DeviceAuthorization(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val intervalSeconds: Int,
    val expiresInSeconds: Int,
)

/**
 * Parses a Tidal-compatible device authorization response. Tidal returns camelCase member names
 * (the Tidal Auth SDK models them that way); RFC 8628 snake_case is accepted as well. The
 * verification URL is only accepted when it is a bounded HTTPS URL.
 */
internal fun parseDeviceAuthorization(raw: String): DeviceAuthorization? {
    if (raw.length > 64 * 1024) return null
    val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    fun text(vararg names: String): String? = names.firstNotNullOfOrNull { name ->
        json.optString(name).takeIf { it.isNotBlank() }
    }
    val deviceCode = text("deviceCode", "device_code")?.takeIf { it.length <= 4_096 } ?: return null
    val userCode = text("userCode", "user_code")?.takeIf { it.length <= 128 } ?: return null
    val complete = text("verificationUriComplete", "verification_uri_complete")
    val plain = text("verificationUri", "verification_uri")
    val verificationUrl = listOfNotNull(complete, plain)
        .mapNotNull(::normalizeDeviceVerificationUrl)
        .firstOrNull() ?: return null
    val interval = (json.optInt("interval", 5)).takeIf { it in 1..120 } ?: return null
    val expiresIn = (json.optInt("expiresIn", json.optInt("expires_in", 0))).takeIf { it in 1..3_600 } ?: return null
    return DeviceAuthorization(
        deviceCode = deviceCode,
        userCode = userCode,
        verificationUrl = verificationUrl,
        intervalSeconds = interval,
        expiresInSeconds = expiresIn,
    )
}

private fun normalizeDeviceVerificationUrl(raw: String): String? {
    val trimmed = raw.trim()
    val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
    if (!candidate.startsWith("https://")) return null
    return candidate.takeIf { it.isSecureExternalUrl() }
}
