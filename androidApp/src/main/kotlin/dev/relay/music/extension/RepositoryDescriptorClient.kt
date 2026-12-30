package dev.relay.music.extension

import java.io.ByteArrayOutputStream
import java.io.IOException
import dev.relay.music.library.bodyLength
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

sealed interface RepositoryImportResult {
    data class Success(val descriptor: RepositoryDescriptor) : RepositoryImportResult
    data class Failure(val message: String) : RepositoryImportResult
}

/** Reads a small repository descriptor. Importing is deliberately separate from trusting it. */
class RepositoryDescriptorClient {
    /** Tries [addresses] in order and answers with the first that has a page. */
    suspend fun import(addresses: List<String>): RepositoryImportResult = withContext(Dispatchers.IO) {
        var host = ""
        var unreadable: String? = null
        try {
            for (address in addresses) {
                val url = URL(address)
                require(url.protocol == "https" && url.host.isNotBlank() && url.userInfo == null) { "The address has to start with https." }
                host = url.host
                val payload = read(url) ?: continue
                try {
                    return@withContext RepositoryImportResult.Success(parseRepositoryDescriptor(payload))
                } catch (_: SerializationException) {
                    // A web page rather than a descriptor; the next address may be the file itself.
                    unreadable = NOT_A_REPOSITORY
                }
            }
            RepositoryImportResult.Failure(unreadable ?: "No Relay repository was found there. Check the name or the address.")
        } catch (error: CancellationException) {
            throw error
        } catch (_: IOException) {
            RepositoryImportResult.Failure("Couldn't reach $host. Check the connection and try again.")
        } catch (error: Exception) {
            RepositoryImportResult.Failure(error.message ?: NOT_A_REPOSITORY)
        }
    }

    /** The page at [url], or null when there is none. */
    private fun read(url: URL): String? {
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
        }
        try {
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> Unit
                HttpURLConnection.HTTP_NOT_FOUND, HttpURLConnection.HTTP_GONE -> return null
                in 300..399 -> error("That address leads somewhere else. Use the address it ends up at.")
                else -> error("${url.host} answered with an error ($code). Try again later.")
            }
            // A page this long is no descriptor; read as an empty one, so the next address still gets its turn.
            if (connection.bodyLength > MAX_DESCRIPTOR_BYTES) return ""
            return connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(4 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > MAX_DESCRIPTOR_BYTES) return ""
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val MAX_DESCRIPTOR_BYTES = 32 * 1024
        const val NOT_A_REPOSITORY = "There is a page at that address, but it isn't a Relay repository."
    }
}

/** Parses the portable, unsigned descriptor; users must review and trust it explicitly. */
internal fun parseRepositoryDescriptor(payload: String): RepositoryDescriptor {
    val root = Json.parseToJsonElement(payload).jsonObject
    require(root.requiredDescriptorInt("schemaVersion") == 1) { "Repository descriptor schema is unsupported." }
    return RepositoryDescriptor(
        id = root.requiredDescriptorString("repositoryId"),
        name = root.requiredDescriptorString("name"),
        indexUrl = root.requiredDescriptorString("indexUrl"),
        signingPublicKey = root.requiredDescriptorString("signingPublicKey"),
        signingAlgorithm = root["signingAlgorithm"]?.jsonPrimitive?.content ?: "ECDSA_P256_SHA256",
    ).also { descriptor ->
        require(descriptor.validate() == null) { descriptor.validate() ?: "Repository descriptor is invalid." }
    }
}

private fun JsonObject.requiredDescriptorString(name: String): String =
    this[name]?.jsonPrimitive?.content ?: error("Repository descriptor $name is missing.")

private fun JsonObject.requiredDescriptorInt(name: String): Int =
    this[name]?.jsonPrimitive?.content?.toIntOrNull() ?: error("Repository descriptor $name is invalid.")
