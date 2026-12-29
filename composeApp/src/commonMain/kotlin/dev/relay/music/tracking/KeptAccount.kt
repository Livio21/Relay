package dev.relay.music.tracking

import dev.relay.music.host.holding
import dev.relay.music.host.newLock
import dev.relay.music.host.json
import dev.relay.music.online.text
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One secret text in the place this device has for them, such as a Mac's keychain. All of it may be slow and may throw. */
interface SecretPlace {
    fun read(): String?

    /** Null takes the secret out. */
    fun write(secret: String?)
}

/** Asks the device for the account once and remembers it, because the player looks at it for every song. */
class KeptAccount(private val place: SecretPlace) : AccountStore {
    private val lock = newLock()
    private var looked = false
    private var account: TrackingAccount? = null
    private var listeners = emptyList<() -> Unit>()

    override fun read(): TrackingAccount? = lock.holding {
        if (!looked) {
            account = runCatching { place.read()?.let(::accountFrom) }.getOrNull()
            looked = true
        }
        account
    }

    override fun save(account: TrackingAccount): Boolean = change(account, buildJsonObject { put("username", account.username); put("key", account.key) }.toString())

    override fun clear() { change(null, null) }

    private fun change(to: TrackingAccount?, secret: String?): Boolean {
        val (kept, tell) = lock.holding {
            looked = true
            account = to
            runCatching { place.write(secret) }.isSuccess to listeners
        }
        tell.forEach { it() }
        return kept
    }

    override fun observeChanges(onChanged: () -> Unit): AutoCloseable {
        lock.holding { listeners = listeners + onChanged }
        return AutoCloseable { lock.holding { listeners = listeners - onChanged } }
    }

    private fun accountFrom(secret: String): TrackingAccount? {
        val saved = json.parseToJsonElement(secret) as? JsonObject ?: return null
        return TrackingAccount(saved.text("username") ?: return null, saved.text("key") ?: return null)
    }
}
