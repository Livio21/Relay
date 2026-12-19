# Source management UX — research and proposed plan

_Plan, 2026-11-17. No code changes yet. This is intentionally a UX/IA proposal
for owner review, not a change to `IMPLEMENTATION_PLAN.md`._

## Owner decisions — 2026-11-17

- **No bundled, curated or default source repository.** Relay must not ship or
  imply endorsement of source repositories. The user adds repositories
  themselves, then browses that repository's sources and installs what they
  choose.
- **Updates are always user-approved.** The app may *ask* whether it can check
  for updates automatically, but it must never install an update without the
  user's approval. No silent update path.
- Source discovery is therefore **repository-first**, not a global Relay
  marketplace. The app's job is to make adding and browsing a repository safe
  and understandable, not to provide one.

## 1. What we are solving

Relay has a working source system: signed HTTPS catalogs, source extensions,
install/update/disable/remove, per-source settings, global search and local
downloads. The management UX has grown around those mechanics:

- **One concept has three names.** The app says “Extensions”, the navigation
  says “Sources”, and the trust root is a “Source repository”. A user should
  not need to know which one they are looking at.
- **Lifecycle and content are mixed in tabs.** `SOURCES / INSTALLED /
  AVAILABLE / UPDATES` combines “what I have”, “what I could install” and
  “what needs an update”. A source appears in more than one tab, and “Sources”
  versus “Installed” is not obvious.
- **Discovery starts empty.** With no trusted repository the only useful
  message is “No enabled source extensions. Install one from Available.” The
  user has to find and paste a repository URL before “Available” means
  anything.
- **Repository management is duplicated.** It exists in Settings → Source
  Repositories and again behind Sources → Repositories.
- **Updates are buried.** There is an Updates tab but no count/badge or
  update-all action on the root.
- **Health and capabilities are hidden.** Disabled, orphaned, incompatible,
  update available, stale or error states are mostly visible only in detail.
- **The primary action is unclear.** The same row can mean browse a source,
  install it, update it, enable it or open a settings form.

The goal is **not** to build an extension marketplace. It is to make Relay’s
existing signed, local-first source model feel as legible as adding a media
server in a music player.

## 2. What comparable apps do

