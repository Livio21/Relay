package dev.relay.music.desktop

import dev.relay.music.tracking.SecretPlace
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.Base64

/** An entry in the Mac's keychain, through the tool macOS has for it. */
internal class KeychainSecret(service: String) : SecretPlace {
    private val entry = listOf("-a", "relay", "-s", "dev.relay.music.$service")

    override fun read(): String? = security(listOf("find-generic-password") + entry + "-w")?.trim()?.takeIf { it.isNotEmpty() }
        ?.let { Base64.getDecoder().decode(it).decodeToString() }

    // Handed over as text and not when the tool is started, which other programs can see. Base64 has nothing that could end the command.
    override fun write(secret: String?) {
        if (secret == null) {
            security(listOf("delete-generic-password") + entry)
            return
        }
        val encoded = Base64.getEncoder().encodeToString(secret.encodeToByteArray())
        security(listOf("-i"), "add-generic-password -U ${entry.joinToString(" ")} -w $encoded\n")
        check(read() == secret) { "The keychain did not keep the sign-in." }
    }

    /** What the tool answers, or null when it fails. */
    private fun security(arguments: List<String>, input: String = ""): String? {
        val tool = ProcessBuilder(listOf("/usr/bin/security") + arguments).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        tool.outputStream.bufferedWriter().use { it.write(input) }
        val answer = tool.inputStream.bufferedReader().readText()
        return answer.takeIf { tool.waitFor() == 0 }
    }
}

/** On other computers, a file that only its owner can open. */
internal class FileSecret(private val file: File) : SecretPlace {
    override fun read(): String? = file.takeIf(File::isFile)?.readText()

    override fun write(secret: String?) {
        if (secret == null) {
            Files.deleteIfExists(file.toPath())
            return
        }
        file.parentFile.mkdirs()
        val owner = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
        val posix = "posix" in file.toPath().fileSystem.supportedFileAttributeViews()
        val fresh = if (posix) Files.createTempFile(file.parentFile.toPath(), "account", null, owner) else Files.createTempFile(file.parentFile.toPath(), "account", null)
        fresh.toFile().writeText(secret)
        Files.move(fresh, file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
