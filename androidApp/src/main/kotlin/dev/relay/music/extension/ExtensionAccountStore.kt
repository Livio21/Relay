package dev.relay.music.extension

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dev.relay.music.source.api.RelaySourceAccountSpec
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/** Decrypted account material. Never log or persist this directly. */
internal data class StoredAccountTokens(
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtEpochMs: Long,
    val clientId: String,
    val scope: String?,
)

/** A browser sign-in that has been started but has not returned yet. */
internal data class PendingAccountSignIn(
    val extensionId: String,
    val state: String,
    val codeVerifier: String,
    val spec: RelaySourceAccountSpec,
    val createdAtEpochMs: Long,
)


/** A device-code sign-in waiting for the user to approve it in their browser. */
internal data class PendingDeviceSignIn(
    val extensionId: String,
    val spec: RelaySourceAccountSpec,
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val intervalSeconds: Int,
    val createdAtEpochMs: Long,
    val expiresAtEpochMs: Long,
)

internal fun PendingAccountSignIn.isExpired(nowEpochMs: Long): Boolean =
    nowEpochMs - createdAtEpochMs !in 0..PENDING_SIGN_IN_TTL_MS

internal fun PendingDeviceSignIn.isExpired(nowEpochMs: Long): Boolean =
    nowEpochMs < createdAtEpochMs || nowEpochMs >= expiresAtEpochMs

internal const val PENDING_SIGN_IN_TTL_MS: Long = 10 * 60 * 1_000L

/**
 * Encrypted extension account storage under noBackupFilesDir. Ciphertext would be useless in a
 * backup anyway (the Keystore key is not backed up), and this keeps it out of Android backup.
 */
internal class ExtensionAccountStore(context: Context) {
    private val root = File(context.applicationContext.noBackupFilesDir, "extension-accounts")

    fun tokens(extensionId: String, clientId: String): StoredAccountTokens? = synchronized(LOCK) {
        val raw = readEncrypted(tokensFile(extensionId)) ?: return@synchronized null
        val tokens = ExtensionAccountJson.decodeTokens(raw) ?: run {
            delete(tokensFile(extensionId))
            return@synchronized null
        }
        tokens.takeIf { it.clientId == clientId }
    }

    fun saveTokens(extensionId: String, tokens: StoredAccountTokens) = synchronized(LOCK) {
        writeEncrypted(tokensFile(extensionId), ExtensionAccountJson.encodeTokens(tokens))
    }

    fun pending(): PendingAccountSignIn? = synchronized(LOCK) {
        val raw = readEncrypted(pendingFile()) ?: return@synchronized null
        ExtensionAccountJson.decodePending(raw) ?: run {
            delete(pendingFile())
            null
        }
    }

    fun savePending(pending: PendingAccountSignIn) = synchronized(LOCK) {
        writeEncrypted(pendingFile(), ExtensionAccountJson.encodePending(pending))
    }

    fun clearPending() = synchronized(LOCK) {
        delete(pendingFile())
    }

    fun devicePending(): PendingDeviceSignIn? = synchronized(LOCK) {
        val raw = readEncrypted(devicePendingFile()) ?: return@synchronized null
        ExtensionAccountJson.decodeDevicePending(raw) ?: run {
            delete(devicePendingFile())
            null
        }
    }

    fun devicePendingFor(extensionId: String): PendingDeviceSignIn? = devicePending()?.takeIf {
        it.extensionId == extensionId
    }

    fun saveDevicePending(pending: PendingDeviceSignIn) = synchronized(LOCK) {
        writeEncrypted(devicePendingFile(), ExtensionAccountJson.encodeDevicePending(pending))
    }

    fun clearDevicePending() = synchronized(LOCK) {
        delete(devicePendingFile())
    }

    fun clearForExtension(extensionId: String) = synchronized(LOCK) {
        delete(tokensFile(extensionId))
        val pending = pending()
        if (pending?.extensionId == extensionId) delete(pendingFile())
        val devicePending = devicePending()
        if (devicePending?.extensionId == extensionId) delete(devicePendingFile())
    }

    private fun tokensFile(extensionId: String): File {
        require(extensionId.matches(Regex("[a-z0-9][a-z0-9._-]{0,127}"))) { "Invalid extension ID for account storage." }
        return File(root, "tokens-$extensionId")
    }

    private fun pendingFile() = File(root, "pending")
    private fun devicePendingFile() = File(root, "pending-device")

    private fun readEncrypted(file: File): String? {
        if (!file.isFile) return null
        return runCatching {
            decrypt(file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeEncrypted(file: File, value: String) {
        root.mkdirs()
        val temp = File(root, "${file.name}.tmp")
        try {
            temp.writeText(encrypt(value), Charsets.UTF_8)
            if (!temp.renameTo(file)) {
                delete(file)
                check(temp.renameTo(file)) { "Could not store the account." }
            }
        } finally {
            delete(temp)
        }
    }

    private fun delete(file: File) {
        runCatching { file.delete() }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey())
        }
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val payload = Base64.decode(value, Base64.NO_WRAP)
        require(payload.size > GCM_IV_SIZE_BYTES)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(GCM_TAG_SIZE_BITS, payload.copyOfRange(0, GCM_IV_SIZE_BYTES)),
            )
        }
        return cipher.doFinal(payload.copyOfRange(GCM_IV_SIZE_BYTES, payload.size)).toString(Charsets.UTF_8)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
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
        val LOCK = Any()
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "relay.extension.accounts"
        const val GCM_IV_SIZE_BYTES = 12
        const val GCM_TAG_SIZE_BITS = 128
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/** Small, independently testable JSON codec for the encrypted account files. */
internal object ExtensionAccountJson {
    fun encodeTokens(tokens: StoredAccountTokens): String = JSONObject().apply {
        put("accessToken", tokens.accessToken)
        tokens.refreshToken?.let { put("refreshToken", it) }
        put("expiresAtEpochMs", tokens.expiresAtEpochMs)
        put("clientId", tokens.clientId)
        tokens.scope?.let { put("scope", it) }
    }.toString()