| App | Model | What works | What not to copy |
|---|---|---|---|
| **[Mihon](https://mihon.app/docs/faq/browse/extensions)** | Bring-your-own extension repositories; sources are installed extensions | Explicit trust warning; source installs are never silent; repository list is separate from content | Starting with an empty list and requiring a raw index URL is hostile for a general music app |
| **[Kodi Add-on manager](https://kodi.wiki/view/Add-on_manager)** | Repositories → add-ons; enabled/disabled; auto-update | Full lifecycle; available updates and update-all; install summary; per-add-on settings | Six top-level modes (My add-ons, Updates, Recently updated, Install from repo, ZIP, Search) and repository/ZIP concepts exposed too early |
| **[Obsidian community plugins](https://obsidian.md/help/community-plugins)** | Curated directory; install then explicitly enable; manual updates | Browse/search; explicit enable step; update all; per-plugin settings, hotkeys and uninstall in an installed list | A security “restricted mode” and per-plugin update prompts are heavier than needed for user-added Relay repositories |
| **[HACS dashboard](https://www.hacs.xyz/docs/use/repositories/dashboard/)** | One searchable table of downloaded and available repositories | Downloaded items first; search and filter by type/status; details page; version selection; custom repositories in an overflow menu | Dense table, technical statuses and GitHub metadata are too much for Relay’s primary screen |
| **[Symfonium media providers](https://docs.symfonium.app/wiki/settings/settings-manage-media-providers/)** | One “Add media provider” flow for servers, cloud and local/network files | A single add entry; provider type choice; one list of providers; per-provider sync/remove; all sources merge into one library | Provider configuration is a form per type; Relay’s signed repositories can be simpler |
| **Stremio add-ons** | Add-ons provide catalogs, streams and subtitles; install by URL; per-add-on configuration | Capability-based mental model: an add-on adds *what kind of content/function*; configuration and catalog visibility can be adjusted | Add-on install-by-URL and configuration matrices are too open-ended for Relay’s trust model |

### Patterns worth adopting

1. **One noun for the user: source.** A source is the thing that gives Relay
   music. A **repository** is the index the user adds; it lists sources that can
   be browsed and installed. The repository, not Relay, is the source of the
   listing and the trust root.
2. **Installed first, discovery second.** The default screen is “your sources”,
   not a wall of tabs. Adding a source is one clear action.
3. **One primary action per source.** Browse/search when ready; Install,
   Update, Enable or Review otherwise. Everything else is overflow.
4. **Status is visible.** Update-available, disabled, incompatible, orphaned,
   refresh error and last-refresh time are chips or inline text, not detail-only.
5. **Updates are a badge, not a destination.** A single “N updates” banner with
   Update all, plus per-source update.
6. **Security at the moment of install, not in the way.** Show capabilities,
   signer, repository and size in the install review; do not ask for a raw key
   fingerprint on the main screen.
7. **Repository management is visible but contained.** The user adds a
   repository themselves; one Repositories section/list, one Add repository
   flow, no duplicate Settings form.
8. **A useful empty state without liability.** Explain what a repository is,
   offer Add repository, and provide a copyable example/documentation link —
   never bundle or recommend a third-party repository inside the app.
9. **Capability chips.** “search”, “browse”, “downloads” help users understand
   what a source will add before installing.
10. **Search and filters over tabs.** A single searchable list with All,
    Installed, Updates and Available filters scales better than four tabs.

## 3. Proposed information architecture

```
Sources
├── Search your sources
├── Updates available (N)                 [review]
├── YOUR SOURCES
│   ├── Local library                    [manage folder]  >
│   ├── FMA                 search · browse       enabled  >
│   ├── Audius              search · browse       disabled >
│   └── + Add source
├── REPOSITORIES
│   ├── Example repo        last refreshed · 5 sources  >
│   └── + Add repository
└── (per repository) Browse sources
```

### 3.1 Sources root

- Title/search field: **search your sources**.
- If updates exist: a single **“N updates available”** row. Tapping opens a
  review list; **update all** is a second confirmation, never automatic.
- **Your sources**:
  - **Local library** first (not an extension), with track/album count and a
    folder-management link.
  - Installed sources, enabled or disabled, with name, capability chips and
    status. Primary action: **browse**/**search** when ready, otherwise
    **enable** or **review**. Overflow: settings, update, disable, remove.
  - Empty state: “Add a repository to find sources” with **Add repository**;
    explain that Relay does not provide or endorse repositories.
- **Repositories**:
  - A compact list of the repositories the user added, with last refresh,
    source count and status.
  - **Add repository** is the main discovery action.
  - Tapping a repository opens its browsable source list.
- No `SOURCES / INSTALLED / AVAILABLE / UPDATES` tabs. Updates and filters
  replace lifecycle tabs.

### 3.2 Repository browse

```
sources / repository
< repository name
[ search this repository                   ]
( all ) ( search ) ( browse ) ( updates )
FMA                    search · browse     [install]
Audius                 search · browse     [installed]
ccMixter               search · browse     [update]
...
```

- Header: repository name, owner/domain, signer badge, last refreshed and
  refresh action.
- Search across source name, description, capability.
- Filters: All, Search, Browse, Installed, Updates.
- State is a badge; the action is contextual (install, update, enable, browse).
- Repository settings (refresh, remove, technical details) live in overflow.
- This is the only place a global list of a repository's sources exists; there
  is no Relay-curated cross-repository marketplace.

### 3.3 Source detail

```
< FMA
Free Music Archive
search · browse · 1.2 MB
[ install ]  or  [ update ]  or  [ enable ]  or  [ browse ]

Signed by repository •••• 4A2F
What it can access: network requests to its declared endpoints; no local file access
Source settings
  Search filter ...
Versions / release notes
Disable / remove
```

- Header: source name, repository, capability chips, version, size.
- Primary action is state-dependent.
- **Install review** before install: source, repository, signer badge, version,
  size, compatibility, capabilities and what it can access.
- **Settings inline** after install.
- Disabled/orphaned/incompatible reasons directly under status.
- Full signer and repository URL under “details”; technical data is available,
  not dominant.

### 3.4 Repositories management

- One entry point: Sources → Repositories. Remove the duplicate Settings →
  Source Repositories form; Settings can link to this screen.
- List: repository name, owner/domain, source count, last refreshed, state/error.
- Actions: refresh metadata, open/browse, remove.
- Add repository: accepts `owner/repo`, an HTTPS URL and a `relay://` link,
  followed by an import preview (repository identity, signer, source count)
  before the user trusts it.
- The app never suggests, seeds or endorses a third-party repository. The empty
  state can link to Relay's “how repositories work” documentation, not to a
  repository.

### 3.5 Updates and automatic checks

- No updates tab. An update badge/count appears on Sources and in repository
  browse.
- **Every update is approved by the user.** “Update all” opens a review list
  with versions/release notes and requires confirmation.
- The app may ask once, after the user adds a repository or installs a source:
  **“Check for updates automatically?”** This only checks; it never downloads
  or installs. The setting can be changed later under Sources settings.
- Checking interval/network policy is host-owned; failures show as a non-blocking
  status.

## 4. Source states and actions

| Status | Primary action | Secondary |
|---|---|---|
| AVAILABLE | install | details |
| INSTALLED | browse / search | settings, disable, remove |
| UPDATE_AVAILABLE | update | details, release notes |
| DISABLED | enable | settings, remove |
| INCOMPATIBLE | review | remove |
| ORPHANED | remove / keep | details |
| INSTALLING / UPDATING | progress | cancel |
| ERROR / STALE | retry / refresh | details |

Capability chips (`search`, `browse`, `downloads`) come from the repository
entry, not from the source name. Keep status derivation pure and tested.

## 5. Security and trust

- Repositories are the trust root. Relay verifies repository/signature data;
  it does not host, curate, recommend or endorse a repository.
- No default repository, no “Relay picks”, no in-app repository directory.
- No silent install, no silent enable, no silent update.
- Install review shows capabilities, repository, signer badge, version, size,
  compatibility and declared access.
- Automatic checks are opt-in and check-only; installation always requires a
  user action.
- Orphaned/incompatible sources stay visible and removable. Never hide a
  source because its repository was removed.
- Keep a clear third-party warning in user language: the repository and source
  authors are responsible for their content and behavior; Relay only verifies
  signatures and declared metadata.

## 6. Architecture and tests

- **Routes**: `SOURCES`, `SOURCE_REPOSITORY`, `SOURCE_DETAIL`,
  `SOURCE_REPOSITORIES` as `RelayDestination` sub-screens, not local state, so
  back works consistently.
- **No DB migration for phase 1**: derive repository/source/update rows from
  existing settings, repository metadata and messages. Cache last-refresh/status only if
  needed later.
- **No new dependency** for phase 1–2; reuse existing repository/catalog-network code.
- **Pure helpers**: repository search/filter/sort, source status derivation,
  available/installed/update selection, update-all selection.
- **Tests**:
  - status/capability derivation;
  - repository browse search/filter;
  - update count and review selection;
  - no-repository/empty state;
  - orphaned/incompatible/error states.
- **Screenshots**: sources empty, sources with installed+updates, repository
  browse, source detail install review, repositories management.
- **Device checks**: add repository → browse → install → enable → browse/search
  → update → update all review → disable → enable → remove; broken repository;
  incompatible source; repository removal leaving an orphan; no repository;
  automatic-check opt-in/deny; back behavior.

## 7. Phased rollout

### Phase 1 — one Sources screen and one repository entry

1. Rename the user-facing section to **Sources**; keep `extension` internal.
2. Remove the duplicate Settings repository form; link Settings to Sources →
   Repositories.
3. Build the Sources root: local library, installed sources, Repositories list,
   Add repository, update badge.
4. Keep repository browse as a simple list for now.
5. Update-all review and manual approval.

### Phase 2 — repository browse and source detail

1. Repository header/search/filter with available/installed/update states.
2. Source detail with install review, signer/capability summary and inline
   settings.
3. Better add-repository flow with import preview and error states.

### Phase 3 — lifecycle polish

1. Health/status/last-refresh/error surfaces.
2. Opt-in automatic update checks (checks only).
3. Orphan/incompatible handling; deep links (`relay://repository`, `relay://source`).
4. Onboarding/empty-state copy and documentation link.

### Phase 4 — optional

- Source pinning/favorites, bulk enable/disable, capability-aware global search.
- Repository folders or labels if users add many repositories.
- Update-check schedule controls.

## 8. What not to do

- Do not ship a default, curated or endorsed repository.
- Do not add a global Relay source marketplace; discovery belongs to the
  user's repository.
- Do not expose repository URLs/signing keys as the dominant Sources UI.
- Do not auto-install, auto-enable or auto-update.
- Do not copy Kodi's full repository/ZIP vocabulary or HACS's dense table.
- Do not make the user find a URL blindly: explain the repository concept and
  provide an example/link in the empty state.

## 9. Decisions resolved by the owner

1. **Default catalog/repository:** none; users add their own.
2. **Updates:** always user-approved; automatic checks are opt-in and
   check-only.
3. **Naming:** user-facing **Sources** and **Repositories**; “extension” stays
   internal.
4. **Local library:** shown as the first source row.
5. **Source settings:** inline on source detail.

## 10. References

- Mihon extension FAQ — no bundled repositories, trust warning, explicit
  install: <https://mihon.app/docs/faq/browse/extensions>
- Kodi Add-on manager — lifecycle, updates, update-all, install review:
  <https://kodi.wiki/view/Add-on_manager>
- Obsidian community plugins — browse/search, install then enable, update all,
  per-plugin settings: <https://obsidian.md/help/community-plugins>
- HACS dashboard — searchable/filterable list, downloaded first, details,
  versions: <https://www.hacs.xyz/docs/use/repositories/dashboard/>
- Symfonium media providers — one Add provider flow, one manage list:
  <https://docs.symfonium.app/wiki/settings/settings-manage-media-providers/>

## Implementation status — 2026-11-17

Phase 1 and the repository-browse part of Phase 2 are implemented:

- One **Sources** root: search field, local library row, installed source rows,
  inline update count/list with per-source update and update-all, repository
  list, Add repository, and global-search/refresh actions.
- No `SOURCES / INSTALLED / AVAILABLE / UPDATES` tabs.
- Tapping a repository opens a searchable **RepositoryBrowseScreen** containing
  only that repository's source entries; system back returns to Sources.
- The duplicate Settings → Source Repositories form is removed. Add/refresh/
  remove repository still uses the existing repository-management screen from
  Sources → Add repository.
- Updates are user-initiated. No automatic install path; automatic checking is
  not wired yet.
- Mini player mockup changes were applied separately in `PlayerScreens.kt`.

Repository browse now has all/installed/updates/available filter chips in
addition to search. Source detail is now a review layout: version/size/status,
capability line, one state-dependent primary action, signed-by/access summary,
technical details, inline settings and secondary lifecycle actions. Still open:
the opt-in automatic-check prompt, repository last-refresh metadata, and a
dedicated full update-review screen.
