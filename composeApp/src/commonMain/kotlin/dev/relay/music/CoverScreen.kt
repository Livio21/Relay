package dev.relay.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.relay.music.settings.Appearance
import dev.relay.music.settings.COVER_DEGREES
import dev.relay.music.settings.COVER_SHINE_PERCENT
import dev.relay.music.settings.COVER_SPEED
import dev.relay.music.settings.COVER_WEAR_PERCENT
import dev.relay.music.settings.CoverMaterial
import dev.relay.music.settings.CoverTurn
import dev.relay.music.settings.DepthSource
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.depthIsDrawn
import dev.relay.music.ui.phoneCanMove

/** The cover's own settings, under a cover that can be tried with a finger and moves by itself after a change. */
@Composable
internal fun CoverScreen(
    appearance: Appearance,
    /** The cover of the current song. */
    cover: String?,
    albums: List<AlbumGroup>,
    onChange: (Appearance) -> Unit,
    addOn: DepthAddOnState? = null,
    onGetAddOn: () -> Unit = {},
    onRemoveAddOn: () -> Unit = {},
) {
    var trial by remember { mutableStateOf<CoverTrial?>(null) }
    /** The album in the list that is being changed, which is then the one on show. */
    var openAlbum by remember { mutableStateOf<String?>(null) }
    fun change(to: Appearance, asTouch: Boolean = to.coverTouch.on) {
        trial = CoverTrial(asTouch, (trial?.count ?: 0) + 1)
        onChange(to)
    }
    val shown = openAlbum?.let { key -> albums.firstOrNull { it.key == key } }
    val picture = shown?.artworkUri ?: cover ?: albums.firstNotNullOfOrNull { it.artworkUri }
    val title: @Composable () -> Unit = { PageTitle(SettingsSubmenu.COVER.title, Modifier.padding(horizontal = 16.dp)) }
    val live: @Composable (Modifier) -> Unit = { modifier ->
        // It stays on this page, so it takes no part in the way covers travel between pages.
        CompositionLocalProvider(LocalFlowSurface provides null) {
            // Keeps a finger that slides over the cover, which would go back a page otherwise.
            TiltingCover(
                picture,
                modifier.dragAlong { },
                whole = true,
                material = appearance.materialOf(openAlbum) ?: appearance.coverMaterial,
                wear = appearance.coverWearPercent / 100f,
                depth = appearance.depthOf(openAlbum),
                trial = trial,
            ) { onShown ->
                RelayCover(picture, Modifier.fillMaxSize(), description = "Cover to try the options on", whole = true, travels = false, emptyLabel = "NO ARTWORK", onShown = onShown)
            }
        }
    }
    val choices: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            Setting("material for every album") {
                CoverMaterial.entries.forEach { Choice(it.label, appearance.coverMaterial == it) { change(appearance.copy(coverMaterial = it)) } }
            }
            val shine = appearance.coverShinePercent
            StepSlider("shine", "$shine%", shine, COVER_SHINE_PERCENT, 5) { change(appearance.copy(coverShinePercent = it)) }
            val wear = appearance.coverWearPercent
            StepSlider("wear", if (wear == 0) "none" else "$wear%", wear, COVER_WEAR_PERCENT, 10) { change(appearance.copy(coverWearPercent = it)) }
            if (depthIsDrawn) {
                SwitchRow("depth", appearance.coverDepth) { change(appearance.copy(coverDepth = it, albumDepths = emptyMap())) }
                BasicText(
                    "What stands in front moves more when the cover turns. It is found from the picture, so it suits some covers better than others. Hold a cover on now playing to change it for one album.",
                    style = RelayType.Metadata,
                )
                if (addOn != null) DepthFrom(appearance.depthSource, addOn, onGetAddOn, onRemoveAddOn) { change(appearance.copy(depthSource = it)) }
            }
            Turn("when you touch it", appearance.coverTouch) { change(appearance.copy(coverTouch = it), asTouch = true) }
            if (phoneCanMove) Turn("when you move the phone", appearance.coverPhone) { change(appearance.copy(coverPhone = it), asTouch = false) }
            Setting("albums with their own material") {
                Column(Modifier.fillMaxWidth()) {
                    appearance.albumMaterials.keys.forEach { key ->
                        val own = appearance.materialOf(key) ?: return@forEach
                        val name = albums.firstOrNull { it.key == key }?.title ?: albumNameIn(key)
                        Choice("$name: ${own.label}", openAlbum == key) { openAlbum = key.takeIf { openAlbum != key } }
                        if (openAlbum == key) Setting("material for $name") {
                            (listOf(null) + CoverMaterial.entries).forEach { material ->
                                Choice(materialName(material), own == material) {
                                    if (material == null) openAlbum = null
                                    change(appearance.withMaterial(key, material))
                                }
                            }
                        }
                    }
                    BasicText(
                        (if (appearance.albumMaterials.isEmpty()) "None yet. " else "") + "To choose one, hold the cover on now playing.",
                        style = RelayType.Metadata,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            Box(Modifier.padding(top = 14.dp)) { Rule() }
            Choice("Reset the cover options", null) {
                openAlbum = null
                val first = Appearance()
                change(
                    appearance.copy(
                        coverMaterial = first.coverMaterial,
                        albumMaterials = first.albumMaterials,
                        coverShinePercent = first.coverShinePercent,
                        coverWearPercent = first.coverWearPercent,
                        coverDepth = first.coverDepth,
                        depthSource = first.depthSource,
                        albumDepths = first.albumDepths,
                        coverTouch = first.coverTouch,
                        coverPhone = first.coverPhone,
                    ),
                )
            }
        }
    }
    if (LocalLandscape.current) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(330.dp)) {
                title()
                Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { live(Modifier.aspectRatio(1f)) }
            }
            choices(Modifier.weight(1f))
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            title()
            // Room around the cover, because the near side grows when it turns.
            Box(Modifier.fillMaxWidth().height(260.dp).padding(18.dp), contentAlignment = Alignment.Center) { live(Modifier.aspectRatio(1f)) }
            choices(Modifier.weight(1f))
        }
    }
}

