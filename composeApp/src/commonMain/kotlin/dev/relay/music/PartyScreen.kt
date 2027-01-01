package dev.relay.music

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import dev.relay.music.party.PartyRules
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayType

/** A party this phone hosts. It lasts as long as the app is open. */
data class PartyUiState(
    /** What guests open in their browser. Null while no party runs. */
    val link: String? = null,
    val qr: ImageBitmap? = null,
    val guests: List<String> = emptyList(),
    val rules: PartyRules = PartyRules(),
    val message: String? = null,
)

@Composable
internal fun PartySettings(party: PartyUiState, onStart: () -> Unit, onEnd: () -> Unit, onRulesChange: (PartyRules) -> Unit) = Column {
    val rules = party.rules
    if (party.link == null) {
        BasicText(
            "Friends add songs from your library and vote in their browser, with no app to install. The sound stays on this phone.",
            style = RelayType.Metadata,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    } else {
        BasicText(
            when (party.guests.size) {
                0 -> "WAITING FOR GUESTS"
                1 -> "1 GUEST HERE"
                else -> "${party.guests.size} GUESTS HERE"
            },
            style = RelayType.Utility,
        )
        party.qr?.let {
            Image(it, "QR code that opens the party", Modifier.padding(vertical = 12.dp).size(220.dp).border(1.dp, RelayColors.Line).padding(4.dp))
        }
        SelectionContainer { BasicText(party.link, style = RelayType.Utility.copy(color = RelayColors.Signal)) }
        BasicText(
            "Guests scan the code or type the address. They need to be on the same Wi-Fi as this phone, or on its hotspot. Closing Relay ends the party.",
            style = RelayType.Metadata,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
        )
        party.guests.forEach { name ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(name, style = RelayType.Track, maxLines = 1)
            }
            Rule()
        }
    }
    SwitchRow("guests can add songs", rules.guestsAdd) { onRulesChange(rules.copy(guestsAdd = it)) }
    SwitchRow("votes decide what's next", rules.votes) { onRulesChange(rules.copy(votes = it)) }
    party.message?.let { BasicText(it, style = RelayType.Metadata, modifier = Modifier.padding(top = 8.dp)) }
    val button = Modifier.fillMaxWidth().padding(top = 16.dp)
    if (party.link == null) {
        TransportAction("START PARTY", "Start a party that guests join in their browser", true, onStart, button, kind = ActionKind.MAIN)
    } else {
        AskButton("END PARTY", "End the party", "end the party?", "Guests can't add songs or vote any more. Your queue stays as it is.", "END", button, onYes = onEnd)
    }
}
