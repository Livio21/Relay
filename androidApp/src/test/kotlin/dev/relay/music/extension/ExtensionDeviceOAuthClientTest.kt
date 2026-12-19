package dev.relay.music.extension

import com.sun.net.httpserver.HttpServer
import dev.relay.music.source.api.RelaySourceAccountSpec
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionDeviceOAuthClientTest {
    @Test
    fun startsAndPollsDeviceAuthorizationAgainstTheTokenEndpoint() {
        val tokenCalls = AtomicInteger(0)
        val startBodies = mutableListOf<String>()
        val tokenBodies = mutableListOf<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/device") { exchange ->
            startBodies += exchange.requestBody.bufferedReader().use { it.readText() }
            exchange.respond(
                200,
                """{"deviceCode":"device-code","userCode":"ABCD-EFGH","verificationUri":"https://link.tidal.com","verificationUriComplete":"https://link.tidal.com/ABCD-EFGH","expiresIn":300,"interval":2}""",
            )
        }
        server.createContext("/token") { exchange ->
            tokenBodies += exchange.requestBody.bufferedReader().use { it.readText() }
            if (tokenCalls.getAndIncrement() == 0) {
                exchange.respond(400, """{"error":"authorization_pending"}""")
            } else {
                exchange.respond(
                    200,
                    """{"access_token":"access-token","refresh_token":"refresh-token","token_type":"Bearer","expires_in":3600,"scope":"r_usr w_usr w_sub"}""",
                )
            }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val spec = RelaySourceAccountSpec.deviceCode(
                "Tidal",
                "$base/device",
                "$base/token",
                "device-client",
                "device-secret",
                "r_usr w_usr w_sub",
            )
            val client = ExtensionOAuthClient(nowEpochMs = { 1_000_000L })

            val started = runBlocking { client.startDeviceAuthorization(spec) }
            assertTrue(started is DeviceAuthorizationStart.Success)
            val authorization = (started as DeviceAuthorizationStart.Success).authorization
            assertEquals("device-code", authorization.deviceCode)
            assertEquals("ABCD-EFGH", authorization.userCode)
            assertEquals("https://link.tidal.com/ABCD-EFGH", authorization.verificationUrl)
            val startForm = form(startBodies.single())
            assertEquals("device-client", startForm["client_id"])
            assertEquals("r_usr w_usr w_sub", startForm["scope"])
            assertFalse(startForm.containsKey("client_secret"))

            val pending = runBlocking { client.pollDeviceAuthorization(spec, authorization.deviceCode) }
            assertTrue(pending is DeviceTokenPoll.Pending)
            val firstTokenForm = form(tokenBodies.first())
            assertEquals("device-secret", firstTokenForm["client_secret"])
            assertEquals("device-code", firstTokenForm["device_code"])
            assertEquals("r_usr w_usr w_sub", firstTokenForm["scope"])

            val success = runBlocking { client.pollDeviceAuthorization(spec, authorization.deviceCode) }
            assertTrue(success is DeviceTokenPoll.Success)
            val tokens = (success as DeviceTokenPoll.Success).tokens
            assertEquals("access-token", tokens.accessToken)
            assertEquals("refresh-token", tokens.refreshToken)
            assertEquals(1_000_000L + 3_600_000L, tokens.expiresAtEpochMs)
            assertNotNull(tokens.scope)
        } finally {
            server.stop(0)
        }
    }

    private fun form(body: String): Map<String, String> = body.split('&').associate { pair ->
        val parts = pair.split('=', limit = 2)
        URLDecoder.decode(parts[0], StandardCharsets.UTF_8.name()) to
            URLDecoder.decode(parts.getOrElse(1) { "" }, StandardCharsets.UTF_8.name())
    }

    private fun com.sun.net.httpserver.HttpExchange.respond(status: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        responseHeaders.set("Content-Type", "application/json")
        sendResponseHeaders(status, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }
}
