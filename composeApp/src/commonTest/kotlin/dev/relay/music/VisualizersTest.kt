package dev.relay.music

import dev.relay.music.extension.ApiRange
import dev.relay.music.extension.ExtensionCatalogEntry
import dev.relay.music.extension.ExtensionKind
import dev.relay.music.extension.ExtensionPermission
import dev.relay.music.extension.isCompatible
import dev.relay.music.extension.validate
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.BUILT_IN_PACKS
import dev.relay.music.settings.MAX_PACK_BYTES
import dev.relay.music.settings.MAX_SAVED_LOOKS
import dev.relay.music.settings.VisualizerChoice
import dev.relay.music.settings.VisualizerColours
import dev.relay.music.settings.VisualizerLook
import dev.relay.music.settings.VisualizerPack
import dev.relay.music.settings.decodeAppearance
import dev.relay.music.settings.encodeAppearance
import dev.relay.music.settings.lookOf
import dev.relay.music.settings.readVisualizerPack
import dev.relay.music.settings.withLook
import dev.relay.music.settings.withPack
import dev.relay.music.settings.withSavedLook
import dev.relay.music.settings.withoutPack
import dev.relay.music.wallpaper.VISUALIZER_BANDS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class VisualizersTest {
    private val pack = """{"format":1,"id":"someone.rain","name":"Rain","author":"Someone","version":3,"looks":[{"visualizer":"TUNNEL","name":"Drain","amount":900,"colours":"SEA","reaction":-5,"speed":9000,"beat":999}]}"""

    @Test
    fun aPackIsReadAndItsNumbersStayInRange() {
        val look = readVisualizerPack(pack).looks.single()
        assertEquals(VisualizerLook(VisualizerChoice.TUNNEL, "Drain", 40, VisualizerColours.SEA, reaction = 20, speed = 200, beat = 150), look)
    }

    @Test
    fun aPackThatIsNotOneSaysWhy() {
        fun refused(raw: String, why: String) {
            val said = assertFailsWith<IllegalArgumentException> { readVisualizerPack(raw) }.message.orEmpty()
            assertTrue(why in said, "\"$said\" doesn't say $why")
        }
        refused("not json", "isn't a visualiser pack")
        refused(pack.replace("TUNNEL", "SOMETHING"), "isn't a visualiser pack")
        refused(pack.replace("\"version\":3", "\"shader\":\"half4 main() {}\""), "isn't a visualiser pack")
        refused(pack.replace("\"format\":1", "\"format\":2"), "newer version")
        refused(pack.replace("someone.rain", "../../rain"), "no valid id")
        refused(pack.replace("someone.rain", BUILT_IN_PACKS.first().id), "already has")
        refused(pack.replace("TUNNEL", "OFF"), "no visualisers in it")
        refused(pack + " ".repeat(MAX_PACK_BYTES), "too large")
    }

    @Test
    fun looksAndPacksReplaceWhatTheyAreFor() {
        val tunnel = VisualizerLook(VisualizerChoice.TUNNEL, amount = 10)
        val appearance = Appearance().withLook(VisualizerLook(VisualizerChoice.TUNNEL, amount = 30)).withLook(tunnel).withPack(readVisualizerPack(pack)).withPack(readVisualizerPack(pack))
        assertEquals(listOf(tunnel), appearance.looks)
        assertEquals(8, appearance.lookOf(VisualizerChoice.HILLS).shownAmount)
        assertEquals(1, appearance.visualizerPacks.size)
        assertEquals(emptyList(), appearance.withoutPack("someone.rain").visualizerPacks)
        val many = (1..40).fold(Appearance()) { it, number -> it.withSavedLook(tunnel.copy(name = "tunnel $number")) }
        assertEquals(MAX_SAVED_LOOKS, many.savedLooks.size)
        assertEquals("tunnel 1", newLookName(VisualizerChoice.TUNNEL, many.savedLooks))
    }

    @Test
    fun whatWasSavedBeforeIsStillRead() {
        assertEquals(VisualizerChoice.STRINGS, Json.decodeFromString<Appearance>("""{"visualizer":"WAVE"}""").visualizer)
        val full = Appearance(visualizer = VisualizerChoice.STRINGS).withPack(readVisualizerPack(pack)).withLook(VisualizerLook(VisualizerChoice.HALO, amount = 40))
        assertEquals(full, Json.decodeFromString<Appearance>(Json.encodeToString(full)))
    }

    /** Settings that are too long to read back would all be lost. */
    @Test
    fun theLargestSettingsCanStillBeReadBack() {
        val look = VisualizerLook(VisualizerChoice.KALEIDO, "\"".repeat(60), 16, VisualizerColours.OWN, List(3) { 0xFFFFFF }, 200, 200, 150)
        val packs = (1..30).map { VisualizerPack(id = "someone.".padEnd(75, 'x') + it, name = look.name, author = look.name, looks = List(40) { look }) }
        val albums = (1..300).associate { "$it".padEnd(200, 'x') to 1 }
        val full = Appearance(savedLooks = List(40) { look }, visualizerPacks = packs, albumMaterials = albums, albumDepths = albums.mapValues { true })
        assertEquals(20, assertNotNull(decodeAppearance(encodeAppearance(full))).visualizerPacks.size)
    }

    @Test
    fun everyLookThatComesWithRelayIsInRange() {
        for (look in BUILT_IN_PACKS.flatMap { it.looks }) assertEquals(look, look.checked())
    }

    @Test
    fun aRepositoryCanOnlyOfferAPackThatIsData() {
        val entry = ExtensionCatalogEntry(
            id = "someone.rain", name = "Rain", version = "3", kind = ExtensionKind.VISUALIZER_PACK, api = ApiRange(2, 2),
            permissions = emptySet(), artifactUrl = "https://example.org/rain.json", artifactSha256 = "a".repeat(64), artifactSizeBytes = 900,
        )
        assertNull(entry.validate())
        assertTrue(entry.isCompatible)
        assertNotNull(entry.copy(permissions = setOf(ExtensionPermission.NETWORK)).validate())
        assertNotNull(entry.copy(artifactSizeBytes = MAX_PACK_BYTES + 1L).validate())
        assertNotNull(entry.copy(androidPackageName = "a.b", androidSigningCertificateSha256 = "a".repeat(64)).validate())
    }

    @Test
    fun quietAndLoudSongsMoveThePictureAboutTheSame() {
        fun heard(loud: Float) = SoundMemory().apply { repeat(90) { step(FloatArray(VISUALIZER_BANDS) { band -> loud - band * 0.005f }, 0.033f) } }.levels.average()
        assertEquals(heard(0.95f), heard(0.5f), 0.1)
        assertEquals(0.0, heard(0f), 0.0)
    }

    @Test
    fun aBeatKicksAndSilenceComesToRest() {
        val memory = SoundMemory()
        val quiet = FloatArray(VISUALIZER_BANDS) { 0.1f }
        val drum = FloatArray(VISUALIZER_BANDS) { if (it < 5) 0.9f else 0.1f }
        repeat(20) { memory.step(quiet, 0.033f) }
        repeat(3) { memory.step(drum, 0.033f) }
        assertTrue(memory.kick > 0.3f, "No beat was heard")
        assertTrue(memory.bursts.toList().chunked(4).any { it[2] < 1f })
        val silence = FloatArray(VISUALIZER_BANDS)
        repeat(300) { memory.step(silence, 0.033f) }
        assertFalse(memory.step(silence, 0.033f))
        assertEquals(0f, memory.levels.max())
    }

    @Test
    fun theNextOneGoesAroundAndSkipsWhatCannotBeDrawn() {
        val all = listOf(VisualizerChoice.FLOW, VisualizerChoice.BARS, VisualizerChoice.HALO)
        assertEquals(VisualizerChoice.FLOW, nextVisualizer(VisualizerChoice.HALO, 1, all))
        assertEquals(VisualizerChoice.HALO, nextVisualizer(VisualizerChoice.FLOW, -1, all))
        assertEquals(VisualizerChoice.BARS, nextVisualizer(VisualizerChoice.TUNNEL, 0, all))
        assertEquals(VisualizerChoice.OFF, nextVisualizer(VisualizerChoice.OFF, 1, all))
    }
}
