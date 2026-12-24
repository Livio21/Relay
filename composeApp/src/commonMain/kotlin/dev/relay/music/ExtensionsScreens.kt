package dev.relay.music

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.relay.music.extension.ExtensionCatalogEntry
import dev.relay.music.extension.ExtensionDownloadProgress
import dev.relay.music.extension.ExtensionKind
import dev.relay.music.extension.ExtensionSourceResults
import dev.relay.music.extension.InstalledExtension
import dev.relay.music.extension.RemoteTrackDownloadProgress
import dev.relay.music.extension.RepositoryDescriptor
import dev.relay.music.extension.SourceAccountStatus
import dev.relay.music.extension.SourceAccountUi
import dev.relay.music.extension.SourceBrowseRequest
import dev.relay.music.extension.SourceListing
import dev.relay.music.extension.SourceSearchField
import dev.relay.music.extension.SourceSettingDefinition
import dev.relay.music.extension.SourceSettingType
import dev.relay.music.extension.detailCatalogEntry
import dev.relay.music.extension.hostApiSupportLabel
import dev.relay.music.extension.isCompatible
import dev.relay.music.model.Playlist
import dev.relay.music.model.Track
import dev.relay.music.settings.RelaySettings
import dev.relay.music.ui.RelayColors
import dev.relay.music.ui.RelayIcon
import dev.relay.music.ui.RelayIcons
import dev.relay.music.ui.RelayType
import dev.relay.music.update.AvailableComponent
import dev.relay.music.update.ComponentIdentity
import dev.relay.music.update.ComponentUpdate
import dev.relay.music.update.ComponentUpdateStatus
import dev.relay.music.update.InstalledComponent
import dev.relay.music.update.findComponentUpdates
import dev.relay.music.update.toUpdatableComponentKind
import kotlinx.coroutines.delay

internal enum class ExtensionsSubmenu(val title: String) {
    REPOSITORIES("repositories"),
    SOURCE_SEARCH("search"),
    DETAILS("extension"),
    BROWSE_REPOSITORY("repository"),
}

internal enum class ExtensionsTab { SOURCES, INSTALLED, AVAILABLE, UPDATES }

private enum class RepositoryBrowseFilter(val label: String) {
    ALL("all"),
    INSTALLED("installed"),
    UPDATES("updates"),
    AVAILABLE("available"),
}

internal data class CatalogExtension(
    val repository: RepositoryDescriptor,
    val entry: ExtensionCatalogEntry,
)

/**
 * What an installed source's details open: the newest trusted catalog row when there is one
 * (so an available update is visible), otherwise the exact installed snapshot. An installed
 * source must stay openable when the catalog moved on or a refresh did not load its row.
 */
private fun InstalledExtension.detailCatalogExtension(
    settings: RelaySettings,
    repositoryCatalogs: Map<String, List<ExtensionCatalogEntry>>,
): CatalogExtension? {
    val repository = settings.trustedRepositories.firstOrNull { it.id == repositoryId } ?: return null
    val entry = detailCatalogEntry(repositoryCatalogs[repositoryId].orEmpty()) ?: return null
    return CatalogExtension(repository, entry)
}

private fun countLabel(count: Int, noun: String): String = "$count $noun${if (count == 1) "" else "s"}"

private fun InstalledExtension.asInstalledComponent() = InstalledComponent(
    identity = ComponentIdentity(kind.toUpdatableComponentKind(), repositoryId, extensionId),
    version = version,
)

private fun CatalogExtension.asAvailableComponent() = AvailableComponent(
    identity = ComponentIdentity(entry.kind.toUpdatableComponentKind(), repository.id, entry.id),
    version = entry.version,
    isCompatible = entry.isCompatible,
    payload = this,
)

