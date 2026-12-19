package dev.relay.music.extension

import dev.relay.music.source.api.RelaySourceAccountSpec

/** Validates extension-supplied OAuth metadata before the host puts any of it in a URL or UI. */
internal fun RelaySourceAccountSpec.validationError(): String? {
    val provider = providerName
    val authorization = authorizationUrl
    val token = tokenUrl
    val client = clientId
    val scope = scopes ?: ""
    return when {
        provider.isNullOrBlank() || provider.length > 64 || provider != provider.trim() ||
            provider.any { it.isControl() } -> "Account provider name is invalid."
        authorization == null || !authorization.isSecureExternalUrl() || authorization.contains('#') ->
            "Account authorization URL must use HTTPS."
        token == null || !token.isSecureExternalUrl() || token.contains('#') ->
            "Account token URL must use HTTPS."
        client.isNullOrBlank() || client.length > 512 ||
            client.any { it.isWhitespace() || it.isControl() } -> "Account client ID is invalid."
        scope.length > 1_024 || scope.any { it.isControl() } -> "Account scopes are invalid."
        else -> null
    }
}

private fun Char.isControl(): Boolean = code < 0x20 || code in 0x7F..0x9F
