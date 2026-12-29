package dev.relay.music.desktop

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SecretsTest {
    @Test
    fun onlyTheOwnerCanReadAnAccountInAFile() {
        val folder = kotlin.io.path.createTempDirectory("relay-secret").toFile()
        try {
            val file = File(folder, "accounts/some")
            val place = FileSecret(file)
            assertNull(place.read())
            place.write("one")
            place.write("two")
            assertEquals("two", FileSecret(file).read())
            if (!System.getProperty("os.name").startsWith("Windows")) {
                assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath())))
            }
            place.write(null)
            assertNull(place.read())
            assertEquals(0, file.parentFile.list()!!.size)
        } finally {
            folder.deleteRecursively()
        }
    }

    /** GitHub's Mac runs this one, with the real keychain. */
    @Test
    fun aMacKeepsAnAccountInItsKeychain() {
        if (!isMac) return
        val place = KeychainSecret("test-${System.nanoTime()}")
        try {
            assertNull(place.read())
            place.write("""{"username":"a \"b\" ; c","key":"first"}""")
            place.write("""{"username":"a \"b\" ; c","key":"second"}""")
            assertEquals("""{"username":"a \"b\" ; c","key":"second"}""", place.read())
        } finally {
            place.write(null)
        }
        assertNull(place.read())
    }
}