    fun decodeTokens(raw: String): StoredAccountTokens? = runCatching {
        val json = JSONObject(raw)
        val accessToken = json.optString("accessToken")
        val clientId = json.optString("clientId")
        val expiresAt = json.optLong("expiresAtEpochMs")
        if (accessToken.isBlank() || accessToken.length > 8_192 || clientId.isBlank() || clientId.length > 512) {
            return@runCatching null
        }
        if (expiresAt <= 0L) return@runCatching null
        StoredAccountTokens(
            accessToken = accessToken,
            refreshToken = json.optString("refreshToken").takeIf { it.isNotBlank() && it.length <= 8_192 },
            expiresAtEpochMs = expiresAt,
            clientId = clientId,
            scope = json.optString("scope").takeIf { it.isNotBlank() && it.length <= 1_024 },
        )
    }.getOrNull()

    fun encodePending(pending: PendingAccountSignIn): String = JSONObject().apply {
        put("extensionId", pending.extensionId)
        put("state", pending.state)
        put("codeVerifier", pending.codeVerifier)
        put("createdAtEpochMs", pending.createdAtEpochMs)
        put("providerName", pending.spec.providerName)
        put("authorizationUrl", pending.spec.authorizationUrl)
        put("tokenUrl", pending.spec.tokenUrl)
        put("clientId", pending.spec.clientId)
        put("scopes", pending.spec.scopes)
    }.toString()

    fun decodePending(raw: String): PendingAccountSignIn? = runCatching {
        val json = JSONObject(raw)
        val extensionId = json.optString("extensionId")
        val state = json.optString("state")
        val verifier = json.optString("codeVerifier")
        val createdAt = json.optLong("createdAtEpochMs")
        if (!extensionId.matches(Regex("[a-z0-9][a-z0-9._-]{0,127}")) || state.isBlank() || state.length > 512) {
            return@runCatching null
        }
        if (verifier.length !in 43..128 || createdAt <= 0L) return@runCatching null
        val spec = RelaySourceAccountSpec(
            json.optString("providerName"),
            json.optString("authorizationUrl"),
            json.optString("tokenUrl"),
            json.optString("clientId"),
            json.optString("scopes"),
        )
        if (spec.validationError() != null) return@runCatching null
        PendingAccountSignIn(extensionId, state, verifier, spec, createdAt)
    }.getOrNull()

    fun encodeDevicePending(pending: PendingDeviceSignIn): String = JSONObject().apply {
        put("extensionId", pending.extensionId)
        put("deviceCode", pending.deviceCode)
        put("userCode", pending.userCode)
        put("verificationUrl", pending.verificationUrl)
        put("intervalSeconds", pending.intervalSeconds)
        put("createdAtEpochMs", pending.createdAtEpochMs)
        put("expiresAtEpochMs", pending.expiresAtEpochMs)
        put("providerName", pending.spec.providerName)
        put("authorizationUrl", pending.spec.authorizationUrl)
        put("tokenUrl", pending.spec.tokenUrl)
        put("clientId", pending.spec.clientId)
        put("clientSecret", pending.spec.clientSecret)
        put("refreshClientId", pending.spec.refreshClientId)
        put("refreshClientSecret", pending.spec.refreshClientSecret)
        put("scopes", pending.spec.scopes)
    }.toString()

    fun decodeDevicePending(raw: String): PendingDeviceSignIn? = runCatching {
        val json = JSONObject(raw)
        val extensionId = json.optString("extensionId")
        val now = json.optLong("createdAtEpochMs")
        val expires = json.optLong("expiresAtEpochMs")
        val interval = json.optInt("intervalSeconds")
        val deviceCode = json.optString("deviceCode")
        val userCode = json.optString("userCode")
        val verificationUrl = json.optString("verificationUrl")
        if (!extensionId.matches(Regex("[a-z0-9][a-z0-9._-]{0,127}"))) return@runCatching null
        if (deviceCode.isEmpty() || deviceCode.length > 4_096) return@runCatching null
        if (userCode.length > 128 || !verificationUrl.isSecureExternalUrl()) return@runCatching null
        if (interval !in 1..120 || now <= 0L || expires <= now || expires - now > 3_600_000L) return@runCatching null
        val spec = RelaySourceAccountSpec.deviceCode(
            json.optString("providerName"),
            json.optString("authorizationUrl"),
            json.optString("tokenUrl"),
            json.optString("clientId"),
            json.optString("clientSecret"),
            json.optString("scopes"),
            json.optString("refreshClientId"),
            json.optString("refreshClientSecret"),
        )
        if (spec.validationError() != null) return@runCatching null
        PendingDeviceSignIn(extensionId, spec, deviceCode, userCode, verificationUrl, interval, now, expires)
    }.getOrNull()
}
