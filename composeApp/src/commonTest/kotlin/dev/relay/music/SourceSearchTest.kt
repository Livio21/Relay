package dev.relay.music

import dev.relay.music.extension.ExtensionSourceResults
import dev.relay.music.extension.SourceAttempt
import dev.relay.music.extension.SourceSearchField
import dev.relay.music.extension.foundSongs
import dev.relay.music.extension.sourceAttempts
import dev.relay.music.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals

class SourceSearchTest {
    private fun song(source: String, id: String, title: String, artist: String = "Ana", album: String? = null, length: Long? = 200_000L) =
        Track(id = id, title = title, artist = artist, album = album, durationMs = length, sourceId = "extension:$source:main", playbackUri = "")

    private fun from(source: String, vararg songs: Track) = ExtensionSourceResults(source, source.uppercase(), songs.toList())

    private fun titles(vararg results: ExtensionSourceResults, query: String, shown: List<String> = emptyList()) =
        foundSongs(results.toList(), query, SourceSearchField.ALL, shown = shown).map { it.track.title }

    @Test
    fun putsTheBestFitFirstAndDropsNothing() = assertEquals(
        listOf("Çelësi", "Celesi i artë", "Pa celesi", "Diçka tjetër"),
        titles(from("a", song("a", "1", "Diçka tjetër"), song("a", "2", "Pa celesi"), song("a", "3", "Celesi i artë")), from("b", song("b", "1", "Çelësi")), query = "celesi"),
    )

    @Test
    fun foldsTheSameSongFromSeveralSourcesIntoOne() {
        val found = foundSongs(
            listOf(
                from("a", song("a", "1", "Valë"), song("a", "2", "Valë")),
                from("b", song("b", "1", "Vale", length = 202_000L), song("b", "2", "Vale", length = 340_000L)),
            ),
            "vale", SourceSearchField.ALL,
        )
        // Two of one source stay two, and the long version is another recording.
        assertEquals(listOf(listOf("a", "b"), listOf("a"), listOf("b")), found.map { song -> song.offers.map { it.extensionId } }.sortedByDescending { it.size })
    }

    @Test
    fun songsOnScreenKeepTheirPlaces() {
        val first = song("a", "1", "Late vale")
        assertEquals(
            listOf("Late vale", "Vale"),
            titles(from("a", first), from("b", song("b", "1", "Vale")), query = "vale", shown = listOf(trackKey(first))),
        )
    }

    @Test
    fun showsOneSourceAlone() = assertEquals(
        listOf("B"),
        foundSongs(listOf(from("a", song("a", "1", "A")), from("b", song("b", "1", "B"))), "", SourceSearchField.ALL, extensionId = "b").map { it.track.title },
    )

    @Test
    fun asksAgainInOtherWays() {
        assertEquals(listOf(SourceAttempt("Vale", SourceSearchField.ALL)), sourceAttempts(" Vale ", SourceSearchField.ALL))
        assertEquals(
            listOf(
                SourceAttempt("Çelësi", SourceSearchField.TITLE),
                SourceAttempt("celesi", SourceSearchField.TITLE),
                SourceAttempt("Çelësi", SourceSearchField.ALL, filtered = true),
            ),
            sourceAttempts("Çelësi", SourceSearchField.TITLE),
        )
    }
}
