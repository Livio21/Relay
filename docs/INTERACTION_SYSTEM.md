# Relay interaction system — the pivot

_Defined 2026-12-20 from the approved mockups in
[`mockups/interaction-system-2.html`](mockups/interaction-system-2.html)._
This is the rulebook for navigation, layers, motion and parallax. New screens follow it
rather than inventing another header, tab strip or modal.

The reference is the Zune/Metro pivot: horizontal sections with a large lowercase title
and the next section's title at the edge; a light, airy hierarchy; content that moves at
different depths; no imitation of Zune branding or exact proprietary transitions.

## 1. The depth ladder

From the outside in:

| Layer | What it is | Examples | How it closes |
| --- | --- | --- | --- |
| **Section** | a pivot page | `library`, `playing`, `playlists`, `insights`, `sources`, `settings` | lateral only: swipe, the next-title sliver, the section menu |
| **Tab** | a view of the current section | library `tracks / albums / artists`, sources `sources / repositories`, insights ranges | in place; the underline slides |
| **Page** | a pushed screen with its own back entry | album, artist, playlist, playing (from the small player), lyrics, queue, settings categories, source, repository, metadata review, editors | swipe right, the large name at the top, or system back pops one page |
| **Submenu** | opens under the player and pushes it up | Now Playing `queue` and `options` | its button again, its arrow, pushing it down, or system back |
| **Sheet** | temporary content over the page | value pickers, shuffle-profile editor | its X, a tap on the scrim, or system back |
| **Dialog** | confirmation only — destructive or irreversible | delete / replace confirmations | cancel or confirm |

**Back peels one layer.** A song's options, a submenu, the section menu or a sheet closes before its page. At a section root there is no back
history: Android's back asks to exit. Settings categories are pages like any other since
1.4.0, so back from one lands on the settings list.

**The pivot is lateral.** Switching section (swipe, sliver, section menu, a cross-section
jump such as `shuffle settings`) replaces the destination with a clean page stack. It never
walks back through sections.

Everything that takes over or covers the screen is in `RelayDestination`: the Now Playing
sheet, the lyrics and queue pages, the lyrics editor and the open settings category. Local `remember`
state may only hold things that are not part of navigation (form drafts, a search query).
That is what makes system back correct.

## 2. Navigation state

`RelayNavigationState` holds the destination and a page back stack only. Three transitions:

- `replace(next)` — lateral pivot move; clears the page stack.
- `pushPage(next)` — page entry; the submenu that opened it is dropped from the back entry.
  The queue editor is the exception: back from it returns to the open queue.
- `update(next)` — a tab or sheet changes in place without a back entry.

`RelayDestination.pageOpen` is the single test for "this is a page": the large name of the page
below shows and the pager stops swiping. `pageIdentity()` lists the fields that create a back
entry. `extensionsTab` and `playerSheet` are deliberately not in it.

## 3. One hub, three behaviours

The hub is a single persistent layer outside the `HorizontalPager`, above all page content.

- **Section names** (`SectionTitleBand`) — the giant lowercase title, orange chevron, and the
  start of the next section's title. An optional visualiser of low bars rests behind it. The names follow the finger, at their own speed, so
  they and the page arrive together. A tap on the next name goes there.
- **Section menu** (`MetroSectionMenu`) — a tap on the title opens it, and so does pulling the
  title down; it follows the finger, blurs the page behind it and closes when pushed back up.
- **Page heading** — the name of the page you came from (drawn by `PageFlowOverlay`), about 170 dp high,
  light, 62 % opaque, cut by the top and right edges, with a small orange arrow at its left.
  The top 130 dp minus the status bar goes back. It is sized in dp, so a large system font
  can't push it into the content, and it never wraps or scrolls. Sideways a normal heading
  takes its place, because the large one leaves no room.
- The page's own name is the content's title, never a second header.

## 4. Submenus, sheets and dialogs

`WithSubmenu` (`Submenu.kt`) is the one submenu. It takes less than half of the height and
pushes the player up by its own height, so the buttons stay on screen and keep working. What
moves up goes under the section or page name, which is blurred over it (`frostedTop`).
Android versions without blur get a darker shade instead. Pages don't turn and don't swipe
back while a submenu is open.

