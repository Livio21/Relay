package dev.relay.music

import dev.relay.music.settings.AccentChoice
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.BackgroundChoice
import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.CoverShine
import dev.relay.music.settings.CoverTilt
import dev.relay.music.settings.WheelStep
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
    fun choicesSavedBeforeTheWheelHadStepsGetTheFineOnes() {
        assertEquals(WheelStep.ONE, decodeAppearance("""{"playerLayout":"WHEEL"}""")?.wheelStep)
        assertEquals(WheelStep.FIVE, decodeAppearance(encodeAppearance(Appearance(wheelStep = WheelStep.FIVE)))?.wheelStep)
    }

    @Test
    fun choicesSavedBeforeCoversHadMaterialsGetTheCdCase() {
        assertEquals(CoverMaterial.CD_CASE, decodeAppearance("{}")?.coverMaterial)
        val chosen = Appearance(coverMaterial = CoverMaterial.FOIL, coverShine = CoverShine.SOFT, coverTilt = CoverTilt.LARGE, coverFollowsPhone = false)
        assertEquals(chosen, decodeAppearance(encodeAppearance(chosen)))
    }

    @Test
    fun outOfRangeSizesAndPicturePathsAreNotKept() {
        val read = decodeAppearance("""{"textSizePercent":900,"picture":"../../etc/passwd"}""")

        assertEquals(125, read?.textSizePercent)
        assertNull(read?.picture)
    }
}
