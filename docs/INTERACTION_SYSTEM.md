# Relay interaction system — the pivot

_Defined 2026-12-20 from the approved mockups in
[`mockups/interaction-system-2.html`](mockups/interaction-system-2.html) and corrected in
[`mockups/interaction-system-3.html`](mockups/interaction-system-3.html) and
[`mockups/interaction-system-4.html`](mockups/interaction-system-4.html)._
This is the rulebook for navigation, layers, motion and parallax. New screens follow it
rather than inventing another header, tab strip or modal.

The reference is the Zune/Metro pivot: horizontal sections with a large lowercase title
and the next section's title at the edge; a light, airy hierarchy; content that moves at
different depths; no imitation of Zune branding or exact proprietary transitions.

## 1. The depth ladder

From the outside in:

| Layer | What it is | Examples | How it closes |
| --- | --- | --- | --- |
| **Section** | a pivot page | `library`, `playing`, `playlists`, `insights`, `sources`, `settings` | lateral only: swipe, the peeking next title, the section menu |
| **Tab** | a view of the current section | library `tracks / albums / artists / liked`, insights ranges | in place; the underline slides |
| **Disclosure** | an inline expansion in its own section | settings categories (`playback`, `storage`, …) | in place; system back closes it |
| **Page** | a pushed screen with its own back entry | album, artist, playlist, source, repository, metadata review, lyrics editor, wallpaper editor | back arrow or system back pops one page |
| **Sheet** | temporary content over the page | Now Playing `queue` / `lyrics` / `options`, value pickers, shuffle-profile editor | its downward chevron, a tap on the scrim, or system back |
| **Dialog** | confirmation only — destructive or irreversible | delete / replace confirmations | cancel or confirm |

**Back peels one layer.** A sheet closes before its page; a disclosure closes inside its
section. At a section root there is no back history: Android's back asks to exit. Settings
categories are deliberately **not** pages — opening one never changes the hub type, never
adds a back entry, and setting `back` after it lands on the settings root.

**The pivot is lateral.** Switching section (swipe, the peeking next title, section menu, a cross-section
jump such as `shuffle settings`) replaces the destination with a clean page stack. It never
walks back through sections.

Everything that takes over or covers the screen is in `RelayDestination`: the Now Playing
sheet, the lyrics editor and the settings disclosure. Local `remember`
state may only hold things that are not part of navigation (form drafts, a search query).
That is what makes system back correct.

## 2. Navigation state

`RelayNavigationState` holds the destination and a page back stack only. Three transitions:

- `replace(next)` — lateral pivot move; clears the page stack.
- `pushPage(next)` — page entry; the sheet that opened it is dropped from the back entry,
  so backing out of the editor lands on the plain Now Playing page.
- `update(next)` — a tab, disclosure or sheet changes in place without a back entry.

`RelayDestination.pageOpen` is the single test for "this is a page": the hub shows the
back arrow and the pager stops swiping. `hasTransientLayer` covers the sheet and the
settings disclosure; those do not change the hub type but still own system back.
`pageIdentity()` lists the fields that create a back entry (view, review track, playlist,
album/artist keys, extensions submenu ids, lyrics editor, wallpaper editor). The queue is
a sheet, not a page; `PlayerSheet` is `QUEUE`, `LYRICS` or `OPTIONS`.
`extensionsTab`, `settingsSubmenu` and `playerSheet` are deliberately not in it.

`canGoBack` is true only when a page is on the stack or a transient layer is open — not
merely because the current section is not Now Playing.

## 3. The title band

The six section titles live in **one continuous band wider than the screen** (a Row of three
cycles), drawn above the pager and clipped to it. It is not a per-page heading: at rest the
current title sits 20 dp from the left edge, and the **actual next section's own title**
peeks in at the right edge. There is no copied `nextTitle` sliver inside a page.

- **Geometry** — each title block is `0.82 × page width`, with the title text starting 20 dp
  inside its block. The next block starts 0.82 W from the left, so roughly 50 dp of the next
  title shows. The band spans several screen widths (three cycles so it wraps).
- **Parallax** — the band's translation comes from the pager's fractional offset
  (`currentPage % count + currentPageOffsetFraction`), at **0.82×** the page scroll. At rest
  each title lands at its margin; during a swipe the band lags the content by 18 %, so a
  title and its content move by different amounts. Compute the modulo in Int first — the
  pager index is huge and Int + Float loses the low bits (1073741820f ≡ 4 mod 6, not 0).