`Pull` is the one state for everything that opens by dragging: the section menu and the
submenus. A release past 35 % of the way, or a quick flick, finishes the move; anything less
falls back. A new touch takes over from a running animation.


On the playing screen the whole surface pulls: up opens the options, down closes what is open or
opens the section menu. The direction is decided early in the move, and the seek bar, the wheel,
held buttons and lists keep their own touches.

**Holding** the cover, shuffle, repeat, the heart, queue or play opens that thing's options, with one
shared hold and one haptic. Holding an arrow winds through the song. Holding an album opens the
same options as a song or a selection has (`SongOptions.kt`).

For the rest there is one sheet shell (`RelaySheet`): the page dims (ink scrim), a full-width panel rises
from the bottom, the title is printed **once** in the header as an orange kicker and the
close X sits at the right. Choice rows are ≥ 56 dp, selected values are in the accent colour
with a check. System back, the X and a scrim tap close it.

Value pickers and the shuffle-profile editor use that shell, not a centred box. Modal
dialogs remain only for confirmations.

## 5. Section chrome

- **Library**: pivot tabs with one sliding underline; below them exactly one toolbar row —
  search field, `CLEAR` when the query is non-empty, sort (tracks) and the
  album layout button (3-up → 2-up → list). No separate density row and no result-count row.
  The current album keeps its 2 dp signal outline.
- **Settings**: a plain list of names. Each one opens as a page. `appearance` has a page of its
  own (`AppearanceScreen.kt`), with a preview that stays in view while the choices scroll.
- **Song rows**: every list of songs uses `TrackList`, with a heart and an options button on each
  row. The options open inside the row, in the tabs play, organize and metadata.
- **Playlists**: liked songs come first and behave like a playlist, then the listener's own.
- **Now Playing**: a layout of parts over one set of functions (§8). The Standard cover is as wide
  as the screen; on short screens its height is cropped. Queue and options are submenus. Edit in the queue
  opens the queue page, and lyrics are a page.
- **Details** (`MetadataScreens.kt`): now and found side by side, a tick per detail, one apply button,
  an undo for ten seconds, and the search words that can be changed in place.
- **All other pages** keep the shared `CollectionHeader` grammar: back hub, hero title,
  primary action at the top, then content.

## 6. Motion

| Move | Motion |
| --- | --- |
| Pivot swipe | the pager follows the finger and snaps; layers inside Now Playing ease with the offset (see §7) |
| Section names | follow the pager's offset, so they stop where the finger stops |
| Section menu, submenus | follow the finger, then finish or fall back |
| Tab underline | `animateDpAsState` — the 2 dp signal underline slides between equal-width tabs |
| Page push and back | sideways by one screen width in 520 ms, or as far as the finger moves it (`PageFlow.kt`) |
| Moving names and covers | the tapped name grows into the large heading and the tapped cover travels to its place on the next page; if the tapped one has scrolled away it fades |
| Text in a move | one text blends size, weight, spacing and colour; two texts never swap |
| Lyrics line | 400 ms change, 500 ms scroll |
| Sheet | slide up from the bottom + fade |
| Dialog | crossfade only; confirmations only |

All durations are short enough that a second input never waits for the first. Compose's
animator scale is respected. "Remove animations" (motion duration scale 0) turns
parallax off entirely and pages change with a 220 ms fade in place; the pivot still swipes.
**Settings → appearance → page motion → Reduced** does the same inside Relay.

## 7. Parallax

One input drives everything: the horizontal pager offset
`(pagerState.currentPage - page) + pagerState.currentPageOffsetFraction`
(0 at rest, ±1 for a full page of travel). No gyroscope, no looping animation, no
per-frame allocations.

| Layer | Lag, as a fraction of its own width |
| --- | --- |
| background (`RelayBackdrop`) | 0.14 |
| Now Playing artwork | 0.05 |
| Now Playing identity text | 0.02 |

Each layer is translated **with** the swipe direction (`translationX = offset × width ×
factor`) inside a `graphicsLayer` block; the state is read lazily in the draw phase, so
scrolling does not recompose the page. The ambient layer is scaled 1.3× so the shift never
exposes an edge. At rest everything is at 0. Parallax never moves UI controls' hit targets
(the artwork and the identity block are not clickable), and it is disabled at reduced
motion.

