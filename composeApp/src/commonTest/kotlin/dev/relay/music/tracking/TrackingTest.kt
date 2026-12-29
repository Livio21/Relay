package dev.relay.music.tracking

import dev.relay.music.lastfm.PendingScrobble
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

@OptIn(ExperimentalCoroutinesApi::class)
class TrackingTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val song = assertNotNull(playingSong("local:1", " Song ", "Artist", ""))

    private class Accounts(var account: TrackingAccount?) : AccountStore {
        private val listeners = mutableListOf<() -> Unit>()
        override fun read() = account
        override fun save(account: TrackingAccount) = true.also { this.account = account; listeners.forEach { it() } }
        override fun clear() { account = null; listeners.forEach { it() } }
        override fun observeChanges(onChanged: () -> Unit): AutoCloseable {
            listeners += onChanged
            return AutoCloseable { listeners -= onChanged }
        }
    }

    private class Service(connected: Boolean = true) : PendingListens, TrackingApi {
        val accounts = Accounts(if (connected) TrackingAccount("someone", "key") else null)
        val pending = mutableListOf<PendingScrobble>()
        val sent = mutableListOf<PendingScrobble>()
        val shown = mutableListOf<String>()
        var failure: TrackingResult.Kind? = null
        val service = TrackingService(accounts, this, this)

        override suspend fun add(listen: PendingScrobble) { if (pending.none { it.id == listen.id }) pending += listen }
        override suspend fun waiting() = pending.toList()
        override suspend fun remove(id: String) { pending.removeAll { it.id == id } }
        override suspend fun nowPlaying(key: String, song: PlayingSong, durationMs: Long): TrackingResult<Unit> {
            shown += song.title
            return TrackingResult.Success(Unit)
        }
        override suspend fun scrobble(key: String, listen: PendingScrobble): TrackingResult<Unit> {
            failure?.let { return TrackingResult.Failure(it, "no") }
            sent += listen
            return TrackingResult.Success(Unit)
        }
    }

    private fun tracker(vararg services: Service) = ListenTracker(services.map { it.service }, scope) { 1_000 }

    @Test
    fun aSongHeardForHalfIsSentToEveryConnectedService() {
        val first = Service(); val second = Service(); val unconnected = Service(connected = false)
        val tracker = tracker(first, second, unconnected)
        tracker.songIs(song, 0)
        tracker.playing(true, 60_000, 0)
        tracker.songIs(null, 30_000)
        assertEquals(listOf("Song"), first.sent.map { it.track })
        assertNull(first.sent.single().album)
        assertEquals(1_000, first.sent.single().startedAtEpochSeconds)
        assertEquals(first.sent, second.sent)
        assertEquals(listOf("Song"), first.shown)
        assertEquals(0, unconnected.sent.size + unconnected.pending.size + unconnected.shown.size)
    }

    @Test
    fun pausesDoNotCountAndShortListensAreNotSent() {
        val service = Service()
        val tracker = tracker(service)
        tracker.songIs(song, 0)
        tracker.playing(true, 60_000, 0)
        tracker.playing(false, 60_000, 20_000)
        tracker.playing(true, 60_000, 100_000)
        tracker.songIs(song, 105_000)
        assertEquals(0, service.sent.size)
        assertEquals(1, service.shown.size)
    }

    @Test
    fun aFailureKeepsDropsOrSignsOut() {
        fun heardWith(kind: TrackingResult.Kind) = Service().also { service ->
            service.failure = kind
            val tracker = tracker(service)
            tracker.songIs(song, 0)
            tracker.playing(true, 60_000, 0)
            tracker.songIs(null, 40_000)
        }
        val offline = heardWith(TrackingResult.Kind.TEMPORARY)
        assertEquals(1, offline.pending.size)
        offline.failure = null
        tracker(offline)
        assertEquals(1, offline.sent.size)
        assertEquals(0, offline.pending.size)

        val refused = heardWith(TrackingResult.Kind.INVALID_SESSION)
        assertEquals(1, refused.pending.size)
        assertNull(refused.accounts.account)

        assertEquals(0, heardWith(TrackingResult.Kind.PERMANENT).pending.size)
    }

    @Test
    fun aSongWithoutARealArtistIsNotTracked() {
        assertNull(playingSong("1", "Song", null, null))
        assertNull(playingSong("1", "Song", "Unknown artist", null))
    }

    @Test
    fun listenBrainzGetsWhatItsDocumentationAsksFor() {
        assertEquals(
            """{"listen_type":"single","payload":[{"listened_at":1700000000,"track_metadata":{"artist_name":"A","track_name":"T","release_name":"R","additional_info":{"media_player":"Relay","submission_client":"Relay","duration_ms":60000}}}]}""",
            listenBrainzListen("A", "T", "R", 60_000, 1_700_000_000).toString(),
        )
        assertEquals(
            """{"listen_type":"playing_now","payload":[{"track_metadata":{"artist_name":"A","track_name":"T","additional_info":{"media_player":"Relay","submission_client":"Relay"}}}]}""",
            listenBrainzListen("A", "T", null, 0, null).toString(),
        )
    }

    @Test
    fun listenBrainzAnswersAreRead() {
        fun answer(text: String) = listenBrainzAccount(Json.parseToJsonElement(text).jsonObject, "secret")
        assertEquals(TrackingAccount("me", "secret"), (answer("""{"valid":true,"user_name":"me"}""") as TrackingResult.Success).value)
        assertEquals(TrackingResult.Kind.INVALID_SESSION, (answer("""{"valid":false}""") as TrackingResult.Failure).kind)
        assertEquals(TrackingResult.Kind.TEMPORARY, (answer("{}") as TrackingResult.Failure).kind)
        assertEquals(
            listOf(TrackingResult.Kind.PERMANENT, TrackingResult.Kind.INVALID_SESSION, TrackingResult.Kind.TEMPORARY, TrackingResult.Kind.TEMPORARY),
            listOf(400, 401, 429, 503).map(::listenBrainzFailure),
        )
    }

    @Test
    fun theListenBrainzAccountConnectsAndIsSignedOut() {
        val accounts = Accounts(null)
        val controller = ListenBrainzAccountController(scope, Dispatchers.Unconfined, accounts) { token ->
            if (token == "right") TrackingResult.Success(TrackingAccount("me", token)) else TrackingResult.Failure(TrackingResult.Kind.INVALID_SESSION, "wrong")
        }
        controller.connect("bad")
        assertEquals(ListenBrainzState(message = "wrong"), controller.state)
        controller.connect(" right ")
        assertEquals("right", accounts.account?.key)
        assertEquals(ListenBrainzState(username = "me"), controller.state)
        accounts.clear()
        assertNull(controller.state.username)
        assertNotNull(controller.state.message)
        controller.connect("right")
        controller.disconnect()
        assertEquals(ListenBrainzState(), controller.state)
        assertNull(accounts.account)
    }
}