/** The add-on that finds depth on covers. */
data class DepthAddOnState(
    val installed: Boolean = false,
    /** It is looking at a cover now. */
    val working: Boolean = false,
    /** Why the last cover got Relay's guess instead. */
    val problem: String? = null,
)

@Composable
private fun DepthFrom(source: DepthSource, addOn: DepthAddOnState, onGet: () -> Unit, onRemove: () -> Unit, onPick: (DepthSource) -> Unit) {
    Setting("what finds the depth") {
        DepthSource.entries.forEach { Choice(it.label, source == it) { onPick(it) } }
    }
    val chosen = source == DepthSource.DEPTH_ANYTHING
    if (chosen || addOn.installed) BasicText(
        when {
            !addOn.installed -> "Depth Anything is an AI model that finds people and objects. It comes as an add-on of about 36 MB and works on this phone, without the internet. Until it is installed, Relay guesses."
            !chosen -> "The Depth Anything add-on is installed and not in use."
            addOn.working -> "Working out this cover. Relay's guess is shown until it is done."
            addOn.problem != null -> addOn.problem
            else -> "Each cover is worked out once, on this phone, and then kept."
        },
        style = RelayType.Metadata,
    )
    if (addOn.installed) Choice("Remove the add-on", null, onClick = onRemove)
    else if (chosen) Choice("Install the add-on from a file", null, onClick = onGet)
}

/** On or off, and how far and how quickly. */
@Composable
private fun Turn(name: String, turn: CoverTurn, onChange: (CoverTurn) -> Unit) {
    SwitchRow(name, turn.on) { onChange(turn.copy(on = it)) }
    StepSlider("tilt", "${turn.degrees}°", turn.degrees, COVER_DEGREES, 1, turn.on) { onChange(turn.copy(degrees = it)) }
    StepSlider("speed", speedName(turn.speed), turn.speed, COVER_SPEED, 5, turn.on) { onChange(turn.copy(speed = it)) }
}

private fun speedName(speed: Int) = when {
    speed < 20 -> "very slow"
    speed < 45 -> "slow"
    speed < 60 -> "normal"
    speed < 85 -> "quick"
    else -> "very quick"
}
