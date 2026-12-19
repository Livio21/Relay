package dev.relay.music.extension

import android.content.Context
import android.net.Uri
import dev.relay.music.source.api.RelaySourceAccountSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal data class DeviceSignInPrompt(
    val extensionId: String,
    val providerName: String,
    val verificationUrl: String,
    val userCode: String,
    val expiresAtEpochMs: Long,
)

internal sealed interface AccountSignInOutcome {
    data class Success(val extensionId: String, val providerName: String) : AccountSignInOutcome
    data class Failure(
        val message: String,
        val extensionId: String? = null,
        val providerName: String? = null,
    ) : AccountSignInOutcome
}

/**
 * Owns extension browser-account state outside the Compose state holders: the encrypted store,
 * OAuth token exchange/refresh, pending sign-ins, and sign-out cleanup.
 */
internal class ExtensionAccountManager(
    context: Context,
    private val oauth: ExtensionOAuthClient = ExtensionOAuthClient(),
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) {
    private val store = ExtensionAccountStore(context.applicationContext)

    suspend fun hasTokens(extensionId: String, spec: RelaySourceAccountSpec): Boolean = withContext(Dispatchers.IO) {
        store.tokens(extensionId, spec.clientId) != null
    }

    /**
     * Returns a usable access token, refreshing it when it is about to expire. A refresh error
     * caused by a revoked/expired grant clears the stored session; transient network errors keep it.
     */
    suspend fun accessToken(extensionId: String, spec: RelaySourceAccountSpec): OAuthTokenResult? = withContext(Dispatchers.IO) {
        val stored = store.tokens(extensionId, spec.clientId) ?: return@withContext null
        if (stored.expiresAtEpochMs - nowEpochMs() > REFRESH_WINDOW_MS) {
            return@withContext stored.asTokenResult()
        }
        val refreshToken = stored.refreshToken ?: run {
            store.clearForExtension(extensionId)
            return@withContext null
        }
        when (val refreshed = oauth.refresh(spec, refreshToken)) {
            is OAuthTokenExchange.Success -> {
                val tokens = StoredAccountTokens(
                    accessToken = refreshed.tokens.accessToken,
                    refreshToken = refreshed.tokens.refreshToken,
                    expiresAtEpochMs = refreshed.tokens.expiresAtEpochMs,
                    clientId = spec.clientId,
                    scope = refreshed.tokens.scope ?: stored.scope,
                )
                runCatching { store.saveTokens(extensionId, tokens) }
                tokens.asTokenResult()
            }
            is OAuthTokenExchange.Failure -> {
                if (refreshed.invalidGrant) store.clearForExtension(extensionId)
                null
            }
        }
    }

    suspend fun beginSignIn(extensionId: String, spec: RelaySourceAccountSpec): Result<String> =
        withContext(Dispatchers.IO) {
            spec.validationError()?.let { return@withContext Result.failure(IllegalArgumentException(it)) }
            try {
                val verifier = ExtensionOAuth.newCodeVerifier()
                val state = ExtensionOAuth.newState()
                val url = ExtensionOAuth.authorizationUrl(spec, state, ExtensionOAuth.codeChallenge(verifier))
                store.savePending(
                    PendingAccountSignIn(
                        extensionId = extensionId,
                        state = state,
                        codeVerifier = verifier,
                        spec = spec,
                        createdAtEpochMs = nowEpochMs(),
                    ),
                )
                Result.success(url)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                Result.failure(error)
            }
        }

    /**
     * Starts an OAuth 2.0 device authorization. The path is intentionally separate from the browser
     * PKCE flow: no callback is expected, and the provider may require confidential client
     * credentials. Only the encrypted pending record contains the device code and client secret.
     */
    suspend fun beginDeviceSignIn(
        extensionId: String,
        spec: RelaySourceAccountSpec,
    ): Result<DeviceSignInPrompt> = withContext(Dispatchers.IO) {
        try {
            spec.validationError()?.let { return@withContext Result.failure(IllegalArgumentException(it)) }
            if (!spec.isDeviceCode) {
                return@withContext Result.failure(IllegalArgumentException("This account does not use device sign-in."))
            }
            when (val started = oauth.startDeviceAuthorization(spec)) {
                is DeviceAuthorizationStart.Failure -> Result.failure(IllegalStateException(started.message))
                is DeviceAuthorizationStart.Success -> {
                    val authorization = started.authorization
                    val createdAt = nowEpochMs()
                    val pending = PendingDeviceSignIn(
                        extensionId = extensionId,
                        spec = spec,
                        deviceCode = authorization.deviceCode,
                        userCode = authorization.userCode,
                        verificationUrl = authorization.verificationUrl,
                        intervalSeconds = authorization.intervalSeconds,
                        createdAtEpochMs = createdAt,
                        expiresAtEpochMs = createdAt + authorization.expiresInSeconds * 1_000L,
                    )
                    store.saveDevicePending(pending)
                    Result.success(
                        DeviceSignInPrompt(
                            extensionId = extensionId,
                            providerName = spec.providerName,
                            verificationUrl = pending.verificationUrl,
                            userCode = pending.userCode,
                            expiresAtEpochMs = pending.expiresAtEpochMs,
                        ),
                    )
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    /** Returns the live device sign-in, if one is waiting for approval. */
    suspend fun deviceSignInPrompt(extensionId: String): DeviceSignInPrompt? = withContext(Dispatchers.IO) {
        val pending = store.devicePendingFor(extensionId) ?: return@withContext null
        if (pending.isExpired(nowEpochMs())) {
            store.clearDevicePending()
            return@withContext null
        }
        DeviceSignInPrompt(
            extensionId = extensionId,
            providerName = pending.spec.providerName,
            verificationUrl = pending.verificationUrl,
            userCode = pending.userCode,
            expiresAtEpochMs = pending.expiresAtEpochMs,
        )
    }

    /**
     * Polls the provider until the pending device authorization is approved, denied or expires.
     * Cancellation (for example, leaving the Activity) deliberately leaves the encrypted pending
     * record in place so a later visit can resume polling.
     */
    suspend fun awaitDeviceSignIn(extensionId: String): AccountSignInOutcome = withContext(Dispatchers.IO) {
        val pending = store.devicePendingFor(extensionId)
            ?: return@withContext AccountSignInOutcome.Failure("That sign-in is no longer valid. Try again.")
        val provider = pending.spec.providerName
        if (pending.isExpired(nowEpochMs())) {
            store.clearDevicePending()
            return@withContext AccountSignInOutcome.Failure(
                "$provider sign-in expired. Try again.",
                extensionId,
                provider,
            )
        }
        var intervalSeconds = pending.intervalSeconds
        var transientFailures = 0
        while (nowEpochMs() < pending.expiresAtEpochMs) {
            delay(intervalSeconds * 1_000L)
            if (nowEpochMs() >= pending.expiresAtEpochMs) break
            when (val poll = oauth.pollDeviceAuthorization(pending.spec, pending.deviceCode)) {
                is DeviceTokenPoll.Success -> {
                    val tokens = StoredAccountTokens(
                        accessToken = poll.tokens.accessToken,
                        refreshToken = poll.tokens.refreshToken,
                        expiresAtEpochMs = poll.tokens.expiresAtEpochMs,
                        clientId = pending.spec.clientId,
                        scope = poll.tokens.scope,
                    )
                    store.clearDevicePending()
                    return@withContext runCatching { store.saveTokens(extensionId, tokens) }.fold(
                        onSuccess = { AccountSignInOutcome.Success(extensionId, provider) },
                        onFailure = {
                            AccountSignInOutcome.Failure(
                                "$provider sign-in could not be stored on this device.",
                                extensionId,
                                provider,
                            )
                        },
                    )
                }
                DeviceTokenPoll.Pending -> transientFailures = 0
                DeviceTokenPoll.SlowDown -> {
                    transientFailures = 0
                    intervalSeconds = (intervalSeconds + 5).coerceAtMost(120)
                }
                is DeviceTokenPoll.Failure -> {
                    if (!poll.retryable) {
                        store.clearDevicePending()
                        return@withContext AccountSignInOutcome.Failure(poll.message, extensionId, provider)
                    }
                    transientFailures += 1
                    if (transientFailures >= 3) {
                        store.clearDevicePending()
                        return@withContext AccountSignInOutcome.Failure(poll.message, extensionId, provider)
                    }
                }
            }
        }
        store.clearDevicePending()
        AccountSignInOutcome.Failure("$provider sign-in expired. Try again.", extensionId, provider)
    }

    suspend fun cancelDeviceSignIn(extensionId: String) = withContext(Dispatchers.IO) {
        if (store.devicePending()?.extensionId == extensionId) store.clearDevicePending()
    }

    suspend fun cancelSignIn(extensionId: String) = withContext(Dispatchers.IO) {
        if (store.pending()?.extensionId == extensionId) store.clearPending()
    }

    /**
     * Consumes a `relay://oauth/callback` intent. The PKCE verifier never leaves the encrypted
     * pending record, and a missing/mismatched state is never allowed to change an account.
     */
    suspend fun completeSignIn(
        uri: Uri,
        isInstalled: (String) -> Boolean,
    ): AccountSignInOutcome = withContext(Dispatchers.IO) {
        if (uri.scheme != "relay" || uri.host != "oauth" || uri.path != "/callback") {
            return@withContext AccountSignInOutcome.Failure("That sign-in link is not valid.")
        }
        val pending = store.pending()
            ?: return@withContext AccountSignInOutcome.Failure("That sign-in link is no longer valid. Try again.")
        val state = uri.getQueryParameter("state").orEmpty()
        if (state.isEmpty() || state != pending.state) {
            return@withContext AccountSignInOutcome.Failure("That sign-in link is no longer valid. Try again.")
        }
        val provider = pending.spec.providerName
        if (pending.isExpired(nowEpochMs())) {
            store.clearPending()
            return@withContext AccountSignInOutcome.Failure(
                "$provider sign-in expired. Try again.",
                pending.extensionId,
                provider,
            )
        }
        val callbackError = uri.getQueryParameter("error")
        if (!callbackError.isNullOrBlank()) {
            store.clearPending()
            val safeError = callbackError.takeIf { it.matches(Regex("[A-Za-z0-9_.-]{1,64}")) }
            val message = if (safeError == "access_denied") {
                "$provider sign-in was cancelled."
            } else if (safeError != null) {
                "$provider sign-in failed ($safeError)."
            } else {
                "$provider sign-in failed."
            }
            return@withContext AccountSignInOutcome.Failure(message, pending.extensionId, provider)
        }
        if (!isInstalled(pending.extensionId)) {
            store.clearPending()
            return@withContext AccountSignInOutcome.Failure(
                "The source was removed before sign-in finished.",
                pending.extensionId,
                provider,
            )
        }
        val code = uri.getQueryParameter("code")
        if (code.isNullOrBlank() || code.length > 4_096) {
            store.clearPending()
            return@withContext AccountSignInOutcome.Failure(
                "$provider sign-in returned no authorization code.",
                pending.extensionId,
                provider,
            )
        }
        store.clearPending()
        when (val exchanged = oauth.exchangeCode(pending.spec, code, pending.codeVerifier)) {
            is OAuthTokenExchange.Success -> {
                val tokens = StoredAccountTokens(
                    accessToken = exchanged.tokens.accessToken,
                    refreshToken = exchanged.tokens.refreshToken,
                    expiresAtEpochMs = exchanged.tokens.expiresAtEpochMs,
                    clientId = pending.spec.clientId,
                    scope = exchanged.tokens.scope,
                )
                runCatching { store.saveTokens(pending.extensionId, tokens) }.fold(
                    onSuccess = { AccountSignInOutcome.Success(pending.extensionId, provider) },
                    onFailure = {
                        AccountSignInOutcome.Failure(
                            "$provider sign-in could not be stored on this device.",
                            pending.extensionId,
                            provider,
                        )
                    },
                )
            }
            is OAuthTokenExchange.Failure -> AccountSignInOutcome.Failure(
                exchanged.message,
                pending.extensionId,
                provider,
            )
        }
    }

    suspend fun signOut(extensionId: String) = withContext(Dispatchers.IO) {
        store.clearForExtension(extensionId)
    }

    suspend fun clearForExtension(extensionId: String) = withContext(Dispatchers.IO) {
        store.clearForExtension(extensionId)
    }

    private fun StoredAccountTokens.asTokenResult() = OAuthTokenResult(
        accessToken = accessToken,
        refreshToken = refreshToken,
        expiresAtEpochMs = expiresAtEpochMs,
        scope = scope,
    )

    private companion object {
        const val REFRESH_WINDOW_MS = 60_000L
    }
}
