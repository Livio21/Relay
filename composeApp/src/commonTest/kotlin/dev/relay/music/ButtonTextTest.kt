package dev.relay.music

import dev.relay.music.ui.buttonText
import kotlin.test.Test
import kotlin.test.assertEquals

class ButtonTextTest {
    @Test
    fun capitalsBecomeOrdinaryText() {
        assertEquals("Save name", buttonText("SAVE NAME"))
        assertEquals("Cancel sign-in", buttonText("CANCEL SIGN-IN"))
        assertEquals("Relay default · active", buttonText("RELAY DEFAULT · ACTIVE"))
    }

    @Test
    fun namesAndUnitsKeepTheirWriting() {
        assertEquals("Join LAN sync", buttonText("JOIN LAN SYNC"))
        assertEquals("Unlink Last.fm", buttonText("UNLINK LAST.FM"))
        assertEquals("Evict exceeded (12 MB)", buttonText("EVICT EXCEEDED (12 MB)"))
        assertEquals("-100 ms", buttonText("-100 MS"))
        assertEquals("Sign in with TIDAL", buttonText("Sign in with TIDAL"))
    }

    @Test
    fun signsStayAsTheyAre() {
        assertEquals("+", buttonText("+"))
        assertEquals("", buttonText(""))
    }
}
