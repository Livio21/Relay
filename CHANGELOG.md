# Changelog

All notable changes to Relay are documented here.
Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/);
versioning follows [SemVer](https://semver.org/).

## [Unreleased]

### Added

- Pull-down section menu: dragging down on a section title follows the finger and snaps open; dragging up on the list (or back) closes it. A click still opens it.
- Real frosted hub: the page runs full height under the header and the header blurs a clipped snapshot of the live content beneath it. No duplicated album-art image, no cut bar when the Now Playing sheet pushes the player up. Below Android 12 the ink scrim is the fallback.
- Queue is a sheet again (`PlayerSheet.QUEUE`): count, EDIT for reorder/remove, CLEAR QUEUE. The separate queue page is gone.
- SHUFFLE ON now applies the active shuffle profile's order to the queue itself (current track first, position kept); SHUFFLE OFF stops shuffling; RESHUFFLE makes a new order. The queue sheet always shows the actual play order — no native ExoPlayer shuffle on top.

### Added

- **Continuous parallax title band.** The six section titles are laid out in one band wider than the screen instead of a per-page heading with a copied next-title sliver: each title has a 20 dp left margin, its block is 0.82 × the page width, and the actual next section's title peeks at the right edge. The band scrolls at 0.82 × the pager offset (18 % lag), so titles pass through each other while the content moves a different amount. Tapping the current title opens the section menu; tapping a peeking title goes to its section.

- Horizontal drags that start on the title band are forwarded to the pager so the band does not swallow the swipe; release snaps to the nearest page.

### Changed

- Sheet close control is a downward chevron (the direction the sheet leaves) instead of an ×, for the player sheets and the picker/profile sheets.
- Queue `1 TRACK` is singular. Removed the dead `QueueScreen` UI.

### Fixed

- The Now Playing player no longer gets clipped at the hub boundary; art passes beneath the frosted header.
- The hub no longer shows a duplicate blurred album-art image.

### Changed — UI review round 5 (2026-12-20)

- **Library**: the metadata banner and the RECENT strip are gone. Metadata review lives in
  the track's own options accordion where it matters; tracks without artwork show the NO
  ART placeholder; every track row has a heart toggle; the library tabs are now tracks /
  albums / artists. Liked moved to Playlists as the first, default playlist.
- **Page bands use the page's own title** (`← ok computer`, `← lyrics`, `← liked`) instead
  of its parent section name. Collection-header artwork is flush to the left edge; only
  the text column keeps its content margin.
- **Track options are an in-row accordion** (tabs `play`, `organize`, `metadata`) instead of
  a bottom overlay. `save` is the heart.
- **Playlists screen rebuilt** in the current list language; `new playlist` opens a small
  sheet. Liked is a pinned default playlist with its own pushed page.
- **Sources has `sources` / `repositories` tabs**, matching the Library underline tabs.
- **Now Playing**: no outline circles behind the transport icons, an 84 dp play/pause disc,
  and a seek handle that grows while dragging.
- **Options sheet** is a compact Settings-style list with no dead band, and the close
  chevron no longer has a round grey backdrop.
- **Lyrics sheet** gains add/edit/fetch/import/export actions and a `show lyrics in`
  choice: in the album art or a new full-screen `← lyrics` page.

- System back closes the in-row track accordion and the new-playlist sheet (and the playlist picker) before leaving the screen — local overlays register the common `BackHandler`; `org.jetbrains.compose.ui:ui-backhandler` was added to commonMain for this.

## [1.3.0] - 2026-12-20

### Added

- **Audio quality.** Settings → AUDIO → QUALITY offers High, Medium, and Low for both streaming and downloads. Source extensions map the preference to their own tiers: Tidal tries its lossless/high/low ladder, Jamendo probes FLAC/MP3/MP3-low, and Soulseek prefers lossless or matching-bitrate peer files. Sources with one fixed stream keep it. The preference persists in Room v35 and backups, and cached stream resolutions clear when it changes.
- Source API: the optional `RelaySourceQuality.applyQuality(String)` hook on `BaseRelaySource` (additive — existing extensions and API levels keep working).

### Changed

- **Interaction system (the pivot).** One depth ladder — section → tab → disclosure → page → sheet → dialog. Pivot section switches are lateral and no longer stack in back history; back closes a sheet, disclosure or page, then leaves from the section root. See `docs/INTERACTION_SYSTEM.md`.
- Now Playing state (lyrics/options sheet, queue page, lyrics editor) lives in the navigation destination instead of a local drawer, so system back and the queue page work. Opening the queue is possible again, with its reorder/remove/clear controls.
- The section hub is one persistent frosted layer with a blurred current cover. Its title, next-section sliver, chevron and back arrow animate in place; page hubs show the parent section name. The Now Playing player continues beneath the hub as a sheet.
- Value pickers and the shuffle-profile editor use the same bottom sheet shell as the player sheets (scrim, one title, close X, selection check) instead of centred dialogs.
- Settings categories remain inline disclosures: no page-type hub, no special back state, no one-sided accent border.
- Library gets one toolbar row (search, clear, sort, album layout cycle); the density row and result-count row are gone. Library tabs get a sliding underline.
- Parallax driven only by the horizontal pager offset: ambient artwork lags 0.14 of its width, the Now Playing artwork 0.05, its identity text 0.02. Reduced motion disables the offsets while the pivot still swipes.

### Fixed

- Lyrics were never loaded when the lyrics drawer was opened (the only trigger was a destination flag the drawer never set); EDIT LOCAL could not open the editor. Both now flow from the sheet state.
- The Now Playing sheet no longer slides the artwork through the section title: the hub sits above it, frosted, with the player beneath it.

## [1.2.0] - 2026-12-20

Source accounts can use OAuth 2.0 device authorization (API level 4).

### Added

- Source API level 4: `RelaySourceAccountSpec.deviceCode(...)`. Relay opens the provider's code-prefilled verification page, polls the token endpoint, and stores tokens in the existing encrypted no-backup account store. Source details show a waiting state with **OPEN <PROVIDER> AGAIN** and **CANCEL SIGN-IN**, and return to sign-in with an error on expiry or denial.
- Device-code accounts can use a confidential OAuth client. A client secret is kept in memory and the encrypted pending-sign-in record; it never enters settings, logs, databases or backups. The host accepts source API levels 2–4 and reports the widened range in compatibility errors.
- The Tidal source now uses Tidal's limited-input device-code flow instead of the browser PKCE flow. Its community device-client credentials are injected from CI secrets at build time; the APK is personal-use only.

### Changed

- Source catalog compatibility is kind-specific: sources accept API levels 2–4, theme packs remain level 2.
- The old Tidal client-ID source setting was removed.

## [1.1.1] - 2026-12-19

Source search and Sources-hierarchy fixes.

### Fixed

- Source search no longer cancels the whole query when one source times out, and a timeout, network failure or signed-out account no longer disables the extension — only a host-contract violation does. Failures are shown per source, and a signed-out account source says which provider to sign in to.
- Installed sources stay openable when an update is available, so settings, sign-in and browse remain reachable. A finished update no longer leaves details on the version just replaced.
- Source details show BROWSE for an enabled installed source regardless of a pending update, keep DISABLE available, no longer repeat ENABLE, and no longer stick on LOADING SOURCE.
- A missing trusted entry no longer leaves source settings loading forever.

### Changed

- Sources root rows are one tap target again: name, status, chevron. Secondary actions moved to details.
- Source details now lead with the primary action, then settings and account, then the update offer, then disable/uninstall; repository and signature metadata fold under `repository & signature details`.
- Repository browse drops its duplicate back row. Counts are singular when one, and the section menu and next-section sliver use “Sources” consistently.

## [1.1.0] - 2026-12-19

Pre-release build with browser accounts for source extensions.

### Added

- Host-managed browser sign-in for source extensions (source API level 3): OAuth 2.0 authorization code + PKCE in the system browser, Keystore-encrypted token storage, refresh and sign-out. Source details show sign-in, browse and sign-out states; account sources stay out of global search until connected.
- Repository-first Sources flow: repository browsing, source detail with install review and inline settings, update checks, and account actions.
- Liked Songs library view, playlist search, and a shared text-input field that preserves selection and shows a visible cursor.
- The Tidal extension, published separately in the extension catalog at 0.3.20 (search, favorites, unencrypted BTS playback; preview and encrypted manifests show an error).

### Changed

- Source catalog compatibility is kind-specific: sources accept API levels 2–3, theme packs remain level 2.

## [1.0.0] - Unreleased

First public Android release. The verification record is filled in
`docs/RELEASE_CHECKLIST.md` when the v1.0 device matrix runs.

### Added

- Local library playback over Media3/MediaSession with background playback,
  system media controls, gapless queues, crossfade, ReplayGain loudness
  normalization, equalizer + bass boost, and shuffle profiles (including
  deterministic image-seeded and RAINBOW groupings).
- Source extensions installed from signed HTTPS catalogs (Mihon-style APK
  sources, Source API v2) with browse/search listings, lazy stream
  resolution, media headers, schema-driven source settings, offline
  downloads with storage limits/cleanup, and one-tap updates.
- Playlists with cross-source entries, universal add-to-playlist, queue
  editing (play next/reorder/remove), and process-death queue restoration
  including remote placeholders.
- Last.fm scrobbling with desktop-flow auth (Keystore-secured session),
  pending-scrobble persistence across network failures, and history import.
- MusicBrainz/Cover Art Archive metadata repair with review-only applies,
  health detection, artwork caching, and effective-metadata precedence.
- Timed LRC lyrics with karaoke overlay, timestamp-capture editor, plain
  fallback rendering, and local lyric editing.
- Insights view: plays/listening-time totals, top tracks/artists/albums,
  listening calendar, local profile with provenance/deduplication, and
  exportable album charts.
- Device sync: wired `.relaysync` bundles, LAN pairing/data/music transfer
  with pinned peer identities, and foreground-only PLAY TOGETHER sessions
  with drift display and explicit RESYNC.
- Customization: data-only theme packs (live recolor incl. Zune pack),
  bounded effects (grain/vignette/grayscale/duotone/blur), Glance player
  widget with three size buckets, album-art live wallpaper with filters,
  visualizers, and opt-in sound-reactive mode.
- Versioned backups/restores with transactional preflight, automatic
  backup worker, and settings/storage management.
- LAN pairing without typing addresses: hosting devices advertise their session on the local network (NSD) and render a QR join code; guests tap SCAN NETWORK to list nearby Relay sessions or SCAN QR to read the code. Both feed the existing pinned-key + pairing-code handshake — trust requirements are unchanged. New dependencies for this feature: ZXing core + embedded scanner (Apache-2.0).
- Sleep timer: end-of-track or fixed-duration options with a gentle fade-out before pausing.
- Lyrics: `.lrc` file import/export and an offset nudge control for timed lyrics.
- Haptic feedback system: distinct patterns for transport presses, track selection, seeking, queue edits, favorites, and tab changes; intensity setting (OFF/SUBTLE/MEDIUM/STRONG); themes can remap patterns per interaction.
- Comprehensive theme engine v2: selectable transport arrangements (text row / centered icons / spaced bar), independent button corner radius, uppercase-title and global type-scale typography options, index-rail visibility toggle, and per-action haptic mapping — all data-only pack fields with strict validation; v1 packs remain compatible.
- Theme pack background images: validated image import (JPEG/PNG/WebP, ≤2 MB) stored in Relay-owned storage and referenced by content-hash tokens.
- New built-in iPod Classic theme pack; Zune and Material 3 packs upgraded to demonstrate v2 fields.
- Wallpaper editor: full interactive canvas with real rendered composition — drag to move elements, corner-handle resize, center snapping, fine-tune steppers and anchor grid kept in sync, element layering, undo/redo, and explicit save/cancel replacing the per-tap dialog-picker form.
- Metro default shell: thin 48sp lowercase section hub with a 64dp next-section title-only sliver and a full-screen section menu; full-width borderless hero art with `Fit` (no crop) and a 16dp top gap; the expanded player lives in the Now Playing pager page so horizontal drag moves the view; one five-control media row; full-width queue/lyrics/options drawers with reserved base, accordion player translation, crossfade and bottom padding; frosted title strip; universal fading/looping text for overflowing titles; album-first library with tracks/albums/artists/liked modes, in-playlist search, 3-up/2-up/list border grids, current-album accent and a density picker; small bottom recently-played strip; artist sections with 2.5-card horizontal rails; shared `CollectionHeader`/`CollectionDetail` for album, artist and playlist; blurred artwork mini; the expanded player is the Now Playing pager page, so horizontal drag moves the view; full-bleed 30/60/10 sections menu with fading list background, profile signature, public-domain rose tattoo and tap-outside dismissal; repository-first Sources root (installed sources, repositories, add repository, inline updates, no lifecycle tabs), repository browse with status filters, source-detail install review, selection-preserving text input with a visible cursor, borderless Metro Settings, Insights and Sources roots, Metro Settings choice/value rows, Album Charts, catalog/installed extension rows, extension detail, trusted repository rows, underline form fields, picker dialogs and borderless equalizer tracks; Settings-root back; host-owned Material icon set with Apache-2.0 attribution; bundled Inter variable font (SIL OFL 1.1).

### Fixed

- Haptics were silent on many devices: the missing VIBRATE permission was added, and Relay now plays composed native haptic primitives scaled by the intensity setting instead of OEM touch-feedback primitives that ignored the selected strength.
- Archived tracks are now excluded from the library view as intended.
- Launcher icon and app label resources added (previously used the system default).
- Performance: library filtering/sorting computed once per data change instead of per recomposition; queue renders lazily; library rescans skip unchanged files; expanded-player artwork blur no longer recomputes every position tick.
- Accessibility: equalizer sliders and insight range tabs meet the 48dp touch-target minimum.
- Wallpaper preview no longer a gray wireframe: canvas color, artwork crop mode, live metadata, clock, and progress render as the wallpaper will.

### Changed

- Governance: split license introduced — PolyForm Noncommercial 1.0.0 for code, CC BY-NC-SA 4.0 for docs/assets — plus THIRD_PARTY_NOTICES, PRIVACY, CONTRIBUTING, FORKING guides, AGENTS entry point, and CI workflow.
- Internal: `MainActivity` decomposed into feature coordinators (sleep timer, lyrics, downloads, extension installation, Last.fm account, backups/restores) with centralized user messaging, a local diagnostics log, and Settings → Advanced diagnostics export.
