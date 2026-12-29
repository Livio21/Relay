package dev.relay.music.host

import dev.relay.music.lastfm.PendingScrobble
import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.ListeningOrigin
import dev.relay.music.tracking.KeptAccount
import dev.relay.music.tracking.ListenTracker
import dev.relay.music.tracking.SecretPlace
import dev.relay.music.tracking.TrackingAccount
import dev.relay.music.tracking.TrackingApi
import dev.relay.music.tracking.TrackingResult
import dev.relay.music.tracking.TrackingService
import dev.relay.music.tracking.playingSong
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toOkioPath

/** What a computer and an iPhone keep of tracking. */
class LocalTrackingTest {
    private val folder = kotlin.io.path.createTempDirectory("relay-tracking").toFile()
    private fun store() = RelayStore(FileSystem.SYSTEM, folder.toOkioPath())

    @AfterTest
    fun clean() { folder.deleteRecursively() }

    private class Place(var secret: String? = null, val refuses: Boolean = false) : SecretPlace {
        var looks = 0
        override fun read(): String? { looks++; return secret }
        override fun write(secret: String?) { check(!refuses); this.secret = secret }
    }

    @Test
    fun anAccountIsAskedForOnceAndComesBackTheNextTime() {
        val place = Place()
        val kept = KeptAccount(place)
        var changes = 0
        val watching = kept.observeChanges { changes++ }
        assertNull(kept.read())
        assertTrue(kept.save(TrackingAccount("me \"&\" you", "secret")))
        assertEquals("secret", kept.read()?.key)
        assertEquals(1, place.looks)
        assertEquals(TrackingAccount("me \"&\" you", "secret"), KeptAccount(place).read())
        kept.clear()
        assertNull(place.secret)
        assertEquals(2, changes)
        watching.close()
        kept.clear()
        assertEquals(2, changes)
    }

    @Test
    fun anAccountTheDeviceRefusesStillWorksUntilRelayCloses() {
        val kept = KeptAccount(Place(refuses = true))
        assertFalse(kept.save(TrackingAccount("me", "secret")))
        assertEquals("me", kept.read()?.username)
        assertNull(KeptAccount(Place("not json")).read())
    }

    /** The app closes right after: the song has to be in the file by then, and the secret must not be. */
    @Test
    fun theSongThatPlaysAsRelayClosesIsSavedForTheNextTime() = runBlocking {
        val store = store()
        val accounts = KeptAccount(Place()).apply { save(TrackingAccount("me", "the-secret")) }
        val sent = mutableListOf<String>()
        val api = object : TrackingApi {
            var online = false
            override suspend fun nowPlaying(key: String, song: dev.relay.music.tracking.PlayingSong, durationMs: Long) = TrackingResult.Success(Unit)
            override suspend fun scrobble(key: String, listen: PendingScrobble): TrackingResult<Unit> =
                if (online) TrackingResult.Success(Unit).also { sent += listen.track }
                else TrackingResult.Failure(TrackingResult.Kind.TEMPORARY, "offline")
        }
        val service = TrackingService(accounts, SavedListens(store, "some"), api)
        val tracker = ListenTracker(listOf(service), this) { 1_000 }
        tracker.songIs(playingSong("a", "Song", "Artist", null), 0)
        tracker.playing(true, 200_000, 0)
        launch(start = CoroutineStart.UNDISPATCHED) { tracker.stop(150_000) }
        store.write()

        val again = store()
        assertEquals("Song", again.data.waitingListens.getValue("some").single().track)
        assertFalse("the-secret" in folder.walk().filter { it.isFile }.joinToString { it.readText() })

        api.online = true
        TrackingService(accounts, SavedListens(again, "some"), api).sendWaiting()
        assertEquals(listOf("Song"), sent)
        assertTrue(again.data.waitingListens.isEmpty())
    }

    @Test
    fun importedPlaysGoBetweenRelaysOwnByTime() {
        fun play(at: Long, origin: ListeningOrigin) = ListeningEvent("s", "t$at", at, "T", "A", origin = origin, identityFingerprint = "f$at")
        val data = SavedData(plays = listOf(SavedPlay("own", "x", 20)))
            .withImportedPlays(listOf(play(30, ListeningOrigin.LASTFM_IMPORT), play(10, ListeningOrigin.LASTFM_IMPORT)))
        assertEquals(listOf(10L, 20L, 30L), data.plays.map { it.at })
        store().apply { update { data } }.write()
        val first = store().data.plays.first().asEvent()
        assertEquals(ListeningOrigin.LASTFM_IMPORT, first.origin)
        assertEquals("f10", first.identityFingerprint)
    }
}
