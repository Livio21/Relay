package dev.relay.music

import dev.relay.music.model.ListeningEvent
import dev.relay.music.model.epochDayOf
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.SeekColour
import dev.relay.music.settings.SeekStyle
import dev.relay.music.settings.SeekThickness
import kotlin.test.Test

/** Pictures of the insights, the collage, the lists and the seek bar's looks. */
class NewScreensTest : AppScreens() {
    private val today = epochDayOf(2026, 12, 29) * 86_400_000L + 43_200_000L

    private fun played() = state().copy(
        nowEpochMs = today,
        listeningEvents = (0 until 160).map { n ->
            val song = sampleTracks[if (n % 5 < 3) 0 else n % 3]
            ListeningEvent("local", song.id, today - n * n * 900_000L, song.title, song.artist, song.album, song.durationMs)
        },
    )

    @Test
    fun insights() = upright("new/insights", played(), RelayDestination(INSIGHTS_VIEW), height = 3400)

    @Test
    fun insightsWithoutPlays() = upright("new/insights-empty", state().copy(listeningEvents = emptyList()), RelayDestination(INSIGHTS_VIEW))

    @Test
    fun collageAndYear() {
        val page = RelayDestination(INSIGHTS_VIEW)
        upright("new/collage", played(), page.copy(insightsPage = InsightsPage.COLLAGE), height = 2400)
        upright("new/year", played(), page.copy(insightsPage = InsightsPage.YEAR), height = 2400)
    }

    @Test
    fun library() = upright("new/library", state(), RelayDestination(LIBRARY_VIEW))

    @Test
    fun playlists() = upright("new/playlists", played(), RelayDestination(PLAYLISTS_VIEW))

    @Test
    fun seekBars() {
        upright("new/seek-handle", state())
        upright("new/seek-round", state(appearance = Appearance(seekStyle = SeekStyle.ROUND, seekThickness = SeekThickness.THICK, seekColour = SeekColour.COVER)))
        upright("new/seek-flat", state(appearance = Appearance(seekStyle = SeekStyle.FLAT, seekThickness = SeekThickness.THIN, seekColour = SeekColour.WHITE)))
    }

    @Test
    fun party() {
        val page = RelayDestination(SETTINGS_VIEW, settingsSubmenu = SettingsSubmenu.PARTY)
        upright("new/party-start", state(), page)
        upright("new/party-running", state().copy(party = PartyUiState(link = "192.168.1.20:4000/k7m2px", guests = listOf("Ana", "Ben", "Kim"))), page)
    }
}
