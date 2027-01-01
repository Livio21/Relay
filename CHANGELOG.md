# Changelog

All notable changes to Relay are documented here.
Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/);
versioning follows [SemVer](https://semver.org/).

## [Unreleased]

### Added

- **Party mode** under Settings → party mode, on Android. Friends scan a code and join in their browser, on the same Wi-Fi or the phone's hotspot. They add songs from your library, vote on what comes next and vote to skip. The sound stays on the host's phone.

## [1.7.0] - 2026-12-30

### Added

- **Shuffle from a picture** in the sheet that opens when you hold the shuffle button. It orders the queue by the picture you pick, on Android, the Mac and the iPhone.
- **Fonts and text** under Settings → appearance → library and text: seven fonts, three weights, and capitals in titles.
- **Relay for iPhone,** for iOS 16 or later, with the same screens. It plays the songs in its own folder, also in the background, with the lock screen's controls. `docs/IOS.md` lists what it lacks and how it gets onto an iPhone.
- **Online lyrics that scroll with the song,** where LRCLIB has them for a song of the same length. A song with plain lyrics has a button to look for them.
- **ListenBrainz,** beside Last.fm or without it. Paste your user token under Settings → tracking.
- **Online lyrics, Last.fm and ListenBrainz on the Mac and the iPhone.**
- **Tap along with low notes,** and **HDR shine follows low notes,** two switches with one strength under Settings → appearance. Both are off by default, work only while now playing is open and wait while the phone lies flat.
- **Recently added** and **recently played,** two lists above your own playlists.
- **Search and sort for playlists,** for the list of playlists and for the songs inside one. Your own song order stays as it is, and songs can be dragged only in that order.
- **Cover collage** in insights: 3 by 3 or any size, for any time range, to share as a picture. Saved album charts are kept as collages.
- **Your year** in insights: a summary to share as a picture.
- **Seek bar settings** under Settings → appearance: rounded with a handle, rounded or flat, three thicknesses, and the accent, the cover's colour or white. The small player's line follows them.
- **About this song:** press the artist picture on now playing. It lists the credits, genre, release and file details that Relay knows, from the song file and MusicBrainz.
- **Wear** for every cover material, with a slider: fine scratches, dirt along the edges, dust and stains. Each album always wears in the same places.
- **Four cover materials:** linen, shrink wrap, glass and pearl.
- **Shuffle by artist, album, year or colour,** ready to pick when you hold the shuffle button.
- **Covers with depth,** off by default and switchable for one album: what stands in front moves more than what is behind. Relay guesses it on the phone, and leaves covers flat where the guess is poor.
- **Covers in source search,** for sources that send one with their results. They stay on the phone, up to 100 MB, so a cover is loaded once.
- **A search button** beside the field for searching all sources. Typing alone asks no source any more.
- **A tab for each source** in the results, with how many songs it found, or that it did not answer. Changing tabs asks no source again.
- **Depth Anything for covers with depth,** an optional add-on for Android 13 or later on 64-bit ARM phones. An AI model finds the people and
  objects on a cover, on the phone and without the internet. It is a separate app of about 36 MB, so Relay's own download stays the same.
  Install it, choose it and remove it under Settings → appearance → cover → depth. Relay's own guess stays the default.
  The add-on's file isn't offered for download yet.
- **A setup for the first time Relay opens:** the music folder, the look of the player, sources, and the gestures to try by hand. Every step can be skipped, and Settings has a row to run it again.
- **More than one music folder,** in the setup and under Settings → storage. The songs of added folders join the library. Downloads, backups and sync stay in the main folder.
- **Lagoon,** a player layout like the computer media players of around 2001: a blue and silver frame with round buttons, a black window for the visualizer, your queue beside or under it, and a volume slider. The arrows step through the visualizers and the album art. It works upright and sideways.
- **Lagoon theme,** which uses that player and gives the other screens dark blue colours.
- **Eight visualisers:** flow, bars, strings, tunnel, halo, hills, kaleidoscope and sparks. They follow the beat, and quiet songs move them as much as loud ones. Phones below Android 13 get flow, bars, strings and halo.
- **The visualiser on the whole screen,** from the options on now playing or Settings → appearance → light and beat. Swipe sideways for the next one and down to leave. Each has its own colours, reaction, speed and beat, and you can keep your own looks.
- **Visualiser packs** with ready-made looks. Three come with Relay, and more can be added from a file or an extension repository. A pack holds settings only, never code.

### Changed

- **Now playing, upright, in the standard layout:** shuffle, queue, lyrics, options and repeat are together in one row above play, and all buttons are bigger.
  The lyrics page has the same buttons in the same places.
- **The artist's picture** is beside the artist's name, so the song's title gets the full width.
- **Searching in sources** asks all sources at once and puts their songs in one list, best match first. A song that several sources have shows once. A source that needs you to sign in or didn't answer says so, with a button for it.
- A source that finds nothing is asked again without accents, and then without the chosen field.
- **Answers from sources are kept for 10 minutes,** so the same search asks them only once in that time.
- **A source that says it gets too many requests** is left alone until its wait is over, or for a minute when it names no wait. The search page says how long.
- **Title, artist and album** are buttons above the results now.
- Relay plays every song in the main folder and the folders inside it, not only those in its music and downloads folders.
- A backup found in a new folder is offered in one question instead of two.
- **Adding a repository** takes one address or a GitHub name. Relay shows what the repository offers before you trust it. The fields for typing everything by hand are still there, folded away.
- A repository is removed on its own page.
- **New widget** in three sizes, in the cover's colour or black, with shuffle and like on the large one. A tap on it opens now playing.
- **New insights page:** your most played album, covers, plays over time and songs.
- On an upright phone, tabs and search sit in one strip directly above the small player, on every page that has them. The page goes on behind the chosen tab.
- Lists and covers go on, blurred, behind the title when you scroll, as the cover does on now playing. The cover and buttons above an album's songs scroll away with them.
- **Appearance has five pages:** colours, player, cover, light and beat, pages and text. HDR has one place, in light and beat, and choosing something that needs it switches it on.
- Pressing the artist picture opens "about this song", which also leads to the artist.
- On now playing, the song jumps once, when you let go of the seek bar. The small player's line only shows the progress.
- Relay remembers the library, so the songs are there at once when it starts. Only new and changed files are read again.
- The live wallpaper follows the music without the microphone permission, which Relay no longer asks for.
- **The CD case** reflects light as one soft, slanted streak. The window panes are gone.
- **HDR shine comes and goes gradually** when you open and leave now playing, instead of jumping.
- Several downloads wait in line, and they go on for about ten minutes after you leave the app. Android may stop longer ones.

### Fixed

- Opening Relay no longer shows the page for choosing a folder when there is one. The last song and the library come first, and checks of
  the folder and the sources follow.
- Relay no longer sends the whole queue to the player again each time it opens, which could make the first seconds freeze.
- Covers no longer prepare their material on the screen's own thread each time one appears, which could make pages stutter.
- Shuffling from a picture works while shuffle is off, with another word added, and with large pictures, and shuffling again gives a new order.
- A repository's list is no longer downloaded twice.
- Choosing a special shuffle now reorders the queue that is playing and switches shuffle on. Artists and albums come in a random order, not from A to Z, and songs without the detail no longer end up in the middle.
- Shuffle by year reads the year of FLAC and Ogg files.
- Buttons no longer react while a page is still moving, so a swipe can't start an album or playlist.
- Insights count days in the phone's own time, so a play after midnight lands on the right day.
- Search finds "çelësi" when you type "celesi".
- Play on the widget works after Android has closed Relay, and goes on where you left.
- A tap on the playback notification opens Relay.
- A streamed song whose address has run out gets a new one instead of being skipped.
- Crossfade hands over to the next song without a gap.
- The widget no longer shows the previous song for a while.
- Vibration no longer fails on Android 12 and older, nor downloads and written song details on Android 6 and 7.
- The tracking page says why Last.fm can't connect in a copy of Relay built without a Last.fm key.
- Music pauses when headphones disconnect.
- A song that can't play is skipped with a message. After ten in a row the music stops.
- Backups up to 64 MB can be restored, including older ones that were refused.
- Plays count in insights while the app is closed, and when a song repeats.

## [1.6.0] - 2026-12-29

### Added

- **Relay for Mac,** for Apple silicon with macOS 11 or later. It plays the music in a folder you choose, with artists, albums and songs in columns, a player bar along the bottom and a full player that grows from the cover. `docs/MACOS.md` lists what it lacks.
- **The cover tilts** under a finger or the mouse, and with the phone. The side you press sinks.
- **Cover materials:** CD case (the default), paper sleeve, foil, brushed metal and worn sleeve, each with its own shine. Android versions before 13 show one soft band of light in place of the material.
- **Cover page** under Settings → appearance, with a live cover to try things on: material, shine, and tilt and speed for touch and for phone movement, each with its own on and off.
- **HDR on the cover page,** off by default, with a brightness slider. The shine of the CD case, foil and metal, and the flow visualizer on the cover, can go above normal white on now playing. Shown only on Android 15 or later with an HDR screen.
- **A material for one album.** Hold the cover on now playing and pick "material for this album". The cover page lists those albums.
- **Song details inside downloads.** Title, artist, album and cover are written into the song file when a download finishes.
- **Fix song details** finds downloads with missing details, shows what it found and writes it into the files after you confirm.
- **Backups in a chosen folder.** When the Relay folder you pick holds a backup, Relay asks whether to restore it.

### Changed

- The material and the visualiser stay on the cover while it moves between screens.
- **Settings say what they do.** A switch is a switch, a row with a value opens a list with every choice, and an amount is a slider.
- **One sheet for every menu.** It slides up, can be pulled down, and closes with a tap outside. In a wide window it opens in the middle.
- **The queue and playlists change by dragging.** Songs move by their handle, and up, down and remove no longer fill the rows.
- **Undo** after clearing the queue, taking a song out of the queue or a playlist, and hiding or archiving. Relay asks first only before deleting files, deleting a playlist, removing a source and unpairing.
- **Relay's own messages and questions** replace Android's grey ones, and empty pages have a button for what to do next.
- **Text fields** have one look, a visible name, and the right keyboard for numbers, web addresses and search.
- **Playlists** can be renamed, played next and added to the queue from their hold menu.
- **Sources** show when they search, say when nothing is found, and a download can be cancelled.
- **Wallpaper editor:** sliders and larger position boxes in place of plus and minus steps.
- **Desktop:** right click can edit details and move songs to the Trash, and works with the arrow keys.
- **Every control shows that it is touched.** Buttons, rows, icons and covers answer a finger, the mouse and the keyboard in one way, and a control reached with the keyboard has an outline.
- **Buttons** use ordinary text in place of small capitals. The main button of a page is filled with the accent colour, the ones that delete are red, and one that can't be used now is faded.

## [1.5.0] - 2026-12-24

Tried on an Android phone in three preview builds. The changes made after the last preview, the finer wheel steps and the volume between the phone's own levels, were only tested with automated checks and rendered screens.

### Added

- **Queue and options open under the player.** They push it up, the cover slides under the blurred title, and the buttons stay in reach. Push them down, press the button again or use back to close them. Edit opens the queue page.
- **The section menu follows the finger.** Pull the title down to open it. A tap still works.
- **Hearts** on every song, and a song's options open inside its own row.
- **Liked songs** are the first playlist.
- **Sources and repositories** each have a tab.
- **Delete from the phone.** A song, an album or a selection. Relay says how many files go and asks first, and then takes the songs out of the queue, the playlists and liked songs. Your listening history stays.
- **More options for songs and albums:** play next, add to queue, add to playlist, like, go to album or artist, pin, hide, archive, find details and delete. Hold an album for its options, or pick "select more" on a song to act on several.
- **The whole playing screen slides.** Up opens the options, down opens the section menu or closes what is open, in every layout.
- **Press and hold** the cover, shuffle, repeat, the heart, the queue button or play for their options, with a sleep timer that keeps running while the screen is off.
- **Hold the arrows to wind** through the song. The speed builds up and the sound is that of a tape.
- **Flow**, an abstract visualiser in the colours of the cover. Android versions before 13 show plain ribbons in its place.
- **Title visualiser** behind the page name, off by default, under Settings → appearance.
- **Pocket**, a player layout with a small screen and a click wheel. Its menu reaches your music, playlists, shuffle, settings and what is playing. Turning moves the highlight, the centre button opens, menu goes back, and "exit" returns to the Standard player.
- **Rings on the Wheel layout** for volume and for the place in the song, each with a gap for its name. The ring that the wheel turns is the bright one.
- **Details page.** What a song has now beside what was found, a tick for each detail, one button to apply and an undo. It works for one song, an album or a selection.

- **Wheel steps** of 1%, 2% or 5%, under Settings → appearance when a layout with a wheel is chosen. The start is 1%.

### Changed

- The cover on the Standard player is as wide as the screen, and the play button is bigger.
- The section names move with the finger between pages.
- **The Cassette layout looks like a cassette:** a shell with screws, a paper label, and reels that trade tape as the song plays.
- The wheel moves in even steps with a tick each. Fast turns go further through the song, never through the volume. At 1% a step through the song is one second.
- The volume on the Wheel, Cassette and Pocket layouts moves in whole percents. Relay fills in what lies between the phone's own levels.
- Far less of the screen is worked out again while music plays and while pages slide.
- The queue shows the order that will play. Turning shuffle off brings the original order back.
- The library no longer shows the metadata notice and the recently played strip.
- Sliding right goes back one page everywhere, with the page under the finger.
- Names glide between their places as one text that changes size and weight on the way.
- The background runs behind the status bar and the navigation bar.
- Finding details reads messy file names, no longer needs the album to match, and keeps asking for up to a minute when MusicBrainz is busy. The page tells "nothing found" apart from "couldn't ask", and the words can be changed and searched again in place.

### Fixed

- Changing a song's details or a setting no longer stops the music.
- Going back from an opened setting returns to the settings, not to insights.
- The cover stays in sight with every visualiser, in every layout.
- Winding speeds up and slows down like a tape, without a gap when it starts or ends.
- The last song, its place, the queue, shuffle and repeat are there again when Relay is reopened, paused.
- The background no longer jumps between pages, and the wide cover no longer shows on other pages.
- With shuffle on, a newly started album or playlist plays shuffled.
- Playlists show how many songs they hold before they are opened.
- The metadata of any song can be edited, not only of songs that Relay flagged.

## [1.4.0] - 2026-12-23

The new design. It was tested with automated checks and rendered screens, and **not on a phone**. The parts that need a real device to judge are the sound reaction of the live wallpaper, volume and vibration, turning the phone, picking a background picture, and the online lookups for covers and artist pictures.

### Added

- **Pages move sideways.** Albums, artists, playlists, lyrics, the queue and the settings categories slide in from the right and follow a swipe back. The large name at the top is the page you came from, and tapping it goes back. The main sections keep their own slide and parallax.
- **The cover travels.** The tapped cover moves from the library to the album, to the playing screen and to the lyrics, and the small player grows into the playing screen.
- **Album colour.** The cover's colours lie softly behind every page and get stronger towards the lyrics. Covers close to the text's brightness are held back, so text stays readable.
- **Lyrics page.** Lyrics are a page of their own with large lines. Tap a line to jump there.
- **Artist picture** beside the song title, with its credit on the artist's page. Pictures come from Wikimedia Commons through MusicBrainz and Wikidata and are kept for offline use.
- **Player layouts.** Standard, Wheel and Cassette use the same functions. A theme can name one or bring its own.
- **Landscape.** The player, lyrics, library and settings have sideways arrangements, and Cover Flow can be what opens when the phone is turned.
- **Settings → appearance:** background (theme, album, still or your own picture), album colour strength, accent colour, player layout, landscape, text size, lyrics size, artist picture, page motion and library view, with a live preview. The choices stay when the theme changes and are part of backups, except for the picture file. "Reset to theme" undoes them.

### Changed

- Downloads keep what the source knows about the song: artist, album, album artist, release date, duration and cover. They used to keep only the title.
- Covers are looked up at 1200 px first instead of 250 px, and saved covers are no longer shrunk as far.
- Tapping a song on an album plays it and opens the playing screen.
- The settings are a plain list of names, and each one opens as a page.
- Room v36 stores the new song details and appearance choices. Older installs are migrated and older backups still restore.

### Fixed

- **Live wallpaper visualisers.** The bars follow bass to treble and fall smoothly, and the wave draws the real sound. Before, nearly all music landed in the first bar or two.
- The wallpaper keeps its cover between updates, blur is smooth instead of blocky, and text stays readable on pale covers.
- Turning the visualiser on works without a second switch, and Relay says so when it needs the microphone permission.
- In the wallpaper editor, dragging and resizing follow the finger, and the preview shows the real cover, filters and visualiser.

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