@Composable
internal fun ExtensionsScreen(
    settings: RelaySettings,
    repositoryCatalogs: Map<String, List<ExtensionCatalogEntry>>,
    repositoryMessages: Map<String, String>,
    onAddTrustedRepository: (RepositoryDescriptor) -> Unit,
    onImportRepository: (String) -> Unit,
    onRemoveTrustedRepository: (String) -> Unit,
    onRefreshRepository: (RepositoryDescriptor) -> Unit,
    onInstallExtension: (RepositoryDescriptor, ExtensionCatalogEntry) -> Unit,
    onSetExtensionEnabled: (InstalledExtension, Boolean) -> Unit,
    onUninstallExtension: (InstalledExtension) -> Unit,
    importedRepository: RepositoryDescriptor?,
    repositoryImportMessage: String?,
    repositoryImportVersion: Long,
    submenu: ExtensionsSubmenu?,
    selectedTab: ExtensionsTab,
    selectedExtension: CatalogExtension?,
    browsedRepositoryId: String? = null,
    localTrackCount: Int = 0,
    localAlbumCount: Int = 0,
    onOpenLibrary: () -> Unit = {},
    onOpenRepository: (RepositoryDescriptor) -> Unit = {},
    onSubmenuChange: (ExtensionsSubmenu?) -> Unit,
    onTabChange: (ExtensionsTab) -> Unit,
    onExtensionSelected: (CatalogExtension) -> Unit,
    extensionSourceResults: List<ExtensionSourceResults>,
    extensionSourceMessage: String?,
    sourceSettingSchemas: Map<String, List<SourceSettingDefinition>>,
    sourceAccounts: Map<String, SourceAccountUi>,
    onLoadSourceSettings: (String) -> Unit,
    onSourceSettingsChange: (String, Map<String, String>) -> Unit,
    onSourceAccountAction: (String) -> Unit,
    onSourceAccountCancel: (String) -> Unit,
    onSearchExtensionSources: (SourceBrowseRequest) -> Unit,
    onTrackSelected: (Track) -> Unit,
    extensionDownload: ExtensionDownloadProgress?,
    remoteTrackDownload: RemoteTrackDownloadProgress?,
    downloadedRemoteTrackKeys: Set<String>,
    onRefreshExtensions: () -> Unit,
    onDownloadRemoteTrack: (Track) -> Unit,
    playlists: List<Playlist>,
    onAddToPlaylist: (Long, Track) -> Unit,
    onCreateAndAddToPlaylist: (String, Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onEnqueue: (Track) -> Unit,
    browsedExtensionId: String?,
    onBrowseExtension: (String) -> Unit,
    onOpenSupportUrl: (String) -> Unit,
) {
    when (submenu) {
        ExtensionsSubmenu.REPOSITORIES -> Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            PageTitle(submenu.title)
            RepositorySettings(
                settings = settings,
                repositoryCatalogs = repositoryCatalogs,
                repositoryMessages = repositoryMessages,
                onAddTrustedRepository = onAddTrustedRepository,
                onImportRepository = onImportRepository,
                onRemoveTrustedRepository = onRemoveTrustedRepository,
                importedRepository = importedRepository,
                repositoryImportMessage = repositoryImportMessage,
                repositoryImportVersion = repositoryImportVersion,
                onRefreshRepository = onRefreshRepository,
            )
        }
        ExtensionsSubmenu.SOURCE_SEARCH -> SourceSearchScreen(
            results = extensionSourceResults,
            message = extensionSourceMessage,
            extensionId = browsedExtensionId,
            onSearch = onSearchExtensionSources,
            onTrackSelected = onTrackSelected,
            remoteTrackDownload = remoteTrackDownload,
            downloadedRemoteTrackKeys = downloadedRemoteTrackKeys,
            onDownloadTrack = onDownloadRemoteTrack,
            playlists = playlists,
            onAddToPlaylist = onAddToPlaylist,
            onCreateAndAddToPlaylist = onCreateAndAddToPlaylist,
            onPlayNext = onPlayNext,
            onEnqueue = onEnqueue,
        )
        ExtensionsSubmenu.DETAILS -> selectedExtension?.let { extension ->
            ExtensionDetailsScreen(
                extension = extension,
                installed = settings.installedExtensions.firstOrNull {
                    it.repositoryId == extension.repository.id && it.extensionId == extension.entry.id
                },
                download = extensionDownload?.takeIf { it.extensionId == extension.entry.id },
                onInstallExtension = onInstallExtension,
                onSetExtensionEnabled = onSetExtensionEnabled,
                onUninstallExtension = onUninstallExtension,
                onBrowseExtension = onBrowseExtension,
                onOpenSupportUrl = onOpenSupportUrl,
                settingSchema = sourceSettingSchemas[extension.entry.id],
                settingValues = settings.sourceSettings[extension.entry.id].orEmpty(),
                account = sourceAccounts[extension.entry.id],
                onLoadSourceSettings = onLoadSourceSettings,
                onSourceSettingsChange = onSourceSettingsChange,
                onSourceAccountAction = { onSourceAccountAction(extension.entry.id) },
                onSourceAccountCancel = { onSourceAccountCancel(extension.entry.id) },
            )
        }
        ExtensionsSubmenu.BROWSE_REPOSITORY -> {
            val repository = settings.trustedRepositories.firstOrNull { it.id == browsedRepositoryId }
            if (repository == null) {
                SourcesRootScreen(
                    settings = settings,
                    repositoryCatalogs = repositoryCatalogs,
                    repositoryMessages = repositoryMessages,
                    onOpenRepositories = { onSubmenuChange(ExtensionsSubmenu.REPOSITORIES) },
                    onOpenRepository = onOpenRepository,
                    onOpenSourceSearch = { onSubmenuChange(ExtensionsSubmenu.SOURCE_SEARCH) },
                    onExtensionSelected = onExtensionSelected,
                    onRefreshAll = onRefreshExtensions,
                    onUninstallExtension = onUninstallExtension,
                    onInstallExtension = onInstallExtension,
                    onSetExtensionEnabled = onSetExtensionEnabled,
                    extensionDownload = extensionDownload,
                    localTrackCount = localTrackCount,
                    localAlbumCount = localAlbumCount,
                    onOpenLibrary = onOpenLibrary,
                )
            } else {
                RepositoryBrowseScreen(
                    repository = repository,
                    settings = settings,
                    repositoryCatalogs = repositoryCatalogs,
                    repositoryMessages = repositoryMessages,
                    onRefresh = { onRefreshRepository(repository) },
                    onOpenSourceSearch = { onSubmenuChange(ExtensionsSubmenu.SOURCE_SEARCH) },
                    onExtensionSelected = onExtensionSelected,
                    onInstallExtension = onInstallExtension,
                    onSetExtensionEnabled = onSetExtensionEnabled,
                    onUninstallExtension = onUninstallExtension,
                    extensionDownload = extensionDownload,
                )
            }
        }
        null -> SourcesRootScreen(
            settings = settings,
            repositoryCatalogs = repositoryCatalogs,
            repositoryMessages = repositoryMessages,
            onOpenRepositories = { onSubmenuChange(ExtensionsSubmenu.REPOSITORIES) },
            onOpenRepository = onOpenRepository,
            onOpenSourceSearch = { onSubmenuChange(ExtensionsSubmenu.SOURCE_SEARCH) },
            onExtensionSelected = onExtensionSelected,
            onRefreshAll = onRefreshExtensions,
            onUninstallExtension = onUninstallExtension,
            onInstallExtension = onInstallExtension,
            onSetExtensionEnabled = onSetExtensionEnabled,
            extensionDownload = extensionDownload,
            localTrackCount = localTrackCount,
            localAlbumCount = localAlbumCount,
            onOpenLibrary = onOpenLibrary,
        )
    }
}