- **Tap** — the current title opens the sections menu; a peeking title goes straight to that
  section. **Pull down** on the band opens the menu progressively (220 dp full travel, snap
  at 35 %). **Horizontal drags** that start on the band are forwarded to the pager with
  `dispatchRawDelta` and snap to the nearest page on release (the band overlays the pager,
  so without that a drag would be read as a click on a title block).
- **Page hub** — when a page is pushed, the band is replaced by the back arrow plus the
  **page's own title** (`← ok computer`, `← lyrics`, `← liked`) — never the parent section
  name. The arrow is the only page signal. The type switch crossfades; a page still keeps
  its hero title in the body.
- **Frosted, for real** — the page content runs the full height under the strip. The strip
  clips a snapshot of the live page content to its 64 dp and blurs it (not a copy of the
  album art). On Android below 12 the blur is a no-op; the ink scrim keeps the title
  legible. Nothing is clipped at the old hub edge; the Now Playing player passes under it.

## 4. Sheets and dialogs

There is one sheet shell (`MetroPlayerDrawer` and `RelaySheet`): the page dims (ink scrim),
a full-width panel rises from the bottom, the title is printed **once** in the header as
an orange kicker, and the close control sits at the right as a **downward chevron** — the
direction the sheet leaves in. (No ×.) The chevron is a bare icon, with no round grey disc
behind it. Choice rows are ≥ 56 dp, selected values are signal orange with a check. The
options sheet uses the Settings row language (label left, signal value on the right,
chevron, hairlines) instead of the old boxed 2-column buttons, and the sheet takes the
height its rows need. System back, the chevron and a scrim tap close it. The sheet's content
crossfades between its tabs (queue / lyrics / options).

The **queue** is one of those sheets (`PlayerSheet.QUEUE`), not a page. It lists
`PlaybackState.queue` with the current row in signal orange; EDIT reveals reorder/remove
on each row and CLEAR QUEUE. The count is in the header (`1 TRACK` / `N TRACKS`). The queue
is always the real play order: SHUFFLE ON applies the active shuffle profile's order to
the queue (current track first, position kept, shuffle flag stays on), RESHUFFLE generates
another order, and the UI never relies on ExoPlayer's native shuffle order on top of it.
Desktop already behaves this way. Value pickers and the shuffle-profile editor use the
same shell instead of a centred box. Dialog remains for confirmations only.

## 5. Section chrome

- **Library**: three pivot tabs (`tracks / albums / artists`) with one sliding underline;
  below them exactly one toolbar row — search field, `CLEAR` when the query is non-empty,
  sort (tracks) and the album layout button (3-up → 2-up → list). No separate density row
  and no result-count row. There is no metadata banner and no RECENT strip: metadata review
  lives in the track's own accordion where it matters, and the list ends at the mini player.
  Every track row has a **heart** toggle; rows/cover-less grid cards without artwork show
  the NO ART placeholder. The current album keeps its 2 dp signal outline.
- **Track options are an accordion in the row.** Tapping a track's ⋮ expands that row
  downward and stops there; there is no track-options bottom overlay. Tabs keep it short:
  `play` (play next, queue) · `organize` (add to playlist, hide/pin/archive) · `metadata`
  (review metadata — only for tracks that need it). `save` is the heart, not a menu item.
  Tap ⋮ again (shown as ⌃) to close. (The playlist picker that follows is still a sheet.)
- **Playlists**: one clean list of large-name rows; **liked is the first, default playlist**
  and opens as a pushed page with the same `← liked` band and hero header. `new playlist`
  is a signal row at the end that opens a small sheet (name field + CREATE), not an always-on
  bordered field. Long-press playlist options stay. Library no longer has a liked tab.
- **Sources**: two tabs with the Library underline — `sources` (search sources, local
  library, installed sources, SEARCH ALL SOURCES) and `repositories` (repo rows, add
  repository, REFRESH REPOSITORIES). The old “your sources” / “repositories” kickers go.
- **Settings**: inline disclosures. Their header row turns signal orange with a down
  chevron; the expanded body is a bordered panel directly below that row. No one-sided
  accent border. No page-type hub.
- **Now Playing**: the transport actions stay about the transport. `centered icons` has no
  outline circles behind shuffle/previous/next/repeat; play/pause is the one solid signal
  disc and is bigger (84 dp). The seek bar has a square handle at the playhead that grows
  while dragging (6×13 → 10×24 dp; the 24 dp track height is the touch target). Queue,
  lyrics and options are the three sheets under the same hub.
- **Lyrics sheet**: the add-lyrics tools live where the lyrics are — `add lyrics` (opens
  the editor) / `edit lyrics`, fetch lyrics, import .lrc, export .lrc when present. A
  `show lyrics in` choice selects `in the album art` (the overlay) or `full screen` (a
  pushed `← lyrics` page listing the timed lines, active line in paper white).
