package dev.relay.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.relay.music.extension.ExtensionCatalogEntry
import dev.relay.music.extension.ExtensionKind
import dev.relay.music.extension.RepositoryDescriptor
import dev.relay.music.extension.RepositoryLookup
import dev.relay.music.extension.keyFingerprint
import dev.relay.music.extension.repositoryDescriptorUrls
import dev.relay.music.extension.repositoryTrustError
import dev.relay.music.ui.ActionKind
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayType
import dev.relay.music.ui.relayBorder
import kotlinx.coroutines.launch

/**
 * Adding a repository: one address, a look at what is there, and one button to trust it. The
 * page never trusts by itself, also when a link from outside filled in the address.
 */
@Composable
internal fun AddRepositoryScreen(
    trusted: List<RepositoryDescriptor>,
    lookup: RepositoryLookup?,
    onLookUp: (String) -> Unit,
    onTrust: (RepositoryDescriptor) -> Unit,
    onOpenRepository: (RepositoryDescriptor) -> Unit,
) {
    Column(modifier = Modifier.pageScroll().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        PageTitle(ExtensionsSubmenu.REPOSITORIES.title)
        BasicText(
            "A repository is a list of music sources that someone keeps. You see what is in it before you trust it, and nothing is installed by itself.",
            style = RelayType.Metadata,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        AddRepositoryForm(trusted, lookup, onLookUp, onTrust, onOpenRepository)
    }
}

/** The address, the look at what is there and the button to trust it, without the page around them. */
@Composable
internal fun AddRepositoryForm(
    trusted: List<RepositoryDescriptor>,
    lookup: RepositoryLookup?,
    onLookUp: (String) -> Unit,
    onTrust: (RepositoryDescriptor) -> Unit,
    onOpenRepository: (RepositoryDescriptor) -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf(lookup?.address.orEmpty()) }
    var byHand by remember { mutableStateOf(false) }
    var trusting by remember { mutableStateOf<String?>(null) }
    // A link from outside looks its address up before this page has seen it.
    LaunchedEffect(lookup?.address) { lookup?.address?.let { address = it } }
    // Saving takes a moment; the repository's own page opens once it is really there.
    LaunchedEffect(trusted, trusting) {
        trusted.firstOrNull { it.id == trusting }?.let {
            trusting = null
            onOpenRepository(it)
        }
    }
    val trust: (RepositoryDescriptor) -> Unit = {
        trusting = it.id
        onTrust(it)
    }
    val shown = lookup?.takeIf { it.address == address.trim() }
    val found = shown?.repository
    val readable = repositoryDescriptorUrls(address).isNotEmpty()

    Column {
        RelayField(
            "ADDRESS",
            address,
            { address = it },
            hint = "owner/repo or a web address",
            kind = FieldKind.ADDRESS,
            onDone = { if (readable) onLookUp(address.trim()) },
        )
        if (address.isNotBlank() && !readable) {
            BasicText(
                "Type it as owner/repo, as on GitHub, or as an address that starts with https.",
                style = RelayType.Metadata.copy(color = RelayColors.Muted),
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction("PASTE", "Paste an address and look it up", true, {
                scope.launch {
                    val pasted = clipboard.readPlainText()?.trim().orEmpty()
                    if (pasted.isNotEmpty()) {
                        address = pasted
                        if (repositoryDescriptorUrls(pasted).isNotEmpty()) onLookUp(pasted)
                    }
                }
            }, Modifier.weight(1f))
            TransportAction(
                if (shown?.looking == true) "LOOKING…" else "LOOK UP",
                "Look up this repository",
                readable && shown?.looking != true,
                { onLookUp(address.trim()) },
                Modifier.weight(1f),
                kind = if (found == null) ActionKind.MAIN else ActionKind.NORMAL,
            )
        }
        if (found != null) {
            RepositoryReview(found, shown.extensions, shown.problem, trusted, trust, onOpenRepository)
        } else if (shown?.problem != null) {
            BasicText(
                shown.problem,
                style = RelayType.Metadata.copy(color = RelayColors.Danger),
                modifier = Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        TransportAction(
            if (byHand) "HIDE DETAILS" else "ENTER IT BY HAND",
            "Enter the repository's details by hand",
            true,
            { byHand = !byHand },
            Modifier.padding(top = 20.dp),
            kind = ActionKind.QUIET,
        )
        AnimatedVisibility(byHand) { RepositoryByHand(trusted, trust) }
    }
}

/** What a looked up repository is and offers, and the button that trusts it. */
@Composable
private fun RepositoryReview(
    repository: RepositoryDescriptor,
    extensions: List<ExtensionCatalogEntry>?,
    problem: String?,
    trusted: List<RepositoryDescriptor>,
    onTrust: (RepositoryDescriptor) -> Unit,
    onOpen: (RepositoryDescriptor) -> Unit,
) {
    val already = trusted.firstOrNull { it.id == repository.id && it.signingPublicKey == repository.signingPublicKey }
    val refusal = if (already == null) repositoryTrustError(trusted, repository) else null
    Column(
        modifier = Modifier.padding(top = 16.dp).fillMaxWidth().relayBorder().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            BasicText(repository.name, style = RelayType.HeroArtist.copy(fontSize = 24.sp, lineHeight = 28.sp))
            BasicText(repository.indexUrl.substringAfter("://").substringBefore("/"), style = RelayType.Kicker, modifier = Modifier.padding(top = 2.dp))
        }
        val sources = extensions?.filter { it.kind == ExtensionKind.SOURCE }
        when {
            sources == null -> BasicText(
                "Its list couldn't be read or checked: ${problem ?: "no answer."}",
                style = RelayType.Metadata.copy(color = RelayColors.Danger),
            )
            sources.isEmpty() -> BasicText("It has no sources yet.", style = RelayType.Metadata)
            else -> Column {
                BasicText(countLabel(sources.size, "source"), style = RelayType.Kicker)
                sources.take(SOURCES_NAMED).forEach { BasicText(it.name, style = RelayType.Metadata, modifier = Modifier.padding(top = 4.dp)) }
                if (sources.size > SOURCES_NAMED) {
                    BasicText(
                        "and ${sources.size - SOURCES_NAMED} more",
                        style = RelayType.Metadata.copy(color = RelayColors.Muted),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        repository.keyFingerprint()?.let { key ->
            Column {
                BasicText("key $key", style = RelayType.Kicker)
                BasicText(
                    "Compare this with the key its owner shows, if they show one.",
                    style = RelayType.Metadata.copy(color = RelayColors.Muted),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        when {
            already != null -> TransportAction("OPEN", "Open ${repository.name}", true, { onOpen(already) }, Modifier.fillMaxWidth(), kind = ActionKind.MAIN)
            refusal != null -> BasicText(refusal, style = RelayType.Metadata.copy(color = RelayColors.Danger))
            else -> TransportAction("TRUST AND ADD", "Trust ${repository.name} and add it", sources != null, { onTrust(repository) }, Modifier.fillMaxWidth(), kind = ActionKind.MAIN)
        }
        if (already != null) BasicText("You already trust this repository.", style = RelayType.Metadata)
    }
}

/** The four details of a repository, for one that has no address to look up. */
@Composable
private fun RepositoryByHand(trusted: List<RepositoryDescriptor>, onTrust: (RepositoryDescriptor) -> Unit) {
    var id by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var indexUrl by remember { mutableStateOf("") }
    var signingKey by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Column {
        RelayField("NAME", name, { name = it; error = null })
        RelayField("REPOSITORY ID", id, { id = it.lowercase(); error = null }, kind = FieldKind.ADDRESS)
        RelayField("ADDRESS OF ITS LIST", indexUrl, { indexUrl = it; error = null }, kind = FieldKind.ADDRESS)
        RelayField("PUBLIC KEY", signingKey, { signingKey = it; error = null }, kind = FieldKind.ADDRESS)
        TransportAction("TRUST AND ADD", "Trust the repository with these details", true, {
            val repository = RepositoryDescriptor(id.trim(), name.trim(), indexUrl.trim(), signingKey.trim())
            error = repositoryTrustError(trusted, repository)
            if (error == null) onTrust(repository)
        }, Modifier.fillMaxWidth().padding(top = 12.dp))
        error?.let { BasicText(it, style = RelayType.Metadata.copy(color = RelayColors.Danger), modifier = Modifier.padding(top = 8.dp)) }
    }
}

private const val SOURCES_NAMED = 6
