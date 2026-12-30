package dev.relay.music.library

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import kotlinx.coroutines.runBlocking
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UserLibraryMigrationTest {
    @Test
    fun version36OnlyAddsColumnsAndMovesCoverAddresses() {
        val statements = mutableListOf<String>()
        runBlocking { UserLibraryStore.MIGRATION_35_36.migrate(recording(statements)) }

        val (added, moved) = statements.partition { it.startsWith("ALTER TABLE") }
        assertEquals(
            setOf(
                "offline_downloads.artist", "offline_downloads.album", "offline_downloads.albumArtist",
                "offline_downloads.releaseDate", "offline_downloads.artworkUri", "offline_downloads.durationMs",
                "offline_downloads.artworkHue", "metadata_overrides.musicBrainzArtistId", "relay_settings.appearanceJson",
            ),
            added.map { sql ->
                val words = sql.split(" ")
                assertEquals(listOf("ADD", "COLUMN"), words.subList(3, 5))
                assertTrue("NOT NULL" !in sql, "Rows saved before the update have no value for $sql")
                "${words[2]}.${words[5]}"
            }.toSet(),
        )
        assertEquals(listOf("metadata_overrides", "playlist_entries", "queue_entries"), moved.map { it.split(" ")[1] })
        assertTrue(moved.all { it.startsWith("UPDATE ") && "WHERE" in it })
    }

    @Test
    fun version37SkipsTheSetupForWhoeverHasAFolder() {
        val statements = mutableListOf<String>()
        runBlocking { UserLibraryStore.MIGRATION_36_37.migrate(recording(statements)) }

        assertEquals(
            listOf(
                "ALTER TABLE relay_settings ADD COLUMN extraFoldersJson TEXT NOT NULL DEFAULT '[]'",
                "ALTER TABLE relay_settings ADD COLUMN setupSeen INTEGER NOT NULL DEFAULT 0",
                "UPDATE relay_settings SET setupSeen = 1 WHERE storageRootUri IS NOT NULL",
            ),
            statements,
        )
    }

    private fun recording(statements: MutableList<String>): SQLiteConnection {
        val statement = fake<SQLiteStatement> { name, _ -> if (name == "step") false else null }
        return fake { name, arguments ->
            if (name == "prepare") statement.also { statements += arguments.first() as String } else null
        }
    }

    private inline fun <reified T> fake(crossinline answer: (String, Array<out Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, arguments ->
            answer(method.name, arguments ?: emptyArray())
        } as T
}