## 8. Now Playing layouts

The functions of the player and their arrangement are separate, so a layout can be swapped
without touching what a button does.

- `PlayerFunctions` is everything the player can do: press points, turn points, hold points,
  texts and pictures. `playerFor(page)` in `App.kt` fills it in once.
- `PlayerLayout` is a portrait and a landscape list of parts with a place and size
  (`player/PlayerLayout.kt`). `problem()` refuses one without play and pause, previous,
  next, options and a way to move through the song, or whose controls overlap.
- `Standard`, `Wheel`, `Cassette`, `Pocket` and `Lagoon` are in `player/BuiltInLayouts.kt`. A theme names one or
  brings its own in `layouts.player` (`extension/ThemeLayouts.kt`); one that can't be used
  falls back to Standard and never refuses the theme.
- The listener's pick under appearance wins over the theme's.
- The cover stays in sight under every visualiser.
- A wheel moves in even steps with a tick for each step that changed something. `WheelStep` sets the size: 1%, 2% or 5%, or as many seconds. On `Wheel` the bright ring is the one it turns.
- `Pocket` has a menu of its own on its small screen. Menu goes back one page, holding it goes to the first page, and "exit"
  always leaves for `Standard`.
- `Lagoon` keeps the picture of the music in its own window, so Relay draws none behind the page. The cover moves beside the title while a picture shows.

## 9. Surfaces

Show every state of these when a change touches them:

- Hub: section at rest, page with the large name, mid-swipe between two sections, sheet open.
- Section menu half pulled and open; queue and options submenus, also with an empty queue and on a short screen.
- Sheet: a picker, the profile editor.
- Upright and sideways, and each Now Playing layout.
- Library: each tab, empty query / search query, each album layout.
- Page: album, artist, playlist, lyrics, queue, a settings category, source detail, repository, review, editors.

Offscreen Compose screenshots (`composeApp/src/desktopTest/`)
render all of these into `composeApp/build/screenshots/` on every desktop test run.

## 10. Implementation map

| Area | Files |
| --- | --- |
| destinations, back logic | `RelayNavigation.kt`, `RelayDestinationTest.kt` |
| sideways pages, moving names and covers | `PageFlow.kt`, `PageFlowTest.kt`, `FlowScreensTest.kt` |
| section names and menu | `MetroChrome.kt` |
| submenus and dragging | `Submenu.kt`, `PullTest.kt`, `PlayerSheetScreensTest.kt` |
| song rows and their options | `LibraryScreens.kt` (`TrackList`, `TrackOptions`) |
| player functions, parts and layouts | `PlayerFunctions.kt`, `PlayerParts.kt`, `player/`, `PlayerScreens.kt` |
| Pocket, Cassette and Lagoon | `PocketMenu.kt`, `PocketPlayer.kt`, `CassettePart.kt`, `LagoonPlayer.kt` |
| lyrics page | `LyricsPage.kt` |
| background, accent, listener's choices | `ui/RelayBackdrop.kt`, `ui/Accent.kt`, `ui/RelayTheme.kt`, `settings/Appearance.kt`, `AppearanceScreen.kt` |
| picker / editor sheets | `SettingsScreens.kt` (`RelaySheet`, `ValuePickerDialog`, `ShuffleProfileEditorDialog`) |
| library chrome | `App.kt`, `LibraryScreens.kt` (`LibraryToolbar`), `BrowseScreens.kt` (`LibraryBrowseModes`) |
| parallax + reduced motion | `ui/RelayMotion.kt`, `App.kt` |
| sideways screens, Cover Flow | `App.kt` (`LocalLandscape`), `CoverFlowScreens.kt`, `BrowseScreens.kt` (`HeaderAndList`) |
| queue page | `QueueScreens.kt` |

## 11. Not doing

- No Windows Phone/Zune logos, marks, audio cues or exact proprietary transitions.
- No gyroscope. No continuous ambient animation.
- No pack-supplied UI code or assets beyond the bounded theme schema.