@Composable
internal fun ExtensionCatalogScreen(
    settings: RelaySettings,
    repositoryCatalogs: Map<String, List<ExtensionCatalogEntry>>,
    selectedTab: ExtensionsTab,
    onTabChange: (ExtensionsTab) -> Unit,
    onOpenRepositories: () -> Unit,
    onOpenSourceSearch: () -> Unit,
    onExtensionSelected: (CatalogExtension) -> Unit,
    repositoryMessages: Map<String, String>,
    onRefreshAll: () -> Unit,
    onUninstallExtension: (InstalledExtension) -> Unit,
    onInstallExtension: (RepositoryDescriptor, ExtensionCatalogEntry) -> Unit,
    onSetExtensionEnabled: (InstalledExtension, Boolean) -> Unit,
    extensionDownload: ExtensionDownloadProgress?,
    onBrowseExtension: (String) -> Unit,
) {
    var extensionQuery by remember { mutableStateOf("") }
    val scrollState = rememberScrollState()
    var pullDistance by remember { mutableFloatStateOf(0f) }
    val refreshThreshold = with(LocalDensity.current) { 72.dp.toPx() }
    val refreshing = repositoryMessages.values.any { it == "REFRESHING…" }
    val catalogExtensions = settings.trustedRepositories.flatMap { repository ->
        repositoryCatalogs[repository.id].orEmpty().map { entry -> CatalogExtension(repository, entry) }
    }
    val matchingExtensions = catalogExtensions.filter { catalogExtension ->
        extensionQuery.isBlank() || listOf(
            catalogExtension.entry.name,
            catalogExtension.entry.id,
            catalogExtension.repository.name,
        ).any { value -> value.contains(extensionQuery.trim(), ignoreCase = true) }
    }
    val componentUpdates = findComponentUpdates(
        installed = settings.installedExtensions.map(InstalledExtension::asInstalledComponent),
        candidates = catalogExtensions.map(CatalogExtension::asAvailableComponent),
    )
    val updatesByIdentity = componentUpdates.associateBy { it.candidate.identity }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(refreshing, refreshThreshold) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, amount ->
                        if (!refreshing && scrollState.value == 0 && amount > 0) pullDistance += amount
                    },
                    onDragEnd = {
                        if (pullDistance >= refreshThreshold) onRefreshAll()
                        pullDistance = 0f
                    },
                    onDragCancel = { pullDistance = 0f },
                )
            }
            .verticalScroll(scrollState)
            .padding(16.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            ExtensionsTab.entries.forEach { tab ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "Show ${tab.name.lowercase()} extensions" }
                        .clickable(role = Role.Tab, onClick = { onTabChange(tab) }),
                ) {
                    BasicText(
                        text = tab.name.lowercase(),
                        style = RelayType.HeroArtist.copy(
                            fontSize = 18.sp,
                            lineHeight = 20.sp,
                            color = if (tab == selectedTab) RelayColors.Signal else RelayColors.Muted,
                        ),
                        maxLines = 1,
                        modifier = Modifier.padding(vertical = 14.dp),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(if (tab == selectedTab) RelayColors.Signal else Color.Transparent),
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            SourceAction(
                label = "repositories",
                description = "Manage trusted extension repositories",
                enabled = true,
                onClick = onOpenRepositories,
                modifier = Modifier.weight(1f),
            )
            SourceAction(
                label = "refresh",
                description = "Refresh all trusted extension repositories",
                enabled = !refreshing,
                onClick = onRefreshAll,
                modifier = Modifier.weight(1f),
            )
        }
        if (pullDistance > 0f || refreshing) {
            BasicText(
                text = if (refreshing) "REFRESHING…" else "RELEASE TO REFRESH",
                style = RelayType.Utility.copy(color = RelayColors.Muted),
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        when (selectedTab) {
            ExtensionsTab.SOURCES -> {
                SourceAction(
                    label = "global search",
                    description = "Search every enabled source at once",
                    enabled = true,
                    onClick = onOpenSourceSearch,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                val sources = settings.installedExtensions.filter { it.enabled && it.kind == ExtensionKind.SOURCE }
                if (sources.isEmpty()) {
                    BasicText(
                        "No enabled source extensions. Install one from Available.",
                        style = RelayType.Metadata,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                } else {
                    sources.forEach { installed ->
                        val name = installed.catalogSnapshot?.name ?: catalogExtensions.firstOrNull {
                            it.repository.id == installed.repositoryId && it.entry.id == installed.extensionId
                        }?.entry?.name ?: installed.extensionId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .semantics { contentDescription = "Browse $name" }
                                .clickable(role = Role.Button) { onBrowseExtension(installed.extensionId) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                BasicText(name, style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp))
                                BasicText(
                                    "${installed.version} · browse",
                                    style = RelayType.Kicker,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 20.dp)
                        }
                        Rule()
                    }
                }
            }
            ExtensionsTab.INSTALLED -> {
                if (settings.installedExtensions.isEmpty()) {
                    BasicText(
                        "No extensions are installed.",
                        style = RelayType.Metadata,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                } else {
                    settings.installedExtensions.forEach { installed ->
                        InstalledExtensionRow(
                            installed = installed,
                            catalogExtension = installed.detailCatalogExtension(settings, repositoryCatalogs),
                            componentUpdate = componentUpdates.firstOrNull {
                                it.installed.identity == installed.asInstalledComponent().identity
                            },
                            orphaned = settings.trustedRepositories.none { it.id == installed.repositoryId },
                            download = extensionDownload?.takeIf { it.extensionId == installed.extensionId },
                            onOpen = onExtensionSelected,
                            onSetEnabled = onSetExtensionEnabled,
                            onUninstall = onUninstallExtension,
                        )
                    }
                }
            }
            ExtensionsTab.AVAILABLE -> {
                MetadataField("SEARCH EXTENSIONS", extensionQuery, { extensionQuery = it })
                if (settings.trustedRepositories.isEmpty()) {
                    BasicText(
                        "Add a trusted HTTPS repository to browse its signed catalog.",
                        style = RelayType.Metadata,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                } else if (matchingExtensions.isEmpty()) {
                    BasicText(
                        "No matching extensions. Refresh a repository to retrieve its current catalog.",
                        style = RelayType.Metadata,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                } else {
                    matchingExtensions.sortedByDescending { it.entry.isCompatible }.forEach { extension ->
                        val installed = settings.installedExtensions.firstOrNull {
                            it.repositoryId == extension.repository.id && it.extensionId == extension.entry.id
                        }
                        val update = updatesByIdentity[extension.asAvailableComponent().identity]
                        CatalogExtensionRow(
                            extension = extension,
                            onClick = onExtensionSelected,
                            badge = when {
                                installed == null -> null
                                update == null -> "INSTALLED"
                                else -> update.status.displayName()
                            },
                        )
                    }
                }
            }
            ExtensionsTab.UPDATES -> if (componentUpdates.isEmpty()) {
                BasicText("No updates found.", style = RelayType.Metadata, modifier = Modifier.padding(top = 16.dp))
            } else {
                componentUpdates.forEach { update ->
                    val extension = update.candidate.payload
                    CatalogExtensionRow(
                        extension = extension,
                        onClick = onExtensionSelected,
                        download = extensionDownload?.takeIf { it.extensionId == extension.entry.id },
                        badge = update.status.displayName(),
                        actionLabel = "UPDATE".takeIf { update.isActionable },
                        onAction = { onInstallExtension(extension.repository, extension.entry) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogExtensionRow(
    extension: CatalogExtension,
    onClick: (CatalogExtension) -> Unit,
    badge: String? = null,
    download: ExtensionDownloadProgress? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .semantics { contentDescription = "Inspect ${extension.entry.name}" }
            .clickable(role = Role.Button) { onClick(extension) }
            .padding(vertical = 8.dp),
    ) {
        BasicText(
            extension.entry.name,
            style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp),
        )
        BasicText(
            listOfNotNull(
                extension.entry.version,
                extension.entry.kind.name.replace('_', ' ').lowercase(),
                extension.repository.name,
                "incompatible".takeUnless { extension.entry.isCompatible },
                badge?.lowercase(),
            ).joinToString(" · "),
            style = RelayType.Kicker,
            modifier = Modifier.padding(top = 2.dp),
        )
        when {
            download != null -> ExtensionDownloadBar(download)
            actionLabel != null && onAction != null -> TransportAction(
                label = actionLabel,
                description = "$actionLabel ${extension.entry.name}",
                enabled = true,
                onClick = onAction,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
    Rule()
}

@Composable
private fun InstalledExtensionRow(
    installed: InstalledExtension,
    catalogExtension: CatalogExtension?,
    componentUpdate: ComponentUpdate<CatalogExtension>?,
    orphaned: Boolean,
    download: ExtensionDownloadProgress?,
    onOpen: (CatalogExtension) -> Unit,
    onSetEnabled: (InstalledExtension, Boolean) -> Unit,
    onUninstall: (InstalledExtension) -> Unit,
) {
    val isThemePack = installed.kind == ExtensionKind.THEME_PACK
    val name = installed.catalogSnapshot?.name ?: catalogExtension?.entry?.name ?: installed.extensionId
    val openable = catalogExtension != null
    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .then(
                    if (catalogExtension == null) Modifier else Modifier
                        .semantics { contentDescription = "Open $name details" }
                        .clickable(role = Role.Button) { onOpen(catalogExtension) },
                )
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                BasicText(name, style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp))
                BasicText(
                    listOfNotNull(
                        installed.version,
                        if (isThemePack) "installed" else if (installed.enabled) "enabled" else "disabled",
                        "orphaned".takeIf { orphaned },
                        componentUpdate?.candidate?.version?.let { "${componentUpdate.status.displayName().lowercase()} $it" },
                    ).joinToString(" · "),
                    style = RelayType.Kicker,
                    modifier = Modifier.padding(top = 2.dp),
                )
                installed.disabledReason?.takeUnless { isThemePack }?.let { reason ->
                    BasicText(reason, style = RelayType.Metadata, modifier = Modifier.padding(top = 4.dp))
                }
                if (orphaned) {
                    BasicText(
                        "Repository removed. This extension will not receive updates.",
                        style = RelayType.Metadata,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            if (openable) {
                RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
            }
        }
        if (download != null) ExtensionDownloadBar(download)
        // A row without an openable detail (orphaned or an unresolved catalog row) still
        // needs its own controls; every normal source row manages them from its details.
        if (!openable) {
            if (!isThemePack) TransportAction(
                label = if (installed.enabled) "DISABLE" else "ENABLE",
                description = "${if (installed.enabled) "Disable" else "Enable"} $name",
                enabled = download == null,
                onClick = { onSetEnabled(installed, !installed.enabled) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            if (orphaned || isThemePack) TransportAction(
                label = if (isThemePack) "REMOVE" else "UNINSTALL",
                description = if (isThemePack) "Remove theme pack $name" else "Uninstall orphaned extension $name",
                enabled = download == null && (isThemePack || installed.androidPackageName != null),
                onClick = { onUninstall(installed) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
    Rule()
}

private fun ComponentUpdateStatus.displayName(): String = when (this) {
    ComponentUpdateStatus.CURRENT -> "INSTALLED"
    ComponentUpdateStatus.UPDATE_AVAILABLE -> "UPDATE AVAILABLE"
    ComponentUpdateStatus.VERSION_CHANGE -> "VERSION CHANGE"
    ComponentUpdateStatus.DOWNGRADE -> "OLDER VERSION"
    ComponentUpdateStatus.INCOMPATIBLE -> "INCOMPATIBLE"
}

@Composable
private fun ExtensionDetailsScreen(
    extension: CatalogExtension,
    installed: InstalledExtension?,
    download: ExtensionDownloadProgress?,
    onInstallExtension: (RepositoryDescriptor, ExtensionCatalogEntry) -> Unit,
    onSetExtensionEnabled: (InstalledExtension, Boolean) -> Unit,
    onUninstallExtension: (InstalledExtension) -> Unit,
    onBrowseExtension: (String) -> Unit,
    onOpenSupportUrl: (String) -> Unit,
    settingSchema: List<SourceSettingDefinition>?,
    settingValues: Map<String, String>,
    account: SourceAccountUi?,
    onLoadSourceSettings: (String) -> Unit,
    onSourceSettingsChange: (String, Map<String, String>) -> Unit,
    onSourceAccountAction: () -> Unit,
    onSourceAccountCancel: () -> Unit,
) {
    val entry = extension.entry
    val isThemePack = entry.kind == ExtensionKind.THEME_PACK
    val source = entry.kind == ExtensionKind.SOURCE
    val installedCurrent = installed?.version == entry.version
    // Browsing follows the installed, enabled source, not whichever catalog version is open:
    // an available update is an offer beside the source, never a gate on using it.
    val sourceReady = source && installed?.enabled == true
    val permissions = entry.permissions
        .joinToString(" · ") { permission -> permission.name.replace('_', ' ') }
        .ifBlank { "none" }
    val sourceSetupLoading = sourceReady && settingSchema == null
    var showDetails by remember(entry.id) { mutableStateOf(false) }

    LaunchedEffect(entry.id, installed?.version, installed?.enabled, source) {
        if (source && installed?.enabled == true) onLoadSourceSettings(entry.id)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        PageTitle(entry.name)
        BasicText(
            buildString {
                if (installed != null) {
                    append(if (installed.enabled) "enabled" else "disabled")
                    append(" · installed ")
                    append(installed.version)
                } else {
                    append(entry.version)
                    append(" · ")
                    append(formatFileSize(entry.artifactSizeBytes))
                    append(" · ")
                    append(if (entry.isCompatible) "compatible" else "incompatible")
                }
            },
            style = RelayType.Kicker,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (installed != null) {
            installed.disabledReason?.takeUnless { isThemePack }?.let { reason ->
                BasicText(reason, style = RelayType.Metadata, modifier = Modifier.padding(top = 4.dp))
            }
        }
        BasicText(
            if (source) "search · browse" else entry.kind.name.replace('_', ' ').lowercase(),
            style = RelayType.Kicker.copy(color = RelayColors.Signal),
            modifier = Modifier.padding(top = 4.dp),
        )

        if (!entry.isCompatible) {
            BasicText(
                "Requires extension API ${entry.api.minimum}–${entry.api.maximum}; this Relay supports ${entry.hostApiSupportLabel}.",
                style = RelayType.Metadata.copy(color = RelayColors.Danger),
                modifier = Modifier.padding(top = 12.dp),
            )
        } else if (download == null) {
            when {
                sourceReady && sourceSetupLoading -> TransportAction(
                    label = "LOADING SOURCE…",
                    description = "Loading source setup for ${entry.name}",
                    enabled = false,
                    onClick = {},
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                )
                sourceReady && account != null && account.status == SourceAccountStatus.PENDING -> TransportAction(
                    label = "OPEN ${account.providerName.uppercase()} AGAIN",
                    description = "Open ${account.providerName} sign-in in the browser again",
                    enabled = true,
                    onClick = onSourceAccountAction,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                )
                sourceReady && account != null && account.status != SourceAccountStatus.CONNECTED -> TransportAction(
                    label = "SIGN IN WITH ${account.providerName.uppercase()}",
                    description = "Sign in with ${account.providerName}",
                    enabled = true,
                    onClick = onSourceAccountAction,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                )
                sourceReady -> TransportAction(
                    label = "BROWSE MUSIC",
                    description = "Browse music from ${entry.name}",
                    enabled = true,
                    onClick = { onBrowseExtension(entry.id) },
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                )
                installed != null && !installed.enabled && source -> TransportAction(
                    label = "ENABLE SOURCE",
                    description = "Enable ${entry.name} after verification",
                    enabled = true,
                    onClick = { onSetExtensionEnabled(installed, true) },
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                )
                installed == null && isThemePack -> TransportAction(
                    label = "INSTALL THEME",
                    description = "Download, verify and apply the data-only theme pack ${entry.name}",
                    enabled = true,
                    onClick = { onInstallExtension(extension.repository, entry) },
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                )
                installed == null && entry.androidPackageName != null -> TransportAction(
                    label = "INSTALL SOURCE",
                    description = "Download and verify ${entry.name} before Android installation confirmation",
                    enabled = true,
                    onClick = { onInstallExtension(extension.repository, entry) },
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                )
                installed == null -> BasicText(
                    "This catalog artifact is not an Android APK.",
                    style = RelayType.Metadata,
                    modifier = Modifier.padding(top = 14.dp),
                )
                else -> Unit
            }
        } else {
            ExtensionDownloadBar(download)
        }

        if (sourceReady && account != null && account.status == SourceAccountStatus.PENDING) {
            account.message?.let { message ->
                BasicText(
                    message,
                    style = RelayType.Metadata,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
            TransportAction(
                label = "CANCEL SIGN-IN",
                description = "Cancel ${account.providerName} sign-in",
                enabled = download == null,
                onClick = onSourceAccountCancel,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        } else if (sourceReady && account != null && account.status == SourceAccountStatus.ERROR) {
            account.message?.let { message ->
                BasicText(
                    message,
                    style = RelayType.Metadata.copy(color = RelayColors.Danger),
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }

        if (installed?.enabled == true && source) {
            SourceSettingsSection(
                extensionId = entry.id,
                schema = settingSchema,
                values = settingValues,
                onChange = onSourceSettingsChange,
            )
        }

        if (sourceReady && account != null && account.status == SourceAccountStatus.CONNECTED) {
            BasicText(
                "${account.providerName.uppercase()} ACCOUNT",
                style = RelayType.Kicker,
                modifier = Modifier.padding(top = 22.dp),
            )
            TransportAction(
                label = "SIGN OUT OF ${account.providerName.uppercase()}",
                description = "Sign out of ${account.providerName}",
                enabled = download == null,
                onClick = onSourceAccountAction,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }

        if (installed != null && !installedCurrent && entry.isCompatible && download == null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BasicText(
                    "${installed.version} → ${entry.version}",
                    style = RelayType.Track.copy(fontSize = 18.sp, lineHeight = 22.sp, color = RelayColors.Paper),
                    modifier = Modifier.weight(1f),
                )
                TransportAction(
                    label = "UPDATE",
                    description = "Update ${entry.name} to ${entry.version}",
                    enabled = true,
                    onClick = { onInstallExtension(extension.repository, entry) },
                    modifier = Modifier.width(112.dp),
                )
            }
        }

        if (installed != null) {
            val canDisable = source && installed.enabled
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (canDisable) TransportAction(
                    label = "DISABLE SOURCE",
                    description = "Disable ${entry.name}",
                    enabled = download == null,
                    onClick = { onSetExtensionEnabled(installed, false) },
                    modifier = Modifier.weight(1f),
                )
                TransportAction(
                    label = if (isThemePack) "REMOVE THEME" else "UNINSTALL",
                    description = if (isThemePack) "Remove ${entry.name} from Relay" else "Uninstall ${entry.name} with Android confirmation",
                    enabled = download == null && (isThemePack || installed.androidPackageName != null),
                    onClick = { onUninstallExtension(installed) },
                    modifier = if (canDisable) Modifier.weight(1f) else Modifier.fillMaxWidth(),
                )
            }
        }

        entry.supportUrl?.let { supportUrl ->
            TransportAction(
                label = "SUPPORT",
                description = "Open the support page for ${entry.name}",
                enabled = true,
                onClick = { onOpenSupportUrl(supportUrl) },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(top = 16.dp)
                .semantics {
                    contentDescription = if (showDetails) {
                        "Hide repository and signature details"
                    } else {
                        "Show repository and signature details"
                    }
                }
                .clickable(role = Role.Button) { showDetails = !showDetails },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                "repository & signature details",
                style = RelayType.Kicker.copy(color = RelayColors.Paper),
                modifier = Modifier.weight(1f),
            )
            RelayIcon(
                if (showDetails) RelayIcons.ChevronDown else RelayIcons.ChevronRight,
                null,
                tint = RelayColors.Muted,
                size = 18.dp,
            )
        }
        if (showDetails) {
            BasicText(
                "signed by ${extension.repository.name}",
                style = RelayType.Metadata.copy(color = RelayColors.Paper),
                modifier = Modifier.padding(top = 4.dp),
            )
            BasicText(
                "Relay verifies the repository signature and this source's declared permissions. " +
                    "The repository and source authors are responsible for their content.",
                style = RelayType.Metadata,
                modifier = Modifier.padding(top = 4.dp),
            )
            ExtensionDetail("repository", extension.repository.name)
            ExtensionDetail("type", entry.kind.name.replace('_', ' ').lowercase())
            ExtensionDetail("api", "${entry.api.minimum}–${entry.api.maximum}")
            ExtensionDetail("permissions", permissions)
            ExtensionDetail("signer", "P-256 key trusted for ${extension.repository.name}")
            entry.androidPackageName?.let { ExtensionDetail("android package", it) }
            entry.androidSigningCertificateSha256?.let { ExtensionDetail("apk signer", it) }
            ExtensionDetail("artifact", entry.artifactUrl)
            ExtensionDetail("artifact size", formatFileSize(entry.artifactSizeBytes))
            installed?.let {
                ExtensionDetail("status", if (it.enabled) "enabled" else "disabled${it.disabledReason?.let { reason -> " — $reason" }.orEmpty()}")
            }
        }
    }
}

/**
 * Schema-driven source preferences, Mihon-style: the source declares fields, Relay renders and
 * stores them. Values persist per extension and are handed back on every source load.
 */
@Composable
private fun SourceSettingsSection(
    extensionId: String,
    schema: List<SourceSettingDefinition>?,
    values: Map<String, String>,
    onChange: (String, Map<String, String>) -> Unit,
) {
    when {
        schema == null -> BasicText(
            "LOADING SOURCE SETTINGS…",
            style = RelayType.Utility.copy(color = RelayColors.Muted),
            modifier = Modifier.padding(top = 16.dp),
        )
        schema.isEmpty() -> Unit
        else -> {
            BasicText(
                "source settings",
                style = RelayType.SectionTitle.copy(fontSize = 28.sp, lineHeight = 30.sp),
                modifier = Modifier.padding(top = 24.dp, bottom = 4.dp),
            )
            schema.forEach { definition ->
                val current = values[definition.id] ?: definition.defaultValue
                when (definition.type) {
                    SourceSettingType.TEXT -> MetadataField(definition.label.uppercase(), current) { value ->
                        onChange(extensionId, values + (definition.id to value.take(1_024)))
                    }
                    SourceSettingType.TOGGLE -> SettingsChoice(
                        label = definition.label.uppercase(),
                        value = if (current == "true") "ON" else "OFF",
                        description = "Toggle ${definition.label}",
                        onClick = {
                            onChange(extensionId, values + (definition.id to if (current == "true") "false" else "true"))
                        },
                    )
                    SourceSettingType.CHOICE -> SettingsChoice(
                        label = definition.label.uppercase(),
                        value = current.ifEmpty { definition.choices.firstOrNull().orEmpty() }.uppercase(),
                        description = "Cycle ${definition.label}",
                        onClick = {
                            val index = definition.choices.indexOf(current.ifEmpty { definition.choices.firstOrNull() })
                            val next = definition.choices[(index + 1).mod(definition.choices.size)]
                            onChange(extensionId, values + (definition.id to next))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ExtensionDownloadBar(progress: ExtensionDownloadProgress) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        BasicText(
            "DOWNLOADING ${progress.name} ${(progress.fraction * 100).toInt()}%",
            style = RelayType.Utility.copy(color = RelayColors.Muted),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(RelayColors.Line)
                .padding(0.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.fraction)
                    .fillMaxHeight()
                    .background(RelayColors.Signal),
            )
        }
    }
}

@Composable
private fun ExtensionDetail(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        BasicText(
            label.lowercase(),
            style = RelayType.Kicker,
            modifier = Modifier.width(112.dp),
        )
        BasicText(
            value,
            style = RelayType.Metadata.copy(color = RelayColors.Paper),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SourceSearchScreen(
    results: List<ExtensionSourceResults>,
    message: String?,
    extensionId: String?,
    onSearch: (SourceBrowseRequest) -> Unit,
    onTrackSelected: (Track) -> Unit,
    remoteTrackDownload: RemoteTrackDownloadProgress?,
    downloadedRemoteTrackKeys: Set<String>,
    onDownloadTrack: (Track) -> Unit,
    playlists: List<Playlist> = emptyList(),
    onAddToPlaylist: (Long, Track) -> Unit = { _, _ -> },
    onCreateAndAddToPlaylist: (String, Track) -> Unit = { _, _ -> },
    onPlayNext: (Track) -> Unit = {},
    onEnqueue: (Track) -> Unit = {},
) {
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var pickerTrack by remember { mutableStateOf<Track?>(null) }
    var query by remember { mutableStateOf("") }
    var field by remember { mutableStateOf(SourceSearchField.ALL) }
    // Selected browse listing: the extension that owns it plus the listing itself.
    var listing by remember { mutableStateOf<Pair<String, SourceListing>?>(null) }
    var expandedSourceIds by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(query, field, extensionId, listing) {
        delay(300)
        onSearch(
            SourceBrowseRequest(
                query = query,
                field = field,
                extensionId = listing?.first ?: extensionId,
                listingId = listing?.second?.id,
            ),
        )
    }
    LaunchedEffect(results, query, field) {
        if (query.isNotBlank()) expandedSourceIds = results.mapTo(linkedSetOf()) { it.extensionId }
    }
    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        PageTitle("search")
        MetadataField("SEARCH MUSIC", query, { query = it; listing = null })
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            SourceSearchField.entries.forEach { candidate ->
                BasicText(
                    text = candidate.name,
                    style = RelayType.Utility.copy(color = if (candidate == field) RelayColors.Signal else RelayColors.Muted),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .border(1.dp, RelayColors.Line)
                        .clickable(role = Role.Tab) { field = candidate }
                        .padding(horizontal = 6.dp, vertical = 13.dp),
                )
            }
        }
        message?.let { BasicText(it, style = RelayType.Metadata, modifier = Modifier.padding(top = 12.dp)) }
        results.forEach { result ->
            val expanded = result.extensionId in expandedSourceIds
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .border(1.dp, RelayColors.Line),
            ) {
                BasicText(
                    text = result.extensionName,
                    style = RelayType.Track,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(role = Role.Button) {
                            expandedSourceIds = if (expanded) expandedSourceIds - result.extensionId else expandedSourceIds + result.extensionId
                        }
                        .padding(horizontal = 12.dp, vertical = 16.dp),
                )
                if (expanded) {
                    if (result.listings.isNotEmpty() && query.isBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            result.listings.forEach { candidate ->
                                val selected = listing?.first == result.extensionId && listing?.second?.id == candidate.id
                                BasicText(
                                    text = candidate.name.uppercase(),
                                    style = RelayType.Utility.copy(color = if (selected) RelayColors.Signal else RelayColors.Muted),
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .heightIn(min = 44.dp)
                                        .border(1.dp, if (selected) RelayColors.Signal else RelayColors.Line)
                                        .clickable(role = Role.Tab) {
                                            listing = if (selected) null else result.extensionId to candidate
                                        }
                                        .padding(horizontal = 10.dp, vertical = 13.dp),
                                )
                            }
                        }
                    }
                    result.tracks.forEach { track ->
                        val downloading = remoteTrackDownload?.takeIf {
                            it.sourceId == track.sourceId && it.trackId == track.id
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            track.artworkUri?.let { artwork ->
                                AsyncImage(
                                    model = artwork,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .size(40.dp)
                                        .border(1.dp, RelayColors.Line),
                                )
                            }
                            BasicText(
                                text = listOfNotNull(
                                    "${track.title} — ${track.artist}",
                                    track.album,
                                    track.durationMs?.let(::formatDuration),
                                ).joinToString(" · "),
                                style = RelayType.Metadata,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .combinedClickable(
                                        role = Role.Button,
                                        onClick = { onTrackSelected(track) },
                                        onLongClick = { menuTrack = track },
                                    )
                                    .padding(vertical = 14.dp),
                            )
                            when {
                                trackKey(track) in downloadedRemoteTrackKeys -> BasicText(
                                    "DOWNLOADED",
                                    style = RelayType.Utility.copy(color = RelayColors.Muted),
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                                downloading != null -> BasicText(
                                    if (downloading.totalBytes > 0) "${(downloading.fraction * 100).toInt()}%" else "DOWNLOADING",
                                    style = RelayType.Utility.copy(color = RelayColors.Signal),
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                                else -> TransportAction(
                                    "DOWNLOAD",
                                    "Download ${track.title} for offline playback",
                                    true,
                                    { onDownloadTrack(track) },
                                    Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                    if (result.hasNextPage && result.tracks.isNotEmpty()) {
                        BasicText(
                            text = "LOAD MORE",
                            style = RelayType.Utility.copy(color = RelayColors.Signal),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Button) {
                                    onSearch(
                                        SourceBrowseRequest(
                                            query = query,
                                            field = field,
                                            extensionId = result.extensionId,
                                            listingId = listing?.takeIf { it.first == result.extensionId }?.second?.id,
                                            page = result.page + 1,
                                        ),
                                    )
                                }
                                .padding(horizontal = 12.dp, vertical = 15.dp),
                        )
                    }
                }
            }
        }
    }
        menuTrack?.let { track ->
            SourceTrackOptionsMenu(
                track = track,
                onAddToPlaylist = { pickerTrack = track; menuTrack = null },
                onPlayNext = { onPlayNext(track); menuTrack = null },
                onEnqueue = { onEnqueue(track); menuTrack = null },
                onDismiss = { menuTrack = null },
            )
        }
        pickerTrack?.let { track ->
            PlaylistPickerOverlay(
                what = track.title,
                playlists = playlists,
                onPick = { playlistId -> onAddToPlaylist(playlistId, track); pickerTrack = null },
                onCreateAndAdd = { name -> onCreateAndAddToPlaylist(name, track); pickerTrack = null },
                onDismiss = { pickerTrack = null },
            )
        }
    }
}

@Composable
private fun BoxScope.SourceTrackOptionsMenu(
    track: Track,
    onAddToPlaylist: () -> Unit,
    onPlayNext: () -> Unit,
    onEnqueue: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(RelayColors.Panel)
            .border(1.dp, RelayColors.Line)
            .padding(12.dp),
    ) {
        BasicText(track.title, style = RelayType.Track)
        BasicText(track.artist, style = RelayType.Metadata, modifier = Modifier.padding(top = 4.dp))
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TransportAction("PLAYLIST", "Add ${track.title} to a playlist", true, onAddToPlaylist, Modifier.weight(1f))
            TransportAction("PLAY NEXT", "Play ${track.title} after the current track", true, onPlayNext, Modifier.weight(1f))
            TransportAction("QUEUE", "Add ${track.title} to the end of the queue", true, onEnqueue, Modifier.weight(1f))
        }
        TransportAction("CLOSE", "Close track options", true, onDismiss, Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}


@Composable
private fun SourceAction(
    label: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = description }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = label,
            style = RelayType.HeroArtist.copy(
                fontSize = 18.sp,
                lineHeight = 20.sp,
                color = if (enabled) RelayColors.Paper else RelayColors.Muted,
            ),
            maxLines = 1,
        )
    }
}

/** The sources section: the sources you can play from on one tab, the repositories they come from on the other. */
@Composable
private fun SourcesRootScreen(
    settings: RelaySettings,
    repositoryCatalogs: Map<String, List<ExtensionCatalogEntry>>,
    repositoryMessages: Map<String, String>,
    onOpenRepositories: () -> Unit,
    onOpenRepository: (RepositoryDescriptor) -> Unit,
    onOpenSourceSearch: () -> Unit,
    onExtensionSelected: (CatalogExtension) -> Unit,
    onRefreshAll: () -> Unit,
    onUninstallExtension: (InstalledExtension) -> Unit,
    onInstallExtension: (RepositoryDescriptor, ExtensionCatalogEntry) -> Unit,
    onSetExtensionEnabled: (InstalledExtension, Boolean) -> Unit,
    extensionDownload: ExtensionDownloadProgress?,
    localTrackCount: Int,
    localAlbumCount: Int,
    onOpenLibrary: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var showUpdates by remember { mutableStateOf(false) }
    // Kept while a page opened from here is on top.
    var tab by rememberSaveable { mutableStateOf(0) }
    val installedSources = settings.installedExtensions.filter { it.kind == ExtensionKind.SOURCE }
    val catalogExtensions = settings.trustedRepositories.flatMap { repository ->
        repositoryCatalogs[repository.id].orEmpty().map { entry -> CatalogExtension(repository, entry) }
    }
    val sourceComponentIds = installedSources.map(InstalledExtension::asInstalledComponent).map { it.identity }.toSet()
    val componentUpdates = findComponentUpdates(
        installed = settings.installedExtensions.map(InstalledExtension::asInstalledComponent),
        candidates = catalogExtensions.map(CatalogExtension::asAvailableComponent),
    ).filter { it.installed.identity in sourceComponentIds }
    val needle = query.trim()
    fun matches(value: String) = needle.isEmpty() || value.contains(needle, ignoreCase = true)
    val visibleInstalled = installedSources.filter {
        matches(it.catalogSnapshot?.name ?: it.extensionId)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        RelayTabs(labels = listOf("sources", "repositories"), selected = tab, onSelect = { tab = it })
        Rule()
        val scroll = key(tab) { rememberScrollState() }
        Column(modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (tab == 0) {
                MetadataField("SEARCH SOURCES", query) { query = it }

                if (componentUpdates.isNotEmpty() && needle.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.Button) { showUpdates = !showUpdates }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            "${countLabel(componentUpdates.size, "update")} available",
                            style = RelayType.HeroArtist.copy(fontSize = 18.sp, lineHeight = 22.sp, color = RelayColors.Signal),
                            modifier = Modifier.weight(1f),
                        )
                        BasicText(
                            if (showUpdates) "hide" else "review",
                            style = RelayType.Kicker,
                        )
                        RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
                    }
                    if (showUpdates) {
                        componentUpdates.forEach { update ->
                            val installed = settings.installedExtensions.firstOrNull {
                                ComponentIdentity(it.kind.toUpdatableComponentKind(), it.repositoryId, it.extensionId) == update.installed.identity
                            }
                            val extension = update.candidate.payload
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    BasicText(
                                        extension.entry.name,
                                        style = RelayType.HeroArtist.copy(fontSize = 18.sp, lineHeight = 22.sp),
                                    )
                                    BasicText(
                                        "${installed?.version.orEmpty()} → ${extension.entry.version}",
                                        style = RelayType.Kicker,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                TransportAction(
                                    "UPDATE",
                                    "Update ${extension.entry.name} to ${extension.entry.version}",
                                    installed != null,
                                    { onInstallExtension(extension.repository, extension.entry) },
                                    Modifier.width(104.dp),
                                )
                            }
                            Rule()
                        }
                        TransportAction(
                            "UPDATE ALL",
                            "Install all ${componentUpdates.size} approved updates",
                            true,
                            {
                                componentUpdates.forEach { update ->
                                    val extension = update.candidate.payload
                                    onInstallExtension(extension.repository, extension.entry)
                                }
                            },
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        )
                        Rule()
                    }
                }

                LocalLibraryRow(
                    trackCount = localTrackCount,
                    albumCount = localAlbumCount,
                    onClick = onOpenLibrary,
                )
                if (visibleInstalled.isEmpty()) {
                    BasicText(
                        if (needle.isEmpty()) "No source extensions installed yet." else "No installed sources match this search.",
                        style = RelayType.Metadata.copy(color = RelayColors.Muted),
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    visibleInstalled.forEach { installed ->
                        InstalledExtensionRow(
                            installed = installed,
                            catalogExtension = installed.detailCatalogExtension(settings, repositoryCatalogs),
                            componentUpdate = componentUpdates.firstOrNull {
                                it.installed.identity == installed.asInstalledComponent().identity
                            },
                            orphaned = settings.trustedRepositories.none { it.id == installed.repositoryId },
                            download = extensionDownload?.takeIf { it.extensionId == installed.extensionId },
                            onOpen = onExtensionSelected,
                            onSetEnabled = onSetExtensionEnabled,
                            onUninstall = onUninstallExtension,
                        )
                    }
                }
                if (settings.installedExtensions.isNotEmpty() || settings.trustedRepositories.isNotEmpty()) {
                    TransportAction(
                        "SEARCH ALL SOURCES",
                        "Search every enabled source at once",
                        true,
                        onOpenSourceSearch,
                        Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                }
            } else {
                if (settings.trustedRepositories.isEmpty()) {
                    BasicText(
                        "No repositories yet. Relay doesn't provide or endorse repositories. Add one you trust.",
                        style = RelayType.Metadata.copy(color = RelayColors.Muted),
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    settings.trustedRepositories.forEach { repository ->
                        val count = repositoryCatalogs[repository.id].orEmpty().count { it.kind == ExtensionKind.SOURCE }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .semantics { contentDescription = "Browse ${repository.name}" }
                                .clickable(role = Role.Button) { onOpenRepository(repository) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                BasicText(
                                    repository.name,
                                    style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp),
                                )
                                BasicText(
                                    "${countLabel(count, "source")} · ${repositoryMessages[repository.id] ?: "not checked"}",
                                    style = RelayType.Kicker,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
                        }
                        Rule()
                    }
                }

                AddRepositoryRow(onClick = onOpenRepositories)
                if (settings.trustedRepositories.isNotEmpty()) {
                    TransportAction(
                        "REFRESH REPOSITORIES",
                        "Refresh every trusted repository",
                        repositoryMessages.values.none { it == "REFRESHING…" },
                        onRefreshAll,
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalLibraryRow(trackCount: Int, albumCount: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics { contentDescription = "Open local library" }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RelayIcon(RelayIcons.Library, null, tint = RelayColors.Paper, size = 24.dp)
        Column(modifier = Modifier.weight(1f)) {
            BasicText("local library", style = RelayType.HeroArtist.copy(fontSize = 20.sp, lineHeight = 24.sp))
            BasicText(
                "${countLabel(albumCount, "album")} · ${countLabel(trackCount, "track")}",
                style = RelayType.Kicker,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Muted, size = 18.dp)
    }
    Rule()
}

@Composable
private fun AddRepositoryRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .semantics { contentDescription = "Add a source repository" }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RelayIcon(RelayIcons.Add, null, tint = RelayColors.Signal, size = 22.dp)
        Column(modifier = Modifier.weight(1f)) {
            BasicText("add repository", style = RelayType.HeroArtist.copy(fontSize = 18.sp, lineHeight = 22.sp, color = RelayColors.Signal))
            BasicText("browse what you trust", style = RelayType.Kicker, modifier = Modifier.padding(top = 2.dp))
        }
        RelayIcon(RelayIcons.ChevronRight, null, tint = RelayColors.Signal, size = 18.dp)
    }
    Rule()
}

@Composable
private fun RepositoryBrowseScreen(
    repository: RepositoryDescriptor,
    settings: RelaySettings,
    repositoryCatalogs: Map<String, List<ExtensionCatalogEntry>>,
    repositoryMessages: Map<String, String>,
    onRefresh: () -> Unit,
    onOpenSourceSearch: () -> Unit,
    onExtensionSelected: (CatalogExtension) -> Unit,
    onInstallExtension: (RepositoryDescriptor, ExtensionCatalogEntry) -> Unit,
    onSetExtensionEnabled: (InstalledExtension, Boolean) -> Unit,
    onUninstallExtension: (InstalledExtension) -> Unit,
    extensionDownload: ExtensionDownloadProgress?,
) {
    var query by remember(repository.id) { mutableStateOf("") }
    var filter by remember(repository.id) { mutableStateOf(RepositoryBrowseFilter.ALL) }
    val entries = repositoryCatalogs[repository.id].orEmpty().filter { it.kind == ExtensionKind.SOURCE }
    val installed = settings.installedExtensions
    val updates = findComponentUpdates(
        installed = installed.map(InstalledExtension::asInstalledComponent),
        candidates = entries.map { entry -> AvailableComponent(
            identity = ComponentIdentity(entry.kind.toUpdatableComponentKind(), repository.id, entry.id),
            version = entry.version,
            isCompatible = entry.isCompatible,
            payload = CatalogExtension(repository, entry),
        ) },
    )
    val updateIds = updates.map { it.candidate.payload.entry.id }.toSet()
    val installedIds = installed.filter { it.kind == ExtensionKind.SOURCE }.map { it.extensionId }.toSet()
    val visible = entries.filter {
        (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) ||
            it.id.contains(query.trim(), ignoreCase = true)) &&
            when (filter) {
                RepositoryBrowseFilter.ALL -> true
                RepositoryBrowseFilter.INSTALLED -> it.id in installedIds
                RepositoryBrowseFilter.UPDATES -> it.id in updateIds
                RepositoryBrowseFilter.AVAILABLE -> it.id !in installedIds
            }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        PageTitle(repository.name)
        BasicText(
            "${repository.indexUrl.substringAfter("://").substringBefore("/")} · ${countLabel(entries.count { it.kind == ExtensionKind.SOURCE }, "source")} · ${repositoryMessages[repository.id] ?: "not checked"}",
            style = RelayType.Kicker,
            modifier = Modifier.padding(top = 4.dp),
        )
        MetadataField("SEARCH THIS REPOSITORY", query) { query = it }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
            RepositoryBrowseFilter.entries.forEach { candidate ->
                val selected = candidate == filter
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "Show ${candidate.label} sources" }
                        .clickable(role = Role.Tab) { filter = candidate },
                ) {
                    BasicText(
                        candidate.label,
                        style = RelayType.HeroArtist.copy(
                            fontSize = 14.sp,
                            lineHeight = 16.sp,
                            color = if (selected) RelayColors.Signal else RelayColors.Muted,
                        ),
                        maxLines = 1,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(if (selected) RelayColors.Signal else Color.Transparent),
                    )
                }
            }
        }
        visible.forEach { entry ->
            val installedEntry = installed.firstOrNull {
                it.repositoryId == repository.id && it.extensionId == entry.id
            }
            CatalogExtensionRow(
                extension = CatalogExtension(repository, entry),
                onClick = onExtensionSelected,
                badge = when {
                    installedEntry == null -> null
                    entry.id in updateIds -> "UPDATE"
                    else -> "INSTALLED"
                },
            )
        }
        if (entries.isEmpty()) {
            BasicText(
                "No sources in this repository yet. Refresh it or check the address.",
                style = RelayType.Metadata.copy(color = RelayColors.Muted),
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        if (visible.isEmpty() && entries.isNotEmpty()) {
            BasicText(
                "No sources match this search or filter.",
                style = RelayType.Metadata.copy(color = RelayColors.Muted),
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TransportAction(
                "REFRESH",
                "Refresh ${repository.name}",
                repositoryMessages[repository.id] != "REFRESHING…",
                onRefresh,
                Modifier.weight(1f),
            )
            TransportAction(
                "SEARCH ALL",
                "Search every enabled source",
                true,
                onOpenSourceSearch,
                Modifier.weight(1f),
            )
        }
    }
}
