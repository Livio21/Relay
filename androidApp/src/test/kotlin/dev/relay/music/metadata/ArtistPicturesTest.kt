package dev.relay.music.metadata

import java.io.File
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

class ArtistPicturesTest {
    private val folder = kotlin.io.path.createTempDirectory("artists").toFile()
    private val index = File(folder, "artists.json")
    private val asked = mutableListOf<String>()
    private var time = 1_000L
    private var online = true

    private val artist = "0d79fe8e-ba27-4859-bb8c-2f255f346853"
    private val recording = "11111111-2222-3333-4444-555555555555"
    private var relations = """[{"type":"wikidata","url":{"resource":"https://www.wikidata.org/wiki/Q123"}}]"""

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun answer(url: String): kotlinx.serialization.json.JsonObject {
        if (!online) throw IOException("offline")
        asked += url
        return Json.parseToJsonElement(
            when {
                url.startsWith("recording/") -> """{"artist-credit":[{"name":"A","artist":{"id":"$artist"}},{"artist":{"id":"other"}}]}"""
                url.startsWith("artist/") -> """{"relations":$relations}"""
                "wbgetclaims" in url -> """{"claims":{"P18":[
                    {"rank":"normal","mainsnak":{"datavalue":{"value":"Old.jpg"}}},
                    {"rank":"preferred","mainsnak":{"datavalue":{"value":"New one.jpg"}}}]}}"""
                else -> """{"query":{"pages":{"7":{"imageinfo":[{
                    "thumburl":"https://upload.wikimedia.org/thumb/new.jpg",
                    "descriptionurl":"https://commons.wikimedia.org/wiki/File:New_one.jpg",
                    "extmetadata":{"Artist":{"value":"<a href=\"//x\">Sam &amp; Kim</a>"},"LicenseShortName":{"value":"CC BY-SA 4.0"}}}]}}}}"""
            },
        ).jsonObject
    }

    private fun pictures() = ArtistPictures(
        index = index,
        musicBrainz = ::answer,
        wikimedia = ::answer,
        save = { "file:/saved.jpg" },
        isSaved = { true },
        now = { time },
    )

    @Test
    fun followsTheArtistToAPictureAndKeepsItForOfflineUse() = runBlocking {
        val picture = pictures().find("artist/$artist")
        assertEquals("file:/saved.jpg", picture?.uri)
        assertEquals("Sam & Kim · CC BY-SA 4.0 · Wikimedia Commons", picture?.credit)
        assertEquals("https://commons.wikimedia.org/wiki/File:New_one.jpg", picture?.pageUrl)
        assertTrue(asked.last().endsWith("titles=File%3ANew+one.jpg"))

        online = false
        val restarted = pictures()
        assertEquals(picture, restarted.find("artist/$artist"))
        assertEquals(listOf("file:/saved.jpg"), restarted.savedAddresses())
    }

    @Test
    fun aMatchedRecordingLeadsToItsFirstArtist() = runBlocking {
        assertEquals("file:/saved.jpg", pictures().find("recording/$recording")?.uri)
        assertEquals("artist/$artist?inc=url-rels&fmt=json", asked[1])
    }

    @Test
    fun anArtistWithoutAPictureIsAskedAboutAgainAfterAMonth() = runBlocking {
        relations = "[]"
        val pictures = pictures()
        assertNull(pictures.find("artist/$artist"))
        assertNull(pictures.find("artist/$artist"))
        assertEquals(1, asked.size)
        time += 31L * 24 * 60 * 60 * 1000
        assertNull(pictures.find("artist/$artist"))
        assertEquals(2, asked.size)
    }

    @Test
    fun beingOfflineIsNotRememberedAsNoPicture() = runBlocking {
        online = false
        val pictures = pictures()
        assertNull(pictures.find("artist/$artist"))
        online = true
        assertEquals("file:/saved.jpg", pictures.find("artist/$artist")?.uri)
    }

    @Test
    fun linksAndIdsFromOutsideAreChecked() = runBlocking {
        relations = """[{"type":"wikidata","url":{"resource":"https://evil.example/wiki/Q1"}}]"""
        assertNull(pictures().find("artist/$artist"))
        asked.clear()
        assertNull(pictures().find("artist/../../secret"))
        assertTrue(asked.isEmpty())
        val elsewhere = """{"query":{"pages":{"7":{"imageinfo":[{"thumburl":"https://evil.example/a.jpg",
            "descriptionurl":"https://commons.wikimedia.org/wiki/File:A.jpg"}]}}}}"""
        assertNull(Json.parseToJsonElement(elsewhere).jsonObject.commonsPicture())
    }
}
