package dev.relay.music.metadata

import dev.relay.music.model.SongFact
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class SongCreditsTest {
    @Test
    fun readsThoseWhoWroteAndThoseWhoMadeIt() {
        val answer = """{"relations":[
            {"type":"mix","artist":{"name":"Mia"},"attributes":[]},
            {"type":"instrument","artist":{"name":"Gus"},"attributes":["additional","guitar"]},
            {"type":"instrument","artist":{"name":"Ada"},"attributes":["guitar"]},
            {"type":"vocal","artist":{"name":"Vic"},"attributes":["lead vocals"]},
            {"type":"phonographic copyright","artist":{"name":"A label"}},
            {"type":"performance","work":{"title":"Song","relations":[
                {"type":"lyricist","artist":{"name":"Liz"}},{"type":"composer","artist":{"name":"Cem"}},{"type":"composer","artist":{"name":"Cem"}}]}}
        ]}"""
        assertEquals(
            listOf(SongFact("composer", "Cem"), SongFact("lyrics", "Liz"), SongFact("guitar", "Gus, Ada"), SongFact("lead vocals", "Vic"), SongFact("mixed by", "Mia")),
            Json.parseToJsonElement(answer).jsonObject.recordingCredits(),
        )
        assertEquals(emptyList<SongFact>(), Json.parseToJsonElement("""{"id":"x"}""").jsonObject.recordingCredits())
    }
}
