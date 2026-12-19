package dev.relay.music.extension

import dev.relay.music.extension.SOURCE_API_ACCOUNT_VERSION
import dev.relay.music.extension.SOURCE_API_MIN_VERSION
import dev.relay.music.source.api.RelaySourceAccountSpec
import dev.relay.music.source.api.RelaySourceApi
import java.net.URLDecoder
import java.security.SecureRandom
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExtensionAccountOAuthTest {
    private val spec = RelaySourceAccountSpec(
        "Tidal",
        "https://login.example/authorize",
        "https://auth.example/token",
        "client-id",
        "user.read playlists.read",
    )

    @Test
    fun hostSourceApiLevelsMatchTheSharedJar() {
        assertEquals(SOURCE_API_MIN_VERSION, RelaySourceApi.VERSION)
        assertEquals(SOURCE_API_ACCOUNT_VERSION, RelaySourceApi.ACCOUNT_VERSION)
        assertEquals("relay://oauth/callback", RelaySourceApi.OAUTH_REDIRECT_URI)
    }

    @Test
    fun pkceMatchesTheRfcVectorAndGeneratedValuesStayInBounds() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            ExtensionOAuth.codeChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
        assertEquals("Zg", ExtensionOAuth.base64UrlNoPadding("f".toByteArray()))
        assertEquals("Zm8", ExtensionOAuth.base64UrlNoPadding("fo".toByteArray()))
        assertEquals("Zm9v", ExtensionOAuth.base64UrlNoPadding("foo".toByteArray()))
        val random = SecureRandom()
        repeat(20) {
            val verifier = ExtensionOAuth.newCodeVerifier(random)
            assertTrue(verifier.length in 43..128)
            assertTrue(verifier.all { it.isLetterOrDigit() || it == '-' || it == '_' })
            assertEquals(43, ExtensionOAuth.newState(random).length)
        }
    }

    @Test
    fun authorizationUrlCarriesEveryRequiredPkceParameter() {
        val url = ExtensionOAuth.authorizationUrl(spec, "state-1", "challenge-1")
        assertTrue(url.startsWith("https://login.example/authorize?"))
        val parameters = url.substringAfter('?').split('&').associate { parameter ->
            val (name, value) = parameter.split('=', limit = 2)
            URLDecoder.decode(name, "UTF-8") to URLDecoder.decode(value, "UTF-8")
        }
        assertEquals("code", parameters["response_type"])
        assertEquals("client-id", parameters["client_id"])
        assertEquals(RelaySourceApi.OAUTH_REDIRECT_URI, parameters["redirect_uri"])
        assertEquals("user.read playlists.read", parameters["scope"])
        assertEquals("state-1", parameters["state"])
        assertEquals("challenge-1", parameters["code_challenge"])
        assertEquals("S256", parameters["code_challenge_method"])
    }

    @Test
    fun tokenResponseParsesExpiryAndKeepsAnOmittedRefreshToken() {
        val tokens = ExtensionOAuth.parseTokenResponse(
            """{"access_token":"a","refresh_token":"r","expires_in":3600,"scope":"user.read"}""",
            nowEpochMs = 1_000L,
        )
        assertNotNull(tokens)
        assertEquals("a", tokens.accessToken)
        assertEquals("r", tokens.refreshToken)
        assertEquals(3_601_000L, tokens.expiresAtEpochMs)
        assertEquals("user.read", tokens.scope)

        val refreshed = ExtensionOAuth.parseTokenResponse(
            """{"access_token":"b","expires_in":"60"}""",
            nowEpochMs = 1_000L,
            previousRefreshToken = "old-refresh",
        )
        assertNotNull(refreshed)
        assertEquals("b", refreshed.accessToken)
        assertEquals("old-refresh", refreshed.refreshToken)
        assertNull(ExtensionOAuth.parseTokenResponse("""{"refresh_token":"r"}""", nowEpochMs = 1_000L))
    }

    @Test
    fun accountSpecRejectsUnsafeUrlsAndUnboundedFields() {
        assertNull(spec.validationError())
        assertEquals("Account authorization URL must use HTTPS.", spec.copyAuthorization("http://login.example/authorize").validationError())
        assertEquals("Account token URL must use HTTPS.", spec.copyToken("https://auth.example/token#fragment").validationError())
        assertEquals("Account provider name is invalid.", spec.copyProvider(" ").validationError())
        assertEquals("Account provider name is invalid.", spec.copyProvider("Tidal\nx").validationError())
        assertEquals("Account client ID is invalid.", spec.copyClient("client id").validationError())
        assertEquals("Account scopes are invalid.", spec.copyScopes("user.read\nplaylists.read").validationError())
    }

    @Test
    fun encryptedStoreCodecRoundTripsTokensAndPendingSignIn() {
        val tokens = StoredAccountTokens(
            accessToken = "access",
            refreshToken = "refresh",
            expiresAtEpochMs = 9_000L,
            clientId = "client-id",
            scope = "user.read",
        )
        assertEquals(tokens, ExtensionAccountJson.decodeTokens(ExtensionAccountJson.encodeTokens(tokens)))
        assertNull(ExtensionAccountJson.decodeTokens("{}"))

        val pending = PendingAccountSignIn(
            extensionId = "org.relay.extensions.tidal",
            state = "state",
            codeVerifier = "v".repeat(43),
            spec = spec,
            createdAtEpochMs = 1_000L,
        )
        val decoded = ExtensionAccountJson.decodePending(ExtensionAccountJson.encodePending(pending))
        assertNotNull(decoded)
        assertEquals(pending.extensionId, decoded.extensionId)
        assertEquals(pending.state, decoded.state)
        assertEquals(pending.codeVerifier, decoded.codeVerifier)
        assertEquals(spec.providerName, decoded.spec.providerName)
        assertEquals(spec.tokenUrl, decoded.spec.tokenUrl)
        assertFalse(decoded.isExpired(2_000L))
        assertTrue(decoded.isExpired(1_000L + PENDING_SIGN_IN_TTL_MS + 1))
    }

    private fun RelaySourceAccountSpec.copyAuthorization(value: String) =
        RelaySourceAccountSpec(providerName, value, tokenUrl, clientId, scopes)

    private fun RelaySourceAccountSpec.copyToken(value: String) =
        RelaySourceAccountSpec(providerName, authorizationUrl, value, clientId, scopes)

    private fun RelaySourceAccountSpec.copyProvider(value: String) =
        RelaySourceAccountSpec(value, authorizationUrl, tokenUrl, clientId, scopes)

    private fun RelaySourceAccountSpec.copyClient(value: String) =
        RelaySourceAccountSpec(providerName, authorizationUrl, tokenUrl, value, scopes)

    private fun RelaySourceAccountSpec.copyScopes(value: String) =
        RelaySourceAccountSpec(providerName, authorizationUrl, tokenUrl, clientId, value)
}
