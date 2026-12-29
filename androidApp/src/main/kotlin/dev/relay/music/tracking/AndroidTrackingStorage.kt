package dev.relay.music.tracking

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import dev.relay.music.lastfm.PendingScrobble
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Entity(tableName = "pending_scrobbles")
data class PendingScrobbleEntity(
    @PrimaryKey val id: String,
    val artist: String,
    val track: String,
    val album: String?,
    val durationMs: Long,
    val startedAtEpochSeconds: Long,
) {
    fun asPendingScrobble() = PendingScrobble(
        id = id,
        artist = artist,
        track = track,
        album = album,
        durationMs = durationMs,
        startedAtEpochSeconds = startedAtEpochSeconds,
    )
}

@Dao
interface PendingScrobbleDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(scrobble: PendingScrobbleEntity)

    @Query("SELECT * FROM pending_scrobbles ORDER BY startedAtEpochSeconds ASC")
    suspend fun pending(): List<PendingScrobbleEntity>

    @Query("DELETE FROM pending_scrobbles WHERE id = :id")
    suspend fun delete(id: String)
}

@Database(entities = [PendingScrobbleEntity::class], version = 1, exportSchema = false)
abstract class LastFmDatabase : RoomDatabase() {
    abstract fun pendingScrobbleDao(): PendingScrobbleDao
}

/** Which service, and where its waiting listens and its account are kept. The names of Last.fm's are from before there was another. */
enum class TrackingPlace(val database: String, val preferences: String, val keyAlias: String) {
    LAST_FM("lastfm.db", "lastfm_session", "relay.lastfm.session"),
    LISTENBRAINZ("listenbrainz.db", "listenbrainz_session", "relay.listenbrainz.session"),
}

class AndroidPendingListens(context: Context, private val place: TrackingPlace) : PendingListens {
    private val appContext = context.applicationContext
    private val dao get() = database(appContext, place).pendingScrobbleDao()

    override suspend fun add(listen: PendingScrobble) = dao.insert(
        PendingScrobbleEntity(listen.id, listen.artist, listen.track, listen.album, listen.durationMs, listen.startedAtEpochSeconds),
    )

    override suspend fun waiting() = dao.pending().map { it.asPendingScrobble() }
    override suspend fun remove(id: String) = dao.delete(id)

    private companion object {
        private val databases = mutableMapOf<TrackingPlace, LastFmDatabase>()

        fun database(context: Context, place: TrackingPlace): LastFmDatabase = synchronized(databases) {
            databases.getOrPut(place) { Room.databaseBuilder(context, LastFmDatabase::class.java, place.database).build() }
        }
    }
}

/** Keeps an account encrypted with a key that never leaves the phone's own key store. */
class AndroidAccountStore(context: Context, private val place: TrackingPlace) : AccountStore {
    private val preferences = context.applicationContext.getSharedPreferences(place.preferences, Context.MODE_PRIVATE)

    override fun read(): TrackingAccount? {
        val username = decrypt(preferences.getString(USERNAME, null) ?: return null) ?: return null
        val key = decrypt(preferences.getString(SESSION_KEY, null) ?: return null) ?: return null
        return TrackingAccount(username, key)
    }

    override fun save(account: TrackingAccount): Boolean = runCatching {
        val username = encrypt(account.username)
        val key = encrypt(account.key)
        preferences.edit {
            putString(USERNAME, username)
            putString(SESSION_KEY, key)
        }
    }.isSuccess

    override fun clear() = preferences.edit { clear() }

    override fun observeChanges(onChanged: () -> Unit): AutoCloseable {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChanged() }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        return AutoCloseable { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey())
        }
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String? = runCatching {
        val payload = Base64.decode(value, Base64.NO_WRAP)
        if (payload.size <= GCM_IV_SIZE_BYTES) return null
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(GCM_TAG_SIZE_BITS, payload.copyOfRange(0, GCM_IV_SIZE_BYTES)),
            )
        }
        cipher.doFinal(payload.copyOfRange(GCM_IV_SIZE_BYTES, payload.size)).toString(Charsets.UTF_8)
    }.getOrNull()

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(place.keyAlias, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    place.keyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val GCM_IV_SIZE_BYTES = 12
        const val GCM_TAG_SIZE_BITS = 128
        const val SESSION_KEY = "session_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val USERNAME = "username"
    }
}