- **All other pages** keep the shared `CollectionHeader` grammar: back hub, hero title,
  primary action at the top, then content. For a collection header the cover is flush to
  the screen's left edge; only the text column on the right keeps its content margin.

## 6. Motion

| Move | Motion |
| --- | --- |
| Pivot swipe | the pager follows the finger and snaps; the title band scrolls at 0.82× the pager (18 % lag) and the next title passes through |
| Hub type change | 180 ms crossfade between the title band and the back-arrow page hub |
| Section menu | follows the drag from the title band (220 dp full travel); click/release animates 220 ms; page blur follows the reveal |
| Tab underline | `animateDpAsState` — the 2 dp signal underline slides between equal-width tabs |
| Sheet | slide up from the bottom + fade (player sheet also translates the player by its height); closes with the downward chevron |
| Dialog | crossfade only; confirmations only |

All durations are short enough that a second input never waits for the first. Compose's
animator scale is respected. "Remove animations" (motion duration scale 0) turns
parallax off entirely; the pivot still swipes.

## 7. Parallax

One input drives everything: the horizontal pager offset
`(pagerState.currentPage - page) + pagerState.currentPageOffsetFraction`
(0 at rest, ±1 for a full page of travel). No gyroscope, no looping animation, no
per-frame allocations.

| Layer | Lag, as a fraction of its own width |
| --- | --- |
| ambient artwork (theme `ARTWORK_BLEED` / asset background) | 0.14 |
| Now Playing artwork | 0.05 |
| Now Playing identity text | 0.02 |

Each layer is translated **with** the swipe direction (`translationX = offset × width ×
factor`) inside a `graphicsLayer` block; the state is read lazily in the draw phase, so
scrolling does not recompose the page. The ambient layer is scaled 1.3× so the shift never
exposes an edge. At rest everything is at 0. Parallax never moves UI controls' hit targets
(the artwork and the identity block are not clickable), and it is disabled at reduced
motion.

## 8. Surfaces

Show every state of these when a change touches them:

- Hub: section at rest, page with back, mid-swipe between two sections, sheet open.
- Sheet: lyric sheet, options sheet, a picker, the profile editor.
- Disclosure: closed, open, after back.
- Library: each tab, empty query / search query, each album layout.
- Page: album, artist, playlist, queue, source detail, repository, review, editors.

Offscreen Compose screenshots (`composeApp/src/desktopTest/...DefaultViewScreenshotTest.kt`)
render all of these into `composeApp/build/screenshots/` on every desktop test run.

## 9. Implementation map

| Area | Files |
| --- | --- |
| depth ladder, destinations, back logic | `App.kt` (`RelayDestination`, `RelayNavigationState`, `navigation.navigateTo/goBack`), `RelayDestinationTest.kt` |
| title band, live frost, pull-down, page hub | `MetroChrome.kt` (`PanoramaTitles`, `RelayPageScaffold`, `PageHubOverlay`) |
| sheet state, continued player, queue/lyrics/options, editor, full-screen lyrics | `App.kt`, `PlayerScreens.kt` (`PlayerSurface`, `ExpandedPlayerSurface`, `MetroPlayerDrawer`, `FullScreenLyrics`) |
| track row actions, accordion, library list | `LibraryScreens.kt` (`TrackList`, `TrackRow`, `TrackOptionsAccordion`) |
| playlists list, liked page, new-playlist sheet | `PlaylistScreens.kt` (`PlaylistScreen`, `LikedPlaylistScreen`) |
| picker / editor sheets | `SettingsScreens.kt` (`RelaySheet`, `ValuePickerDialog`, `ShuffleProfileEditorDialog`) |
| settings disclosures | `SettingsScreens.kt` (`SettingsAccordion`) |
| library chrome | `App.kt`, `LibraryScreens.kt` (`LibraryToolbar`), `BrowseScreens.kt` (`LibraryBrowseModes`) |
| parallax + reduced motion | `ui/RelayMotion.kt`, `ui/RelayTheme.kt`, `PlayerScreens.kt`, `App.kt` |

## 10. Not doing

- No Windows Phone/Zune logos, marks, audio cues or exact proprietary transitions.
- No gyroscope. No continuous ambient animation.
- No pack-supplied UI code or assets beyond the bounded theme schema.
- No page slide transition yet; a page opens inside its section (the hub type crossfades,
  the content swaps). That is the next polish once device performance is measured.
- No native ExoPlayer shuffle; the host owns the order so the queue sheet is truthful.
