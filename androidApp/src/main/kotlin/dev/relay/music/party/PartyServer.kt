package dev.relay.music.party

import android.os.SystemClock
import dev.relay.music.model.Track
import dev.relay.music.playback.PlaybackState
import dev.relay.music.playback.QueueEdit
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Collections
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

/**
 * Serves the guests' page and the party's queue on the local network while a party runs. It never sends
 * audio, file names or addresses. Only someone with the code in the link gets an answer, and everything a
 * guest sends is limited in size and checked by [Party].
 */
class PartyServer(
    private val address: InetAddress,
    /** A file of the page by its name, or null. */
    private val file: (String) -> ByteArray?,
    /** A small JPEG of a song's cover, or null. */
    private val cover: (Track) -> ByteArray?,
    /** Called on a server thread after guests changed what comes next. */
    private val onQueueChanged: () -> Unit,
    private val onSkip: () -> Unit,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private val party = Party()
    private val code = randomText(6)
    private val socket = ServerSocket()
    private val workers = ThreadPoolExecutor(WORKERS, WORKERS, 10, TimeUnit.SECONDS, ArrayBlockingQueue(WAITING))
    private val covers = object : LinkedHashMap<Int, ByteArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ByteArray>) = size > COVERS_KEPT
    }
    private var playing = false
    private var positionMs = 0L
    private var durationMs = 0L

    /** What guests open, without "http://" in front. */
    val link: String get() = "$host/$code"
    private val host: String get() = "${address.hostAddress}:${socket.localPort}"

    fun start() {
        workers.allowCoreThreadTimeOut(true)
        socket.reuseAddress = true
        runCatching { socket.bind(InetSocketAddress(address, PORT), WAITING) }.onFailure { socket.bind(InetSocketAddress(address, 0), WAITING) }
        thread(name = "relay-party", isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: continue
                runCatching { workers.execute { client.use { runCatching { answer(it) } } } }.onFailure { client.close() }
            }
        }
    }

    fun close() {
        runCatching { socket.close() }
        workers.shutdownNow()
    }

    fun setLibrary(tracks: List<Track>) = synchronized(party) { party.library = tracks }
    fun setRules(rules: PartyRules) = synchronized(party) { party.rules = rules }
    fun guestsHere(): List<String> = synchronized(party) { party.guestsHere(nowMs()) }

    fun follow(state: PlaybackState) = synchronized(party) {
        party.follow(state.queue, state.currentIndex)
        playing = state.isPlaying
        positionMs = state.positionMs
        durationMs = state.durationMs
    }

    /** The queue the guests ask for. Put it in the player at once, because the party counts on that. */
    fun arranged(state: PlaybackState, playable: (Track) -> Track?): QueueEdit? = synchronized(party) {
        follow(state)
        party.arranged(playable)
    }

    private class Request(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: JSONObject)
    private class Answer(val status: String, val type: String, val body: ByteArray, val keep: Boolean = false)

    private fun answer(client: Socket) {
        client.soTimeout = READ_TIMEOUT_MS
        val from = client.inetAddress
        if (!from.isSiteLocalAddress && !from.isLinkLocalAddress && !from.isLoopbackAddress) return
        val answer = runCatching { read(client.getInputStream())?.let(::route) ?: problem("400 Bad Request", "Relay could not read that.") }
            .getOrElse { problem("500 Internal Server Error", "Something went wrong.") }
        val head = "HTTP/1.1 ${answer.status}\r\nContent-Type: ${answer.type}\r\nContent-Length: ${answer.body.size}\r\n" +
            "Cache-Control: ${if (answer.keep) "private, max-age=86400" else "no-store"}\r\nConnection: close\r\n" +
            "X-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nReferrer-Policy: no-referrer\r\n" +
            "Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; " +
            "img-src 'self'; font-src 'self'; connect-src 'self'; base-uri 'none'; form-action 'none'\r\n\r\n"
        client.getOutputStream().run {
            write(head.toByteArray())
            write(answer.body)
            flush()
        }
    }

    private fun read(input: InputStream): Request? {
        val until = nowMs() + REQUEST_MS
        fun next(): Int {
            if (nowMs() > until) return -1
            return input.read()
        }
        val head = ByteArrayOutputStream()
        var line = 0
        while (true) {
            val byte = next()
            if (byte < 0 || head.size() >= HEAD_BYTES) return null
            head.write(byte)
            if (byte == '\n'.code) { if (line == 0) break; line = 0 } else if (byte != '\r'.code) line++
        }
        val lines = head.toString("UTF-8").split("\r\n", "\n")
        val (method, target) = lines.first().split(' ').takeIf { it.size == 3 } ?: return null
        val headers = lines.drop(1).filter { ':' in it }.associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
        val size = headers["content-length"]?.let { it.toIntOrNull() ?: return null } ?: 0
        if (size !in 0..BODY_BYTES) return null
        val body = ByteArray(size)
        for (i in 0 until size) body[i] = next().also { if (it < 0) return null }.toByte()
        val query = target.substringAfter('?', "").split('&').filter { '=' in it }
            .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        return Request(method, target.substringBefore('?'), query, headers, if (size == 0) JSONObject() else JSONObject(String(body)))
    }

    private fun route(request: Request): Answer {
        val path = request.path.trim('/').split('/')
        // The address must be the party's own, so a website that points its name here gets nothing.
        if (request.headers["host"] != host || !sameText(path.first(), code)) return problem("404 Not Found", "There is no party here.")
        val rest = path.drop(1)
        val guest = request.headers["x-guest"]
        return when (request.method) {
            "GET" -> when {
                rest.isEmpty() -> file(PAGE)?.let { Answer("200 OK", "text/html; charset=utf-8", it) }
                rest == listOf("font") -> file(FONT)?.let { Answer("200 OK", "font/ttf", it, keep = true) }
                rest == listOf("state") -> json(state(guest))
                rest == listOf("songs") -> json(synchronized(party) { JSONObject().put("songs", songs(party.find(request.query["q"].orEmpty().take(80)))) })
                rest.size == 2 && rest[0] == "cover" -> rest[1].toIntOrNull()?.let(::coverOf)?.let { Answer("200 OK", "image/jpeg", it, keep = true) }
                else -> null
            }
            "POST" -> change(rest.singleOrNull(), guest.orEmpty(), request.body)
            else -> null
        } ?: problem("404 Not Found", "That is not here.")
    }

    private fun change(what: String?, guest: String, body: JSONObject): Answer? {
        val on = body.optBoolean("on", true)
        val id = body.optInt("id", -1)
        if (what == "join") {
            val token = randomText(24)
            val name = synchronized(party) { party.join(token, body.optString("name"), nowMs()) }
                ?: return problem("409 Conflict", "Type a name to join. If you did, the party is full.")
            return json(JSONObject().put("guest", token).put("name", name))
        }
        if (synchronized(party) { party.seen(guest, nowMs()) } == null) return problem("403 Forbidden", "Join the party first.")
        when (what) {
            "add" -> {
                synchronized(party) { party.add(guest, id) }?.let { return problem("409 Conflict", it) }
                onQueueChanged()
            }
            "vote" -> {
                if (!synchronized(party) { party.vote(guest, id, on) }) return problem("409 Conflict", "That song is not coming up any more.")
                onQueueChanged()
            }
            "skip" -> if (synchronized(party) { party.skip(guest, on, nowMs()) }) onSkip()
            else -> return null
        }
        return json(state(guest))
    }

    private fun state(guest: String?): JSONObject = synchronized(party) {
        val name = guest?.let { party.seen(it, nowMs()) }
        val skip = party.skipVote(guest, nowMs())
        JSONObject()
            .put("name", name ?: JSONObject.NULL)
            .put("guests", party.guestsHere(nowMs()).size)
            .put("canAdd", party.rules.guestsAdd)
            .put("canVote", party.rules.votes)
            .put("now", party.current?.let { song(PartySong(party.idOf(it), it)) } ?: JSONObject.NULL)
            .put("playing", playing).put("positionMs", positionMs).put("durationMs", durationMs)
            .put("skip", JSONObject().put("votes", skip.votes).put("needed", skip.needed).put("mine", skip.mine))
            .put("next", songs(party.upNext(guest)))
    }

    private fun songs(songs: List<PartySong>) = JSONArray().apply { songs.forEach { put(song(it)) } }

    private fun song(song: PartySong) = JSONObject().put("id", song.id).put("title", song.track.title).put("artist", song.track.artist)
        .put("by", song.by ?: JSONObject.NULL).put("votes", song.votes).put("mine", song.mine)

    private fun coverOf(id: Int): ByteArray? {
        synchronized(covers) { covers[id] }?.let { return it.takeIf { bytes -> bytes.isNotEmpty() } }
        val track = synchronized(party) { party.song(id) } ?: return null
        val picture = runCatching { cover(track) }.getOrNull() ?: ByteArray(0)
        synchronized(covers) { covers[id] = picture }
        return picture.takeIf { it.isNotEmpty() }
    }

    private fun json(body: JSONObject) = Answer("200 OK", JSON, body.toString().toByteArray())
    private fun problem(status: String, text: String) = Answer(status, JSON, JSONObject().put("problem", text).toString().toByteArray())

    companion object {
        const val PAGE = "party.html"
        const val FONT = "font"
        private const val JSON = "application/json; charset=utf-8"
        private const val PORT = 4000
        private const val WORKERS = 8
        private const val WAITING = 64
        private const val COVERS_KEPT = 80
        private const val HEAD_BYTES = 8 * 1024
        private const val BODY_BYTES = 1024
        private const val READ_TIMEOUT_MS = 4_000
        private const val REQUEST_MS = 8_000L

        // Without letters and digits that look alike, for whoever types the address.
        private const val LETTERS = "abcdefghjkmnpqrstuvwxyz23456789"
        private val random = SecureRandom()
        private fun randomText(length: Int) = String(CharArray(length) { LETTERS[random.nextInt(LETTERS.length)] })
        private fun sameText(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
    }
}

/** This phone's address for guests: its hotspot when that is on, else its Wi-Fi. Never the mobile network's. */
fun partyAddress(): InetAddress? = runCatching {
    Collections.list(NetworkInterface.getNetworkInterfaces())
        .filter { it.isUp && !it.isLoopback }
        .mapNotNull { network -> networkRank(network.name)?.let { it to network } }
        .sortedBy { it.first }
        .firstNotNullOfOrNull { (_, network) -> Collections.list(network.inetAddresses).firstOrNull { it.isSiteLocalAddress && it.address.size == 4 } }
}.getOrNull()

/** Lower comes first. Null for networks that guests can't be on, like mobile data or a VPN. */
internal fun networkRank(name: String): Int? = when {
    listOf("ap", "swlan", "softap", "wlan1", "wlan2").any(name::startsWith) -> 0
    name.startsWith("wlan") -> 1
    name.startsWith("eth") || name.startsWith("usb") || name.startsWith("rndis") -> 2
    else -> null
}
