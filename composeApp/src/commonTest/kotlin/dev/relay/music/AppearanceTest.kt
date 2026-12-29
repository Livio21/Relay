package dev.relay.music

import dev.relay.music.settings.AccentChoice
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.BackgroundChoice
import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.CoverTurn
import dev.relay.music.model.Track
import dev.relay.music.settings.SeekColour
import dev.relay.music.settings.SeekStyle
import dev.relay.music.settings.SeekThickness
import dev.relay.music.settings.WheelStep
import dev.relay.music.settings.WidgetColour
import dev.relay.music.settings.decodeAppearance
import dev.relay.music.settings.encodeAppearance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppearanceTest {
    @Test
    fun choicesSurviveSavingAndUnknownOnesFallBack() {
        val chosen = Appearance(background = BackgroundChoice.STILL, accent = AccentChoice.PINK, textSizePercent = 115)

        assertEquals(chosen, decodeAppearance(encodeAppearance(chosen)))
        assertEquals(
            Appearance(background = BackgroundChoice.STILL),
            decodeAppearance("""{"background":"STILL","accent":"PLAID","somethingNew":3}"""),
        )
        assertNull(decodeAppearance("not json"))
    }

    @Test
    fun theSeekBarAndTheWidgetKeepTheirLook() {
        val chosen = Appearance(seekStyle = SeekStyle.FLAT, seekThickness = SeekThickness.THICK, seekColour = SeekColour.COVER, widgetColour = WidgetColour.BLACK)
        assertEquals(chosen, decodeAppearance(encodeAppearance(chosen)))
        assertEquals(Appearance(), decodeAppearance("""{"seekStyle":"DOTS","seekThickness":"HUGE","seekColour":"MINT"}"""))
    }

    @Test
    fun choicesSavedBeforeTheWheelHadStepsGetTheFineOnes() {
        assertEquals(WheelStep.ONE, decodeAppearance("""{"playerLayout":"WHEEL"}""")?.wheelStep)
        assertEquals(WheelStep.FIVE, decodeAppearance(encodeAppearance(Appearance(wheelStep = WheelStep.FIVE)))?.wheelStep)
    }

    @Test
    fun choicesSavedBeforeCoversHadMaterialsGetTheCdCase() {
        assertEquals(CoverMaterial.CD_CASE, decodeAppearance("{}")?.coverMaterial)
        val chosen = Appearance(coverMaterial = CoverMaterial.FOIL, coverShinePercent = 60, coverHdr = true, coverHdrPercent = 240, coverTouch = CoverTurn(false, 14, 80), coverPhone = CoverTurn(speed = 10))
        assertEquals(chosen, decodeAppearance(encodeAppearance(chosen)))
        // What the first cover preview saved: the material stays, the rest starts again.
        assertEquals(
            Appearance(coverMaterial = CoverMaterial.FOIL),
            decodeAppearance("""{"coverMaterial":"FOIL","coverShine":"SOFT","coverTilt":"OFF","coverFollowsPhone":false}"""),
        )
    }

    @Test
    fun anAlbumKeepsItsOwnMaterialAndThereIsAlwaysRoomToReadThemBack() {
        val key = checkNotNull(Track("local", "1", "", "Song", "Artist", album = " Album ").albumKey())
        val chosen = Appearance().withMaterial(key, CoverMaterial.METAL)
        assertEquals(CoverMaterial.METAL, decodeAppearance(encodeAppearance(chosen))?.materialOf(key))
        assertNull(chosen.materialOf(null))
        assertEquals(Appearance(), chosen.withMaterial(key, null))
        // A material from a newer Relay is left out, and nothing else is lost.
        assertEquals(Appearance(coverShinePercent = 40), decodeAppearance("""{"coverShinePercent":40,"albumMaterials":{"a":99}}"""))
        val many = (1..400).fold(Appearance()) { all, n -> all.withMaterial("\"".repeat(190) + n, CoverMaterial.FOIL) }
        val read = checkNotNull(decodeAppearance(encodeAppearance(many)))
        assertEquals(200, read.albumMaterials.size)
        assertEquals(CoverMaterial.FOIL, read.materialOf("\"".repeat(190) + 400))
    }

    @Test
    fun anAlbumCanDifferFromTheOthersInDepth() {
        val key = checkNotNull(Track("local", "1", "", "Song", "Artist", album = "Album").albumKey())
        val with = Appearance().withDepth(key, true)
        val read = checkNotNull(decodeAppearance(encodeAppearance(with)))
        assertEquals(true, read.depthOf(key))
        assertEquals(false, read.depthOf("another"))
        assertEquals(Appearance(), with.withDepth(key, false))
        assertEquals(false, Appearance(coverDepth = true).withDepth(key, false).depthOf(key))
    }

    @Test
    fun outOfRangeSizesAndPicturePathsAreNotKept() {
        val read = decodeAppearance("""{"textSizePercent":900,"picture":"../../etc/passwd","coverShinePercent":-5,"coverHdrPercent":9000,"coverTouch":{"degrees":90,"speed":400}}""")

        assertEquals(125, read?.textSizePercent)
        assertNull(read?.picture)
        assertEquals(0, read?.coverShinePercent)
        assertEquals(400, read?.coverHdrPercent)
        assertEquals(false, read?.coverHdr)
        assertEquals(CoverTurn(degrees = 20, speed = 100), read?.coverTouch)
    }
}
