package dev.relay.music.party

import dev.relay.music.model.Track
import dev.relay.music.playback.PlaybackState
import java.net.InetAddress
import java.net.Socket
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.json.JSONObject

class PartyServerTest {
    private val songs = (0..5).map { Track("id-$it", "local", "file:///secret/$it.mp3", if (it == 4) "<b>Çelësi</b>" else "Song $it", "Artist") }
    private var state = PlaybackState(queue = songs.take(4), currentIndex = 0, isPlaying = true, durationMs = 1_000)
    private var skipped = 0
    private val server: PartyServer = PartyServer(
        InetAddress.getLoopbackAddress(),
        file = { "page".toByteArray().takeIf { _ -> it == PartyServer.PAGE } },
        cover = { null },
        onQueueChanged = ::arrange,
        onSkip = { skipped++ },
        nowMs = { System.nanoTime() / 1_000_000 },
    )
    private val host get() = server.link.substringBefore('/')
    private val code get() = server.link.substringAfter('/')

    private fun arrange() {
        val edit = server.arranged(state) { it } ?: return
        state = state.copy(queue = edit.queue, currentIndex = edit.currentIndex)
        server.follow(state)
    }

    @BeforeTest fun open() {
        server.start()
        server.setLibrary(songs)
        server.follow(state)
    }

    @AfterTest fun shut() = server.close()

    private fun raw(text: String): String = Socket(host.substringBefore(':'), host.substringAfter(':').toInt()).use {
        it.soTimeout = 5_000
        it.getOutputStream().write(text.toByteArray())
        it.getInputStream().readBytes().decodeToString()
    }

    private fun get(path: String, guest: String = "", name: String = host) = raw("GET /$path HTTP/1.1\r\nHost: $name\r\nX-Guest: $guest\r\n\r\n")
    private fun post(path: String, guest: String, body: String) =
        raw("POST /$code/$path HTTP/1.1\r\nHost: $host\r\nX-Guest: $guest\r\nContent-Length: ${body.toByteArray().size}\r\n\r\n$body")

    private fun String.json() = JSONObject(substringAfter("\r\n\r\n"))
    private fun join(name: String) = post("join", "", """{"name":"$name"}""").json().getString("guest")

    @Test fun guestsAddAndVoteAndTheQueueFollows() {
        val ana = join("Ana")
        val ben = join("Ben")
        val found = get("$code/songs?q=celesi", ana).json().getJSONArray("songs").getJSONObject(0)
        assertEquals("<b>Çelësi</b>", found.getString("title"))
        post("add", ana, """{"id":${found.getInt("id")}}""")
        assertEquals(listOf("id-0", "id-4", "id-1", "id-2", "id-3"), state.queue.map { it.id })
        val third = get("$code/state", ben).json().getJSONArray("next").getJSONObject(3).getInt("id")
        post("vote", ana, """{"id":$third}""")
        val seen = post("vote", ben, """{"id":$third}""")
        assertEquals(listOf("id-0", "id-3", "id-4", "id-1", "id-2"), state.queue.map { it.id })
        assertEquals(2, seen.json().getJSONArray("next").getJSONObject(0).getInt("votes"))
        assertFalse("secret" in seen || "file:" in seen)
        post("skip", ana, "{}")
        assertEquals(0, skipped)
        post("skip", ben, "{}")
        assertEquals(1, skipped)
    }

    @Test fun onlyTheLinkOpensTheParty() {
        assertTrue(get(code).startsWith("HTTP/1.1 200"))
        assertTrue(get("").startsWith("HTTP/1.1 404"))
        assertTrue(get("aaaaaa/state").startsWith("HTTP/1.1 404"))
        assertTrue(get("$code/state", name = "evil.example").startsWith("HTTP/1.1 404"))
        assertTrue(get("$code/../../secret").startsWith("HTTP/1.1 404"))
        assertTrue(post("vote", "stranger", """{"id":0}""").startsWith("HTTP/1.1 403"))
    }

    @Test fun oddRequestsDoNotStopTheParty() {
        listOf("\r\n\r\n", "GET\r\n\r\n", "POST /$code/join HTTP/1.1\r\nHost: $host\r\nContent-Length: 99999999\r\n\r\n", "POST /$code/join HTTP/1.1\r\nHost: $host\r\nContent-Length: -4\r\n\r\n")
            .forEach { assertTrue(raw(it).startsWith("HTTP/1.1 400"), it) }
        post("join", "", "not json")
        get("$code/songs?q=%zz")
        runCatching { raw("GET /$code/" + "x".repeat(9_000)) }
        assertTrue(get(code).startsWith("HTTP/1.1 200"))
    }

    @Test fun guestsNeverGetTheMobileNetwork() {
        assertNull(networkRank("rmnet_data0"))
        assertNull(networkRank("tun0"))
        assertTrue(networkRank("ap0")!! < networkRank("wlan0")!!)
    }
}
